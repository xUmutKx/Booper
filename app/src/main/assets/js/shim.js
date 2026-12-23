// Runs at document start in every frame of a hidden network WebView.
(function () {
  if (window.__booperShim) return; window.__booperShim = 1;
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

  // What the page's own client receives is a better source than its markup: the adapters of these networks
  // read the answers and live messages as they come in, and learn the sign-in the page uses for its chat server.
  const net = window.__BOOPER_NET;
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
