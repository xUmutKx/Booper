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
    if (t) return B.txt(t);
    const sv = el.querySelector('[data-e2e="dm-new-shared-video"]');
    if (sv) { const n = sv.querySelector('[class*="PNickname"]'); const a = el.querySelector('a[href*="/video/"]'); return '' + (n ? '@' + B.txt(n) : 'Shared video') + (a ? ' ' + a.href : ''); }
    return '';
  },
  msgMedia(el) {
    const v = el.querySelector('[data-e2e="dm-new-shared-video"]'); if (!v) return [];
    const m = /url\(["']?([^"')]+)["']?\)/.exec(v.style.backgroundImage || '');
    const out = [];
    if (m && m[1]) out.push({ type: 'image', src: m[1].replace(/&amp;/g, '&') });
    const lk = (v.closest('[data-e2e="dm-new-chat-item"]') || v).querySelector('a[href*="/video/"], a[href*="/photo/"]');
    const idm = (lk && /\/(?:video|photo)\/(\d+)/.exec(lk.href)) || this.videoId(v);
    // the page's own video address is temporary and tied to the page, so the id is kept whenever there is one
    if (idm) { out.length = 0; out.push({ type: 'video', src: (m && m[1] ? m[1].replace(/&amp;/g, '&') : '') + '#v=https://www.tiktok.com/embed/v2/' + idm[1] }); return out; }
    const vid = v.querySelector('video'); if (vid && /^https:/.test(vid.currentSrc || vid.src || '')) out.push({ type: 'video', src: (m ? m[1] + '#v=' : '#v=') + (vid.currentSrc || vid.src) });
    return out;
  },
  // the card often has no link at all: the video id is still in the component's data
  videoId(el) {
    const key = Object.keys(el).find(k => k.startsWith('__reactFiber'));
    let f = key && el[key];
    for (let up = 0; f && up < 14; up++, f = f.return) {
      let json = '';
      try { json = JSON.stringify(f.memoizedProps, (k, v) => (k === 'children' || k.startsWith('_') || (v && v.nodeType)) ? undefined : v); } catch (e) {}
      // the card's data is often JSON kept as a string: its quotes arrive escaped
      json = (json || '').replace(/\\/g, '');
      const m = /"(?:itemId|item_id|aweme_id|videoId|awemeId)":"?(\d{15,21})/.exec(json || '') || /\/(?:video|photo)\/(\d{15,21})/.exec(json || '');
      if (m) return m;
    }
    return null;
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
  sendSel: null,
  // the box empties when a message has left: until it does, try the next way, and say so if none worked
  send(text) {
    const box = () => this.composer();
    const left = () => { const c = box(); return !!c && !B.txt(c).includes(text.slice(0, 40).trim()); };
    const c = box(); if (!c) { B.post('sendFailed', {}); return; }
    B.typeInto(c, text);
    setTimeout(() => {
      if (left()) {
        // the editor did not take the typed text: paste it instead
        const dt = new DataTransfer(); dt.setData('text/plain', text); c.focus();
        c.dispatchEvent(new ClipboardEvent('paste', { clipboardData: dt, bubbles: true, cancelable: true }));
      }
      setTimeout(() => {
        const b = document.querySelector('[data-e2e="message-send"], [data-e2e="chat-send"], [data-e2e="dm-new-send-button"], [data-e2e="message-input-area"] [aria-label*="Send" i], [data-e2e="message-input-area"] [data-e2e*="send" i]');
        if (b) B.fire(b.closest('button,[role="button"]') || b); else B.enter(c);
        setTimeout(() => {
          if (left()) return;
          c.focus(); B.post('pressEnter', {});
          setTimeout(() => { if (!left()) B.post('sendFailed', {}); }, 1200);
        }, 900);
      }, 250);
    }, 250);
  }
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
