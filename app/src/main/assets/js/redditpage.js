// Reads Reddit's own web pages into the shape its listings have. Runs in a page of www.reddit.com; whatever that page would not show is not there.
window.__booperReddit = window.__booperReddit || (function () {
  const at = (e, n) => (e && e.getAttribute(n)) || '';
  const num = (v) => parseInt(v, 10) || 0;
  const secs = (v) => Math.floor((Date.parse((v || '').replace(/\+0000$/, 'Z')) || 0) / 1000);
  const best = (img) => {
    const set = at(img, 'srcset') || at(img, 'data-lazy-srcset');
    let top = '', w = 0;
    for (const p of set.split(/,\s+/)) { const [u, s] = p.trim().split(/\s+/); if (u && num(s) >= w) { w = num(s); top = u; } }
    return top || at(img, 'src') || at(img, 'data-lazy-src');
  };
  const words = (e) => {
    if (!e) return '';
    const c = e.cloneNode(true);
    c.querySelectorAll('script,style,faceplate-screen-reader-content,button,svg').forEach((x) => x.remove());
    c.querySelectorAll('br').forEach((x) => x.replaceWith('\n'));
    c.querySelectorAll('li').forEach((x) => x.prepend('• '));
    c.querySelectorAll('a[href]').forEach((x) => { const h = at(x, 'href'); if (/^https?:/.test(h) && x.textContent.trim() !== h && x.textContent.trim()) x.textContent = '[' + x.textContent.trim() + '](' + h + ')'; });
    c.querySelectorAll('p,li,blockquote,h1,h2,h3,h4,pre').forEach((x) => x.append('\n\n'));
    return c.textContent.replace(/[ \t]*\n[ \t]*/g, '\n').replace(/[ \t]{2,}/g, ' ').replace(/\n{3,}/g, '\n\n').trim();
  };
  // a flair in words and little pictures; its exact name stands in its link
  const flairOf = (f) => {
    if (!f) return { link_flair_text: '' };
    const parts = [];
    const walk = (e) => e.childNodes.forEach((n) => {
      if (n.nodeType === 3) { const t = n.textContent.replace(/\s+/g, ' '); if (t.trim()) parts.push({ e: 'text', t: t.trim() }); return; }
      if (n.nodeType !== 1 || /^(script|style|svg|faceplate-screen-reader-content)$/i.test(n.tagName)) return;
      const u = /^(img|faceplate-img)$/i.test(n.tagName) ? at(n, 'src') || at(n, 'data-src') || at(n, 'data-lazy-src') : '';
      if (/^https/.test(u)) parts.push({ e: 'emoji', a: at(n, 'alt'), u }); else walk(n);
    });
    walk(f);
    let name = '';
    const a = f.querySelector('a[href*="flair_name"]');
    if (a) { try { name = ((decodeURIComponent(at(a, 'href').replace(/\+/g, ' ')).match(/flair_name:"([^"]*)"/)) || [])[1] || ''; } catch (e) { name = ''; } }
    const codes = name.match(/:(?=[\w-]*[A-Za-z])[\w-]+:/g) || [], pics = parts.filter((x) => x.e === 'emoji');
    pics.forEach((x, i) => {
      if (codes.length === pics.length) x.a = codes[i];
      else if (!/^:[\w-]*[A-Za-z][\w-]*:$/.test(x.a)) x.a = ':' + (x.u.split('?')[0].split('/').pop().replace(/[^\w-]/g, '') || 'pic') + 'x:';
    });
    const tint = [f, ...f.querySelectorAll('*')].map((x) => ((x.getAttribute('style') || '').match(/background(?:-color)?:\s*(#[0-9a-f]{6})/i) || [])[1]).find(Boolean) || '';
    return { link_flair_background_color: tint, link_flair_text: name.trim() || parts.map((x) => x.t || x.a).join(' '), link_flair_richtext: parts };
  };
  const post = (p) => {
    const type = at(p, 'post-type'), href = at(p, 'content-href'), link = at(p, 'permalink');
    const d = {
      name: at(p, 'id'), subreddit: at(p, 'subreddit-prefixed-name').replace(/^r\//, '') || at(p, 'subreddit-name'), title: at(p, 'post-title'), author: at(p, 'author'),
      score: num(at(p, 'score')), num_comments: num(at(p, 'comment-count')), created_utc: secs(at(p, 'created-timestamp')), permalink: link, url: href,
      over_18: p.hasAttribute('nsfw'), spoiler: p.hasAttribute('spoiler'), is_self: type === 'text', selftext: words(p.querySelector('[slot="text-body"] .md, [slot="text-body"]')),
    };
    const flair = p.querySelector('shreddit-post-flair');
    Object.assign(d, flairOf(flair));
    const icon = [...p.querySelectorAll('[slot="credit-bar"] img')].map((i) => at(i, 'src')).find((u) => /communityIcon|styles\.redditmedia/.test(u));
    if (icon) d.sr_detail = { community_icon: icon };
    if (type === 'gallery') {
      const had = {}, items = [], meta = {};
      p.querySelectorAll('gallery-carousel li img').forEach((i) => {
        const u = best(i), k = ((u.split('?')[0].match(/([a-z0-9]{8,})\.\w+$/i)) || [])[1] || u;
        if (!u || had[k] || !/redd\.it/.test(u)) return;
        had[k] = 1; const id = 'm' + items.length; items.push({ media_id: id }); meta[id] = { s: { u: u, x: num(at(i, 'width')), y: num(at(i, 'height')) } };
      });
      if (items.length) { d.gallery_data = { items: items }; d.media_metadata = meta; }
    } else {
      const v = p.querySelector('shreddit-player-2, shreddit-player');
      let shot = null;
      if (v) {
        let u = '', w = 0, h = 0;
        try { for (const m of JSON.parse(at(v, 'packaged-media-json')).playbackMp4s.permutations) if (m.source.dimensions.height >= h) { h = m.source.dimensions.height; w = m.source.dimensions.width; u = m.source.url; } } catch (e) { /* without a ready file the stream is taken */ }
        u = u || at(v, 'src');
        if (u) d.media = { reddit_video: { fallback_url: u, width: w, height: h } };
        shot = at(v, 'poster');
      }
      const img = [...p.querySelectorAll('[slot="post-media-container"] img, [slot="thumbnail"] img')].find((i) => /redd\.it|redditmedia/.test(best(i)));
      const src = shot || (img ? best(img) : '');
      if (src) d.preview = { images: [{ source: { url: src, width: num(at(img, 'width')), height: num(at(img, 'height')) } }] };
    }
    return { kind: 't3', data: d };
  };
  // the search page is built differently
  const found = (u) => {
    let c = null;
    for (const t of u.querySelectorAll('[data-faceplate-tracking-context]')) { try { const o = JSON.parse(at(t, 'data-faceplate-tracking-context')); if (o.post && o.post.id) { c = o; break; } } catch (e) { /* another one */ } }
    const a = u.querySelector('a[data-testid="post-title"], a[href*="/comments/"]');
    if (!c || !a) return null;
    const n = [...u.querySelectorAll('faceplate-number')].map((x) => num(at(x, 'number')));
    const img = [...u.querySelectorAll('img')].find((i) => /preview\.redd\.it|i\.redd\.it|external-preview/.test(best(i)));
    const link = new URL(at(a, 'href'), location.origin).pathname;
    const d = { name: c.post.id, subreddit: (c.subreddit || {}).name || link.split('/')[2], title: c.post.title, author: (c.profile || {}).name || '', score: n[0] || 0, num_comments: n[1] || 0,
      created_utc: secs(at(u.querySelector('faceplate-timeago'), 'ts')), permalink: link, url: 'https://www.reddit.com' + link, over_18: !!c.post.nsfw, spoiler: !!c.post.spoiler, is_self: true, selftext: '' };
    if (img) { d.is_self = false; d.preview = { images: [{ source: { url: best(img), width: 0, height: 0 } }] }; }
    return { kind: 't3', data: d };
  };
  const list = (doc) => {
    const had = {};
    let l = [...doc.querySelectorAll('shreddit-post')].map(post);
    if (!l.length) l = [...doc.querySelectorAll('[data-testid="search-post-with-content-preview"], [data-testid="search-post-unit"]')].map(found);
    l = l.filter((x) => x && x.data.name && !had[x.data.name] && (had[x.data.name] = 1));
    const more = [...doc.querySelectorAll('faceplate-partial[src]')].map((x) => at(x, 'src')).find((s) => /[?&](after|cursor)=[^&]/.test(s) && !/comment/.test(s));
    return { data: { children: l, after: l.length && more ? more : null } };
  };
  const talk = (doc) => {
    const by = {}, top = [];
    doc.querySelectorAll('shreddit-comment').forEach((c) => {
      const own = [...c.children].find((x) => at(x, 'slot') === 'comment') || c.querySelector('[slot="comment"]');
      const d = { name: at(c, 'thingid'), id: at(c, 'thingid').replace(/^t1_/, ''), author: at(c, 'author'), score: num(at(c, 'score')), created_utc: secs(at(c, 'created')), body: words(own), permalink: at(c, 'permalink'), depth: num(at(c, 'depth')), replies: '' };
      if (!d.name || by[d.name]) return;
      by[d.name] = d;
      const up = by[at(c, 'parentid')] || (c.parentElement && by[at(c.parentElement.closest('shreddit-comment'), 'thingid')]);
      const x = { kind: 't1', data: d };
      if (up) { if (!up.replies) up.replies = { data: { children: [] } }; up.replies.data.children.push(x); } else top.push(x);
    });
    return [list(doc), { data: { children: top, after: null } }];
  };
  // parts of a page may arrive as templates that its scripts put in place later
  const read = (html) => {
    const doc = new DOMParser().parseFromString(html, 'text/html');
    for (let k = 0, t; k < 500 && (t = doc.querySelector('template')); k++) t.replaceWith(t.content);
    return doc;
  };
  // four at a time at most, as a page itself would do
  let busy = 0; const line = [];
  const get = async (path) => {
    if (busy >= 4) await new Promise((go) => line.push(go)); else busy++;
    try {
      const r = await fetch(path, { credentials: 'include' });
      if (!r.ok) throw new Error('E' + r.status);
      return read(await r.text());
    } finally { if (line.length) line.shift()(); else busy--; }
  };
  // a page begins with a few posts and brings the rest as one scrolls
  const some = async (path) => {
    const a = list(await get(path));
    if (a.data.children.length < 10 && a.data.after) try {
      const b = list(await get(a.data.after)), had = a.data.children.map((x) => x.data.name);
      a.data.children.push(...b.data.children.filter((x) => !had.includes(x.data.name))); a.data.after = b.data.after;
    } catch (e) { /* the first ones are enough */ }
    return a;
  };
  // several subreddits are asked one by one and taken in turns
  const many = async (paths) => {
    const got = await Promise.all(paths.map((p) => some(p).catch((e) => e)));
    const l = got.filter((x) => x.data);
    if (!l.length) throw got[0];
    const out = []; for (let k = 0; l.some((x) => x.data.children[k]); k++) l.forEach((x) => { if (x.data.children[k]) out.push(x.data.children[k]); });
    const next = l.map((x) => x.data.after).filter(Boolean);
    return { data: { children: out, after: next.length ? next.join('\n') : null } };
  };
  const out = {};
  return {
    ask(key, path, what) {
      (what === 'talk' ? get(path).then(talk) : many(path.split('\n'))).then((v) => { out[key] = JSON.stringify(v); }, (e) => { out[key] = /^E\d+$/.test(e.message) ? e.message : 'E0'; });
      return 1;
    },
    take(key) { const v = out[key]; if (v === undefined) return ''; delete out[key]; return v; },
    // what stands on this page itself
    here() { const v = list(document); return v.data.children.length ? JSON.stringify(v) : ''; },
  };
})();
