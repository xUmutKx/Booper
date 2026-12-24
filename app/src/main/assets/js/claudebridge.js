// Lets the app's own Claude screens ask claude.ai with the sign-in of this page. Answers go back as they are.
(function () {
  if (window.__booperAsk && window.__booperAsk.ver === 1) return;
  const running = {};
  const say = (o) => { try { BooperNative.post('claude', JSON.stringify(o)); } catch (e) {} };
  const ask = async (id, method, path, headers, body, stream, file) => {
    const stop = running[id] = new AbortController();
    const o = { method, credentials: 'include', headers: Object.assign({ accept: stream ? 'text/event-stream' : 'application/json' }, headers), signal: stop.signal };
    if (file) {
      const raw = atob(file.data), u8 = new Uint8Array(raw.length);
      for (let i = 0; i < raw.length; i++) u8[i] = raw.charCodeAt(i);
      o.body = new FormData(); o.body.append('file', new Blob([u8], { type: file.mime }), file.name);
    } else if (body) { o.body = body; o.headers['content-type'] = 'application/json'; }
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
  // When claude.ai refuses a message sent from outside its own screen, it is written into the page's box, as by hand.
  const box = () => document.querySelector('div[contenteditable="true"].ProseMirror, [data-testid="chat-input"], div[contenteditable="true"], textarea');
  const words = (c) => String((c.tagName === 'TEXTAREA' ? c.value : c.innerText) || '').replace(/\s+/g, ' ').trim();
  window.__booperPage = {
    at: (path) => location.pathname === path && box() ? 'y' : '',
    write: (text, files) => {
      const c = box(); if (!c) return '';
      c.focus();
      if (files.length) {
        const i = document.querySelector('input[type="file"]'); if (!i) return 'nofile';
        const dt = new DataTransfer();
        files.forEach(f => { const raw = atob(f.data), u = new Uint8Array(raw.length); for (let k = 0; k < raw.length; k++) u[k] = raw.charCodeAt(k); dt.items.add(new File([u], f.name, { type: f.mime })); });
        i.files = dt.files; i.dispatchEvent(new Event('change', { bubbles: true }));
      }
      if (!text) return 'y';
      if (c.tagName === 'TEXTAREA') { Object.getOwnPropertyDescriptor(HTMLTextAreaElement.prototype, 'value').set.call(c, text); c.dispatchEvent(new Event('input', { bubbles: true })); }
      else {
        document.execCommand('selectAll', false, null); document.execCommand('insertText', false, text);
        if (!words(c)) { const d = new DataTransfer(); d.setData('text/plain', text); c.dispatchEvent(new ClipboardEvent('paste', { clipboardData: d, bubbles: true, cancelable: true })); }
      }
      return words(c) ? 'y' : '';
    },
    press: () => {
      const b = Array.from(document.querySelectorAll('button[aria-label]')).find(x => /^(send|gönder)/i.test(x.getAttribute('aria-label')) && !x.disabled);
      if (b) { b.click(); return 'y'; }
      const c = box(); if (c) c.dispatchEvent(new KeyboardEvent('keydown', { key: 'Enter', code: 'Enter', keyCode: 13, which: 13, bubbles: true, cancelable: true }));
      return '';
    },
    left: () => { const c = box(); return c && !words(c) ? 'y' : ''; }
  };
  window.__booperAsk = { ver: 1, ask: (...a) => { ask(...a); }, stop: (id) => { if (running[id]) running[id].abort(); } };
})();
