Object.assign(B.A, {
  rowSel: '[data-qa-channel-sidebar-channel-id]',
  loginHint: 'Slack çalışma alanına giriş yap',
  rowId(el) { return el.getAttribute('data-qa-channel-sidebar-channel-id'); },
  rowTitle(el) { return B.txt(el.querySelector('.p-channel_sidebar__name, [data-qa="channel_sidebar_name"]')) || B.parseRow(el).title; },
  rowUnread(el) { const m = el.querySelector('.p-channel_sidebar__badge, [data-qa="mention_badge"]'); return m ? (parseInt(B.txt(m)) || 1) : (/unread/.test(el.className) ? 1 : 0); },
  paneSel: '.c-message_list, [data-qa="slack_kit_list"]',
  msgSel: '[data-qa="message_container"]',
  msgId(el) { const t = el.closest('[data-item-key]'); return t ? t.getAttribute('data-item-key') : ('s' + B.hash(B.txt(el))); },
  msgText(el) { return B.txt(el.querySelector('[data-qa="message-text"], .p-rich_text_section')); },
  msgSender(el) { return B.txt(el.querySelector('[data-qa="message_sender_name"]')); },
  msgOut() { return false; },
  composerSel: '.ql-editor[contenteditable="true"]',
  sendSel: 'button[data-qa="texty_send_button"]'
});
