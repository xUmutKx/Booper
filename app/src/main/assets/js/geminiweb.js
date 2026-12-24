Object.assign(B.A, {
  // the message box is there without an account too
  loggedIn() { return !!B.$('[data-test-id="conversation"], a[href*="SignOutOptions"]') ||
    (!!B.$('rich-textarea [contenteditable="true"], [data-test-id="prompt-input"]') && !B.$('a[href*="ServiceLogin"], a[href*="gemini.google.com/signin"], [data-test-id="sign-in-button"], [data-test-id="mavatar-sign-in-button"]')); },
  rowSel: '[data-test-id="conversation"], a[href*="/app/"]',
  rows() { const seen = {}; return B.$$(this.rowSel).filter(el => { const id = this.rowId(el); if (!id || seen[id] || !B.txt(el)) return false; return seen[id] = true; }); },
  rowId(el) {
    const a = el.closest('a') || el.querySelector('a'); const m = (a && /\/app\/([0-9a-f]{8,})/.exec(a.getAttribute('href') || '')) || /c_([0-9a-f]{8,})/.exec(el.getAttribute('jslog') || '');
    return m ? '/app/' + m[1] : '';
  },
  rowTitle(el) {
    // icons are words in this page's font ("more_vert"): they are no part of the title
    return B.txt(el.querySelector('.conversation-title') || el).split('\n').map(l => l.replace(/\b(more_vert|more_horiz|push_pin)\b/g, '').trim()).filter(Boolean)[0] || '';
  },
  rowPreview() { return ''; },
  paneSel: 'main, chat-window',
  msgSel: 'user-query, model-response, section[data-test-id="user-query"], section[data-test-id="model-response"]',
  msgId(el) { return 'g' + B.hash(B.txt(el)); },
  msgOut(el) { return el.localName === 'user-query' || el.getAttribute('data-test-id') === 'user-query'; },
  msgText(el) { return B.txt(el.querySelector('message-content, .query-text, [data-testid="user-prompt-content"], [data-inline-copy-host]') || el); },
  composerSel: 'rich-textarea [contenteditable="true"], [data-test-id="prompt-input"]',
  sendSel: '[data-test-id="send-button-container"] button, button[aria-label="Send message"]'
});
