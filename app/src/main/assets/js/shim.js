// Runs at document start in every frame of a hidden network WebView.
(function () {
  if (window.__booperShim) return; window.__booperShim = 1;
  // how long this page kept the processor busy since it was last asked, for the report on heat
  try { let busy = 0; new PerformanceObserver(l => l.getEntries().forEach(e => { busy += e.duration; })).observe({ type: 'longtask' }); window.__booperLoad = () => { const b = busy; busy = 0; return Math.round(b); }; } catch (e) {}
  try {
    // Pretend the tab is always visible & focused so web clients keep their realtime socket alive.
    Object.defineProperty(document, 'hidden', { get: () => false, configurable: true });
    Object.defineProperty(document, 'visibilityState', { get: () => 'visible', configurable: true });
    document.hasFocus = () => true;
  } catch (e) {}
  // Web notifications -> native notifications (fallback path; main path is chat-list diff).
  function N(title, opt) {
    opt = opt || {};
    try { BooperNative.post('notify', JSON.stringify({ title: String(title || ''), body: String(opt.body || ''), tag: String(opt.tag || '') })); } catch (e) {}
    this.title = title; this.body = opt.body; this.onclick = null; this.onclose = null;
  }
  N.permission = 'granted';
  N.requestPermission = function (cb) { if (cb) cb('granted'); return Promise.resolve('granted'); };
  N.prototype.close = function () {};
  N.prototype.addEventListener = function () {};
  try { window.Notification = N; } catch (e) {}
  try {
    if (navigator.permissions && navigator.permissions.query) {
      const q = navigator.permissions.query.bind(navigator.permissions);
      navigator.permissions.query = (p) => (p && p.name === 'notifications') ? Promise.resolve({ state: 'granted', onchange: null }) : q(p);
    }
  } catch (e) {}
  try {
    if (window.ServiceWorkerRegistration) {
      ServiceWorkerRegistration.prototype.showNotification = function (t, o) { new N(t, o); return Promise.resolve(); };
    }
  } catch (e) {}
  // Hide "get the app" interstitials
  try { Object.defineProperty(navigator, 'standalone', { get: () => false }); } catch (e) {}

  // A page out of sight gets no frames from the phone, and what it would draw word by word waits for them: a timer stands in.
  if (/^(chatgpt|gemini)web$/.test(window.__BOOPER_NET || '')) try {
    const raf = window.requestAnimationFrame.bind(window), caf = window.cancelAnimationFrame.bind(window), open = new Map(); let no = 1 << 24;
    window.requestAnimationFrame = f => { const id = ++no; let done = false;
      const go = t => { if (done) return; done = true; const x = open.get(id); open.delete(id); if (x) { clearTimeout(x.t); caf(x.r); } f(t); };
      open.set(id, { r: raf(go), t: setTimeout(() => go(performance.now()), 60) }); return id; };
    window.cancelAnimationFrame = id => { const x = open.get(id); if (!x) return caf(id); open.delete(id); clearTimeout(x.t); caf(x.r); };
  } catch (e) {}
  // ChatGPT's answer as it comes over the line, for as long as the page has not drawn it
  if (window.__BOOPER_NET === 'chatgptweb') try {
    const w = window.__booperWords = { id: '', text: '', at: 0, on: false }; let mine = false, p = '', o = '';
    const whole = m => { const c = m.content || {}; mine = !!m.author && m.author.role === 'assistant' && c.content_type === 'text' && (!m.recipient || m.recipient === 'all') && (!m.channel || m.channel === 'final');
      if (mine) { w.id = m.id || ''; w.text = String((c.parts || [])[0] || ''); w.at = Date.now(); } };
    const one = e => {
      if (!e || typeof e !== 'object') return;
      if (e.message && e.message.author) return whole(e.message);
      if (e.p !== undefined) p = e.p; if (e.o !== undefined) o = e.o;
      if (e.v && e.v.message && e.v.message.author) return whole(e.v.message);
      if (Array.isArray(e.v) && (o === 'patch' || e.v.every(x => x && x.p !== undefined))) { const p0 = p, o0 = o; e.v.forEach(one); p = p0; o = o0; return; }
      if (mine && p === '/message/content/parts/0' && typeof e.v === 'string') { w.text = o === 'replace' ? e.v : w.text + e.v; w.at = Date.now(); }
    };
    const f0 = window.fetch;
    window.fetch = function (a, b) {
      const r = f0.apply(this, arguments), url = String((a && a.url) || a);
      if (/\/backend-api\/(f\/)?conversation(\?|$)/.test(url)) r.then(async x => {
        if (!/event-stream/.test(x.headers.get('content-type') || '')) return;
        const rd = x.clone().body.getReader(), d = new TextDecoder(); let rest = ''; w.id = ''; w.text = ''; w.on = true; mine = false; p = o = '';
        try { for (;;) { const y = await rd.read(); if (y.done) break; rest += d.decode(y.value, { stream: true }); const l = rest.split('\n'); rest = l.pop();
          l.forEach(s => { if (s.startsWith('data:')) try { one(JSON.parse(s.slice(5))); } catch (e) {} }); } } finally { w.on = false; }
      }).catch(() => {});
      return r;
    };
  } catch (e) {}

  // What the page's own client receives is a better source than its markup: the adapters of these networks
  // read the answers and live messages as they come in, and learn the sign-in the page uses for its chat server.
  const net = window.__BOOPER_NET;
  if (net === 'twitter') try {
    // the key the page asks its own server with, so that Booper can ask for the unread number without the page
    let told = '';
    const key = (u, v) => { const k = /^Bearer (.+)/i.exec(v || ''); if (k && k[1] !== told && /\/i\/api\/|api\.x\.com/.test(u) && /(?:^|; )ct0=/.test(document.cookie)) { told = k[1]; BooperNative.post('bell', JSON.stringify({ key: told, me: '' })); } };
    const f = window.fetch, X = XMLHttpRequest.prototype, o = X.open, h = X.setRequestHeader;
    window.fetch = function (a, b) { try { key(String((a && a.url) || a), new Headers((b && b.headers) || (a && a.headers) || {}).get('authorization')); } catch (e) {} return f.apply(this, arguments); };
    X.open = function (m, u) { this.__bu = String(u); return o.apply(this, arguments); };
    X.setRequestHeader = function (k, v) { try { if (/^authorization$/i.test(k)) key(this.__bu || '', v); } catch (e) {} return h.apply(this, arguments); };
  } catch (e) {}
  if (net !== 'tiktok' && net !== 'reddit' && net !== 'claudeweb') return;
  const tap = window.__booperTap = { q: [], on: null, token: '' };
  const give = (url, data) => { try { if (tap.on) tap.on(url, data); else { tap.q.push([url, data]); if (tap.q.length > 60) tap.q.shift(); } } catch (e) {} };
  const want = (url) => net === 'tiktok' ? /\/v\d\/(message|conversation)|im-api|im-ws|\/im\//.test(url) : net === 'claudeweb' ? /events|\/sessions?\//.test(url) : false;
  const auth = (url, h) => {
    if (net !== 'reddit' || !/_matrix\//.test(url) || !h) return;
    try { const v = h.get ? h.get('authorization') : Array.isArray(h) ? (h.find(x => /^authorization$/i.test(x[0])) || [])[1] : h[Object.keys(h).find(k => /^authorization$/i.test(k))]; if (v) tap.token = String(v).replace(/^Bearer /i, ''); } catch (e) {}
  };
  // how the page itself asks TikTok's message server: the pattern for our own questions
  const mind = (url, body, h) => {
    if (net !== 'tiktok' || !/\/v\d\/(message|conversation)\//.test(url)) return;
    const u8 = body instanceof ArrayBuffer ? new Uint8Array(body) : ArrayBuffer.isView(body) ? new Uint8Array(body.buffer, body.byteOffset, body.byteLength) : null;
    if (!u8 || !u8.length) return;
    const headers = {};
    try { new Headers(h || {}).forEach((v, k) => { if (!/bogus|gnarly|signature/i.test(k)) headers[k] = v; }); } catch (e) {}
    tap.sent = { url: new URL(url, location.href).href, body: u8.slice(), headers };
  };
  const lines = async (url, body) => {
    // a stream never ends: it is handed over event by event
    const r = body.getReader(), d = new TextDecoder(); let rest = '';
    for (;;) {
      const x = await r.read(); if (x.done) break;
      rest += d.decode(x.value, { stream: true });
      const parts = rest.split('\n'); rest = parts.pop();
      parts.forEach(l => { if (l.startsWith('data:')) give(url, l.slice(5).trim()); });
    }
  };
  try {
    const f0 = window.fetch;
    if (net === 'claudeweb') window.__booperFetch = f0.bind(window);
    window.fetch = function (a, b) {
      const url = String((a && a.url) || a);
      auth(url, (b && b.headers) || (a && a.headers));
      if (net === 'tiktok') try { if (b && b.body) mind(url, b.body, b.headers); else if (a && a.clone && a.method === 'POST' && want(url)) a.clone().arrayBuffer().then(x => mind(url, x, a.headers)); } catch (e) {}
      const p = f0.apply(this, arguments);
      if (want(url)) p.then(r => {
        const c = r.clone();
        if (/event-stream/.test(r.headers.get('content-type') || '')) return lines(url, c.body);
        return (net === 'tiktok' ? c.arrayBuffer() : c.text()).then(d => give(url, d));
      }).catch(() => {});
      return p;
    };
  } catch (e) {}
  try {
    const X = XMLHttpRequest.prototype, open = X.open, send = X.send, head = X.setRequestHeader;
    X.open = function (m, u) { this.__bu = String(u); this.__bh = {}; return open.apply(this, arguments); };
    X.setRequestHeader = function (k, v) { if (/^authorization$/i.test(k)) auth(this.__bu || '', { authorization: v }); if (this.__bh) this.__bh[k] = v; return head.apply(this, arguments); };
    X.send = function (d0) {
      try { if (d0) mind(this.__bu || '', d0, this.__bh); } catch (e) {}
      if (want(this.__bu || '')) this.addEventListener('load', () => { try { const d = this.responseType === '' || this.responseType === 'text' ? this.responseText : this.response; if (d) give(this.__bu, d); } catch (e) {} });
      return send.apply(this, arguments);
    };
  } catch (e) {}
  try {
    const W = window.WebSocket;
    const T = function (u, p) {
      const w = p === undefined ? new W(u) : new W(u, p);
      if (net !== 'reddit') w.addEventListener('message', (e) => { const d = e.data; if (d instanceof Blob) d.arrayBuffer().then(x => give(String(u), x)); else give(String(u), d); });
      return w;
    };
    T.prototype = W.prototype; ['CONNECTING', 'OPEN', 'CLOSING', 'CLOSED'].forEach(k => { T[k] = W[k]; });
    window.WebSocket = T;
  } catch (e) {}
})();
