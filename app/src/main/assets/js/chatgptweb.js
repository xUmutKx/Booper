Object.assign(B.A, {
  // the message box is there without an account too
  loggedIn() { return !!B.$('nav a[href^="/c/"], a[href^="/c/"], [data-testid="profile-button"], [data-testid="accounts-profile-button"]') ||
    (!!B.$('#prompt-textarea, #mobile-composer-prompt') && !B.$('[data-testid="login-button"], [data-login-button], [data-mobile-auth-entry-action="login"], a[href^="/auth/login"]')); },
  rows() { const seen = {}; return B.$$('nav a[href^="/c/"], a[href^="/c/"]').filter(a => { const h = a.getAttribute('href'); if (seen[h] || !B.txt(a)) return false; return seen[h] = true; }); },
  rowSel: 'a[href^="/c/"]',
  rowTitle(el) { return B.txt(el).split('\n')[0]; },
  rowPreview() { return ''; },
  open(id) { const r = this.findRow(id); if (r) B.fire(r); else location.href = id; },
  paneSel: 'main',
  msgSel: '[data-message-author-role], li[data-message-role]',
  msgId(el) { return el.getAttribute('data-message-id') || el.id || ('g' + B.hash(B.txt(el))); },
  msgOut(el) { return (el.getAttribute('data-message-author-role') || el.getAttribute('data-message-role')) === 'user'; },
  msgText(el) { return B.txt(el); },
  composerSel: '#prompt-textarea, #mobile-composer-prompt',
  sendSel: 'button[data-testid="send-button"], #composer-submit-button, button[aria-label="Send message"]'
});
