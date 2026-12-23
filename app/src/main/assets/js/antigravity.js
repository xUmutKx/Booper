// Google Antigravity's own web app for the remote agents. Booper only keeps you signed in and shows the page.
Object.assign(B.A, {
  loggedIn() {
    if (location.host !== 'antigravity.google.com') return false;
    return !B.$('a[href*="ServiceLogin"], a[href*="accounts.google.com"][href*="signin"]');
  },
  rowSel: '[data-booper-none]',
  rows() { return []; },
  rowId() { return ''; },
  rowTitle() { return ''; },
  rowPreview() { return ''; }
});
