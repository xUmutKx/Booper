/* Reads the posts a page of Reddit, Tumblr or X shows, so Booper can draw them itself. Only what is on the page is read. */
(function () {
  if (window.__bpPosts) return;
  var seen = {}, order = [], busy = false, end = false, moves = 0;
  var host = location.hostname;
  function txt(e) { return e ? (e.innerText || e.textContent || '').trim() : ''; }
  function num(s) { s = (s || '').replace(/\s/g, ''); var m = /([\d.,]+)([KMB])?/i.exec(s); if (!m) return 0; var k = (m[2] || '').toUpperCase(); return k ? Math.round(parseFloat(m[1].replace(',', '.')) * { K: 1e3, M: 1e6, B: 1e9 }[k]) : parseInt(m[1].replace(/[.,]/g, ''), 10) || 0; }
  function big(i) { var b = '', w = 0; (i.getAttribute('srcset') || '').split(/,\s+/).forEach(function (p) { var a = p.trim().split(/\s+/), n = parseInt(a[1], 10) || 1; if (a[0] && n > w) { w = n; b = a[0]; } }); return b || i.getAttribute('src') || ''; }
  function add(p) { if (!p || !p.id) return; if (!seen[p.id]) order.push(p.id); if (!seen[p.id] || p.media.length >= seen[p.id].media.length) seen[p.id] = p; }

  function reddit(root) {
    root.querySelectorAll('shreddit-post').forEach(function (e) {
      function a(n) { return e.getAttribute(n) || ''; }
      if (!a('permalink')) return;
      var type = a('post-type'), href = a('content-href'), media = [], had = {};
      function pic(u) { u = (u || '').replace(/&amp;/g, '&'); var k = (/([a-z0-9]{10,})\.(?:jpe?g|png|gif|webp)/i.exec(u) || [])[1]; if (!k || had[k]) return; had[k] = 1; media.push({ u: u }); }
      if (type === 'video') { var v = e.querySelector('shreddit-player,shreddit-player-2'); if (v) media.push({ u: v.getAttribute('poster') || '', v: v.getAttribute('src') || '' }); }
      else if (type === 'gallery') e.querySelectorAll('gallery-carousel img').forEach(function (i) { pic(i.getAttribute('src') || i.getAttribute('data-lazy-src')); });
      else if (type === 'image' || type === 'gif') pic(/^https:\/\/i\.redd\.it\//.test(href) ? href : big(e.querySelector('[slot="post-media-container"] img') || document.createElement('img')));
      else if (type === 'link') { var t = e.querySelector('[slot="thumbnail"] img,[slot="post-media-container"] img'); if (t) pic(big(t)); }
      var body = txt(e.querySelector('[slot="text-body"]'));
      add({ id: a('id'), name: a('subreddit-prefixed-name') || 'u/' + a('author'), who: a('subreddit-name'), by: '', author: a('author'), pic: a('icon'), text: [a('post-title'), body, type === 'link' ? href : ''].filter(Boolean).join('\n\n'),
        ts: Date.parse(a('created-timestamp').replace(/(\d\d)(\d\d)$/, '$1:$2')) || 0, media: media, link: 'https://www.reddit.com' + a('permalink'), likes: parseInt(a('score'), 10) || 0, talks: parseInt(a('comment-count'), 10) || 0, adult: e.hasAttribute('nsfw') || !!e.querySelector('[icon-name^="nsfw"],shreddit-blurred-container[reason="nsfw"]') });
    });
  }
  function tumblr() {
    document.querySelectorAll('article').forEach(function (e) {
      var l = e.querySelector('header a[rel="bookmark"]') || e.querySelector('header a[href*="/"]'); var m = l && /\/([\w-]+)\/(\d{6,})/.exec(l.href); if (!m) return;
      var media = [], had = {};
      e.querySelectorAll('video').forEach(function (v) { var s = v.querySelector('source'); var u = (s && s.src) || v.src || ''; if (u && !had[u]) { had[u] = 1; media.push({ u: v.poster || '', v: u }); } });
      e.querySelectorAll('figure img').forEach(function (i) { var f = i.closest('figure'); if (f.getAttribute('aria-label') === 'Avatar' || i.alt === 'Avatar' || i.closest('header,footer')) return; var u = big(i); if (/^https?:/.test(u) && !had[u]) { had[u] = 1; media.push({ u: u }); } });
      var words = []; e.querySelectorAll('p,h1,h2,h3,li').forEach(function (x) { if (x.closest('header,footer,figure') || x.parentElement.closest('li')) return; var t = txt(x); if (t && words[words.length - 1] !== t) words.push(t); });
      var tags = []; e.querySelectorAll('a[href*="/tagged/"]').forEach(function (x) { var t = txt(x); if (/^#/.test(t) && tags.indexOf(t) < 0) tags.push(t); });
      if (tags.length) words.push(tags.join(' '));
      var av = e.querySelector('header img'), t = e.querySelector('header time'), nums = txt(e.querySelector('footer')).split('\n').map(num);
      add({ id: m[1] + '/' + m[2], name: m[1], who: m[1], by: '', pic: av ? big(av) : '', text: words.join('\n\n'), ts: t ? Date.parse(t.getAttribute('datetime')) || 0 : 0, media: media, link: 'https://www.tumblr.com/' + m[1] + '/' + m[2], likes: nums.length > 2 ? nums[nums.length - 1] : 0, talks: nums[0] || 0, adult: false });
    });
  }
  function x() {
    document.querySelectorAll('article[data-testid="tweet"]').forEach(function (e) {
      var t = e.querySelector('time'), l = t && t.closest('a'); var m = l && /\/(\w+)\/status\/(\d+)/.exec(l.getAttribute('href') || ''); if (!m) return; // what has no time is an advertisement
      var un = e.querySelector('[data-testid="User-Name"]'), av = e.querySelector('[data-testid="Tweet-User-Avatar"] img'), media = [], had = {};
      e.querySelectorAll('[data-testid="tweetPhoto"] img').forEach(function (i) { var u = i.src; if (!/pbs\.twimg\.com\/(media|tweet_video_thumb|ext_tw|amplify)/.test(u) || i.closest('[data-testid="videoPlayer"]')) return; u = /\/media\//.test(u) ? u.replace(/name=\w+/, 'name=large') : u; if (!had[u]) { had[u] = 1; media.push({ u: u }); } });
      e.querySelectorAll('[data-testid="videoPlayer"] video').forEach(function (v) { media.push({ u: v.poster || '', v: /^https:/.test(v.src) ? v.src : '' }); });
      function n(k) { var b = e.querySelector('[data-testid="' + k + '"]'); return b ? num(txt(b)) : 0; }
      var words = ''; var tt = e.querySelector('[data-testid="tweetText"]');
      if (tt) { var c = tt.cloneNode(true); c.querySelectorAll('img[alt]').forEach(function (i) { i.replaceWith(i.alt); }); words = c.textContent.trim(); }
      add({ id: m[2], name: un ? txt(un.querySelector('a') || un).split('\n')[0] : m[1], who: m[1], by: txt(e.querySelector('[data-testid="socialContext"]')), pic: av ? av.src : '', text: words, ts: Date.parse(t.getAttribute('datetime')) || 0, media: media,
        link: 'https://x.com/' + m[1] + '/status/' + m[2], likes: n('like') || n('unlike'), talks: n('reply'), adult: false });
    });
  }
  function comments() {
    var o = []; document.querySelectorAll('shreddit-comment').forEach(function (c) { var b = c.querySelector('[slot="comment"]'); if (b && b.closest('shreddit-comment') === c && c.getAttribute('author')) o.push({ name: c.getAttribute('author'), pic: c.getAttribute('avatar') || '', text: txt(b), deep: parseInt(c.getAttribute('depth'), 10) || 0 }); });
    return o;
  }
  var isReddit = /reddit\.com$/.test(host), isX = /(^|\.)(x|twitter)\.com$/.test(host), next = '';
  function part(root) { var l = [].slice.call(root.querySelectorAll('faceplate-partial')).map(function (e) { return e.getAttribute('src') || ''; }).filter(function (s) { return /[?&]after=/.test(s); }); return l[l.length - 1] || ''; }
  function read() {
    if (isReddit) reddit(document); else if (isX) x(); else tumblr();
    var b = document.body ? document.body.innerText.slice(0, 600) : '';
    var wall = /blocked by network security/i.test(b) ? 'blocked' : /\/(login|i\/flow\/login|onboarding|register)/.test(location.pathname) || (isX && document.querySelector('[data-testid="loginButton"]') && !order.length) ? 'login' : '';
    return JSON.stringify({ posts: order.map(function (i) { return seen[i]; }), wall: wall, end: end, busy: busy, said: isReddit ? comments() : [], url: location.href });
  }
  function more() {
    if (busy || end) return '';
    if (isReddit) {
      next = next || part(document); if (!next) { end = true; return ''; }
      busy = true; fetch(next).then(function (r) { return r.text(); }).then(function (t) { var d = new DOMParser().parseFromString(t, 'text/html'); reddit(d); next = part(d); if (!next) end = true; busy = false; }).catch(function () { busy = false; if (++moves > 3) end = true; });
    } else window.scrollBy(0, Math.max(400, Math.round(window.innerHeight * 0.85)));
    return '';
  }
  window.__bpPosts = { read: read, more: more };
})();
