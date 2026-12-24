// Reads a forum page (XenForo, phpBB, vBulletin, Discourse, DonanımHaber) into plain data for Booper's own forum screen.
(function () {
  const all = (s, r) => [].slice.call((r || document).querySelectorAll(s));
  const one = (s, r) => (r || document).querySelector(s);
  const clean = e => e ? (e.textContent || '').replace(/\s+/g, ' ').trim() : '';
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
  // the words of a post, keeping its lines; quoted words are marked
  const words = node => {
    const c = node.cloneNode(true);
    all('script,style,noscript,button,.bbCodeBlock-expandLink,.js-unfurl-favicon', c).forEach(e => e.remove());
    all('blockquote,.quotebox,.bbCodeBlock--quote,.quote,aside.quote', c).forEach(q => {
      if (!q.parentNode) return;
      const t = clean(q);
      q.replaceWith(t ? '\n> ' + t.slice(0, 280) + '\n' : '');
    });
    all('br', c).forEach(e => e.replaceWith('\n'));
    all('p,div,li,tr,h1,h2,h3,h4,pre', c).forEach(e => e.append('\n'));
    return (c.textContent || '').replace(/[ \t\u00a0]+/g, ' ').replace(/ ?\n ?/g, '\n').replace(/\n{3,}/g, '\n\n').trim();
  };
  const pictures = node => all('img', node).filter(i => !/smil|emoji|avatar|icon|loader|spacer/i.test((i.className || '') + ' ' + (i.getAttribute('src') || '')) && !i.closest('blockquote,.quotebox,.bbCodeBlock--quote'))
    .map(i => i.getAttribute('data-src') || i.getAttribute('data-url') || i.getAttribute('data-orig') || i.getAttribute('data-original') || i.getAttribute('data-lazy-src') || i.getAttribute('src') || (i.getAttribute('srcset') || '').split(' ')[0] || '')
    .filter(s => s && s.indexOf('data:') !== 0).map(s => { try { return new URL(s, location.href).href; } catch (e) { return ''; } }).filter(Boolean).slice(0, 30);
  const post = (by, at, body) => body ? { by: clean(by), at: clean(at), text: words(body), img: pictures(body) } : null;

  const out = { title: clean(one('h1')) || document.title, kind: '', cats: [], threads: [], posts: [], next: '', prev: '', check: false };
  out.check = !!(one('#challenge-running,#challenge-form,#challenge-stage,.cf-turnstile,#cf-chl-widget') || /^(just a moment|attention required|bir dakika)/i.test(document.title));
  if (out.check) return JSON.stringify(out);
  const host = location.hostname;
  const go = s => { const a = one(s); return a && a.href ? a.href : ''; };
  out.next = go('link[rel=next]') || go('a.pageNav-jump--next') || go('a[rel=next]') || go('li.next a') || go('li.arrow.next a');
  out.prev = go('link[rel=prev]') || go('a.pageNav-jump--prev') || go('a[rel=prev]') || go('li.previous a') || go('li.arrow.previous a');

  if (/donanimhaber\.com$/.test(host)) {
    out.kind = 'dh';
    const names = all('.nick-tut a.profil-link, .nick-tut a'), times = all('.tarih-span time');
    out.posts = all('section.icerik[id$=messagedetail]').map((b, i) => post(names[i], times[i], one('table td', b) || b)).filter(Boolean);
    if (!out.posts.length) {
      out.threads = list('ul.konular a').filter(x => /--\d{6,}/.test(x.u));
      if (!out.threads.length) out.threads = list('a[href]').filter(x => /--\d{6,}(-\d+)?$/.test(x.u));
      out.cats = list('a[href*="--f"]').filter(x => /--f\d+$/.test(x.u));
    }
  } else if (one('html#XF, html[data-template], .p-pageWrapper')) {
    out.kind = 'xf';
    // a thread can begin with an "article" post, and some themes leave the usual class out
    out.posts = all('article.message, .message--post, .message--article, .message--articlePreview').filter((m, i, l) => !l.some(o => o !== m && o.contains(m)))
      .map(m => post(one('.message-name, .message-userDetails a, .username', m), one('.message-attribution-main time, time.u-dt, time', m), one('.message-body .bbWrapper, .message-userContent .bbWrapper, .bbWrapper', m))).filter(Boolean);
    const topic = /\/threads\//.test(location.pathname + location.search);
    if (!out.posts.length && topic) out.posts = all('.p-body-content .bbWrapper').slice(0, 30).map(b => post(null, null, b)).filter(Boolean);
    if (!out.posts.length && !topic) {
      all('.block--category, .block').filter(b => !b.closest(menu)).forEach(b => {
        const g = clean(one('.block-header', b)).slice(0, 60);
        all('.node-title a', b).forEach(a => { const x = link(a, { g: g, s: clean(one('.node-description', a.closest('.node-body'))).slice(0, 120) }); if (x) out.cats.push(x); });
      });
      out.threads = list('.structItem-title a:not(.labelLink)', a => {
        const r = a.closest('.structItem');
        return { s: [clean(one('.structItem-minor .username', r)), clean(one('.structItem-cell--meta dd', r)), clean(one('.structItem-latestDate', r))].filter(Boolean).join(' · ') };
      });
      if (!out.threads.length) out.threads = list('.block-row .contentRow-title a', a => ({ s: clean(one('.contentRow-minor', a.closest('.block-row'))).slice(0, 120) }));
    }
  } else if (one('body#phpbb, .forumbg, .forabg, #page-body')) {
    out.kind = 'phpbb';
    out.posts = all('.post').map(p => post(one('.author .username, .author .username-coloured, .postprofile .username, .postprofile .username-coloured', p), one('.author time, .author', p), one('.postbody .content, .content', p))).filter(Boolean);
    // themes of their own, such as Mobilism's, name the parts differently
    const topic = /viewtopic|[?&]t=\d/.test(location.href);
    if (!out.posts.length && topic) out.posts = all('.postbody, .post_body, [id^=post_content], td.post-text').filter((m, i, l) => !l.some(o => o !== m && o.contains(m)))
      .map(m => { const r = m.closest('table, [id^=p]') || m.parentNode; return post(one('.username-coloured, .username, .postauthor, b.postauthor', r), one('.author time, .author, .postdate', r), one('.content', m) || m); }).filter(Boolean);
    if (!out.posts.length && !topic) {
      out.cats = list('a.forumtitle');
      out.threads = list('a.topictitle', a => ({ s: clean(a.closest('li,tr') && one('.topic-poster, .responsive-hide, .author', a.closest('li,tr'))).slice(0, 120) }));
    }
  } else if (one('meta[name=generator][content^=Discourse]')) {
    out.kind = 'discourse';
    out.posts = all('.topic-post, div[itemprop=comment], .crawler-post').map(p => post(one('.username a, .creator [itemprop=name]', p), one('time, .post-time', p), one('.cooked, .post', p))).filter(Boolean);
    if (!out.posts.length) { out.cats = list('.category-title-link, a.category-title-link, .category a[href*="/c/"]'); out.threads = list('a.title, .main-link a.title'); }
  } else {
    out.kind = 'vb';
    out.posts = all('[id^=post_message_]').map(b => { const p = b.closest('li[id^=post_], table[id^=post], .postcontainer') || b.parentNode; return post(one('a.bigusername, .username strong, .username', p), one('.date, .postdate', p), b); }).filter(Boolean);
    if (!out.posts.length) {
      out.cats = list('.forumtitle a, a[href*="forumdisplay.php"], td.alt1Active a strong').length ? out.cats : [];
      seen.clear();
      out.cats = list('.forumtitle a, a[href*="forumdisplay.php"], td[id^=f] a[href]');
      out.threads = list('a[id^=thread_title], a.title[href*=thread], h3.threadtitle a.title');
    }
  }
  // any other forum: the links that look like boards and topics
  if (!out.posts.length && !out.threads.length && !out.cats.length && !/\/(threads|topic|konu)\/|viewtopic|showthread/.test(location.href)) {
    out.cats = list('a[href*="forumdisplay"], a[href*="viewforum"], a[href*="/forums/"], a[href*="/forum/"], a[href*="/c/"]').slice(0, 200);
    out.threads = list('a[href*="showthread"], a[href*="viewtopic"], a[href*="/threads/"], a[href*="/topic/"], a[href*="/konu/"], a[href*="/t/"]').slice(0, 100);
  }
  return JSON.stringify(out);
})()
