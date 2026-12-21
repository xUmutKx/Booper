Object.assign(B.A, {
  // selectors taken from a real saved TikTok web /messages page (dm-new-* layout)
  rowSel: '[data-e2e="dm-new-conversation-item"]',
  loggedInSel: '[data-e2e="profile-icon"], [data-e2e="nav-profile"], [data-e2e="top-dm-icon"]',
  loginHint: 'Login required',
  rowTitle(el) { const n = el.querySelector('[data-e2e="dm-new-conversation-nickname"] span, [data-e2e="dm-new-conversation-nickname"]'); return n ? B.txt(n) : B.parseRow(el).title; },
  rowPreview(el) { const n = el.querySelector('[class*="SpanInfoExtract"]'); return n ? B.txt(n).replace(/\n/g, ' ') : ''; },
  rowId(el) { return el.getAttribute('data-conv-id') || (el.parentElement && el.parentElement.getAttribute('data-conversation-id')) || this.rowTitle(el); },
  rowUnread(el) { const u = el.querySelector('[class*="Badge" i], [class*="Unread" i], sup'); return u ? (parseInt(B.txt(u)) || 1) : 0; },
  open(id) { const r = this.findRow(id); if (r) B.fire(r); },
  paneSel: '[data-e2e="dm-new-chatbox"], [class*="DivChatBox"], [class*="DivChatMain"]',
  msgSel: '[data-e2e="dm-new-chat-item"]',
  msgText(el) {
    const t = el.querySelector('[data-e2e="dm-new-message-text"]');
    if (t) return B.rich(t);
    if (el.querySelector('[data-e2e="dm-new-shared-video"]')) return '';
    // emoji-only / sticker messages are images with an alt text
    const im = el.querySelector('img[alt]:not([class*="Avatar" i])');
    if (im && (im.getAttribute('alt') || '').length <= 16 && !/avatar/i.test(im.getAttribute('alt'))) return im.getAttribute('alt');
    return '';
  },
  // a shared TikTok: cover picture + link to the video, shown natively as a video card
  sharedVideo(el) {
    const sv = el.querySelector('[data-e2e="dm-new-shared-video"]'); if (!sv) return null;
    const a = sv.querySelector('a[href*="/video/"]') || sv.closest('a[href*="/video/"]') || sv.querySelector('a[href]');
    let url = a ? a.href : '';
    if (!url) { const m = /(\d{17,20})/.exec(sv.outerHTML); if (m) url = 'https://www.tiktok.com/video/' + m[1]; }
    const img = Array.from(sv.querySelectorAll('img')).sort((x, y) => (y.naturalWidth * y.naturalHeight) - (x.naturalWidth * x.naturalHeight))[0];
    const desc = B.lines(sv).filter(l => !B.isTime(l)).slice(0, 2).join(' · ');
    return { type: 'shared', src: img ? (img.currentSrc || img.src) : '', url, dur: desc.slice(0, 120) };
  },
  messages() {
    const root = this.msgPane() || document;
    return B.$$(this.msgSel, root).map((el, i) => {
      const text = this.msgText(el);
      const media = [];
      const sv = this.sharedVideo(el);
      if (sv) media.push(sv);
      else B.$$('img', el).filter(im => (im.naturalWidth || im.width) > 90 && !/emoji|avatar|profile/i.test(im.className + im.alt) && !im.closest('a[href*="/@"]'))
        .forEach(im => media.push({ type: 'image', src: im.currentSrc || im.src, w: im.naturalWidth, h: im.naturalHeight }));
      const out = this.msgOut(el);
      const id = el.getAttribute('data-id') || el.id || ('h' + B.hash(text + '|' + (sv ? sv.url : '') + '|' + i));
      return { id, out, text, sender: '', time: '', media };
    }).filter(m => m.text || m.media.length);
  },
  bubble(el) { return el.querySelector('[data-e2e="dm-new-message-text"], [data-e2e="dm-new-shared-video"]') || el; },
  handleOf(l) { const m = l && /\/@([^/?#]+)/.exec(l.getAttribute('href') || ''); return m ? m[1] : ''; },
  peerHandle() { const a = document.querySelector('[data-e2e="top-chat-avatar"]'); return this.handleOf(a && a.closest('a')); },
  itemHandle(el) { return this.handleOf(el.querySelector('a[href*="/@"]')); },
  msgOut(el) {
    const peer = this.peerHandle(), h = this.itemHandle(el);
    if (peer && h) return h !== peer;
    // grouped messages carry no avatar: compare the row container class with a known peer message
    const hc = x => { const d = x.querySelector('[data-area="Actions"]'); return d ? d.className : ''; };
    const mine = hc(el);
    if (peer && mine) { for (const o of B.$$('[data-e2e="dm-new-chat-item"]')) { if (this.itemHandle(o) === peer) return hc(o) !== mine; } }
    return false;
  },
  composerSel: '[data-e2e="message-input-area"] [contenteditable="true"], .public-DraftEditor-content[contenteditable="true"]',
  sendSel: null
});
// TikTok often lands on the For You feed after login: jump to the DM inbox so chats load.
(function () {
  const base = B.A.chats;
  B.A.chats = function () {
    const list = base.call(B.A);
    if (!list.length && !/^\/messages/.test(location.pathname) && Date.now() - (B.ttGo || 0) > 15000) {
      B.ttGo = Date.now();
      const n = B.$('[data-e2e="nav-messages"], [data-e2e="top-dm-icon"], [data-e2e="dm-icon"]');
      if (n) B.fire(n.closest('a,button,[role="button"]') || n);
      setTimeout(() => { if (!/^\/messages/.test(location.pathname)) location.href = 'https://www.tiktok.com/messages'; }, 2500);
    }
    return list;
  };
})();
