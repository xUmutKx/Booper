Object.assign(B.A, {
  rowSel: 'a[href*="/direct/t/"], div[aria-label*="Thread list" i] div[role="button"], div[aria-label*="Sohbet" i] div[role="listitem"] div[role="button"], div[role="list"] div[role="listitem"] div[role="button"]',
  loggedInSel: 'a[href="/direct/inbox/"], svg[aria-label="Direct"], svg[aria-label="Messenger"]',
  loginHint: 'Instagram hesabınla giriş yap',
  rowId(el) { const a = el.tagName === 'A' ? el : el.querySelector('a[href*="/direct/t/"]'); return a ? a.getAttribute('href') : B.parseRow(el).title; },
  rowTitle(el) { const s = el.querySelector('span[dir="auto"] span, span[dir="auto"]'); return s ? B.txt(s) : B.parseRow(el).title; },
  rowUnread(el) { return /unread|okunmadı/i.test(el.getAttribute('aria-label') || '') || !!el.querySelector('[aria-label*="Unread" i], [aria-label*="okunmamış" i]') ? 1 : 0; },
  paneSel: 'div[role="main"] div[role="grid"], div[role="main"]',
  msgSel: 'div[role="main"] div[role="row"]',
  msgText(el) { return B.$$('div[dir="auto"]', el).map(B.txt).filter(Boolean).join('\n'); },
  bubble(el) { return el.querySelector('div[dir="auto"]') ? el.querySelector('div[dir="auto"]').parentElement : el.querySelector('img'); },
  composerSel: 'div[role="textbox"][contenteditable="true"], textarea[placeholder]',
  sendSel: 'div[role="button"][tabindex="0"]:not([aria-label]) ~ div[role="button"]',
  sendBtn() { return B.$$('div[role="button"]').find(b => /^(send|gönder)$/i.test(B.txt(b))) || null; },
  fileInput() { return B.$('input[type="file"][accept*="image"]'); }
});
