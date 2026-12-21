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
  // Background sessions: block autoplaying media (TikTok's For You feed would keep playing reels unseen)
  try {
    const play = HTMLMediaElement.prototype.play;
    HTMLMediaElement.prototype.play = function () { if (!window.__booperVisible && !this.__booperKeep) { this.muted = true; return Promise.resolve(); } return play.apply(this, arguments); };
  } catch (e) {}
  // Hide "get the app" interstitials
  try { Object.defineProperty(navigator, 'standalone', { get: () => false }); } catch (e) {}
})();
