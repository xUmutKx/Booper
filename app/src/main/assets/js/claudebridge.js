// Lets the app's own Claude screens ask claude.ai with the sign-in of this page. Answers go back as they are.
(function () {
  if (window.__booperAsk && window.__booperAsk.ver === 6) return;
  const running = {};
  const say = (o) => { try { BooperNative.post('claude', JSON.stringify(o)); } catch (e) {} };
  // a large file comes over in pieces: one string with all of it would not get through
  const pieces = {};
  const put = (key, b64) => { const raw = atob(b64), u = new Uint8Array(raw.length); for (let k = 0; k < raw.length; k++) u[k] = raw.charCodeAt(k); (pieces[key] = pieces[key] || []).push(u); };
  const ask = async (id, method, path, headers, body, stream, file) => {
    const stop = running[id] = new AbortController();
    const o = { method, credentials: 'include', headers: Object.assign({ accept: stream ? 'text/event-stream' : 'application/json' }, headers), signal: stop.signal };
    if (file) {
      o.body = new FormData();
      if (file.params) o.body.append('params', new Blob([file.params], { type: 'application/json' }));
      o.body.append('file', new Blob(pieces[file.key] || [], { type: file.mime }), file.name);
      delete pieces[file.key];
      if (file.auth) o.headers.Authorization = 'Bearer ' + file.auth;
    } else if (body) { o.body = body; o.headers['content-type'] = 'application/json'; }
    // only this kind of request tells how much of a file is up
    if (file) {
      const x = new XMLHttpRequest(); let told = 0;
      const end = (status, body) => { delete running[id]; say({ id, end: 1, status, body }); };
      x.open(method, path); x.withCredentials = true;
      for (const k in o.headers) x.setRequestHeader(k, o.headers[k]);
      x.upload.onprogress = (e) => { const p = e.total ? e.loaded / e.total : 0; if (p - told >= 0.01 || p >= 1) { told = p; say({ id, up: p }); } };
      x.onload = () => end(x.status, x.responseText); x.onerror = () => end(0, 'network'); x.onabort = () => end(0, 'aborted');
      stop.signal.addEventListener('abort', () => x.abort());
      x.send(o.body); return;
    }
    try {
      // the page's own fetch, before the adapter began to listen to it
      const r = await (window.__booperFetch || window.fetch)(path, o);
      if (!stream || !r.ok || !/event-stream/.test(r.headers.get('content-type') || '')) { say({ id, end: 1, status: r.status, body: await r.text() }); return; }
      const rd = r.body.getReader(), d = new TextDecoder(); let rest = '', data = [];
      say({ id, open: 1 });
      for (;;) {
        const x = await rd.read(); if (x.done) break;
        rest += d.decode(x.value, { stream: true });
        const lines = rest.split(/\r?\n/); rest = lines.pop();
        const out = [];
        for (const l of lines) {
          if (l.startsWith('data:')) data.push(l.slice(5).replace(/^ /, ''));
          else if (!l && data.length) { out.push(data.join('\n')); data = []; }
        }
        if (out.length) say({ id, data: out });
      }
      if (data.length) say({ id, data: [data.join('\n')] });
      say({ id, end: 1, status: 200, body: '' });
    } catch (e) { say({ id, end: 1, status: 0, body: String(e) }); } finally { delete running[id]; }
  };
  // Claude's own speech typing: sound recorded by the app goes through this page, which is signed in
  let voice = null;
  window.__booperVoice = {
    start: (id, lang) => {
      const s = new WebSocket('wss://claude.ai/api/ws/speech_to_text/voice_stream?encoding=linear16&sample_rate=16000&channels=1&endpointing_ms=300&utterance_end_ms=1000&forward_interims=true&language=' + encodeURIComponent(lang));
      const v = voice = { id, s, held: [], closing: false };
      const ping = setInterval(() => { if (s.readyState === 1) s.send('{"type":"KeepAlive"}'); }, 8000);
      s.onopen = () => { s.send('{"type":"KeepAlive"}'); v.held.splice(0).forEach((x) => s.send(x)); if (v.closing) s.send('{"type":"CloseStream"}'); };
      s.onmessage = (e) => say({ id, data: [String(e.data)] });
      s.onclose = (e) => { clearInterval(ping); say({ id, end: 1, status: e.code, body: e.reason || '' }); };
    },
    feed: (b64) => {
      const v = voice; if (!v || v.closing) return;
      const raw = atob(b64), u8 = new Uint8Array(raw.length);
      for (let i = 0; i < raw.length; i++) u8[i] = raw.charCodeAt(i);
      if (v.s.readyState === 1) v.s.send(u8.buffer); else if (v.s.readyState === 0) v.held.push(u8.buffer);
    },
    stop: () => {
      const v = voice; if (!v) return; v.closing = true;
      if (v.s.readyState === 1) v.s.send('{"type":"CloseStream"}');
      // the last words come first; a server that says no goodbye is left after a moment
      setTimeout(() => v.s.close(), 4000);
    }
  };
  // When claude.ai refuses a message sent from outside its own screen, it is written into the page's box, as by hand.
  const box = () => document.querySelector('div[contenteditable="true"].ProseMirror, [data-testid="chat-input"], div[contenteditable="true"], textarea');
  const words = (c) => String((c.tagName === 'TEXTAREA' ? c.value : c.innerText) || '').replace(/\s+/g, ' ').trim();
  // files come over in pieces: one string with all of a large file would not get through
  let held = [];
  window.__booperPage = {
    begin: (i, name, mime) => { if (i === 0) held = []; held[i] = { name, mime, parts: [] }; return 'y'; },
    add: (i, b64) => { const raw = atob(b64), u = new Uint8Array(raw.length); for (let k = 0; k < raw.length; k++) u[k] = raw.charCodeAt(k); held[i].parts.push(u); return 'y'; },
    at: (path) => (location.pathname === path || location.pathname.includes(path.split('/').pop())) && box() ? 'y' : '',
    where: () => location.pathname,
    write: (text, count, way) => {
      const c = box(); if (!c) return '';
      c.focus();
      if (count) {
        const i = document.querySelector('input[type="file"]'); if (!i) return 'nofile';
        const dt = new DataTransfer();
        held.slice(0, count).forEach(f => dt.items.add(new File(f.parts, f.name, { type: f.mime })));
        held = [];
        i.files = dt.files; i.dispatchEvent(new Event('change', { bubbles: true }));
      }
      if (!text) return 'y';
      if (c.tagName === 'TEXTAREA') { Object.getOwnPropertyDescriptor(HTMLTextAreaElement.prototype, 'value').set.call(c, text); c.dispatchEvent(new Event('input', { bubbles: true })); }
      else {
        const paste = () => { const d = new DataTransfer(); d.setData('text/plain', text); c.dispatchEvent(new ClipboardEvent('paste', { clipboardData: d, bubbles: true, cancelable: true })); };
        document.execCommand('selectAll', false, null);
        if (way) { paste(); if (!words(c)) document.execCommand('insertText', false, text); }
        else { document.execCommand('insertText', false, text); if (!words(c)) paste(); }
      }
      return words(c) ? 'y' : '';
    },
    press: (way) => {
      const name = (x) => x.getAttribute('aria-label') || '';
      let b = Array.from(document.querySelectorAll('button[aria-label]')).find(x => /send( message)?$|^send message|gönder$/i.test(name(x)) && !/feedback|geri bildirim/i.test(name(x)) && !x.disabled);
      // the second time also a button that only its markup calls the sending one
      if (!b && way) b = document.querySelector('button[data-testid*="send"]:not([disabled]), fieldset button[type="submit"]:not([disabled])');
      if (b) {
        if (way) for (const t of ['pointerdown', 'mousedown', 'pointerup', 'mouseup']) b.dispatchEvent(new (t[0] === 'p' ? PointerEvent : MouseEvent)(t, { bubbles: true, cancelable: true }));
        b.click(); return 'y';
      }
      const c = box(); if (c) c.dispatchEvent(new KeyboardEvent('keydown', { key: 'Enter', code: 'Enter', keyCode: 13, which: 13, bubbles: true, cancelable: true }));
      return '';
    },
    left: () => { const c = box(); return !c ? 'gone' : words(c) ? '' : 'y'; }
  };
  // a file is handed to the app in pieces
  const file = async (id, path, headers, body) => {
    try {
      const r = await (window.__booperFetch || window.fetch)(path, body ? { method: 'POST', credentials: 'include', headers: Object.assign({ 'content-type': 'application/json' }, headers || {}), body } : { credentials: 'include', headers: headers || {} });
      if (!r.ok) { say({ id, end: 1, status: r.status, body: '' }); return; }
      const u8 = new Uint8Array(await r.arrayBuffer());
      // pieces of whole groups of three bytes, so each decodes by itself
      for (let at = 0; at < u8.length; at += 393216) {
        let s = ''; const part = u8.subarray(at, at + 393216);
        for (let i = 0; i < part.length; i += 32768) s += String.fromCharCode.apply(null, part.subarray(i, i + 32768));
        say({ id, data: [btoa(s)] });
      }
      say({ id, end: 1, status: r.status, body: '' });
    } catch (e) { say({ id, end: 1, status: 0, body: String(e) }); }
  };
  // The live picture of the browser Claude works in: one is asked for, and the next when it has come.
  const watch = (id, org, token, width) => {
    let s; try { s = new WebSocket('wss://' + location.host + '/api/ws/organizations/' + org + '/remote_browser/watch', ['remote-browser-view.v1', token]); } catch (e) { say({ id, end: 1, status: 0, body: String(e) }); return; }
    s.binaryType = 'arraybuffer'; running[id] = { abort: () => s.close(1000) };
    const next = () => { if (s.readyState === 1) s.send(JSON.stringify({ frame_request: { width } })); };
    s.onopen = next;
    s.onmessage = (e) => {
      if (typeof e.data === 'string') { say({ id, data: ['t' + e.data] }); return; }
      const u = new Uint8Array(e.data); let b = '';
      for (let i = 0; i < u.length; i += 32768) b += String.fromCharCode.apply(null, u.subarray(i, i + 32768));
      say({ id, data: ['b' + btoa(b)] }); setTimeout(next, 250);
    };
    s.onclose = (e) => { delete running[id]; say({ id, end: 1, status: e.code, body: e.reason || '' }); };
  };
  window.__booperAsk = { ver: 6, watch, put, file: (...a) => { file(...a); }, ask: (...a) => { ask(...a); }, stop: (id) => { if (running[id]) running[id].abort(); } };
})();
