Object.assign(B.A, {
  // Normal chats and Code sessions are listed by default. Duet channels burn a lot of credits,
  // so they are OFF unless localStorage.booperDuet === '1'; Booper never sends anything to Duet by itself.
  get rowSel() { return localStorage.getItem('booperDuet') === '1' ? 'a[href^="/chat/"], a[href^="/code/"], a[data-part="room-row"][href*="/duet/"]' : 'a[href^="/chat/"], a[href^="/code/"]'; },
  loggedInSel: 'a[href^="/chat/"], a[href="/new"], div[contenteditable="true"]',
  rowTitle(el) { return B.txt(el).split('\n')[0]; },
  rowPreview(el) { const l = B.lines(el); return l.length > 1 ? l.slice(1).join(' ') : ''; },
  open(id) {
    if (location.pathname === id) return;
    const r = this.findRow(id);
    if (!r) { location.href = id; return; }
    B.fire(r);
    setTimeout(() => { if (location.pathname !== id) location.href = id; }, 1500);
  },
  paneSel: 'main',
  msgSel: '[data-testid="user-message"], [data-testid="assistant-message"], [data-testid="messages-posted-ask-body"], [data-is-streaming], .font-claude-response, .font-claude-message, div[class*="font-claude"]',
  msgOut(el) { return el.getAttribute('data-testid') === 'user-message'; },
  msgText(el) { return B.txt(el); },
  composerSel: 'div[contenteditable="true"].ProseMirror, div[contenteditable="true"]',
  sendSel: 'button[aria-label="Send message"], button[aria-label="Send Message"]'
});
// Code sessions (and any page whose message markup is unknown) have none of the chat selectors:
// read the conversation column instead, one message per block.
(function () {
  const base = B.A.messages;
  const column = () => {
    const main = B.$('main') || document.body;
    let best = null, len = 0;
    B.$$('div', main).forEach(d => {
      if (d.scrollHeight <= d.clientHeight + 4 || !/(auto|scroll)/.test(getComputedStyle(d).overflowY)) return;
      const n = B.txt(d).length; if (n > len) { best = d; len = n; }
    });
    let n = best || main;
    for (;;) {
      const kids = Array.from(n.children).filter(c => B.txt(c));
      if (kids.length !== 1 || !kids[0].children.length) return kids;
      n = kids[0];
    }
  };
  B.A.messages = () => {
    const found = base.call(B.A);
    if (found.length || !/^\/(code|chat)\/./.test(location.pathname)) return found;
    return column().filter(el => !el.querySelector('textarea, [contenteditable="true"]')).map((el, i) => {
      const text = B.txt(el).slice(0, 6000);
      return { id: 'c' + B.hash(i + '|' + text.slice(0, 200)), out: B.isOut(el.querySelector('[class*="bg-"]') || el), text, sender: '', time: '', media: [] };
    });
  };
})();
