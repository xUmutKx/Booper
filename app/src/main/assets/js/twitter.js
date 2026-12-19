Object.assign(B.A, {
  rowSel: '[data-testid="conversation"]',
  loggedInSel: '[data-testid="AppTabBar_DirectMessage_Link"], [data-testid="SideNav_AccountSwitcher_Button"]',
  loginHint: 'X hesabınla giriş yap',
  rowTitle(el) { const n = el.querySelector('[data-testid="DM_Conversation_Avatar"]') ? B.parseRow(el).title : B.parseRow(el).title; return n; },
  rowId(el) { const a = el.querySelector('a[href*="/messages/"]'); return a ? a.getAttribute('href') : this.rowTitle(el); },
  rowUnread(el) { return el.querySelector('[aria-label*="unread" i]') ? 1 : 0; },
  paneSel: '[data-testid="DmActivityViewport"], [data-testid="DmScrollerContainer"]',
  msgSel: '[data-testid="messageEntry"]',
  msgText(el) { const t = el.querySelector('[data-testid="tweetText"], [data-testid="messageText"], div[dir="auto"]'); return t ? B.txt(t) : ''; },
  bubble(el) { return el.querySelector('[data-testid="tweetText"], [data-testid="messageText"], div[dir="auto"]') || el; },
  composerSel: '[data-testid="dmComposerTextInput"]',
  sendSel: '[data-testid="dmComposerSendButton"]',
  fileInput() { return B.$('input[data-testid="fileInput"]'); }
});
