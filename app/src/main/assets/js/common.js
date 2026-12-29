// Booper adapter runtime. Network files only override what differs (Object.assign(__booper.A, {...})).
window.__booper = (function () {
  const B = { ver: 3, net: window.__BOOPER_NET, A: {}, active: null, lastChats: '', lastMsgs: '', lastState: '', done: {}, timer: null };
  const post = (t, o) => { try { BooperNative.post(t, JSON.stringify(o)); } catch (e) {} };
  B.post = post;
  B.$ = (s, r) => { try { return (r || document).querySelector(s); } catch (e) { return null; } };
  B.$$ = (s, r) => { try { return Array.from((r || document).querySelectorAll(s)); } catch (e) { return []; } };
  B.txt = e => e ? String(e.innerText || e.textContent || '').trim() : '';
  B.lines = e => B.txt(e).split('\n').map(s => s.trim()).filter(Boolean);
  const timeRe = /^(\d{1,2}[:.]\d{2}(\s?[AaPp][Mm])?|dün|yesterday|bugün|today|now|şimdi|\d{1,2}[\/.]\d{1,2}([\/.]\d{2,4})?|pzt|sal|çar|per|cum|cmt|paz|pazartesi|salı|çarşamba|perşembe|cuma|cumartesi|pazar|mon|tue|wed|thu|fri|sat|sun|monday|tuesday|wednesday|thursday|friday|saturday|sunday|\d+\s?(s|m|h|d|w|y|dk|sa|g|hf|min|sn|hafta|gün|saat|dakika)\.?( ago| önce)?)$/i;
  B.isTime = s => timeRe.test(String(s).trim());
  B.hash = s => { let h = 2166136261; for (let i = 0; i < s.length; i++) { h ^= s.charCodeAt(i); h = Math.imul(h, 16777619); } return (h >>> 0).toString(16); };

  // Media: blob:/data:/same-origin -> base64 to native (bm:<key>), cross-origin https -> pass URL through.
  B.local = (src) => {
    if (!src) return '';
    // "picture#v=address": only the picture is fetched, the video address stays as it is
    const v = src.indexOf('#v=');
    if (v >= 0) return B.local(src.slice(0, v)) + src.slice(v);
    if (/^https?:/.test(src) && !src.startsWith(location.origin)) return src;
    const key = B.hash(src) + '.bin';
    if (!B.done[key]) {
      B.done[key] = 1;
      fetch(src).then(r => r.blob()).then(b => new Promise(res => { const fr = new FileReader(); fr.onload = () => res(fr.result); fr.readAsDataURL(b); }))
        .then(d => post('media', { key, data: d })).catch(() => { B.done[key] = 0; });
    }
    return 'bm:' + key;
  };

  // Generic row parsing: first line = title, time-like line = time, pure number = unread, rest = preview.
  B.parseRow = (el) => {
    const L = B.lines(el); const title = L[0] || ''; let time = '', unread = 0; const rest = [];
    for (const l of L.slice(1)) {
      if (!time && B.isTime(l)) { time = l; continue; }
      if (!unread && /^\d{1,4}\+?$/.test(l)) { unread = parseInt(l); continue; }
      if (l === '·' || l === '•') continue;
      rest.push(l);
    }
    const img = el.querySelector('img');
    return { title, time, unread, preview: rest.join(' ').slice(0, 220), avatar: img ? img.src : '' };
  };
  B.isOut = (el) => {
    const host = (B.A.msgPane && B.A.msgPane()) || document.body;
    const r = el.getBoundingClientRect(), c = host.getBoundingClientRect();
    if (!r.width) return false;
    return (r.left - c.left) > (c.right - r.right) + 24;
  };
  B.fire = (el) => {
    if (!el) return false;
    const o = { bubbles: true, cancelable: true, view: window };
    ['pointerdown', 'mousedown', 'pointerup', 'mouseup', 'click'].forEach(t => el.dispatchEvent(t.startsWith('pointer') ? new PointerEvent(t, o) : new MouseEvent(t, o)));
    return true;
  };
  B.typeInto = (el, text) => {
    if (!el) return false;
    el.focus();
    if (el.tagName === 'TEXTAREA' || el.tagName === 'INPUT') {
      const proto = el.tagName === 'TEXTAREA' ? HTMLTextAreaElement.prototype : HTMLInputElement.prototype;
      Object.getOwnPropertyDescriptor(proto, 'value').set.call(el, text);
      el.dispatchEvent(new Event('input', { bubbles: true }));
    } else {
      document.execCommand('selectAll', false, null);
      if (!document.execCommand('insertText', false, text)) {
        const dt = new DataTransfer(); dt.setData('text/plain', text);
        el.dispatchEvent(new ClipboardEvent('paste', { clipboardData: dt, bubbles: true, cancelable: true }));
      }
    }
    return true;
  };
  B.enter = (el) => {
    const o = { key: 'Enter', code: 'Enter', keyCode: 13, which: 13, bubbles: true, cancelable: true };
    el.dispatchEvent(new KeyboardEvent('keydown', o)); el.dispatchEvent(new KeyboardEvent('keypress', o)); el.dispatchEvent(new KeyboardEvent('keyup', o));
  };

  // ---------- default (generic) adapter, driven by selectors
  const A = B.A;
  A.loggedIn = () => !!(A.rowSel && B.$(A.rowSel)) || !!(A.loggedInSel && B.$(A.loggedInSel));
  A.state = () => { const li = A.loggedIn(); return { loggedIn: li, text: li ? 'Connected' : (A.loginHint || 'Login required'), self: A.self ? A.self() : '' }; };
  A.rows = () => A.rowSel ? B.$$(A.rowSel) : [];
  A.rowId = (el) => { const a = el.tagName === 'A' ? el : el.querySelector('a[href]'); return a ? a.getAttribute('href') : (A.rowTitle(el)); };
  A.rowTitle = (el) => B.parseRow(el).title;
  A.chats = () => A.rows().map(el => {
    const p = B.parseRow(el);
    const t = A.rowTitle(el) || p.title;
    if (A.rowPreview) p.preview = A.rowPreview(el) || p.preview;
    if (A.rowUnread) p.unread = A.rowUnread(el);
    return { id: A.rowId(el), title: t, preview: p.preview === t ? '' : p.preview, time: p.time, unread: p.unread, avatar: p.avatar, muted: A.rowMuted ? A.rowMuted(el) : false };
  });
  A.findRow = (id) => A.rows().find(el => A.rowId(el) === id);
  A.open = (id) => {
    const r = A.findRow(id);
    if (r) { const a = r.tagName === 'A' ? r : (r.querySelector('a[href]') || r); B.fire(a); return; }
    if (/^\//.test(id) || /^https?:/.test(id)) { const u = new URL(id, location.href); if (u.href !== location.href) { history.pushState({}, '', u.href); dispatchEvent(new PopStateEvent('popstate')); setTimeout(() => { if (location.href !== u.href) location.href = u.href; }, 800); } }
  };
  A.close = () => {};
  A.msgPane = () => A.paneSel ? B.$(A.paneSel) : null;
  A.messages = () => {
    if (!A.msgSel) return [];
    const root = A.msgPane() || document;
    let lastSender = '';
    return B.$$(A.msgSel, root).map((el, i) => {
      const text = A.msgText ? A.msgText(el) : B.txt(el);
      let sender = A.msgSender ? A.msgSender(el) : '';
      if (sender) lastSender = sender; else sender = lastSender;
      const media = B.$$('img', el).filter(im => (im.naturalWidth || im.width) > 90 && !/emoji|avatar|profile/i.test(im.className + im.alt))
        .map(im => ({ type: 'image', src: im.currentSrc || im.src, w: im.naturalWidth, h: im.naturalHeight }));
      B.$$('video', el).forEach(v => media.push({ type: 'video', src: v.poster || v.currentSrc || v.src }));
      if (A.msgMedia) { try { A.msgMedia(el).forEach(x => media.push(x)); } catch (e) {} }
      const out = A.msgOut ? A.msgOut(el) : B.isOut(A.bubble ? (A.bubble(el) || el) : el);
      const id = A.msgId ? A.msgId(el) : (el.id || el.getAttribute('data-id') || el.getAttribute('data-mid') || ('h' + B.hash((sender || '') + '|' + text + '|' + i)));
      return { id, out, text: text || '', sender, time: A.msgTime ? A.msgTime(el) : '', media };
    }).filter(m => m.text || m.media.length);
  };
  A.composer = () => A.composerSel ? B.$(A.composerSel) : B.$('div[contenteditable="true"][role="textbox"], div[contenteditable="true"], textarea');
  A.sendBtn = () => A.sendSel ? B.$(A.sendSel) : null;
  A.send = (text) => {
    const c = A.composer(); if (!c) { console.log('[booper] no composer'); return; }
    B.typeInto(c, text);
    setTimeout(() => { const b = A.sendBtn(); if (b) B.fire(b.closest('button,[role="button"]') || b); else B.enter(c); }, 250);
  };
  A.confirmMedia = () => { const b = A.mediaSendSel && B.$(A.mediaSendSel); if (b) B.fire(b.closest('button,[role="button"]') || b); };
  A.scroller = () => {
    const first = A.msgSel && B.$(A.msgSel); let n = first;
    while (n && n !== document.body) { const s = getComputedStyle(n); if (/(auto|scroll)/.test(s.overflowY) && n.scrollHeight > n.clientHeight) return n; n = n.parentElement; }
    return null;
  };

  // ---------- public API used by Engine.kt
  B.open = (id) => { B.active = id; B.lastMsgs = ''; try { sessionStorage.setItem('booperActive', id); } catch (e) {} try { A.open(id); } catch (e) { console.log('[booper] open ' + e); } setTimeout(() => B.tick(true), 1200); setTimeout(() => B.tick(true), 3000); };
  B.close = () => { B.active = null; try { sessionStorage.setItem('booperActive', ''); } catch (e) {} try { A.close(); } catch (e) {} };
  B.send = (t) => { try { A.send(t); } catch (e) { console.log('[booper] send ' + e); } setTimeout(() => B.tick(true), 1500); };
  B.sendFile = (name, mime, b64, caption) => {
    try {
      const bin = atob(b64); const u8 = new Uint8Array(bin.length); for (let i = 0; i < bin.length; i++) u8[i] = bin.charCodeAt(i);
      const f = new File([u8], name, { type: mime }); const dt = new DataTransfer(); dt.items.add(f);
      const c = A.composer();
      const inp = A.fileInput ? A.fileInput() : null;
      if (inp) { inp.files = dt.files; inp.dispatchEvent(new Event('change', { bubbles: true })); }
      else if (c) { c.focus(); c.dispatchEvent(new ClipboardEvent('paste', { clipboardData: dt, bubbles: true, cancelable: true })); }
      setTimeout(() => { if (caption) { const cap = A.captionBox ? A.captionBox() : null; if (cap) B.typeInto(cap, caption); } }, 900);
      setTimeout(() => A.confirmMedia(), 1800);
      setTimeout(() => B.tick(true), 4000);
    } catch (e) { console.log('[booper] file ' + e); }
  };
  B.loadMore = () => { const s = A.scroller(); if (s) { s.scrollTop = 0; setTimeout(() => B.tick(true), 1500); } };
  B.markRead = (id) => { B.open(id); setTimeout(() => B.close(), 2500); };
  B.react = (id, e) => { if (A.react) A.react(id, e); };
  B.call = () => { if (A.call) A.call(); };
  B.play = (id) => {
    try {
      const el = A.findMsg ? A.findMsg(id) : (document.querySelector('[data-id="' + CSS.escape(id) + '"], [data-mid="' + CSS.escape(id) + '"], #' + CSS.escape(id)));
      if (!el) return;
      const a = el.querySelector('audio'); if (a) { a.paused ? a.play() : a.pause(); return; }
      const b = el.querySelector('[data-icon*="audio-play"], [data-icon*="play"], button[aria-label*="Play" i], button[aria-label*="Oynat" i], .audio-toggle, [class*="play" i]');
      if (b) B.fire(b.closest('button,[role="button"]') || b);
    } catch (e) { console.log('[booper] play ' + e); }
  };

  // A site that wants to see a person: only told to the app, which shows the page. Nothing here answers a check.
  const inSight = (e) => { const r = e.getBoundingClientRect(), s = getComputedStyle(e); return r.width > 120 && r.height > 60 && r.bottom > 0 && r.right > 0 && s.visibility !== 'hidden' && s.display !== 'none' && s.opacity !== '0'; };
  const CHECKS = '#challenge-form, .captcha_verify_container, [id^="captcha-verify-container"], .captcha-verify-container, iframe[src*="recaptcha"][src*="bframe"], iframe[src*="hcaptcha.com"][src*="challenge"], iframe[src*="arkoselabs.com"], iframe[src*="funcaptcha.com"], iframe[src*="fbsbx.com/captcha"]';
  B.asks = () => {
    if (window._cf_chl_opt && document.querySelector('script[src*="/cdn-cgi/challenge-platform/"]') && !document.querySelector('main, nav')) return true;
    if (/(^|\.)(linkedin|facebook|messenger|x|twitter)\.com$/.test(location.hostname) && /^\/(checkpoint\/(challenge|\d)|account\/access)/.test(location.pathname)) return true;
    return B.$$(CHECKS).some(inSight);
  };
  B.tick = (force) => {
    B.last = Date.now();
    try {
      // some checks pass by themselves within a moment: only one that stays is told
      const c = !!(document.body && B.asks());
      if (!c) B.askedAt = 0; else if (!B.askedAt) { B.askedAt = Date.now(); setTimeout(() => B.tick(false), 5200); }
      const on = c && Date.now() - B.askedAt > 5000;
      if (on !== B.human && (on || !c)) { B.human = on; post('human', { on }); }
      // what stands behind it says nothing about the sign-in
      if (c) return;
      const st = A.state(); B.in = st.loggedIn;
      const sj = JSON.stringify(st);
      if (sj !== B.lastState || force) { B.lastState = sj; post('state', st); }
      if (!st.loggedIn) return;
      const chats = A.chats().filter(c => c && c.id && c.title && !/^\d{1,3}$/.test(String(c.title).trim())).slice(0, 200).map(c => { c.avatar = c.avatar ? B.local(c.avatar) : ''; return c; });
      const cj = JSON.stringify(chats);
      if (cj !== B.lastChats || force) { B.lastChats = cj; if (chats.length) post('chats', chats); else if (force) { post('unknownChats', {}); try { const e2e = [...new Set([...document.querySelectorAll('[data-e2e]')].map(x => x.getAttribute('data-e2e')))].slice(0, 30).join(','); const cls = [...new Set([...document.querySelectorAll('[class]')].map(x => String(x.className).split(' ').find(c => /chat|conversation|inbox/i.test(c))).filter(Boolean))].slice(0, 15).join(','); post('diag', { url: location.pathname, e2e, cls }); } catch (e) {} } }
      if (B.active) {
        const msgs = A.messages().slice(-250).map(m => { m.media = (m.media || []).map(x => ({ type: x.type || 'image', src: B.local(x.src), w: x.w || 0, h: x.h || 0, dur: x.dur || '' })); return m; });
        const mj = JSON.stringify(msgs);
        if (mj !== B.lastMsgs || force) { B.lastMsgs = mj; post('messages', { chat: B.active, msgs }); }
      }
    } catch (e) { console.log('[booper] tick ' + e); }
  };
  B.start = (iv) => {
    if (B.timer) return;
    // opening a chat may load a whole new page: remember which chat is being read
    try { if (!B.active) B.active = sessionStorage.getItem('booperActive') || null; } catch (e) {}
    // reading the whole page costs battery: often only while a chat is open or a sign-in is awaited
    const idle = 15000, busy = () => B.active || !B.in || B.askedAt;
    B.timer = setInterval(() => { if (busy() || Date.now() - (B.last || 0) >= idle) B.tick(false); }, Math.max(1500, iv || 3000));
    try {
      const mo = new MutationObserver(() => {
        if (!busy() && B.deb) return;
        clearTimeout(B.deb); B.deb = setTimeout(() => { B.deb = 0; B.tick(false); }, busy() ? 700 : 4000);
      });
      mo.observe(document.documentElement, { subtree: true, childList: true, characterData: true });
    } catch (e) {}
    setTimeout(() => B.tick(true), 1500);
  };
  return B;
})();
var B = window.__booper;
