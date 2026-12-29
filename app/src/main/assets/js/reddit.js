// Reddit's chat page is made of web components, each with its own hidden tree: this part looks inside them,
// for as long as the chat server itself (below) has not answered.
(function () {
  const deep = (sel, root) => {
    const out = [];
    const walk = (node) => {
      if (node.shadowRoot) walk(node.shadowRoot);
      for (const el of node.children || []) { if (el.matches(sel)) out.push(el); walk(el); }
    };
    walk(root || document.documentElement);
    return out;
  };
  const words = (node) => {
    let s = '';
    const walk = (n) => {
      if (n.nodeType === 3) { const t = n.textContent.trim(); if (t) s += t + '\n'; return; }
      if (n.nodeName === 'STYLE' || n.nodeName === 'SCRIPT') return;
      if (n.shadowRoot) walk(n.shadowRoot);
      n.childNodes.forEach(walk);
    };
    walk(node);
    return s.trim();
  };
  const ROW = 'rs-rooms-nav-room, a[href*="/room/"]';
  const link = (el) => el.matches('a[href*="/room/"]') ? el : deep('a[href*="/room/"]', el)[0] || (el.shadowRoot && deep('a[href*="/room/"]', el.shadowRoot)[0]);
  const lines = (el) => words(el).split('\n').filter(Boolean);
  Object.assign(B.A, {
    loggedIn: () => deep('rs-app, rs-rooms-nav, ' + ROW).length > 0,
    rows: () => { const r = deep('rs-rooms-nav-room'); return r.length ? r : deep('a[href*="/room/"]'); },
    rowId: (el) => { const a = link(el); return a ? a.getAttribute('href') : (lines(el)[0] || ''); },
    rowTitle: (el) => lines(el).filter(l => !B.isTime(l) && !/^\d+\+?$/.test(l))[0] || '',
    rowPreview: (el) => lines(el).filter(l => !B.isTime(l) && !/^\d+\+?$/.test(l)).slice(1).join(' ').slice(0, 220),
    open(id) { const r = this.rows().find(el => this.rowId(el) === id); if (r) B.fire(link(r) || r); else if (/^\//.test(id)) location.href = id; },
    messages: () => deep('rs-timeline-event, rs-message').map((el, i) => {
      const l = lines(el), text = l.filter(x => !B.isTime(x)).join('\n');
      return { id: el.getAttribute('data-id') || el.id || ('r' + B.hash(i + '|' + text.slice(0, 200))), out: B.isOut(el), text, sender: '', time: l.find(x => B.isTime(x)) || '', media: [] };
    }).filter(m => m.text),
    composer: () => deep('rs-message-composer textarea, textarea[name="message"], div[contenteditable="true"]')[0] || null
  });
})();
// Reddit's chat server speaks Matrix, an open protocol. It is used directly, with the sign-in of the page.
(function () {
  const HOST = 'https://matrix.redditspace.com';
  const tap = window.__booperTap || { token: '' };
  const page = { loggedIn: B.A.loggedIn, chats: B.A.chats, messages: B.A.messages, open: B.A.open, send: B.A.send };
  const mx = { token: '', me: '', since: '', rooms: {}, files: {}, bad: '', syncing: false, asked: 0 };
  const jwt = /eyJ[\w-]+\.[\w-]+\.[\w-]+/;
  const call = async (path, opt) => {
    const o = Object.assign({ method: 'GET' }, opt);
    const r = await fetch(HOST + '/_matrix/client/v3/' + path, { method: o.method, body: o.body ? JSON.stringify(o.body) : undefined,
      headers: Object.assign({ Authorization: 'Bearer ' + (o.token || mx.token) }, o.body ? { 'Content-Type': 'application/json' } : {}) });
    if (r.status === 401 || r.status === 403) { const t = await r.text(); if (/UNKNOWN_TOKEN|MISSING_TOKEN/.test(t)) { mx.bad = mx.token; mx.token = ''; } throw new Error(r.status + ' ' + t.slice(0, 120)); }
    if (!r.ok) throw new Error(r.status + ' ' + path.slice(0, 40));
    return r.json();
  };
  // where the page keeps its token has changed over time: every place is tried, and only one the server accepts is used
  const found = async function* () {
    if (tap.token) yield tap.token;
    for (const st of [localStorage, sessionStorage]) for (let i = 0; i < st.length; i++) {
      const k = st.key(i); if (!/token|chat|matrix/i.test(k)) continue;
      const m = jwt.exec(st.getItem(k) || ''); if (m) yield m[0];
    }
    const walk = (n, out) => { if (n.shadowRoot) walk(n.shadowRoot, out); for (const el of n.children || []) { const v = el.getAttribute && el.getAttribute('token'); if (v) out.push(v); walk(el, out); } return out; };
    for (const v of walk(document.documentElement, [])) { const m = jwt.exec(v); if (m) yield m[0]; }
    try {
      const csrf = (/(?:^|; )csrf_token=([^;]+)/.exec(document.cookie) || [])[1] || '';
      const r = await fetch('/svc/shreddit/token', { method: 'POST', credentials: 'include', headers: { 'Content-Type': 'application/json' }, body: JSON.stringify({ csrf_token: csrf }) });
      const m = jwt.exec(await r.text()); if (m) yield m[0];
    } catch (e) {}
    try { const m = jwt.exec((await (await fetch('/chat/', { credentials: 'include' })).text()).replace(/&quot;/g, '"')); if (m) yield m[0]; } catch (e) {}
  };
  const signIn = async () => {
    if (mx.token || Date.now() - mx.asked < 20000) return;
    mx.asked = Date.now();
    const tried = new Set();
    for await (const t of found()) {
      if (tried.has(t) || t === mx.bad) continue; tried.add(t);
      let use = t;
      for (let step = 0; step < 2; step++) {
        try { const w = await call('account/whoami', { token: use }); mx.token = use; mx.me = w.user_id; B.post('bell', { key: use, me: mx.me }); return; } catch (e) {}
        if (step) break;
        try {
          const r = await fetch(HOST + '/_matrix/client/v3/login', { method: 'POST', headers: { 'Content-Type': 'application/json' }, body: JSON.stringify({ type: 'com.reddit.token', token: t, initial_device_display_name: 'Reddit Web Client' }) });
          if (!r.ok) break;
          use = (await r.json()).access_token || t;
        } catch (e) { break; }
      }
    }
    console.log('[booper] reddit chat: no sign-in found');
  };
  const roomOf = (id) => { const m = /!([^/?#]+)/.exec((() => { try { return decodeURIComponent(id); } catch (e) { return id; } })()); return m ? '!' + m[1] : ''; };
  const idOf = (room) => '/room/' + encodeURIComponent(room);
  const room = (id) => mx.rooms[id] = mx.rooms[id] || { id, names: {}, pics: {}, name: '', pic: '', ev: {}, order: [], unread: 0, back: '', heroes: [], invite: false, direct: 0 };
  const state = (r, e) => {
    const c = e.content || {};
    if (e.type === 'm.room.name') r.name = c.name || '';
    if (e.type === 'm.room.avatar') r.pic = c.url || '';
    if (e.type === 'm.room.member' && e.state_key) {
      if (c.displayname) r.names[e.state_key] = c.displayname;
      if (c.avatar_url) r.pics[e.state_key] = c.avatar_url;
      if (e.state_key !== mx.me && (c.membership === 'join' || c.membership === 'invite')) r.direct = Object.keys(r.names).filter(k => k !== mx.me).length;
    }
  };
  const event = (r, e, old) => {
    if (e.state_key !== undefined) { if (!old) state(r, e); return; }
    if (e.type === 'm.room.redaction') { const x = r.ev[e.redacts || (e.content || {}).redacts]; if (x) x.gone = true; return; }
    if (e.type === 'm.reaction') { const rel = (e.content || {})['m.relates_to'] || {}; (r.react = r.react || {})[rel.event_id] = rel.key; return; }
    if (!/^m\.room\.message$|sticker/.test(e.type) || !e.event_id) return;
    const rel = (e.content || {})['m.relates_to'] || {};
    if (rel.rel_type === 'm.replace') { const x = r.ev[rel.event_id]; if (x && e.content['m.new_content']) x.content = Object.assign({}, x.content, e.content['m.new_content']); return; }
    if (r.ev[e.event_id]) return;
    r.ev[e.event_id] = e; r.order.push(e.event_id);
  };
  const sort = (r) => { r.order.sort((a, b) => r.ev[a].origin_server_ts - r.ev[b].origin_server_ts); };
  const sync = async () => {
    if (mx.syncing) return; mx.syncing = true;
    try {
      await signIn(); if (!mx.token) return;
      const filter = JSON.stringify({ room: { timeline: { limit: 20 }, state: { lazy_load_members: false } }, presence: { not_types: ['*'] } });
      const j = await call('sync?timeout=' + (mx.since ? 20000 : 0) + (mx.since ? '&since=' + encodeURIComponent(mx.since) : '') + '&filter=' + encodeURIComponent(filter));
      const rs = j.rooms || {};
      for (const [id, d] of Object.entries(rs.join || {})) {
        const r = room(id); r.invite = false;
        ((d.state || {}).events || []).forEach(e => state(r, e));
        const t = d.timeline || {}; (t.events || []).forEach(e => event(r, e));
        if (!r.back || t.limited) r.back = t.prev_batch || r.back;
        if (d.unread_notifications) r.unread = d.unread_notifications.notification_count || 0;
        if (d.summary && d.summary['m.heroes']) r.heroes = d.summary['m.heroes'];
        sort(r);
      }
      for (const [id, d] of Object.entries(rs.invite || {})) { const r = room(id); r.invite = true; ((d.invite_state || {}).events || []).forEach(e => state(r, e)); }
      Object.keys(rs.leave || {}).forEach(id => { delete mx.rooms[id]; });
      mx.since = j.next_batch || mx.since; mx.ready = true;
      B.tick(false);
    } catch (e) { console.log('[booper] reddit chat ' + e); await new Promise(z => setTimeout(z, 8000)); }
    finally { mx.syncing = false; }
  };
  setTimeout(sync, 1500); setInterval(sync, 3000);
  const older = async (r) => {
    if (r.busy || r.end) return; r.busy = true;
    try {
      const j = await call('rooms/' + encodeURIComponent(r.id) + '/messages?dir=b&limit=60' + (r.back ? '&from=' + encodeURIComponent(r.back) : ''));
      (j.state || []).forEach(e => { if (e.state_key && !r.names[e.state_key]) state(r, e); });
      (j.chunk || []).slice().reverse().forEach(e => event(r, e, true));
      if (!j.end || !(j.chunk || []).length) r.end = true; else r.back = j.end;
      r.read = true; sort(r); B.tick(false);
    } catch (e) { console.log('[booper] reddit chat ' + e); } finally { r.busy = false; }
  };
  // pictures need the sign-in too, so they are fetched here
  const file = (u) => {
    if (!u) return '';
    if (/^https?:/.test(u)) return u;
    if (mx.files[u] !== undefined) return mx.files[u];
    mx.files[u] = '';
    const p = u.replace(/^mxc:\/\//, '');
    (async () => {
      for (const a of ['/_matrix/client/v1/media/download/', '/_matrix/media/v3/download/']) {
        try { const x = await fetch(HOST + a + p, { headers: { Authorization: 'Bearer ' + mx.token } }); if (x.ok) { mx.files[u] = URL.createObjectURL(await x.blob()); B.tick(false); return; } } catch (e) {}
      }
    })();
    return '';
  };
  const who = (r, id) => r.names[id] || String(id || '').replace(/^@/, '').split(':')[0];
  const title = (r) => { if (r.name) return r.name; const l = (r.heroes.length ? r.heroes : Object.keys(r.names)).filter(k => k !== mx.me).map(k => who(r, k)); return l.slice(0, 4).join(', '); };
  const words = (e) => e.gone ? '' : String((e.content || {}).body || '').replace(/^(> .*\n)+\n?/, '');
  const two = (n) => ('0' + n).slice(-2);
  const clock = (t) => { const d = new Date(t); return two(d.getHours()) + ':' + two(d.getMinutes()); };
  const day = (t) => { const d = new Date(t); return two(d.getDate()) + '.' + two(d.getMonth() + 1) + '.' + d.getFullYear(); };
  B.A.loggedIn = () => !!mx.token || page.loggedIn.call(B.A);
  B.A.chats = () => {
    if (!mx.ready) return page.chats.call(B.A);
    return Object.values(mx.rooms).map(r => {
      const e = r.ev[r.order[r.order.length - 1]], ts = e ? e.origin_server_ts : 0, others = Object.keys(r.names).filter(k => k !== mx.me);
      const pic = r.pic || (others.length === 1 ? r.pics[others[0]] : '');
      const said = e ? (words(e) || (e.gone ? '' : 'Photo')) : '';
      return { id: idOf(r.id), title: title(r), preview: (e && e.sender !== mx.me && others.length > 1 ? who(r, e.sender) + ': ' : '') + said, time: ts ? (Date.now() - ts < 864e5 ? clock(ts) : day(ts).slice(0, 5)) : '', ts, unread: r.unread + (r.invite ? 1 : 0), avatar: pic ? file(pic) : '', muted: false, group: others.length > 1 };
    }).filter(c => c.title).sort((a, b) => b.ts - a.ts);
  };
  B.A.open = (id) => { const r = mx.rooms[roomOf(id)]; if (r) { if (!r.read) older(r); } else page.open.call(B.A, id); };
  B.A.messages = () => {
    const id = roomOf(B.active || ''); let r = mx.rooms[id];
    // a chat known from the page by its name only
    if (!r && mx.ready) r = Object.values(mx.rooms).find(x => title(x) === B.active);
    if (!r) return page.messages.call(B.A);
    if (!r.read) older(r);
    return r.order.map(k => r.ev[k]).filter(e => !e.gone).map(e => {
      const c = e.content || {}, rel = c['m.relates_to'] || {}, to = (rel['m.in_reply_to'] || {}).event_id, pic = /m\.(image|video)/.test(c.msgtype || '') || /sticker/.test(e.type);
      const media = pic ? [{ type: c.msgtype === 'm.video' ? 'video' : 'image', src: file(c.url), w: (c.info || {}).w, h: (c.info || {}).h }].filter(x => x.src) : [];
      return { id: e.event_id, out: e.sender === mx.me, text: pic && media.length ? '' : words(e), sender: e.sender === mx.me ? '' : who(r, e.sender), time: clock(e.origin_server_ts), date: day(e.origin_server_ts), ts: e.origin_server_ts, media, react: (r.react || {})[e.event_id] || '', quote: to && r.ev[to] ? words(r.ev[to]) : '', qid: to || '' };
    }).filter(m => m.text || m.media.length);
  };
  B.A.send = (text) => {
    const r = mx.rooms[roomOf(B.active || '')];
    if (!r || !mx.token) { page.send.call(B.A, text); return; }
    (async () => {
      const path = encodeURIComponent(r.id);
      try {
        if (r.invite) await call('join/' + path, { method: 'POST', body: {} });
        const body = { msgtype: 'm.text', body: text };
        const j = await call('rooms/' + path + '/send/m.room.message/b' + Date.now() + Math.floor(Math.random() * 1e6), { method: 'PUT', body });
        event(r, { type: 'm.room.message', event_id: j.event_id, sender: mx.me, origin_server_ts: Date.now(), content: body }); B.tick(false);
      } catch (e) { console.log('[booper] reddit send ' + e); B.post('sendFailed', {}); }
    })();
  };
  const read = B.markRead, more = B.loadMore;
  B.markRead = (id) => {
    const r = mx.rooms[roomOf(id)], last = r && r.order[r.order.length - 1];
    if (!r) { read(id); return; }
    r.unread = 0;
    if (last && !r.invite) call('rooms/' + encodeURIComponent(r.id) + '/read_markers', { method: 'POST', body: { 'm.fully_read': last, 'm.read': last } }).catch(() => {});
    B.tick(false);
  };
  B.loadMore = () => { const r = mx.rooms[roomOf(B.active || '')]; if (r) older(r); else more(); };
})();
