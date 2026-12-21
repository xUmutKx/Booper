Object.assign(B.A, {
  rowSel: 'a[href^="/chat/"]',
  loggedInSel: 'a[href^="/chat/"], a[href="/new"], div[contenteditable="true"]',
  rowTitle(el) { return B.txt(el).split('\n')[0]; },
  rowPreview(el) { const l = B.lines(el); return l.length > 1 ? l.slice(1).join(' ') : ''; },
  open(id) { const r = this.findRow(id); if (r) { B.fire(r); setTimeout(() => { if (!document.querySelector('[data-testid="user-message"], [data-is-streaming]')) location.href = r.getAttribute('href') || id; }, 1500); } else location.href = id; },
  paneSel: 'main',
  msgSel: '[data-testid="user-message"], [data-is-streaming], .font-claude-response, .font-claude-message, div[class*="font-claude"]',
  msgOut(el) { return el.getAttribute('data-testid') === 'user-message'; },
  msgText(el) { return B.txt(el); },
  composerSel: 'div[contenteditable="true"].ProseMirror, div[contenteditable="true"]',
  sendSel: 'button[aria-label="Send message"], button[aria-label="Send Message"]'
});
