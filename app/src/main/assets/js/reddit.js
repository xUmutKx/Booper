Object.assign(B.A, {
  rowSel: 'rs-rooms-nav-room, a[href*="/room/"]',
  loggedInSel: 'rs-app, rs-rooms-nav',
  rowId(el) { const a = el.tagName === 'A' ? el : el.querySelector('a[href*="/room/"]'); return a ? a.getAttribute('href') : B.parseRow(el).title; },
  msgSel: 'rs-timeline-event, rs-message',
  composerSel: 'rs-message-composer textarea, textarea[name="message"], div[contenteditable="true"]'
});
