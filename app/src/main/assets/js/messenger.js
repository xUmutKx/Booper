Object.assign(B.A, {
  rowSel: 'a[href*="/messages/t/"], a[href^="/t/"]',
  loggedInSel: 'div[role="navigation"] a[href*="/messages/"]',
  loginHint: 'Facebook hesabınla giriş yap',
  rowTitle(el) { const s = el.querySelector('span[dir="auto"] span, span[dir="auto"]'); return s ? B.txt(s) : B.parseRow(el).title; },
  rowUnread(el) { return el.querySelector('[aria-label*="unread" i], [aria-label*="okunmamış" i]') ? 1 : 0; },
  paneSel: 'div[role="main"]',
  msgSel: 'div[role="main"] div[role="row"]',
  msgText(el) { return B.$$('div[dir="auto"]', el).map(B.txt).filter(Boolean).join('\n'); },
  bubble(el) { const d = el.querySelector('div[dir="auto"]'); return d ? d.parentElement : el.querySelector('img'); },
  msgSender(el) { const h = el.querySelector('h4, h5, span[dir="auto"][style*="font-size: 12px"]'); return h ? B.txt(h) : ''; },
  composerSel: 'div[role="main"] div[role="textbox"][contenteditable="true"]',
  sendSel: 'div[aria-label="Press enter to send"], div[aria-label="Send"], div[aria-label="Gönder"]',
  fileInput() { return B.$('div[role="main"] input[type="file"]'); }
});
