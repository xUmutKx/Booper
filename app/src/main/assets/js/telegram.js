Object.assign(B.A, {
  rowSel: '.chatlist .chatlist-chat',
  loginHint: 'Login required',
  rowId(el) { return el.getAttribute('data-peer-id') || B.txt(el.querySelector('.peer-title')); },
  rowTitle(el) { return B.txt(el.querySelector('.peer-title')); },
  chats() {
    return this.rows().map(el => {
      const img = el.querySelector('img.avatar-photo');
      const ub = el.querySelector('.dialog-subtitle-badge-unread, .badge-unread, .dialog-subtitle-badge');
      return {
        id: this.rowId(el), title: this.rowTitle(el),
        preview: B.txt(el.querySelector('.row-subtitle, .dialog-subtitle')).replace(/\n/g, ' ').slice(0, 220),
        time: B.txt(el.querySelector('.message-time, .dialog-title-details .time')),
        unread: ub ? (parseInt(B.txt(ub)) || 0) : 0, avatar: img ? img.src : '',
        muted: el.classList.contains('is-muted') || !!el.querySelector('.is-muted, .dialog-muted-icon'),
        group: parseInt(this.rowId(el)) < 0
      };
    });
  },
  open(id) { const r = this.findRow(id); if (r) B.fire(r); else location.hash = '#' + id; },
  close() { history.back(); },
  msgPane() { return B.$('.chat.active .bubbles') || B.$('.bubbles'); },
  messages() {
    const root = this.msgPane(); if (!root) return [];
    return B.$$('.bubble[data-mid]', root).filter(b => !b.classList.contains('service')).map(b => {
      const msg = b.querySelector('.message');
      let text = msg ? (msg.childNodes.length ? Array.from(msg.childNodes).filter(n => !(n.classList && (n.classList.contains('time') || n.classList.contains('reactions')))).map(n => n.textContent).join('').trim() : '') : '';
      const media = B.$$('img.media-photo, video.media-video', b).map(m => ({ type: m.tagName === 'VIDEO' ? 'video' : 'image', src: m.tagName === 'VIDEO' ? (m.poster || m.src) : m.src, w: m.naturalWidth || 0, h: m.naturalHeight || 0 }));
      if (!text && b.querySelector('.audio, audio-element')) media.push({ type: 'audio', src: '', dur: B.txt(b.querySelector('.audio-time')) });
      const st = b.querySelector('.media-sticker-wrapper img, .media-sticker'); if (!text && !media.length && st && st.src) media.push({ type: 'sticker', src: st.src });
      const sec = b.closest('.bubbles-date-group'); const dt = sec ? B.txt(sec.querySelector('.bubble.service.is-date, .service-msg')) : '';
      return { id: b.getAttribute('data-mid'), date: dt, out: b.classList.contains('is-out'), text, time: B.txt(b.querySelector('.time-inner, .time')).replace(/[^\d:.]/g, ''),
        sender: B.txt(b.querySelector('.name .peer-title')), media, react: B.txt(b.querySelector('.reactions')) };
    }).filter(m => m.text || m.media.length);
  },
  composerSel: '.chat.active .input-message-input[contenteditable="true"], .input-message-input[contenteditable="true"]',
  sendSel: '.chat.active .btn-send, .btn-send',
  mediaSendSel: '.popup-send-photo .btn-primary, .popup-new-media .btn-primary',
  captionBox() { return B.$('.popup-new-media .input-message-input[contenteditable="true"]'); }
});
