Object.assign(B.A, {
  // Normal chats and Code sessions are listed by default. Duet channels burn a lot of credits,
  // so they are OFF unless localStorage.booperDuet === '1'; Booper never sends anything to Duet by itself.
  get rowSel() { return localStorage.getItem('booperDuet') === '1' ? 'a[href^="/chat/"], a[href^="/code/"], a[data-part="room-row"][href*="/duet/"]' : 'a[href^="/chat/"], a[href^="/code/"]'; },
  loggedInSel: 'a[href^="/chat/"], a[href="/new"], div[contenteditable="true"]',
  // A row of a page that is not drawn has no line breaks: what claude.ai says about the session sticks to its name.
  rowTitle(el) { const t = B.txt(el).split('\n')[0]; return t.replace(/\s*(Code session|Updated (now|just now|\d)|Waiting for you)[\s\S]*$/, '') || t; },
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
  // A sign-in may belong to several organizations (a personal one and one run by a school or company); each has chats of its own.
  let orgs = null, asking = null, listed = [], cache = { id: '', msgs: [] }, busy = false, last = 0;
  const get = async (u) => { const r = await fetch(u, { credentials: 'include', headers: { accept: 'application/json' } }); if (!r.ok) throw new Error(r.status + ' ' + u); return r.json(); };
  const active = () => (/(?:^|; )lastActiveOrg=([^;]+)/.exec(document.cookie) || [])[1] || '';
  const known = (id) => { try { return localStorage.getItem('booperOrg:' + id) || ''; } catch (e) { return ''; } };
  const learn = (id, o) => { try { localStorage.setItem('booperOrg:' + id, o); } catch (e) {} };
  const organizations = () => orgs ? Promise.resolve(orgs) : (asking = asking || get('/api/organizations').then(l => {
    const chat = l.filter(o => (o.capabilities || []).includes('chat'));
    orgs = (chat.length ? chat : l).map(o => o.uuid);
    return orgs;
  }).finally(() => { asking = null; }));
  // the page shows only the chats of the organization it is in: move it there, once, so that answering works too
  const enter = (id, o) => {
    if (!active() || active() === o) return false;
    document.cookie = 'lastActiveOrg=' + o + '; path=/; domain=.claude.ai; max-age=31536000; secure; samesite=lax';
    return active() === o;
  };
  const list = async () => {
    const out = [];
    for (const o of await organizations()) {
      try {
        const r = await get('/api/organizations/' + o + '/chat_conversations?limit=60');
        (Array.isArray(r) ? r : r.data || []).forEach(c => { learn(c.uuid, o); out.push({ at: c.updated_at || '', id: '/chat/' + c.uuid, title: c.name || 'Untitled' }); });
      } catch (e) { console.log('[booper] claude list ' + e); }
    }
    listed = out.sort((a, b) => a.at < b.at ? 1 : -1);
  };
  // the empty page (Engine.bare) shows nothing of the account: signed in until claude.ai says otherwise
  let out = false;
  const relist = () => { if (location.pathname.startsWith('/login')) return; list().catch(e => { out = /^Error: 40[13]/.test(String(e)); console.log('[booper] claude orgs ' + e); }); };
  setTimeout(relist, 2500); setInterval(relist, 120000);
  const pageIn = B.A.loggedIn, pageChats = B.A.chats, pageOpen = B.A.open;
  B.A.loggedIn = () => pageIn.call(B.A) || !!(orgs && orgs.length) || (location.pathname === '/robots.txt' && !out);
  B.A.chats = () => {
    const rows = pageChats.call(B.A), have = new Set(rows.map(r => r.id));
    return rows.concat(listed.filter(c => !have.has(c.id)).map(c => ({ id: c.id, title: c.title, preview: '', ts: Date.parse(c.at) || 0, time: '', unread: 0, avatar: '', muted: false })));
  };
  B.A.open = (id) => {
    const m = /^\/chat\/([0-9a-f-]{36})/.exec(id), o = m && known(m[1]);
    if (o && enter(m[1], o)) { location.href = id; return; }
    pageOpen.call(B.A, id);
  };
  const load = async (id) => {
    const mine = known(id), all0 = await organizations();
    let c = null, err = null;
    for (const o of [...new Set([mine, active(), ...all0])].filter(Boolean)) {
      try {
        c = await get('/api/organizations/' + o + '/chat_conversations/' + id + '?tree=True&rendering_mode=messages&render_all_tools=true');
        learn(id, o);
        if (enter(id, o) && B.active === '/chat/' + id) setTimeout(() => { location.href = '/chat/' + id; }, 1500);
        break;
      } catch (e) { err = e; }
    }
    if (!c) throw err || new Error('no organization');
    const all = c.chat_messages || [], byId = {};
    all.forEach(m => { byId[m.uuid] = m; });
    // follow the branch that is on screen, newest message back to the first
    let line = [];
    for (let m = byId[c.current_leaf_message_uuid]; m && !line.includes(m); m = byId[m.parent_message_uuid]) line.unshift(m);
    if (!line.length) line = all;
    return line.map(m => {
      let text = (m.content || []).filter(x => x.type === 'text').map(x => x.text).join('\n').trim() || (m.text || '').trim();
      const files = [...(m.attachments || []), ...(m.files || []), ...(m.files_v2 || [])].map(f => f.file_name).filter(Boolean);
      if (files.length) text = [...new Set(files)].map(n => 'File: ' + n).join('\n') + (text ? '\n' + text : '');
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
  // Code sessions are read from the session's own event list, the way claude.ai's page does it, so they are a normal chat:
  // what you wrote, what Claude answered, and each tool it used in a line, with the changed lines of an edit.
  let code = { id: '', events: [], after: '', msgs: [], busy: false, last: 0 };
  const session = async (id, after) => {
    let err = null;
    for (const o of [...new Set([active(), ...await organizations()])].filter(Boolean)) {
      // the address the page has used so far, then the newer one for the same session
      for (const path of ['/v1/sessions/' + id, '/v1/code/sessions/' + id.replace(/^session_/, 'cse_')]) {
        const r = await fetch(path + '/events?limit=1000' + (after ? '&after_id=' + after : ''), { credentials: 'include', headers: {
          accept: 'application/json', 'anthropic-version': '2023-06-01', 'anthropic-beta': 'ccr-byoc-2025-07-29', 'anthropic-client-feature': 'ccr', 'x-organization-uuid': o } });
        if (r.ok) {
          const j = await r.json();
          j.data = (j.data || j.events || []).map(e => e.payload ? Object.assign({ created_at: e.created_at }, e.payload) : e);
          return j;
        }
        err = new Error(r.status + ' ' + path);
      }
    }
    throw err || new Error('no organization');
  };
  const clip = (s, n) => String(s || '').slice(0, n);
  const diff = (a, b) => {
    const x = a ? String(a).split('\n') : [], y = b ? String(b).split('\n') : [];
    let s = 0; while (s < x.length && s < y.length && x[s] === y[s]) s++;
    let e = 0; while (e < x.length - s && e < y.length - s && x[x.length - 1 - e] === y[y.length - 1 - e]) e++;
    const gone = x.slice(s, x.length - e), came = y.slice(s, y.length - e);
    const lines = gone.map(l => '− ' + l).concat(came.map(l => '+ ' + l));
    return { plus: came.length, minus: gone.length, text: lines.slice(0, 14).map(l => clip(l, 90)).join('\n') + (lines.length > 14 ? '\n…' : '') };
  };
  const tool = (t) => {
    const i = t.input || {}, file = String(i.file_path || i.notebook_path || '').split('/').slice(-2).join('/');
    if (t.name === 'Edit' || t.name === 'Write') { const d = diff(i.old_string, t.name === 'Write' ? i.content : i.new_string); return '✎ ' + file + '  +' + d.plus + ' −' + d.minus + (d.text ? '\n' + d.text : ''); }
    if (t.name === 'Bash') return '$ ' + clip(i.description || i.command, 120);
    if (t.name === 'AskUserQuestion') return '❓ ' + (i.questions || []).map(q => q.question + '\n' + (q.options || []).map(o => '• ' + o.label).join('\n')).join('\n');
    return '⚙ ' + t.name + ' ' + clip(file || i.description || i.pattern || i.query || i.url || '', 100);
  };
  const turns = (events) => {
    const out = []; let mine = null;
    events.forEach(ev => {
      if (ev.parent_tool_use_id || ev.isSynthetic || ev.isMeta) return;
      const c = ev.message && ev.message.content, at = ev.created_at || ev.timestamp, time = at ? new Date(at).toTimeString().slice(0, 5) : '';
      const blocks = typeof c === 'string' ? [{ type: 'text', text: c }] : c || [];
      if (ev.type === 'user') {
        const text = blocks.filter(b => b.type === 'text').map(b => b.text).join('\n').replace(/<(system-reminder|task-notification)[\s\S]*?<\/\1>/g, '').trim();
        const pics = blocks.filter(b => b.type === 'image').length;
        if (!text && !pics) return;
        mine = null;
        out.push({ id: ev.uuid, out: true, text: ('🖼 '.repeat(pics) + clip(text, 12000)).trim(), sender: '', time, media: [] });
      } else if (ev.type === 'assistant') {
        const text = blocks.map(b => b.type === 'text' ? b.text.trim() : b.type === 'tool_use' ? tool(b) : '').filter(Boolean).join('\n\n');
        if (!text) return;
        if (mine) { mine.text = clip(mine.text + '\n\n' + text, 16000); mine.time = time; }
        else out.push(mine = { id: ev.uuid, out: false, text: clip(text, 16000), sender: '', time, media: [] });
      }
    });
    return out.slice(-200);
  };
  // the same events as the page itself receives them, whatever address they come from
  const heard = {};
  const hear = (url, data) => {
    if (typeof data !== 'string' || !/"(user|assistant)"/.test(data)) return;
    let j; try { j = JSON.parse(data); } catch (e) { return; }
    const id = (/(?:session|cse)_([A-Za-z0-9]+)/.exec(url) || /^\/code\/session_([A-Za-z0-9]+)/.exec(location.pathname) || [])[1]; if (!id) return;
    const box = heard[id] = heard[id] || { ids: new Set(), events: [] };
    const walk = (o, at, deep) => {
      if (!o || typeof o !== 'object' || deep > 6) return;
      if (Array.isArray(o)) { o.forEach(x => walk(x, at, deep + 1)); return; }
      const when = o.created_at || o.timestamp || at;
      if ((o.type === 'user' || o.type === 'assistant') && o.message && o.message.content) {
        const u = o.uuid || B.hash(JSON.stringify(o.message).slice(0, 4000));
        if (!box.ids.has(u)) { box.ids.add(u); box.events.push(Object.assign({}, o, { uuid: u, created_at: when })); }
        return;
      }
      Object.values(o).forEach(x => { if (x && typeof x === 'object') walk(x, when, deep + 1); });
    };
    walk(j, '', 0);
    // pages of history may arrive newest first
    if (box.events.every(e => e.created_at)) box.events.sort((a, b) => Date.parse(a.created_at) - Date.parse(b.created_at));
    if (B.active) { clearTimeout(box.t); box.t = setTimeout(() => B.tick(false), 300); }
  };
  if (window.__booperTap) { const t = window.__booperTap; t.on = hear; t.q.splice(0).forEach(x => hear(x[0], x[1])); }
  const follow = (id) => {
    if (code.id !== id) code = { id, events: [], after: '', msgs: [], busy: false, last: 0 };
    const c = code;
    if (c.busy || Date.now() - c.last < 3000) return;
    c.busy = true;
    (async () => {
      for (let n = 0; n < 40; n++) {
        const r = await session(id, c.after);
        const got = r.data || [];
        c.events = c.events.concat(got).slice(-2000);
        if (r.last_id) c.after = r.last_id;
        if (!r.has_more || !got.length) break;
      }
      c.msgs = turns(c.events);
    })().catch(e => console.log('[booper] claude code ' + e)).finally(() => { c.busy = false; c.last = Date.now(); if (code === c) B.tick(false); });
  };
  B.A.messages = () => {
    const task = /^\/code\/(session_[A-Za-z0-9]+)/.exec(B.active || '');
    if (task) {
      follow(task[1]);
      const box = heard[task[1].replace(/^session_/, '')], own = code.id === task[1] ? code.msgs : [], live = box ? turns(box.events) : [];
      const best = live.length > own.length ? live : own;
      if (best.length) return best.map(m => Object.assign({}, m, { media: [] }));
    }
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
