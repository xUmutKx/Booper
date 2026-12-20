Object.assign(B.A, {
  rowSel: '[data-e2e="chat-list-item"], [data-e2e*="conversation" i], [class*="DivChatListItem"], [class*="DivConversationItem"], [class*="ChatListItem"], [class*="ConversationItem"]',
  loggedInSel: '[data-e2e="profile-icon"], [data-e2e="nav-profile"]',
  loginHint: 'Login required',
  rowTitle(el) { const n = el.querySelector('[class*="InfoNickname"], [class*="nickname" i], p'); return n ? B.txt(n) : B.parseRow(el).title; },
  rowPreview(el) { const n = el.querySelector('[class*="InfoExtractTime"] span, [class*="InfoExtract"], [class*="Extract"]'); return n ? B.txt(n).replace(/\n/g, ' ') : ''; },
  rowId(el) { return this.rowTitle(el); },
  rowUnread(el) { const u = el.querySelector('[class*="Badge"], [class*="Unread" i], sup'); return u ? (parseInt(B.txt(u)) || 1) : 0; },
  paneSel: '[class*="DivChatMain"], [class*="ChatMain"], [data-e2e="chat-main"]',
  msgSel: '[data-e2e="chat-item"]',
  msgText(el) { const t = el.querySelector('[class*="TextContainer"], p'); return t ? B.txt(t) : B.txt(el); },
  bubble(el) { return el.querySelector('[class*="TextContainer"], [class*="Video"], img:not([class*="Avatar"])') || el; },
  msgOut(el) { const c = String(el.className); if (/Self|MyMessage/i.test(c)) return true; return B.isOut(this.bubble(el)); },
  composerSel: '[data-e2e="message-input-area"] [contenteditable="true"], .public-DraftEditor-content[contenteditable="true"], [data-e2e="message-input-area"] textarea',
  sendSel: '[data-e2e="message-send"]'
});
