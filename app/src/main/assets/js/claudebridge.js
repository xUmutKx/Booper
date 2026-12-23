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
  window.__booperAsk = { ver: 1, ask: (...a) => { ask(...a); }, stop: (id) => { if (running[id]) running[id].abort(); } };
})();
