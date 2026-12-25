// Reads a forum page (XenForo, phpBB, vBulletin, R10, Discourse, DonanımHaber) into plain data for Booper's own forum screen.
// A post is a list of blocks in the order of the page: t text, h heading, q quote, c code, i picture, v video, s spoiler, l file or link, u link card.
(function () {
  const all = (s, r) => [].slice.call((r || document).querySelectorAll(s));
  const one = (s, r) => (r || document).querySelector(s);
  const tidy = s => (s || '').replace(/[\u200b\u200c\ufeff]/g, '').replace(/\s+/g, ' ').trim();
  const clean = e => {
    if (!e) return '';
    // words meant for screen readers and names of drawings are not part of a text
    if (e.querySelector('svg, .u-srOnly, script, style')) { e = e.cloneNode(true); [].forEach.call(e.querySelectorAll('svg, .u-srOnly, script, style'), x => x.remove()); }
    return tidy(e.textContent);
  };
  const whole = s => { try { return s && !/^(data|blob|javascript|about):/i.test(s) ? new URL(s, location.href).href : ''; } catch (e) { return ''; } };
  const picture = i => i ? whole(['data-src', 'data-url', 'data-orig', 'data-original', 'data-lazy-src', 'src'].map(k => i.getAttribute(k)).find(s => s && s.indexOf('data:') !== 0 && !/\/(blank|spacer|clear)\.(png|gif)/.test(s)) || (i.getAttribute('srcset') || '').split(' ')[0]) : '';
  const seen = new Set();
  const link = (a, extra) => {
    if (!a || !a.href || !/^https?:/.test(a.href)) return null;
    const t = clean(a), u = a.href.split('#')[0];
    if (!t || seen.has(u)) return null;
    seen.add(u);
    return Object.assign({ t: t, u: u }, extra || {});
  };
  // links of the site's own menus, side bars and footers are not the page's content
  const menu = 'nav, header, footer, .p-nav, .p-header, .p-footer, .p-body-sidebar, .p-body-sideNav, .offCanvasMenu, .menu, [role=menu]';
  const list = (s, more) => all(s).filter(a => !a.closest(menu)).map(a => link(a, more ? more(a) : null)).filter(Boolean);
  const kids = (l) => l.map(a => ({ t: clean(a), u: whole(a.getAttribute('href')) })).filter(x => x.t && x.u).filter((x, i, m) => m.findIndex(y => y.u === x.u) === i).slice(0, 40);

  const skip = 'script,style,noscript,button,input,select,textarea,svg,.bbCodeBlock-expandLink,.js-unfurl-favicon,.block-rowMessage,.hoverLink,.u-anchorTarget,.js-selectToQuoteEnd,.message-lastEdit,.u-srOnly';
  const quotes = 'blockquote,.quotebox,.bbCodeBlock--quote,aside.quote';
  const block = /^(P|DIV|SECTION|ARTICLE|UL|OL|DL|DD|DT|TR|TBODY|HR|FIGURE|CENTER|DETAILS|SUMMARY)$/;
  const youtube = s => (/(?:youtube(?:-nocookie)?\.com\/(?:embed\/|watch\?v=|shorts\/)|youtu\.be\/)([\w-]{11})/.exec(s || '') || [])[1];
  function blocks(root, deep) {
    const out = [];
    let line = '';
    const flush = k => { const t = tidy(line); line = ''; if (/[^\s*~\u2022]/.test(t)) out.push({ k: k || 't', v: t }); };
    const put = b => { flush(); out.push(b); };
    const film = (id) => put({ k: 'v', u: 'https://www.youtube.com/watch?v=' + id, p: 'https://i.ytimg.com/vi/' + id + '/hqdefault.jpg' });
    const mark = (t, c) => {
      const m = /^(\s*)([\s\S]*?)(\s*)$/.exec(t);
      if (!m[2]) return t;
      let x = m[2];
      if (c.s) x = '~~' + x + '~~';
      if (c.i) x = '*' + x + '*';
      if (c.b) x = '**' + x + '**';
      return m[1] + x + m[3];
    };
    // addresses that stand in a quote or a code box as bare words or behind "here": each gets a row of its own to tap
    const linked = (n, t) => {
      const l = all('a[href]', n).map(a => whole(a.getAttribute('href'))).concat((t || '').match(/https?:\/\/[^\s"'<>\])]+/g) || []);
      l.filter((u, i) => u && /^https?:/.test(u) && l.indexOf(u) === i && u.split('#')[0] !== location.href.split('#')[0]).slice(0, 30)
        .forEach(u => out.push({ k: 'l', v: u, u: u }));
    };
    const inside = (n, c) => [].forEach.call(n.childNodes, x => walk(x, c));
    function walk(n, c) {
      if (n.nodeType === 3) { const t = n.nodeValue.replace(/\s+/g, ' '); if (t) line += mark(t, c); return; }
      if (n.nodeType !== 1) return;
      const tag = n.tagName.toUpperCase();
      const site = n.getAttribute('data-media-site-id');
      if (site) {
        const key = n.getAttribute('data-media-key') || '';
        if (site === 'youtube' && key) return film(key.split(/[:?&]/)[0]);
        const f = one('iframe', n); const u = f && whole(f.getAttribute('src') || f.getAttribute('data-src'));
        return put({ k: 'l', v: site, u: u || location.href });
      }
      if (tag === 'IFRAME') {
        const u = whole(n.getAttribute('src') || n.getAttribute('data-src')), y = youtube(u);
        if (y) film(y); else if (u) put({ k: 'l', v: new URL(u).hostname.replace(/^www\./, ''), u: u });
        return;
      }
      if (tag === 'VIDEO') {
        const s = n.getAttribute('src') || (one('source', n) || n).getAttribute('src');
        if (whole(s)) put({ k: 'v', u: whole(s), p: whole(n.getAttribute('poster')) });
        return;
      }
      if (n.matches(skip) || n.style.display === 'none') return;
      if (tag === 'BR') return flush();
      if (tag === 'IMG') {
        const src = picture(n), what = (n.className || '') + ' ' + (n.getAttribute('src') || '');
        if (/smil|emoji|reaction/i.test(what)) { line += ' ' + (n.getAttribute('alt') || '') + ' '; return; }
        if (!src || /avatar|loader|spacer|favicon/i.test(what)) return;
        // a small picture inside a link to the large one
        const a = n.closest('a'), big = a && root.contains(a) && /\.(jpe?g|png|webp|gif)(\?|$)|attachments?\/|\/eklenti\//i.test(a.href) ? a.href : src;
        return put({ k: 'i', u: src, f: big });
      }
      if (n.matches('.bbCodeBlock--unfurl')) {
        const a = one('.contentRow-header a, a', n);
        return put({ k: 'u', v: clean(a), s: clean(one('.contentRow-snippet', n)).slice(0, 200), u: n.getAttribute('data-url') || (a && a.href) || '', p: picture(one('.contentRow-figure img', n)) });
      }
      if (n.matches(quotes)) {
        const q = n.cloneNode(true), by = one('.bbCodeBlock-title, cite, .title, .quote-controls + *', q);
        const who = clean(by).replace(/(' Alıntı:| dedi:| said:|:)$/, '').slice(0, 60);
        if (by) by.remove();
        all(skip, q).forEach(e => e.remove());
        all('br', q).forEach(e => e.replaceWith('\n'));
        all('p,div,li', q).forEach(e => e.append('\n'));
        const t = (q.textContent || '').split('\n').map(tidy).filter(Boolean).join('\n').slice(0, 1200);
        if (t || who) put({ k: 'q', by: who, v: t });
        linked(q, t);
        return;
      }
      if (tag === 'PRE' || n.matches('.bbCodeBlock--code')) { const p = one('code, pre', n) || n, t = (p.textContent || '').replace(/\s+$/, '').slice(0, 6000); put({ k: 'c', v: t }); linked(p, t); return; }
      if (n.matches('.bbCodeSpoiler, .spoiler, details') && (deep || 0) < 3) {
        const c2 = one('.bbCodeSpoiler-content, .spoiler-content', n) || n;
        const b = blocks(c2, (deep || 0) + 1);
        if (b.length) put({ k: 's', v: clean(one('.bbCodeSpoiler-button-title, summary', n)), b: b });
        return;
      }
      if (/^H[1-6]$/.test(tag)) { flush(); inside(n, {}); return flush('h'); }
      if (tag === 'LI') { flush(); line = (n.parentNode.tagName === 'OL' ? ([].indexOf.call(n.parentNode.children, n) + 1) + '. ' : '\u2022 '); inside(n, c); return flush(); }
      if (tag === 'TABLE') {
        const rows = all('tr', n).filter(r => r.closest('table') === n);
        if (rows.length && rows.some(r => r.children.length > 1)) {
          flush();
          rows.forEach(r => { line = [].map.call(r.children, clean).filter(Boolean).join('  |  '); flush(); });
          return;
        }
      }
      if (tag === 'A') {
        const t = clean(n), u = whole(n.getAttribute('href'));
        const y = youtube(u);
        if (one('img', n) || !u) { if (one('img', n) || t) inside(n, c); return; }
        if (!t) return;
        if (y && /^https?:|youtu/.test(t)) return film(y);
        line += /^(https?:|www\.)/.test(t) ? ' ' + u + ' ' : mark('[' + t.replace(/[\[\]]/g, '') + '](' + u.replace(/\(/g, '%28').replace(/\)/g, '%29') + ')', c);
        return;
      }
      const c2 = { b: c.b || tag === 'B' || tag === 'STRONG', i: c.i || tag === 'I' || tag === 'EM', s: c.s || tag === 'S' || tag === 'STRIKE' || tag === 'DEL' };
      if (block.test(tag)) { flush(); inside(n, c2); return flush(); }
      inside(n, c2);
    }
    inside(root, {});
    flush();
    // the same picture twice in a row is one picture
    return out.filter((b, i) => !(b.k === 'i' && i && out[i - 1].k === 'i' && out[i - 1].u === b.u)).slice(0, 400);
  }
  const post = (o, body) => { const b = (body ? blocks(body) : []).concat(o.more || []); delete o.more; return b.length ? Object.assign(o, { b: b }) : null; };
  const outer = l => l.filter((m, i) => !l.some(o => o !== m && o.contains(m)));

  const out = { title: clean(one('h1')) || document.title, kind: '', cats: [], threads: [], posts: [], facts: [], buttons: [], next: '', prev: '', at: '', icon: '', check: false };
  const icon = one('link[rel~="apple-touch-icon"]') || one('link[rel~="icon"][sizes="192x192"]') || one('link[rel~="icon"]');
  out.icon = icon ? whole(icon.getAttribute('href')) : '';
  // a browser check; a sign-in form that carries one of its own is not meant
  out.check = !!one('#challenge-running,#challenge-form,#challenge-stage,#cf-chl-widget') || /^(just a moment|attention required|bir dakika)/i.test(document.title) ||
    (!!one('.cf-turnstile') && clean(document.body).length < 600);
  if (out.check) return JSON.stringify(out);
  // the prefix of a topic ("Çözüldü") is a label, not a part of its name
  const head = one('h1');
  if (head) { const h = head.cloneNode(true), l = all('.label, .prefix', h); if (l.length) { out.label = l.map(clean).filter(Boolean).join(' \u00b7 '); l.forEach(e => e.remove()); out.title = clean(h) || out.title; } }
  const host = location.hostname;
  // results of a web search over one forum: only the links that lead into it
  const over = /[?&]q=site(?::|%3A)([\w.-]+)/i.exec(location.search);
  if (over && /(^|\.)(google|duckduckgo|bing)\./.test(host)) {
    out.kind = 'web'; out.title = document.title;
    const far = a => { const h = a.getAttribute('href') || '', m = /[?&](?:uddg|q|url)=(https?[^&]+)/.exec(h); let u = m ? decodeURIComponent(m[1]) : a.href;
      const b = /bing\.com\/ck\/.*[?&]u=a1([\w-]+)/.exec(a.href); if (b) try { u = atob(b[1].replace(/-/g, '+').replace(/_/g, '/')); } catch (e) {} return u; };
    all('a[href]').forEach(a => {
      const u = far(a).split('#')[0]; let at; try { at = new URL(u); } catch (e) { return; }
      const t = clean(one('h3, [role=heading]', a)) || clean(a);
      if (at.hostname.replace(/^www\./, '') !== over[1].replace(/^www\./, '') || at.pathname.length < 2 || t.length < 6 || /^(https?:|www\.)|\u203a/.test(t) || seen.has(u)) return;
      const r = a.closest('.result, .b_algo, .g, [data-hveid]');
      seen.add(u); out.threads.push({ t: t, u: u, d: clean(r && one('.result__snippet, .b_caption p, .VwiC3b', r)).slice(0, 160) });
    });
    return JSON.stringify(out);
  }
  // a tab of the page that is filled when it is pressed
  const tab = /^#tab-\w+$/.test(location.hash) ? one(location.hash) : null;
  if (tab) {
    const press = one('a[href="' + location.hash + '"]');
    if (press && !tab.dataset.booper) { tab.dataset.booper = '1'; press.click(); }
    out.kind = 'vb'; out.title = clean(press) || out.title; out.next = out.prev = out.at = '';
    all('li.thread', tab).forEach(r => {
      const a = one('.title a', r), c = all('ol > li', r), n = c[1] ? all('[data-original-title], [title]', c[1]).map(clean).filter(Boolean) : [];
      const x = link(a, { n: n[0] || '', v: n[1] || '', s: clean(c[2]), g: clean(c[3]) }); if (x) out.threads.push(x);
    });
    return JSON.stringify(out);
  }
  const go = s => { const a = one(s); return a && a.href ? a.href : ''; };
  const now = one('.pageNav-page--current, .pagination li.active, .pagination .active, .pagination strong');
  const beside = d => { const s = now && now.closest('li') && now.closest('li')[d]; const a = s && one('a[href]', s); return a && /\d/.test(clean(a)) ? a.href : ''; };
  out.next = go('link[rel=next]') || go('a.pageNav-jump--next') || go('a[rel=next]') || go('li.next a') || go('li.arrow.next a') || beside('nextElementSibling');
  out.prev = go('link[rel=prev]') || go('a.pageNav-jump--prev') || go('a[rel=prev]') || go('li.previous a') || go('li.arrow.previous a') || beside('previousElementSibling');
  const last = Math.max.apply(null, [0].concat(all('.pageNav-page a, .pagination a').map(a => +clean(a).replace(/[.,]/g, '') || 0)));
  if (now && +clean(now)) out.at = clean(now) + ' / ' + Math.max(last, +clean(now));

  const template = document.documentElement.getAttribute('data-template') || '';
  if (/donanimhaber\.com$/.test(host)) {
    out.kind = 'dh';
    const names = all('.nick-tut a.profil-link, .nick-tut a:first-child'), times = all('.tarih-span time');
    const faces = all('.kl-avatar img, .avatar img, img.avatar');
    const bodies = all('section.icerik[id$=messagedetail]');
    out.posts = bodies.map((b, i) => post({ by: clean(names[i]), at: clean(times[i]), pic: faces.length === bodies.length ? picture(faces[i]) : '' }, one('table td', b) || b)).filter(Boolean);
    const sheet = one('article[data-next]');
    if (sheet) { out.next = out.next || whole(sheet.getAttribute('data-next')); out.prev = out.prev || whole(sheet.getAttribute('data-prev')); }
    if (!out.posts.length) {
      // a board says nothing of its next page, but takes its number
      if (/--f\d+$/.test(location.pathname)) {
        const n = +(new URLSearchParams(location.search).get('sayfa')) || 1, to = k => location.origin + location.pathname + (k > 1 ? '?sayfa=' + k : '');
        out.next = to(n + 1); if (n > 1) out.prev = to(n - 1); out.at = String(n);
      }
      const board = /--f\d+(\?|$)/, topic = /--\d{6,}(-\d+)?$/;
      const last = r => clean(one('.son-mesaj', r));
      if (/search\./.test(host)) {
        // what the forum's own search found, the newest first
        out.title = (one('input[name=q]') || {}).value || out.title;
        all('.results .snippet').forEach(r => { const w = one('.time .tooltip', r); const x = link(one('.title a', r), { s: tidy((w && w.firstChild && w.firstChild.nodeValue) || '').replace(/^\d{3,} y\u0131l \u00f6nce$/, ''), g: clean(one('.path a', r)), d: clean(one('.text', r)).slice(0, 180), n: '' }); if (x) out.threads.push(x); });
      } else {
        // the tree of boards as the front page has it
        all('.forum').forEach(f => {
          const g = clean(one('.baslik-tut', f)); if (!g) return;
          let l = all('ul.konular > li', f); if (!l.length && f.nextElementSibling) l = all('li', f.nextElementSibling);
          l.forEach(r => { const a = one('h3 a', r); if (a && board.test(a.href)) { const x = link(a, { g: g, s: last(r), c: kids(all(':scope > ul a[href*="--f"]', r)) }); if (x) out.cats.push(x); } });
        });
        all('.ust-konular a').forEach(a => { const x = link(a, { pin: true }); if (x && topic.test(x.u)) { x.t = x.t.replace(/^Sponsorlu: /, ''); out.threads.push(x); } });
        // the most talked about: the number of answers stands behind the name
        all('.forum dl dt').forEach(r => {
          const a = one('a[href]', r); if (!a || !topic.test(a.href)) return;
          const m = /^(.*?)\s*\((\d+) cevap\)$/.exec(clean(a)), by = all(':scope > div a', r).map(clean).filter(Boolean);
          const x = link(a, { s: by.join(', '), g: clean(one('span', r)).replace(/^Forum:\s*/, '') }); if (x) { if (m) { x.t = m[1]; x.n = m[2]; } out.threads.push(x); }
        });
        // on the front page only the boards are taken: its lists of topics have pages of their own
        if (!out.cats.length || location.pathname.length > 1) all('ul.konular li h3 a, a.konu-adi').forEach(a => {
          if (!topic.test(a.href) && !board.test(a.href)) return; const r = a.closest('li') || a.parentNode;
          const x = link(a, { s: last(r), d: clean(one('.comment span', r)).slice(0, 180), n: (/(\d[\d.]*)\s*cevap/i.exec(clean(r)) || [])[1] || '' }); if (!x) return;
          if (board.test(x.u)) { if (location.pathname.length > 1) { x.g = ''; out.cats.push(x); } } else out.threads.push(x);
        });
      }
    }
  } else if (one('html#XF, html[data-template], .p-pageWrapper')) {
    out.kind = 'xf';
    const files = m => all('.message-attachments .file, .attachmentList .file', m).map(f => {
      const a = one('a[href]', f), i = one('img', f);
      return i && a ? { k: 'i', u: picture(i), f: a.href } : a ? { k: 'l', v: clean(one('.file-name', f)) || clean(a), s: clean(one('.file-meta', f)), u: a.href } : null;
    }).filter(b => b && b.u);
    // a thread can begin with an "article" post, and some themes leave the usual class out
    if (!/^xfrm_/.test(template)) out.posts = outer(all('article.message, .message--post, .message--article, .message--articlePreview'))
      .map(m => post({
        by: clean(one('.message-name, .message-userDetails a, .username', m)), at: clean(one('.message-attribution-main time, time.u-dt, time', m)),
        pic: picture(one('.message-avatar .avatar img, .avatar img', m)), role: clean(one('.message-userTitle, .userTitle', m)),
        no: clean(all('.message-attribution-opposite a', m).filter(a => /^\s*#[\d.,]+\s*$/.test(a.textContent))[0]),
        likes: clean(one('.reactionsBar-link', m)), best: m.matches('.message--solution, .is-solution') || !!one('.message-cell--vote.is-solution, .is-solution', m),
        u: (one('.message-attribution-main a[href*="post-"]', m) || {}).href || '', more: files(m)
      }, one('.message-body .bbWrapper, .message-userContent .bbWrapper, .bbWrapper', m))).filter(Boolean);
    const topic = /^thread_view/.test(template) || /\/threads\//.test(location.pathname + location.search);
    if (!out.posts.length && topic) out.posts = all('.p-body-content .bbWrapper').slice(0, 30).map(b => post({}, b)).filter(Boolean);
    if (/^xfrm_resource/.test(template)) {
      // a download: what it is, its facts and its buttons
      const by = one('.resourceSidebarGroup .username');
      out.posts = outer(all('.resourceBody-main .bbWrapper, .message .bbWrapper, .js-resourceBody .bbWrapper')).map((b, i) => {
        const m = b.closest('.message');
        return post(m ? { by: clean(one('.message-name, .username, .contentRow-title', m)), at: clean(one('time', m)), pic: picture(one('.avatar img', m)) } : { by: clean(by), at: '', pic: picture(one('.p-title img, .p-body-header img')) }, b);
      }).filter(Boolean);
      out.facts = all('.resourceSidebarGroup dl.pairs, .resourceBody-fields dl.pairs').map(d => [clean(one('dt', d)), clean(one('dd', d))]).filter(f => f[0] && f[1]);
      const stars = one('.resourceSidebarGroup--rating .ratingStars');
      if (stars) out.facts.push([clean(one('.resourceSidebarGroup--rating .resourceSidebarGroup-title')) || 'Rating', (stars.getAttribute('title') || '') + ' \u00b7 ' + clean(one('.resourceSidebarGroup--rating .ratingStarsRow-text'))]);
      out.buttons = kids(all('.p-title-pageAction a.button, .p-title a.button--cta, .resourceSidebarGroup--buttons a.button').concat(all('.p-body-pageContent > .tabs a.tabs-tab:not(.is-active)')));
    }
    if (!out.posts.length && !topic) {
      all('.block--category, .block').filter(b => !b.closest(menu)).forEach(b => {
        const g = clean(one('.block-header', b)).slice(0, 60);
        all('.node-title a', b).forEach(a => {
          const n = a.closest('.node') || a.closest('.node-body');
          const x = link(a, { g: g, s: clean(one('.node-description', n)).slice(0, 160), p: picture(one('.node-icon img', n)), n: all('.node-stats dd', n).map(clean).slice(0, 2).join(' \u00b7 '),
            c: kids(all('.node-subNodesFlat a, .node-subNodeMenu .menu a, a.subNodeLink', n)) });
          if (x) out.cats.push(x);
        });
      });
      out.threads = list('.structItem-title a:not(.labelLink)', a => {
        const r = a.closest('.structItem'), w = one('.structItem-latestDate', r) || one('.structItem-startDate time', r);
        return { w: w ? +(w.getAttribute('data-time') || w.getAttribute('data-timestamp')) || Math.round((Date.parse(w.getAttribute('datetime') || '') || 0) / 1000) : 0, g: clean(one('.structItem-parts li:last-child a[href*="forum"], .structItem-parts li:last-child a[href*="bolum"]', r)), s: [clean(one('.structItem-minor .username', r)), clean(one('.structItem-latestDate', r)) || clean(one('.structItem-startDate', r))].filter(Boolean).join(' \u00b7 '),
          d: clean(one('.structItem-resourceTagLine', r)), n: clean(one('.structItem-cell--meta dd', r)), p: picture(one('.structItem-cell--icon .avatar img', r)),
          l: clean(one('.structItem-title .label', r)), pin: !!one('.structItem-status--sticky', r) };
      });
      if (!out.threads.length) out.threads = list('.block-row .contentRow-title a', a => {
        const r = a.closest('.block-row'), l = all('.label', a).map(clean).join(' ');
        return { s: clean(one('.contentRow-minor', r)).slice(0, 120), d: clean(one('.contentRow-snippet', r)).slice(0, 160), p: picture(one('.avatar img', r)), l: l };
      }).map(x => { if (x.l && x.t.indexOf(x.l) === 0) x.t = x.t.slice(x.l.length).trim(); return x; });
    }
  } else if (one('body#phpbb, .forumbg, .forabg, #page-body')) {
    out.kind = 'phpbb';
    const face = r => picture(one('.avatar img, img.avatar', r));
    out.posts = all('.post').map(p => post({ by: clean(one('.author .username, .author .username-coloured, .postprofile .username, .postprofile .username-coloured', p)), at: clean(one('.author time, .author', p)), pic: face(p), role: clean(one('.profile-rank', p)) }, one('.postbody .content, .content', p))).filter(Boolean);
    // themes of their own, such as Mobilism's, name the parts differently
    const topic = /viewtopic|[?&]t=\d/.test(location.href);
    if (!out.posts.length && topic) out.posts = outer(all('.postbody, .post_body, [id^=post_content], td.post-text'))
      .map(m => { const r = m.closest('table, [id^=p]') || m.parentNode; return post({ by: clean(one('.username-coloured, .username, .postauthor, b.postauthor', r)), at: clean(one('.author time, .author, .postdate', r)), pic: face(r) }, one('.content', m) || m); }).filter(Boolean);
    if (!out.posts.length && !topic) {
      out.cats = list('a.forumtitle', a => { const r = a.closest('li,tr'); return r ? { s: clean(one('.forum-description, .forumdesc', r)).slice(0, 160), c: kids(all('a.subforum', r)) } : {}; });
      out.threads = list('a.topictitle', a => { const r = a.closest('li,tr'); if (!r) return {};
        const who = one('.username, .username-coloured', r), w = clean(one('.last-color small, .lastpost time', r)) || clean(one('small, time', r));
        return { s: who ? [clean(who), w].filter(Boolean).join(' \u00b7 ') : clean(one('.topic-poster, .responsive-hide, .author', r)).slice(0, 120), n: (/\d[\d.,]*/.exec(clean(one('.posts, .sub-stats', r))) || [''])[0], pin: r.matches('.sticky, .announce, .global-announce, [class*=announce]') || !!one('.row-icon[style*=sticky], .row-icon[style*=announce]', r) }; });
    }
  } else if (one('meta[name=generator][content^=Discourse]')) {
    out.kind = 'discourse';
    out.posts = all('.topic-post, div[itemprop=comment], .crawler-post').map(p => post({ by: clean(one('.username a, .creator [itemprop=name]', p)), at: clean(one('time, .post-time', p)), pic: picture(one('.topic-avatar img, img.avatar', p)) }, one('.cooked, .post', p))).filter(Boolean);
    if (!out.posts.length) {
      out.cats = list('.category-title-link, a.category-title-link, .category a[href*="/c/"]');
      out.threads = list('a.title, .main-link a.title', a => { const r = a.closest('tr'); return r ? { n: clean(one('.posts', r)), p: picture(one('img.avatar', r)), s: clean(one('.category-name, .badge-category', r)) } : {}; });
    }
  } else {
    out.kind = 'vb';
    // R10 has a look of its own on top of vBulletin
    out.posts = all('.postList li.post, .posts li.post').map(p => post({ by: clean(one('.smallInfo .name a, .postUser .name', p)), at: clean(one('.head .left', p)), pic: picture(one('.avatar img', p)), role: clean(one('.smallInfo > .status', p)), no: clean(one('[id^=postcount]', p)) },
      all('.postContent', p).filter(b => !b.matches('.userSignature'))[0])).filter(Boolean);
    if (!out.posts.length) out.posts = all('[id^=post_message_]').map(b => { const p = b.closest('li[id^=post_], table[id^=post], .postcontainer') || b.parentNode;
      return post({ by: clean(one('a.bigusername, .username strong, .username', p)), at: clean(one('.date, .postdate', p)), pic: picture(one('.postuseravatar img, img[src*=avatar]', p)) }, b); }).filter(Boolean);
    if (!out.posts.length) {
      out.cats = list('li.forum .title a', a => { const r = a.closest('li.forum'), h = r.closest('ul[data-parentid]'); return { g: h ? clean(one('h2', h.previousElementSibling)) : '', s: clean(one('.desc', r)).slice(0, 160), c: kids(all('.childs a', r)) }; })
        .concat(list('.forumtitle a, a[href*="forumdisplay.php"], td[id^=f] a[href]'));
      out.threads = list('a[id^=thread_title], a.title[href*=thread], h3.threadtitle a.title', a => {
        const r = a.closest('li.thread, li.threadbit, tr'); if (!r) return {};
        return { s: [clean(one('.user .desktop a, .username', r)), clean(one('.date', r))].filter(Boolean).join(' \u00b7 '), n: clean(one('[title="Cevap Sayısı"]', r)), p: picture(one('.avatar img', r)), l: clean(one('.prefix', r)), pin: !!one('[title="Sabit Konu"]', r) };
      });
    }
  }
  if (out.kind === 'xf' && out.threads.length && out.threads.every(x => x.pin || x.w)) out.threads = out.threads.filter(x => x.pin).concat(out.threads.filter(x => !x.pin).sort((a, b) => b.w - a.w));
  const none = () => !out.posts.length && !out.threads.length && !out.cats.length;
  const single = /\/(threads|topic|konu)\/|viewtopic|showthread/.test(location.href);
  // any other forum: the links that look like boards and topics
  if (none() && !single) {
    out.cats = list('a[href*="forumdisplay"], a[href*="viewforum"], a[href*="/forums/"], a[href*="/forum/"], a[href*="/c/"], a[href*="/bolum/"]').slice(0, 200);
    out.threads = list('a[href*="showthread"], a[href*="viewtopic"], a[href*="/threads/"], a[href*="/topic/"], a[href*="/konu/"], a[href*="/t/"]').slice(0, 100);
  }
  // software nobody here knows, however big the page: first its list of titles, then the blocks that repeat
  if (none()) {
    const aside = menu + ', aside, [class*=sidebar], [class*=footer], [class*=menu], [class*=nav]';
    if (!single) {
      const titles = all('a[href]').filter(a => !a.closest(aside) && a.hostname === location.hostname && a.pathname.length > 1 && clean(a).length >= 18).slice(0, 300);
      if (titles.length >= 8) out.threads = titles.map(a => { const r = a.closest('li, tr, article') || a.parentNode, w = one('time', r);
        return link(a, { s: clean(w), p: picture(one('img', r)), n: '' }); }).filter(Boolean).slice(0, 120);
    }
    if (!out.threads.length) {
      // blocks of one kind with words in them, one after another: the messages
      const kinds = {};
      all('article, [class*=post], [class*=comment], [class*=message], [class*=reply], [class*=entry]').forEach(e => {
        const k = e.tagName + '.' + (typeof e.className === 'string' ? e.className.trim().split(/\s+/)[0] : '');
        if (!e.closest(aside) && clean(e).length > 40) (kinds[k] = kinds[k] || []).push(e);
      });
      const weigh = l => l.reduce((n, e) => n + clean(e).length, 0);
      const best = Object.keys(kinds).map(k => outer(kinds[k])).filter(l => l.length > 1).sort((x, y) => weigh(y) - weigh(x))[0];
      if (best) out.posts = best.slice(0, 80).map(e => post({ by: clean(one('[class*=author], [class*=username], [rel=author]', e)).slice(0, 60), at: clean(one('time, [class*=date]', e)).slice(0, 40), pic: picture(one('[class*=avatar] img, img[class*=avatar]', e)) }, one('[class*=content], [class*=body], [class*=text]', e) || e)).filter(Boolean);
    }
  }
  // a page of another kind (an article, rules, a profile): its own words and pictures
  if (none() || (!out.posts.length && out.cats.length + out.threads.length < 4)) {
    const body = one('.p-body-pageContent, main article, article, main, #content, .content');
    if (body && clean(body).length > 200) { const c = post({ by: '', at: clean(one('time', body)) }, body); if (c && c.b.length > 2) { out.posts = [c]; out.cats = []; out.threads = []; } }
  }
  return JSON.stringify(out);
})()
