Object.assign(B.A, {
  // selectors taken from a real saved TikTok web /messages page (dm-new-* layout)
  rowSel: '[data-e2e="dm-new-conversation-item"]',
  loggedInSel: '[data-e2e="profile-icon"], [data-e2e="nav-profile"], [data-e2e="top-dm-icon"]',
  loginHint: 'Login required',
  rowTitle(el) { const n = el.querySelector('[data-e2e="dm-new-conversation-nickname"] span, [data-e2e="dm-new-conversation-nickname"]'); return n ? B.txt(n) : B.parseRow(el).title; },
  rowPreview(el) { const n = el.querySelector('[class*="SpanInfoExtract"]'); return n ? B.txt(n).replace(/\n/g, ' ') : ''; },
  rowId(el) { return el.getAttribute('data-conv-id') || (el.parentElement && el.parentElement.getAttribute('data-conversation-id')) || this.rowTitle(el); },
  rowUnread(el) { const u = el.querySelector('[class*="Badge" i], [class*="Unread" i], sup'); return u ? (parseInt(B.txt(u)) || 1) : 0; },
  paneSel: '[data-e2e="dm-new-chatbox"], [class*="DivChatBox"], [class*="DivChatMain"]',
  msgSel: '[data-e2e="dm-new-chat-item"]',
  msgText(el) {
    const t = el.querySelector('[data-e2e="dm-new-message-text"]');
    if (t) return B.txt(t);
    const sv = el.querySelector('[data-e2e="dm-new-shared-video"]');
    if (sv) { const n = sv.querySelector('[class*="PNickname"]'); const a = el.querySelector('a[href*="/video/"]'); return '' + (n ? '@' + B.txt(n) : 'Shared video') + (a ? ' ' + a.href : ''); }
    return '';
  },
  msgMedia(el) {
    const v = el.querySelector('[data-e2e="dm-new-shared-video"]'); if (!v) return [];
    const m = /url\(["']?([^"')]+)["']?\)/.exec(v.style.backgroundImage || '');
    const out = [];
    if (m && m[1]) out.push({ type: 'image', src: m[1].replace(/&amp;/g, '&') });
    const lk = (v.closest('[data-e2e="dm-new-chat-item"]') || v).querySelector('a[href*="/video/"], a[href*="/photo/"]');
    const idm = (lk && /\/(?:video|photo)\/(\d+)/.exec(lk.href)) || this.videoId(v);
    // the page's own video address is temporary and tied to the page, so the id is kept whenever there is one
    if (idm) { out.length = 0; out.push({ type: 'video', src: (m && m[1] ? m[1].replace(/&amp;/g, '&') : '') + '#v=https://www.tiktok.com/embed/v2/' + idm[1] }); return out; }
    const vid = v.querySelector('video'); if (vid && /^https:/.test(vid.currentSrc || vid.src || '')) out.push({ type: 'video', src: (m ? m[1] + '#v=' : '#v=') + (vid.currentSrc || vid.src) });
    return out;
  },
  // the card often has no link at all: the video id is still in the component's data
  videoId(el) {
    const key = Object.keys(el).find(k => k.startsWith('__reactFiber'));
    let f = key && el[key];
    for (let up = 0; f && up < 14; up++, f = f.return) {
      let json = '';
      // the data points back at itself in places, which must not stop the search
      const met = new WeakSet();
      try { json = JSON.stringify(f.memoizedProps, (k, v) => {
        if (k === 'children' || k.startsWith('_') || typeof v === 'function' || (v && v.nodeType)) return undefined;
        if (typeof v === 'bigint') return String(v);
        if (v && typeof v === 'object') { if (met.has(v)) return undefined; met.add(v); }
        return v;
      }); } catch (e) {}
      // the card's data is often JSON kept as a string: its quotes arrive escaped
      json = (json || '').replace(/\\/g, '');
      const m = /"(?:itemId|item_id|aweme_id|videoId|awemeId)":"?(\d{15,21})/.exec(json || '') || /\/(?:video|photo)\/(\d{15,21})/.exec(json || '');
      if (m) return m;
    }
    return null;
  },
  bubble(el) { return el.querySelector('[data-e2e="dm-new-message-text"], [data-e2e="dm-new-shared-video"]') || el; },
  handleOf(l) { const m = l && /\/@([^/?#]+)/.exec(l.getAttribute('href') || ''); return m ? m[1] : ''; },
  peerHandle() { const a = document.querySelector('[data-e2e="top-chat-avatar"]'); return this.handleOf(a && a.closest('a')); },
  itemHandle(el) { return this.handleOf(el.querySelector('a[href*="/@"]')); },
  msgOut(el) {
    const peer = this.peerHandle(), h = this.itemHandle(el);
    if (peer && h) return h !== peer;
    // grouped messages carry no avatar: compare the row container class with a known peer message
    const hc = x => { const d = x.querySelector('[data-area="Actions"]'); return d ? d.className : ''; };
    const mine = hc(el);
    if (peer && mine) { for (const o of B.$$('[data-e2e="dm-new-chat-item"]')) { if (this.itemHandle(o) === peer) return hc(o) !== mine; } }
    return false;
  },
  composerSel: '[data-e2e="message-input-area"] [contenteditable="true"], .public-DraftEditor-content[contenteditable="true"]',
  sendSel: null,
  open(id) { const r = this.findRow(id); if (r) { B.fire(r); B.ttAt = id; } },
  // Written into the page's own box, as by hand. Said to have worked only when the text was seen in the box
  // and then seen to leave it: a box that never took the text must not count as sent.
  async typeSend(text) {
    const wait = (ms) => new Promise(r => setTimeout(r, ms));
    // letters and digits only: emoji may be drawn as pictures, line breaks as blocks
    const bare = (x) => String(x).replace(/[^\p{L}\p{N}]+/gu, '');
    const words = bare(text);
    const empty = () => { const c = this.composer(); return !c || (!B.txt(c) && !c.querySelector('img')); };
    // the box has these words and no others: what an earlier try left must not go along
    const holds = () => { const c = this.composer(); return !!c && (words ? bare(B.txt(c)) === words : !empty() && !bare(B.txt(c))); };
    const clear = async () => {
      for (const how of ['delete', 'key', 'insertText']) {
        const c = this.composer(); if (empty()) return true;
        c.focus(); document.execCommand('selectAll', false, null); await wait(120);
        if (how === 'key') c.dispatchEvent(new KeyboardEvent('keydown', { key: 'Backspace', code: 'Backspace', keyCode: 8, which: 8, bubbles: true, cancelable: true }));
        else document.execCommand(how, false, '');
        await wait(150);
      }
      return empty();
    };
    const at = B.active;
    // never type into whatever chat happens to be on the page
    const row = this.findRow(B.active);
    if (row) { B.fire(row); B.ttAt = B.active; await wait(900); }
    else if (B.ttAt !== B.active) return 'this chat is not open on the page';
    let c = this.composer();
    for (let i = 0; !c && i < 12; i++) { await wait(500); c = this.composer(); }
    if (!c) return 'no message box on the page';
    const gone = async (ms) => { const end = Date.now() + ms; while (Date.now() < end) { await wait(200); if (empty()) return true; } return false; };
    if (!holds()) {
      c.focus();
      // what an earlier try left behind; a box that can not be emptied is made anew
      if (!await clear()) { setTimeout(() => location.reload(), 300); return 'the message box held other text'; }
      // the editor keeps its own copy of the text and learns of a paste for certain; typed text it may only show
      const dt = new DataTransfer(); dt.setData('text/plain', text);
      c.dispatchEvent(new ClipboardEvent('paste', { clipboardData: dt, bubbles: true, cancelable: true }));
      await wait(300);
    }
    if (!holds()) { await clear(); B.typeInto(this.composer(), text); await wait(300); }
    // the editor did not take it: let the phone's own text input write it
    if (!holds()) { await clear(); this.composer().focus(); B.post('typeText', { text }); await wait(900); }
    if (!holds()) { await clear(); return 'the message box did not take the text'; }
    // another chat was opened meanwhile: the words must not go there
    if (B.active && B.active !== at) { await clear(); return 'another chat was opened'; }
    const b = document.querySelector('[data-e2e="message-send"], [data-e2e="chat-send"], [data-e2e="dm-new-send-button"], [data-e2e="message-input-area"] [aria-label*="Send" i], [data-e2e="message-input-area"] [data-e2e*="send" i]');
    if (b) B.fire(b.closest('button,[role="button"]') || b); else B.enter(this.composer());
    if (await gone(2500)) return '';
    if (b) { B.enter(this.composer()); if (await gone(1500)) return ''; }
    this.composer().focus(); B.post('pressEnter', {});
    return await gone(2000) ? '' : 'the message box kept the text';
  }
});
// TikTok often lands on the For You feed after login: jump to the DM inbox so chats load.
(function () {
  const base = B.A.chats;
  B.A.chats = function () {
    const list = base.call(B.A);
    // a chat asked for before its row was there is opened as soon as it is
    if (B.active && B.ttAt !== B.active && list.some(c => c.id === B.active)) B.A.open(B.active);
    // TikTok answers with an empty page when it is asked too often: tried again a few times, each later than the last
    if (list.length) B.ttSome = true;
    else if (/^\/messages/.test(location.pathname) && !B.ttSome && !B.A.composer()) {
      B.ttEmpty = B.ttEmpty || Date.now();
      let n = 0; try { n = +sessionStorage.getItem('booperTtAgain') || 0; } catch (e) {}
      if (n < 4 && Date.now() - B.ttEmpty > 30000 * (n + 1)) { B.ttEmpty = Date.now(); try { sessionStorage.setItem('booperTtAgain', n + 1); } catch (e) {} location.reload(); }
    }
    if (list.length) try { sessionStorage.removeItem('booperTtAgain'); } catch (e) {}
    if (!list.length && !/^\/messages/.test(location.pathname) && Date.now() - (B.ttGo || 0) > 15000) {
      B.ttGo = Date.now();
      const n = B.$('[data-e2e="nav-messages"], [data-e2e="top-dm-icon"], [data-e2e="dm-icon"]');
      if (n) B.fire(n.closest('a,button,[role="button"]') || n);
      setTimeout(() => { if (!/^\/messages/.test(location.pathname)) location.href = 'https://www.tiktok.com/messages'; }, 2500);
    }
    return list;
  };
})();
// TikTok's chat client talks protobuf. Its answers and live messages are decoded as the page receives them:
// who wrote what and when, and the exact video behind every shared post.
(function () {
  const base = B.A.messages, chats = {}, uids = {};
  const dec = new TextDecoder('utf-8', { fatal: true });
  // one level of a protobuf message: field -> values (numbers as strings, the rest as bytes)
  const fields = (b) => {
    const out = {}; let i = 0;
    const varint = () => { let r = 0n, s = 0n; for (;;) { if (i >= b.length || s > 63n) throw 0; const x = b[i++]; r |= BigInt(x & 127) << s; if (x < 128) return r; s += 7n; } };
    while (i < b.length) {
      const key = varint(), n = Number(key >> 3n), w = Number(key & 7n); let v;
      if (n < 1 || n > 100000) throw 0;
      if (w === 0) v = varint().toString();
      else if (w === 2) { const l = Number(varint()); if (l < 0 || i + l > b.length) throw 0; v = b.subarray(i, i += l); }
      else if (w === 1) { i += 8; if (i > b.length) throw 0; continue; }
      else if (w === 5) { i += 4; if (i > b.length) throw 0; continue; }
      else throw 0;
      (out[n] = out[n] || []).push(v);
    }
    return out;
  };
  const str = (v) => { if (!(v instanceof Uint8Array)) return ''; try { return dec.decode(v); } catch (e) { return ''; } };
  // the field numbers are those of TikTok's own message format (com.bytedance.im.core.proto)
  const convs = {};
  const found = (f) => {
    const conv = f[1] && str(f[1][0]);
    if (!conv || !/^[\d:]{6,}$/.test(conv)) return false;
    const num = (n) => f[n] && typeof f[n][0] === 'string' ? f[n][0] : '';
    // ConversationInfoV2: 2 short id, 3 type, 4 ticket, 50 core info
    if (num(2).length > 9 && num(3) && f[50]) { convs[conv] = { short: num(2), type: num(3), ticket: f[4] ? str(f[4][0]) : '' }; return false; }
    // MessageBody: 2 type of chat, 3 number, 4 place in the chat, 5 short id, 6 kind, 7 sender, 8 content, 10 time
    const by = num(7), id = num(3), raw = f[8] ? str(f[8][0]) : '';
    if (!by || by.length < 5 || id.length < 15 || raw[0] !== '{') return false;
    let body; try { body = JSON.parse(raw); } catch (e) { return false; }
    let at = Number(num(10)) || 0;
    while (at > 1e14) at = Math.round(at / 1000);
    if (at < 1e11) at *= 1000;
    if (at < 1.4e12 || at > Date.now() + 864e5) at = Number(BigInt(id) >> 32n) * 1000;
    if (at < 1.4e12) return false;
    if (num(5).length > 9) convs[conv] = Object.assign(convs[conv] || {}, { short: num(5), type: num(2) || '1' });
    const c = chats[conv] = chats[conv] || {};
    if (!c[id]) (conv.split(':').length > 3 ? conv.split(':').slice(2) : [by]).forEach(u => { (uids[u] = uids[u] || new Set()).add(conv); });
    c[id] = { id, by, at, body, kind: num(6), index: num(4) };
    return true;
  };
  const dig = (b, deep) => {
    if (deep > 9 || b.length < 8) return;
    let f; try { f = fields(b); } catch (e) { return; }
    if (found(f)) return;
    for (const k of Object.keys(f)) for (const v of f[k]) if (v instanceof Uint8Array && v.length > 8) dig(v, deep + 1);
  };
  const hear = (url, d) => { if (d instanceof ArrayBuffer) dig(new Uint8Array(d), 0); else if (d instanceof Uint8Array) dig(d, 0); else return; if (B.active) { clearTimeout(B.ttT); B.ttT = setTimeout(() => B.tick(false), 300); } };
  if (window.__booperTap) { const t = window.__booperTap; t.on = hear; t.q.splice(0).forEach(x => { try { hear(x[0], x[1]); } catch (e) {} }); }
  // ---- asking TikTok itself. The page's last own request serves as the pattern (device, version, token), so an
  // answer is what the page would have got; the page's own code signs the request on its way out.
  const vi = (n) => { n = BigInt(n); const o = []; do { const x = Number(n & 127n); n >>= 7n; o.push(n ? x | 128 : x); } while (n); return o; };
  const put = (n, v) => { if (typeof v === 'number' || typeof v === 'bigint') return vi(BigInt(n) << 3n).concat(vi(v)); const b = typeof v === 'string' ? new TextEncoder().encode(v) : v; return vi(BigInt(n) << 3n | 2n).concat(vi(b.length), Array.from(b)); };
  const pair = (n, k, v) => put(n, put(1, k).concat(put(2, v)));
  const ask = async (cmd, path, body) => {
    const t = window.__booperTap && window.__booperTap.sent; if (!t) throw new Error('no pattern');
    const f = fields(new Uint8Array(t.body)); let out = [];
    f[1] = [String(cmd)]; f[2] = [String(10000 + (B.ttSeq = (B.ttSeq || 0) + 1))]; f[8] = [new Uint8Array(put(cmd, body))];
    Object.keys(f).map(Number).sort((a, b) => a - b).forEach(n => f[n].forEach(v => { out = out.concat(put(n, typeof v === 'string' ? BigInt(v) : v)); }));
    const u = new URL(t.url, location.href); u.pathname = path;
    ['X-Bogus', 'X-Gnarly', '_signature', 'msToken'].forEach(k => u.searchParams.delete(k));
    const r = await fetch(u.href, { method: 'POST', credentials: 'include', headers: Object.assign({ 'content-type': 'application/x-protobuf', accept: 'application/x-protobuf' }, t.headers), body: new Uint8Array(out) });
    if (!r.ok) throw new Error('http ' + r.status);
    const a = fields(new Uint8Array(await r.arrayBuffer()));
    if (a[3] && a[3][0] !== '0') throw new Error('status ' + a[3][0]);
    const b = a[6] && fields(a[6][0]);
    return b && b[cmd] ? fields(b[cmd][0]) : {};
  };
  const past = async (conv, before) => {
    const c = convs[conv]; if (!c) return;
    // 1 = older than, 3 = from the newest
    const a = await ask(301, '/v1/message/get_by_conversation', [].concat(put(1, conv), put(2, BigInt(c.type)), put(3, BigInt(c.short)), put(4, before ? 1 : 3), put(5, BigInt(before || '0')), put(6, 50)));
    (a[1] || []).forEach(m => dig(m, 0));
    B.tick(false);
  };
  const uuid = () => 'xxxxxxxx-xxxx-4xxx-8xxx-xxxxxxxxxxxx'.replace(/x/g, () => Math.floor(Math.random() * 16).toString(16));
  const open = B.open, more = B.loadMore;
  // the page's own way first: it carries whatever TikTok asks of a sender today. Its message server is asked
  // directly only when the page would not send.
  B.A.send = async function (text) {
    const conv = B.active, c = convs[conv];
    let page = '';
    try { page = await B.A.typeSend(text); } catch (e) { page = String(e.message || e); }
    if (!page) return '';
    console.log('[booper] tiktok page send: ' + page);
    const fail = (why) => [page, B.ttWhy, why].filter(Boolean).join('; ');
    if (!c || B.active !== conv) return fail('');
    const mine = uuid();
    try {
      const a = await ask(100, '/v1/message/send', [].concat(put(1, conv), put(2, BigInt(c.type)), put(3, BigInt(c.short)), put(4, JSON.stringify({ aweType: 0, text })),
        pair(5, 's:mentioned_users', ''), pair(5, 's:client_message_id', mine), put(6, 7), put(7, c.ticket || 'deprecated'), put(8, mine)));
      const id = a[1] && a[1][0], bad = (a[3] && a[3][0] !== '0') || (a[5] && a[5][0] !== '0');
      if (!id || id === '0' || bad) throw new Error('refused ' + (a[6] ? str(a[6][0]) : ''));
      const my = me(); if (my) (chats[conv] = chats[conv] || {})[id] = { id, by: my, at: Date.now(), body: { text }, kind: '7', index: '' };
      // the text the box kept is out already
      const box = B.A.composer(); if (box && B.txt(box)) B.typeInto(box, '');
      B.tick(true);
      return '';
    } catch (e) {
      console.log('[booper] tiktok send ' + e.message);
      return fail('TikTok said: ' + e.message);
    }
  };
  B.open = (id) => { open(id); [1500, 6000].forEach(t => setTimeout(() => { if (B.active === id && Object.keys(chats[id] || {}).length < 20) past(id).catch(e => console.log('[booper] tiktok past ' + e.message)); }, t)); };
  B.loadMore = () => {
    const l = Object.values(chats[B.active || ''] || {}).filter(m => m.index).sort((a, b) => a.at - b.at);
    if (l.length) past(B.active, l[0].index).catch(() => more()); else more();
  };
  const me = () => {
    if (B.ttMe) return B.ttMe;
    try { const u = JSON.parse(document.getElementById('__UNIVERSAL_DATA_FOR_REHYDRATION__').textContent).__DEFAULT_SCOPE__['webapp.app-context'].user; if (u && u.uid) { try { localStorage.setItem('booperTtMe', String(u.uid)); } catch (e) {} return B.ttMe = String(u.uid); } } catch (e) {}
    // the one person who is in every conversation
    const n = Object.keys(chats).length, l = Object.keys(uids).filter(u => uids[u].size === n);
    if (n > 1 && l.length === 1) return l[0];
    try { return localStorage.getItem('booperTtMe') || ''; } catch (e) { return ''; }
  };
  // a chat of two is named after both: the other one's number is the address of the chat on the page
  const other = (id) => { const p = String(id).split(':'), my = me(); if (p.length !== 4 || !my || !p.slice(2).includes(my)) return ''; return p.slice(2).find(u => u !== my) || ''; };
  B.A.address = (id) => { const u = other(id); return 'https://www.tiktok.com/messages' + (u ? '?lang=en&u=' + u : ''); };
  // how far the page is with chat [id]
  B.A.standing = (id) => {
    if (!/^\/messages/.test(location.pathname)) return /login/.test(location.pathname) ? 'login' : 'away';
    if (B.A.findRow(id)) return 'ready';
    const u = other(id);
    if (u && new URLSearchParams(location.search).get('u') === u && B.A.composer() && (!B.ttAt || B.ttAt === id)) { B.ttAt = id; return 'ready'; }
    return B.A.rows().length ? 'list' : 'empty';
  };
  B.A.deliver = async (no, id, text) => {
    let why;
    try { if (B.active !== id) { B.active = id; try { sessionStorage.setItem('booperActive', id); } catch (e) {} } why = await B.A.send(text); } catch (e) { why = String((e && e.message) || e); }
    B.post('ttSent', { no, why: why || '' }); setTimeout(() => B.tick(true), 800);
  };
  const deepFind = (o, re, d) => { if (!o || d > 6) return ''; for (const k of Object.keys(o)) { const v = o[k]; if (re.test(k) && (typeof v === 'string' || typeof v === 'number') && String(v)) return String(v); if (v && typeof v === 'object') { const r = deepFind(v, re, d + 1); if (r) return r; } } return ''; };
  const pic = (o, d) => { if (!o || d > 7) return ''; if (typeof o === 'string') return /^https:\/\/.*(tiktokcdn|byteimg|ibyteimg|muscdn)/.test(o) ? o : ''; if (typeof o !== 'object') return ''; for (const k of Object.keys(o)) { const r = pic(o[k], d + 1); if (r) return r; } return ''; };
  const rows = B.A.chats;
  B.A.chats = () => {
    const l = rows.call(B.A), last = (id) => Math.max(0, ...Object.values(chats[id] || {}).map(m => m.at));
    const at = l.map(c => last(c.id));
    if (l.length && at.every(Boolean)) l.forEach((c, i) => { c.ts = at[i]; });
    return l;
  };
  const two = (n) => ('0' + n).slice(-2);
  B.A.messages = () => {
    const page = base.call(B.A), c = chats[B.active || ''], my = me();
    if (!c || !my) return page;
    const list = Object.values(c).sort((a, b) => a.at - b.at).map(m => {
      const j = m.body, d = new Date(m.at), vid = deepFind(j, /^(itemId|item_id|aweme_id|awemeId|video_id|videoId)$/, 0);
      const media = [], cover = pic(j, 0);
      if (/^\d{15,21}$/.test(vid)) media.push({ type: 'video', src: cover + '#v=https://www.tiktok.com/embed/v2/' + vid });
      else if (cover) media.push({ type: 'image', src: cover });
      const text = typeof j.text === 'string' ? j.text : media.length ? '' : (deepFind(j, /^(text|content_title|title|desc)$/, 0));
      return { id: m.id, out: m.by === my, text, sender: '', time: two(d.getHours()) + ':' + two(d.getMinutes()), date: two(d.getDate()) + '.' + two(d.getMonth() + 1) + '.' + d.getFullYear(), ts: m.at, media };
    }).filter(m => m.text || m.media.length);
    // the page may show more than was heard so far
    return list.length >= page.length ? list : page;
  };
})();
// Message requests sit behind their own entry of the list. Their rows are read now and then and shown as
// "name · Request"; writing back presses TikTok's own "Accept" first, as one has to on the page.
(function () {
  const KEY = 'booperTtReq';
  const saved = () => { try { return JSON.parse(sessionStorage.getItem(KEY)) || { at: 0, rows: [] }; } catch (e) { return { at: 0, rows: [] }; } };
  const keep = (v) => { try { sessionStorage.setItem(KEY, JSON.stringify(v)); } catch (e) {} };
  const pressable = (re) => B.$$('button, [role="button"], [data-e2e], p, span, div').find(e => e.children.length < 3 && re.test((e.textContent || '').trim()) && e.offsetParent !== null);
  const entry = () => pressable(/^(message requests?|mesaj istekleri|mesaj istekleri \(\d+\)|message requests? \(\d+\))$/i);
  const accept = () => pressable(/^(accept|kabul et|onayla)$/i);
  const press = (e) => B.fire(e.closest('button, [role="button"]') || e);
  let reading = false;
  const list = B.A.chats;
  B.A.chats = function () {
    const l = list.call(B.A), had = saved(), e = entry();
    if (e && !B.active && !reading && Date.now() - had.at > 10 * 60000) {
      reading = true;
      const before = new Set(l.map(c => c.id));
      press(e);
      setTimeout(() => {
        const rows = list.call(B.A).filter(c => !before.has(c.id)).map(c => Object.assign(c, { title: c.title + ' · Request' }));
        keep({ at: Date.now(), rows }); reading = false;
        // back to the ordinary list
        location.href = 'https://www.tiktok.com/messages';
      }, 3000);
      return l;
    }
    const known = new Set(l.map(c => c.id));
    return l.concat(had.rows.filter(c => !known.has(c.id)));
  };
  const open = B.A.open;
  B.A.open = function (id) {
    if (!B.A.findRow(id) && saved().rows.some(c => c.id === id)) {
      const e = entry(); if (e) { press(e); setTimeout(() => open.call(B.A, id), 1500); return; }
    }
    open.call(B.A, id);
  };
  const send = B.A.send;
  B.A.send = function (text) {
    B.ttWhy = '';
    const a = accept();
    if (!a) return send.call(B.A, text);
    press(a);
    const had = saved(); had.rows = had.rows.filter(c => c.id !== B.active); had.at = 0; keep(had);
    return new Promise(r => setTimeout(r, 1800)).then(() => send.call(B.A, text));
  };
})();
