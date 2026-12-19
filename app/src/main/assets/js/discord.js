Object.assign(B.A, {
  rowSel: 'nav[aria-label] ul[aria-label] a[href^="/channels/@me/"], a[href^="/channels/@me/"][data-list-item-id]',
  loggedInSel: 'nav[aria-label]',
  loginHint: 'Discord hesabınla giriş yap (QR veya e-posta)',
  rowTitle(el) { const n = el.querySelector('[class*="name"]'); return n ? B.txt(n).split('\n')[0] : B.parseRow(el).title; },
  rowUnread(el) { const n = el.closest('li') && el.closest('li').querySelector('[class*="numberBadge"]'); return n ? (parseInt(B.txt(n)) || 1) : 0; },
  self() { const n = B.$('section[aria-label*="User area" i] [class*="nameTag"] div, section[aria-label*="Kullanıcı" i] [class*="nameTag"] div'); return n ? B.txt(n) : ''; },
  paneSel: 'ol[data-list-id="chat-messages"]',
  msgSel: 'ol[data-list-id="chat-messages"] li[id^="chat-messages-"]',
  msgId(el) { return el.id; },
  msgText(el) { const c = el.querySelector('[id^="message-content-"]:not([class*="repliedTextContent"])'); return c ? B.txt(c) : ''; },
  msgSender(el) { const s = el.querySelector('[id^="message-username-"] span'); return s ? B.txt(s) : ''; },
  msgTime(el) { const t = el.querySelector('time'); return t ? B.txt(t).replace(/^.*?(\d{1,2}:\d{2}).*$/, '$1') : ''; },
  msgOut(el) { return false; },
  composerSel: 'div[role="textbox"][data-slate-editor="true"]',
  sendSel: ''
});
(function () { const m = B.A.messages; B.A.messages = function () { const me = B.A.self(); return m().map(x => { x.out = !!me && x.sender === me; return x; }); }; })();
