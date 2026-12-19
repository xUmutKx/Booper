Object.assign(B.A, {
  rowSel: 'mws-conversation-list-item',
  loginHint: 'Telefondaki Google Mesajlar ile QR kodu okut',
  rowId(el) { const a = el.querySelector('a[href*="/conversations/"]'); return a ? a.getAttribute('href') : B.txt(el.querySelector('.name')); },
  rowTitle(el) { return B.txt(el.querySelector('.name, [data-e2e-conversation-name]')) || B.parseRow(el).title; },
  rowPreview(el) { return B.txt(el.querySelector('.snippet-text, mws-conversation-snippet')).replace(/\n/g, ' '); },
  rowUnread(el) { return (el.querySelector('.unread') || el.classList.contains('unread') || (el.querySelector('a') && /unread/.test(el.querySelector('a').className))) ? 1 : 0; },
  paneSel: 'mws-messages-list',
  msgSel: 'mws-message-wrapper',
  msgId(el) { return el.getAttribute('msg-id') || el.getAttribute('data-e2e-message-id') || ('g' + B.hash(B.txt(el))); },
  msgOut(el) { return el.getAttribute('is-outgoing') === 'true'; },
  msgText(el) { return B.$$('mws-text-message-part .text-msg-content, mws-text-message-part', el).map(B.txt).join('\n'); },
  composerSel: 'mws-message-compose textarea, textarea.input',
  sendSel: 'mws-message-send-button button, button[data-e2e-send-text-button]'
});
