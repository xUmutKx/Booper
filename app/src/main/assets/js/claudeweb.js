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
  // Chats are read the way claude.ai's own page reads them (same sign-in), so changes to its markup do not matter.
  let org = null, cache = { id: '', msgs: [] }, busy = false, last = 0;
  const get = async (u) => { const r = await fetch(u, { credentials: 'include', headers: { accept: 'application/json' } }); if (!r.ok) throw new Error(r.status + ' ' + u); return r.json(); };
  const load = async (id) => {
    if (!org) {
      const orgs = await get('/api/organizations');
      const chat = orgs.find(o => (o.capabilities || []).includes('chat')) || orgs[0];
      org = (/(?:^|; )lastActiveOrg=([^;]+)/.exec(document.cookie) || [])[1] || chat.uuid;
    }
    const c = await get('/api/organizations/' + org + '/chat_conversations/' + id + '?tree=True&rendering_mode=messages&render_all_tools=true');
    const all = c.chat_messages || [], byId = {};
    all.forEach(m => { byId[m.uuid] = m; });
    // follow the branch that is on screen, newest message back to the first
    let line = [];
    for (let m = byId[c.current_leaf_message_uuid]; m && !line.includes(m); m = byId[m.parent_message_uuid]) line.unshift(m);
    if (!line.length) line = all;
    return line.map(m => {
      let text = (m.content || []).filter(x => x.type === 'text').map(x => x.text).join('\n').trim() || (m.text || '').trim();
      const files = [...(m.attachments || []), ...(m.files || []), ...(m.files_v2 || [])].map(f => f.file_name).filter(Boolean);
      if (files.length) text = [...new Set(files)].map(n => '📎 ' + n).join('\n') + (text ? '\n' + text : '');
      const at = m.created_at ? new Date(m.created_at) : null;
      return { id: m.uuid, out: m.sender === 'human', text: text.slice(0, 12000), sender: '', time: at ? at.toTimeString().slice(0, 5) : '', media: [] };
    }).filter(m => m.text);
  };
  const refresh = (id) => {
    if (busy || (cache.id === id && Date.now() - last < 6000)) return;
    busy = true;
    load(id).then(msgs => { cache = { id, msgs }; }, e => console.log('[booper] claude ' + e))
      .finally(() => { busy = false; last = Date.now(); if (cache.id === id) B.tick(false); });
  };
  B.A.messages = () => {
    const chat = /^\/chat\/([0-9a-f-]{36})/.exec(B.active || '');
    if (chat) {
      refresh(chat[1]);
      if (cache.id === chat[1] && cache.msgs.length) return cache.msgs.map(m => Object.assign({}, m, { media: [] }));
    }
    // another chat may still be on screen: never show its messages under this one
    if (B.active && location.pathname !== B.active) return [];
    const found = base.call(B.A);
    if (found.length || !/^\/(code|chat)\/./.test(location.pathname)) return found;
    return column().filter(el => !el.querySelector('textarea, [contenteditable="true"]')).map((el, i) => {
      const text = B.txt(el).slice(0, 6000);
      return { id: 'c' + B.hash(i + '|' + text.slice(0, 200)), out: B.isOut(el.querySelector('[class*="bg-"]') || el), text, sender: '', time: '', media: [] };
    });
  };
})();
