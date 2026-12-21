Object.assign(B.A, {
  // Normal chats and Code sessions are listed by default. Duet channels burn a lot of credits,
  // so they are OFF unless localStorage.booperDuet === '1'; Booper never sends anything to Duet by itself.
  get rowSel() { return localStorage.getItem('booperDuet') === '1' ? 'a[href^="/chat/"], a[href^="/code/"], a[data-part="room-row"][href*="/duet/"]' : 'a[href^="/chat/"], a[href^="/code/"]'; },
  loggedInSel: 'a[href^="/chat/"], a[href="/new"], div[contenteditable="true"]',
  rowTitle(el) { return B.txt(el).split('\n')[0]; },
  rowPreview(el) { const l = B.lines(el); return l.length > 1 ? l.slice(1).join(' ') : ''; },
  open(id) { const r = this.findRow(id); if (r) { B.fire(r); setTimeout(() => { if (!document.querySelector('[data-testid="user-message"], [data-is-streaming]')) location.href = r.getAttribute('href') || id; }, 1500); } else location.href = id; },
  paneSel: 'main',
  msgSel: '[data-testid="user-message"], [data-testid="assistant-message"], [data-testid="messages-posted-ask-body"], [data-is-streaming], .font-claude-response, .font-claude-message, div[class*="font-claude"]',
  msgOut(el) { return el.getAttribute('data-testid') === 'user-message'; },
  msgText(el) { return B.txt(el); },
  composerSel: 'div[contenteditable="true"].ProseMirror, div[contenteditable="true"]',
  sendSel: 'button[aria-label="Send message"], button[aria-label="Send Message"]'
});
