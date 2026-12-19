Object.assign(B.A, {
  rowSel: 'nav a[href^="/c/"]',
  loggedInSel: 'nav a[href^="/c/"], [data-testid="profile-button"], #prompt-textarea',
  rowTitle(el) { return B.txt(el).split('\n')[0]; },
  rowPreview() { return ''; },
  open(id) { const r = this.findRow(id); if (r) B.fire(r); else location.href = id; },
  paneSel: 'main',
  msgSel: 'main [data-message-author-role]',
  msgId(el) { return el.getAttribute('data-message-id') || ('g' + B.hash(B.txt(el))); },
  msgOut(el) { return el.getAttribute('data-message-author-role') === 'user'; },
  msgText(el) { return B.txt(el); },
  composerSel: '#prompt-textarea, div[contenteditable="true"]#prompt-textarea',
  sendSel: 'button[data-testid="send-button"], #composer-submit-button'
});
