Object.assign(B.A, {
  rowSel: 'li.msg-conversation-listitem',
  loginHint: 'LinkedIn hesabınla giriş yap',
  rowId(el) { const a = el.querySelector('a[href*="/messaging/thread/"]'); return a ? a.getAttribute('href') : this.rowTitle(el); },
  rowTitle(el) { return B.txt(el.querySelector('.msg-conversation-listitem__participant-names')) || B.parseRow(el).title; },
  rowPreview(el) { return B.txt(el.querySelector('.msg-conversation-card__message-snippet')).replace(/\n/g, ' '); },
  rowUnread(el) { const u = el.querySelector('.notification-badge__count'); return u ? (parseInt(B.txt(u)) || 1) : (el.querySelector('.msg-conversation-card__convo-item--unread') ? 1 : 0); },
  open(id) { const r = this.findRow(id); if (r) B.fire(r.querySelector('.msg-conversation-listitem__link, a') || r); },
  paneSel: '.msg-s-message-list',
  msgSel: 'li.msg-s-message-list__event',
  msgText(el) { return B.txt(el.querySelector('.msg-s-event-listitem__body')); },
  msgSender(el) { return B.txt(el.querySelector('.msg-s-message-group__name')); },
  msgOut(el) { const e = el.querySelector('.msg-s-event-listitem'); return e ? !e.classList.contains('msg-s-event-listitem--other') : false; },
  composerSel: '.msg-form__contenteditable[contenteditable="true"]',
  sendSel: 'button.msg-form__send-button'
});
