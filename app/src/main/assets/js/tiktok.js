Object.assign(B.A, {
  // selectors taken from a real saved TikTok web /messages page (dm-new-* layout)
  rowSel: '[data-e2e="dm-new-conversation-item"]',
  loggedInSel: '[data-e2e="profile-icon"], [data-e2e="nav-profile"], [data-e2e="top-dm-icon"]',
  loginHint: 'Login required',
  rowTitle(el) { const n = el.querySelector('[data-e2e="dm-new-conversation-nickname"] span, [data-e2e="dm-new-conversation-nickname"]'); return n ? B.txt(n) : B.parseRow(el).title; },
  rowPreview(el) { const n = el.querySelector('[class*="SpanInfoExtract"]'); return n ? B.txt(n).replace(/\n/g, ' ') : ''; },
  rowId(el) { return el.getAttribute('data-conv-id') || (el.parentElement && el.parentElement.getAttribute('data-conversation-id')) || this.rowTitle(el); },
  rowUnread(el) { const u = el.querySelector('[class*="Badge" i], [class*="Unread" i], sup'); return u ? (parseInt(B.txt(u)) || 1) : 0; },
  open(id) { const r = this.findRow(id); if (r) B.fire(r); },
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
  // the box empties when a message has left: until it does, try the next way, and say so if none worked
  send(text) {
    const box = () => this.composer();
    const left = () => { const c = box(); return !!c && !B.txt(c).includes(text.slice(0, 40).trim()); };
    const c = box(); if (!c) { B.post('sendFailed', {}); return; }
    B.typeInto(c, text);
    setTimeout(() => {
      // the editor did not take the typed text: let the phone's own text input write it
      if (left()) { c.focus(); B.post('typeText', { text }); }
      setTimeout(() => {
        const b = document.querySelector('[data-e2e="message-send"], [data-e2e="chat-send"], [data-e2e="dm-new-send-button"], [data-e2e="message-input-area"] [aria-label*="Send" i], [data-e2e="message-input-area"] [data-e2e*="send" i]');
        if (b) B.fire(b.closest('button,[role="button"]') || b); else B.enter(c);
        setTimeout(() => {
          if (left()) return;
          c.focus(); B.post('pressEnter', {});
          setTimeout(() => { if (!left()) B.post('sendFailed', {}); }, 1200);
        }, 900);
      }, 600);
    }, 250);
  }
});
// TikTok often lands on the For You feed after login: jump to the DM inbox so chats load.
(function () {
  const base = B.A.chats;
  B.A.chats = function () {
    const list = base.call(B.A);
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
  const talk = /^\d+:\d+:\d+:\d+$/;
  const found = (f) => {
    // a message names its conversation, holds its content as JSON, and one of the two people as its sender
    let conv = '', body = null; const nums = [];
    for (const k of Object.keys(f)) for (const v of f[k]) {
      if (typeof v === 'string') { nums.push([Number(k), v]); continue; }
      const s = v.length < 200000 ? str(v) : '';
      if (!conv && talk.test(s)) conv = s;
      else if (s[0] === '{' && s[s.length - 1] === '}') { try { const j = JSON.parse(s); if (!body || JSON.stringify(j).length > JSON.stringify(body).length) body = j; } catch (e) {} }
    }
    if (!conv || !body) return false;
    const ids = conv.split(':').slice(2), by = nums.find(x => ids.includes(x[1]));
    if (!by) return false;
    const id = (nums.find(x => x[0] === 3 && x[1].length > 14) || nums.find(x => x[1].length > 17 && !ids.includes(x[1])) || [])[1];
    // a message number starts with the second it was made in
    let at = 0;
    for (const x of nums) { const n = Number(x[1]); for (const d of [1, 1000]) { const ms = n / d; if (ms > 1.5e12 && ms < Date.now() + 864e5) at = at || Math.round(ms); } }
    if (!at && id) at = Number(BigInt(id) >> 32n) * 1000;
    if (!id || at < 1.4e12) return false;
    const c = chats[conv] = chats[conv] || {};
    if (!c[id]) { c[id] = { id, by: by[1], at, body }; ids.forEach(u => { (uids[u] = uids[u] || new Set()).add(conv); }); }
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
  const me = () => {
    if (B.ttMe) return B.ttMe;
    try { const u = JSON.parse(document.getElementById('__UNIVERSAL_DATA_FOR_REHYDRATION__').textContent).__DEFAULT_SCOPE__['webapp.app-context'].user; if (u && u.uid) return B.ttMe = String(u.uid); } catch (e) {}
    // the one person who is in every conversation
    const n = Object.keys(chats).length, l = Object.keys(uids).filter(u => uids[u].size === n);
    return n > 1 && l.length === 1 ? l[0] : '';
  };
  const deepFind = (o, re, d) => { if (!o || d > 6) return ''; for (const k of Object.keys(o)) { const v = o[k]; if (re.test(k) && (typeof v === 'string' || typeof v === 'number') && String(v)) return String(v); if (v && typeof v === 'object') { const r = deepFind(v, re, d + 1); if (r) return r; } } return ''; };
  const pic = (o, d) => { if (!o || d > 7) return ''; if (typeof o === 'string') return /^https:\/\/.*(tiktokcdn|byteimg|ibyteimg|muscdn)/.test(o) ? o : ''; if (typeof o !== 'object') return ''; for (const k of Object.keys(o)) { const r = pic(o[k], d + 1); if (r) return r; } return ''; };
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
