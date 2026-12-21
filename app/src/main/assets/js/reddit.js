// Reddit chat (chat.reddit.com / reddit.com/chat) is built from web components: everything lives inside
// nested shadow roots, which plain querySelector can't see. These helpers search through them.
(function () {
  B.deepAll = (sel, root) => {
    const out = [];
    const walk = (r) => {
      try { r.querySelectorAll(sel).forEach(e => out.push(e)); } catch (e) {}
      try { r.querySelectorAll('*').forEach(e => { if (e.shadowRoot) walk(e.shadowRoot); }); } catch (e) {}
    };
    walk(root || document);
    return out;
  };
  B.deep = (sel, root) => B.deepAll(sel, root)[0] || null;
  const dtxt = (e) => { if (!e) return ''; let t = String(e.innerText || '').trim(); if (!t && e.shadowRoot) t = String(e.shadowRoot.textContent || '').trim(); return t || String(e.textContent || '').trim(); };
  const linkOf = (el) => el.tagName === 'A' ? el : (el.querySelector('a[href*="/room/"]') || (el.shadowRoot && el.shadowRoot.querySelector('a[href*="/room/"]')));
  Object.assign(B.A, {
    loggedIn() { return !!B.deep('rs-rooms-nav, rs-rooms-nav-room, rs-app rs-room, a[href*="/room/"]'); },
    loginHint: 'Login required',
    rows() {
      const rooms = B.deepAll('rs-rooms-nav-room');
      return rooms.length ? rooms : B.deepAll('a[href*="/room/"]');
    },
    rowId(el) { const a = linkOf(el); return a ? a.getAttribute('href') : dtxt(el).split('\n')[0]; },
    rowTitle(el) {
      const n = (el.shadowRoot || el).querySelector('.room-name, [class*="name" i], h3, span');
      return (n ? dtxt(n) : dtxt(el).split('\n')[0]).trim();
    },
    rowPreview(el) {
      const n = (el.shadowRoot || el).querySelector('.last-message, [class*="preview" i], [class*="message" i], p');
      return n ? dtxt(n).replace(/\n/g, ' ') : '';
    },
    rowUnread(el) { const u = (el.shadowRoot || el).querySelector('[class*="unread" i], [class*="badge" i]'); return u ? (parseInt(dtxt(u)) || 1) : 0; },
    open(id) {
      const r = this.findRow(id);
      const a = r && linkOf(r);
      if (a) { B.fire(a); return; }
      if (id && id.startsWith('/')) { history.pushState({}, '', id); dispatchEvent(new PopStateEvent('popstate')); setTimeout(() => { if (location.pathname !== id) location.href = id; }, 900); }
    },
    messages() {
      const evs = B.deepAll('rs-timeline-event');
      const self = (B.A.self && B.A.self()) || '';
      let lastSender = '';
      return evs.map((el, i) => {
        const r = el.shadowRoot || el;
        const body = r.querySelector('.room-message-text, [class*="message-text" i], [class*="body" i], p');
        const text = body ? dtxt(body) : '';
        const who = r.querySelector('.user-name, [class*="author" i], [class*="sender" i], [class*="user" i]');
        let sender = who ? dtxt(who).replace(/^u\//, '') : '';
        if (sender) lastSender = sender; else sender = lastSender;
        const media = Array.from(r.querySelectorAll('img')).filter(im => (im.naturalWidth || im.width) > 90 && !/avatar|snoo|emoji/i.test(im.className + im.alt + im.src))
          .map(im => ({ type: 'image', src: im.currentSrc || im.src, w: im.naturalWidth, h: im.naturalHeight }));
        const id = el.getAttribute('data-event-id') || el.getAttribute('event-id') || el.id || ('h' + B.hash(sender + '|' + text + '|' + i));
        const out = el.hasAttribute('own') || el.classList.contains('own') || /own|self|mine/i.test(el.getAttribute('class') || '') || (!!self && sender === self);
        const t = r.querySelector('time, [class*="time" i]');
        return { id, out, text, sender, time: t ? dtxt(t) : '', media };
      }).filter(m => m.text || m.media.length);
    },
    self() {
      const u = B.deep('[data-testid="user-name"], faceplate-tracker[noun="user_menu"] span, #USER_DROPDOWN_ID span');
      return u ? dtxt(u).replace(/^u\//, '') : '';
    },
    composer() { return B.deep('rs-message-composer textarea, textarea[name="message"], textarea[placeholder], div[contenteditable="true"]'); },
    sendBtn() { return B.deep('button[aria-label*="Send" i], button[type="submit"]'); },
    scroller() { const t = B.deep('rs-timeline'); const r = t && (t.shadowRoot || t); return r ? (r.querySelector('.scroll, [class*="scroll" i]') || t) : null; },
    findMsg(id) { return B.deepAll('rs-timeline-event').find(e => (e.getAttribute('data-event-id') || e.id) === id); }
  });
})();
