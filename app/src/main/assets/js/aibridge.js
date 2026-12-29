// The ChatGPT and Gemini screens of Booper: reads the account's own hidden page and writes through its own message box.
window.__bai = (function () {
  const X = { v: 1, gem: /gemini\.google\.com$/.test(location.hostname) };
  const $ = (s, r) => { try { return (r || document).querySelector(s); } catch (e) { return null; } };
  const $$ = (s, r) => { try { return Array.from((r || document).querySelectorAll(s)); } catch (e) { return []; } };
  const sleep = ms => new Promise(r => setTimeout(r, ms));
  const until = async (f, ms) => { const end = Date.now() + ms; for (;;) { const v = f(); if (v) return v; if (Date.now() > end) return null; await sleep(120); } };
  const click = el => { const o = { bubbles: true, cancelable: true, view: window }; ['pointerdown', 'mousedown', 'pointerup', 'mouseup'].forEach(t => el.dispatchEvent(t[0] === 'p' ? new PointerEvent(t, o) : new MouseEvent(t, o))); el.click(); };
  const line = s => String(s || '').replace(/\s+/g, ' ').trim();

  // ---------- what the page shows, as markdown
  const skip = /^(button|svg|style|script|mat-icon|noscript|sources-list|source-footnote|sup|audio|canvas)$/;
  // canvases, quizzes, flash cards and other things that only work on the page: told by their tag, or by what they hold
  const CARD = /immersive|canvas|quiz|flash-?card|artifact|notebook|dynamic-view|generative-ui|interactive/;
  // an element may leave its box to what is in it
  const drawnAt = e => !!e.getClientRects().length || !((e.closest('model-response, section') || e).getClientRects().length) || $$('*', e).some(c => c.getClientRects().length);
  const isCard = e => X.gem && !!e.localName && ((e.localName.includes('-') && CARD.test(e.localName)) || /^(canvas|quiz|immersive)[\w-]*card$|artifact-card/.test((e.dataset || {}).testId || (e.dataset || {}).testid || '') || e.localName === 'iframe' || e.localName === 'quiz' || (e.localName === 'canvas' && e.width > 90)) && drawnAt(e)
    // what holds the answer's own words is no card
    && (e.localName === 'quiz' || !$('message-content, .markdown, p + p', e) && String(e.textContent || '').length < 600);
  const cardsOf = el => X.gem ? $$('*', el).filter(isCard).filter((e, i, l) => !l.some(o => o !== e && o.contains(e))) : [];
  const cardName = e => e.localName === 'quiz' ? 'Quiz' : line(($('[data-test-id="artifact-text"], [data-test-id$="artifact-title"], .artifact-text, gem-processing-card span, [class*="title"]', e) || {}).innerText || e.getAttribute('title') || e.getAttribute('aria-label') || String(e.innerText || '').trim().split('\n')[0]).slice(0, 90);
  const local = src => { try { return window.__booper.local(src); } catch (e) { return src; } };
  function inl(n, x) {
    if (n.nodeType === 3) return n.nodeValue.replace(/\s+/g, ' ');
    if (n.nodeType !== 1) return '';
    const t = n.localName;
    if (skip.test(t) || isCard(n) || n.classList.contains('cdk-visually-hidden') || n.classList.contains('sr-only')) return '';
    if (n.classList.contains('katex') || n.dataset.math) { const a = $('annotation', n); return '`' + line(n.dataset.math || (a ? a.textContent : n.textContent)) + '`'; }
    if (t === 'br') return '\n';
    if (t === 'img') { pic(n, x); return ''; }
    const s = Array.from(n.childNodes).map(c => inl(c, x)).join('');
    const w = m => s.trim() ? s.replace(/^(\s*)([\s\S]*?)(\s*)$/, (_, a, b, c) => a + m + b + m + c) : s;
    const heavy = e => +getComputedStyle(e).fontWeight >= 600;
    if (t === 'strong' || t === 'b' || (t === 'span' && heavy(n) && !heavy(n.parentElement))) return w('**');
    if (t === 'em' || t === 'i') return w('*');
    if (t === 'del' || t === 's') return w('~~');
    if (t === 'code') return s ? '`' + n.textContent + '`' : '';
    if (t === 'a' && /^sandbox:/.test(n.getAttribute('href') || '') && s.trim()) return boxed('[' + s.trim().replace(/[\[\]]/g, '') + '](' + decodeURI(n.getAttribute('href')) + ')', convId(), ((n.closest('[data-message-id]') || {}).dataset || {}).messageId || '');
    if (t === 'a' && /^https?:/.test(n.href) && s.trim()) return '[' + s.trim().replace(/[\[\]]/g, '') + '](' + n.href + ')';
    return s;
  }
  // one that is still on its way counts as well: a page nobody looks at loads its pictures late
  const wide = n => n.naturalWidth || n.width || Math.round(n.getBoundingClientRect().width) || (n.complete ? 0 : 400);
  const pic = (n, x) => { if (n.loading === 'lazy') n.loading = 'eager'; const src = n.currentSrc || n.src; if (src && !/^data:image\/(gif|svg)/.test(src) && !n.closest('mat-icon, sources-list, source-footnote, [role="toolbar"]') && wide(n) > 90 && !/favicon|\/s2\/|avatar/i.test(src + n.className) && !x.some(y => y.o === src)) x.push({ o: src, u: local(src) }); };
  const blocky = /^(p|div|ul|ol|li|pre|table|h[1-6]|blockquote|hr|section|article|response-element|code-block|table-block|message-content|structured-content-container|generated-image|single-image|figure)$/;
  function blk(n, out, x, pad) {
    let run = '';
    const flush = () => { const t = run.replace(/[ \t]*\n[ \t]*/g, '\n').trim(); if (t) out.push(pad + t.replace(/\n/g, '\n' + pad)); run = ''; };
    for (const c of n.childNodes) {
      const t = c.nodeType === 1 ? c.localName : '';
      if (t && (skip.test(t) || isCard(c))) continue;
      if (!t || !(blocky.test(t) || $('p,ul,ol,pre,table,img,h1,h2,h3', c)) || c.classList.contains('katex')) { run += inl(c, x); continue; }
      if (c.classList.contains('cdk-visually-hidden') || c.classList.contains('sr-only') || c.getAttribute('aria-hidden') === 'true') continue;
      flush();
      if (/^h[1-6]$/.test(t)) out.push(pad + '#'.repeat(+t[1]) + ' ' + line(inl(c, x)));
      else if (t === 'hr') out.push(pad + '---');
      else if (t === 'pre' || t === 'code-block' || c.dataset.testid === 'code-block') {
        const code = $('code', c) || c; const kind = (/language-([\w+#-]+)/.exec(code.className) || [])[1] || line(($('.code-block-decoration span, .code-block-decoration, [data-suppress-highlight-to-ask] > span', c) || {}).textContent).split(' ')[0].toLowerCase() || '';
        out.push(pad + '```' + kind + '\n' + String(code.innerText || code.textContent).replace(/\n$/, '').split('\n').map(l => pad + l).join('\n') + '\n' + pad + '```');
      } else if (t === 'ul' || t === 'ol') {
        let i = +(c.getAttribute('start') || 1); const rows = [];
        for (const li of c.children) { if (li.localName !== 'li') continue; const o = []; blk(li, o, x, ''); const m = t === 'ol' ? (i++) + '. ' : '- '; rows.push(pad + m + o.join('\n').split('\n').map((l, k) => k ? pad + '   ' + l : l).join('\n')); }
        out.push(rows.join('\n'));
      } else if (t === 'blockquote') { const o = []; blk(c, o, x, ''); out.push(o.join('\n\n').split('\n').map(l => pad + '> ' + l).join('\n')); }
      else if (t === 'table') {
        const rows = $$('tr', c).map(r => '| ' + Array.from(r.children).map(d => line(inl(d, x)).replace(/\|/g, '/')).join(' | ') + ' |');
        if (rows.length) { rows.splice(1, 0, '|' + ' --- |'.repeat($('tr', c).children.length)); out.push(rows.join('\n')); }
      } else if (t === 'p') { run += inl(c, x); flush(); }
      else blk(c, out, x, pad);
    }
    flush();
  }
  const md = (el, x) => { const o = []; blk(el, o, x, ''); return o.join('\n\n').trim(); };

  // ---------- the conversation on the page
  const turns = () => X.gem ? $$('user-query, model-response, section[data-test-id="user-query"], section[data-test-id="model-response"]') : (() => {
    const l = $$('[data-message-author-role], li[data-message-role]');
    // a turn that is nothing but a picture has no message of its own
    const only = $$('[data-testid^="conversation-turn"]').filter(e => !$('[data-message-author-role], [data-message-role]', e) && $$('img', e).some(n => wide(n) > 90));
    return only.length ? l.concat(only).sort((a, b) => a.compareDocumentPosition(b) & 4 ? -1 : 1) : l;
  })();
  const isMe = el => X.gem ? el.localName === 'user-query' || el.dataset.testId === 'user-query' : (el.getAttribute('data-message-author-role') || el.getAttribute('data-message-role') || el.getAttribute('data-turn')) === 'user';
  function turn(el, i) {
    const me = isMe(el), x = []; let text = '', files = [];
    if (X.gem) {
      // Gemini has two pages at present, which one comes is up to Google
      if (el.localName === 'section') {
        if (me) { const b = $('[data-testid="user-prompt-content"]', el) || el; text = $$('p', b).filter(q => !q.closest('[aria-hidden="true"]')).map(q => Array.from(q.childNodes).filter(n => n.nodeType === 3 || !(n.getAttribute && n.getAttribute('aria-hidden') === 'true')).map(n => n.nodeType === 3 ? n.nodeValue : n.localName === 'br' ? '\n' : n.innerText).join('')).join('\n').trim() || String(b.innerText || '').trim(); $$('img', el).forEach(n => pic(n, x)); }
        else { const m = $$('[data-inline-copy-host]', el).pop(); text = m ? md(m, x) : ''; $$('img', el).forEach(n => pic(n, x)); }
      } else if (me) { text = $$('.query-text-line', el).map(l => l.innerText.replace(/\n$/, '')).join('\n') || line(($('.query-text', el) || {}).innerText); $$('img', el).forEach(n => pic(n, x)); files = $$('[data-test-id="uploaded-file"], user-query-file-preview', el).map(f => line(f.innerText)).filter(Boolean); }
      else { const m = $('message-content', el); text = m ? md($('.markdown', m) || m, x) : ''; $$('img', el).forEach(n => pic(n, x)); }
    } else if (me) { const b = $('.whitespace-pre-wrap, [data-user-message-copy]', el) || el; text = String(b.innerText || '').trim(); $$('img', el.closest('article, [data-testid^="conversation-turn"]') || el).forEach(n => pic(n, x)); }
    else { const m = $$('.markdown, [data-message-content], [data-assistant-markdown]', el).filter((e, i, l) => !l.some(o => o !== e && o.contains(e))); text = (m.length ? m : [el]).map(e => md(e, x)).join('\n\n'); $$('img', el.closest('article, [data-testid^="conversation-turn"]') || el).forEach(n => pic(n, x)); }
    const id = el.getAttribute('data-message-id') || (el.hasAttribute('data-message-role') && el.id) || (($('[data-model-response-turn-id]', el) || {}).dataset || {}).modelResponseTurnId || (($('[id^="message-content-id-"]', el) || {}).id || '').replace('message-content-id-', '') || 't' + i;
    // Gemini writes the place of such a card into the answer as an address nobody can open
    if (X.gem && !me) text = text.replace(/\[?https?:\/\/(?:www\.)?googleusercontent\.com\/[\w\/-]+\]?(?:\([^)]*\))?/g, '').trim();
    return { id, me, text, images: x.map(y => y.u), files, cards: me ? [] : cardsOf(el).map(cardName) };
  }
  /** Opens the nth card of the answer [id]; below zero it is only brought into view. */
  X.card = (id, n) => {
    const l = turns(); if (!l.length) return false;
    const el = id ? l.find((e, i) => turn(e, i).id === id) : l[l.length - 1]; if (!el) return false;
    if (n < 0) { el.scrollIntoView(); return true; }
    const c = cardsOf(el)[n]; if (!c) return false;
    c.scrollIntoView({ block: 'center' });
    if (c.localName !== 'iframe' && c.localName !== 'quiz' && c.localName !== 'canvas' && !$('iframe, canvas', c)) click($('button, [role="button"], .container', c) || c);
    return true;
  };
  // ---------- a quiz of Gemini, which the page draws beside the conversation
  const quizBox = () => $$('[data-testid="side-panel-quiz-content"], learning-immersive-panel activity-set').find(e => e.getClientRects().length) || $$('model-response quiz, [data-test-id="model-response"] quiz').pop();
  const words = e => { if (!e) return ''; const c = e.cloneNode(true); c.querySelectorAll('[aria-hidden="true"], svg, mat-icon').forEach(n => n.remove()); return line(c.textContent); };
  const quizOpts = b => { const l = $$('button.option, .answers-list .answer-item', b); return l.length ? l : $$('div[role="button"], [role="radio"], [role="option"]', b); };
  const quizActs = b => ($('.action-buttons-container, .navigation-buttons', b) ? $$('.action-buttons-container button, .navigation-buttons button', b) : $$('button', b)).filter(e => !e.classList.contains('option') && !e.closest('ol, [role="button"]') && !/hint/.test(e.dataset.testid || '') && !e.disabled && e.getAttribute('aria-disabled') !== 'true' && words(e));
  const cardsNow = () => { const l = turns().filter(e => !isMe(e)), e = l.length ? cardsOf(l[l.length - 1])[0] : null; return e ? cardName(e) : ''; };
  X.quiz = () => {
    const b = quizBox(); if (!b) return '';
    const q = $('[data-testid="question-text"], .question-text-container, .question-text', b), hint = $('[data-testid="hint-text"], .hint-text, .hint-container', b);
    const opts = quizOpts(b).map(e => {
      const icon = $$('[aria-hidden="true"]', e).map(n => line(n.textContent)).find(s => /^(check|close|check_circle|cancel)$/.test(s)) || '';
      const kind = ' ' + e.className + ' ', old = $('.option-text-container, .answer-text', e), said = old ? words(old) : '';
      return { t: said || words($('bdi', e) || e), s: /^check/.test(icon) || /\s((option|answered|revealed)-)?correct\s/.test(kind) ? 'good' : icon || /\s((option|answered)-)?(incorrect|wrong)\s/.test(kind) ? 'bad' : e.getAttribute('aria-checked') === 'true' || e.getAttribute('aria-pressed') === 'true' ? 'on' : '', why: $$('p', e).filter(n => !old || !old.contains(n)).map(words).filter(Boolean).join(' '), off: !!e.disabled || e.getAttribute('aria-disabled') === 'true' };
    }).filter(o => o.t);
    const step = words($('.progress-status, .question-counter', b)).replace(/\s*\/\s*/, '/') || $$('span', b).map(words).find(s => s.length < 40 && /\d+\D{1,8}\d+/.test(s)) || '';
    const rest = q ? words($('.explanation', b)) : $$('h1, h2, h3, h4, p, [data-testid*="score"], [data-testid*="summary"]', b).filter((e, i, l) => !l.some(o => o !== e && o.contains(e))).map(words).filter(Boolean).slice(0, 12).join('\n');
    if (!q && !rest) return '';
    return JSON.stringify({ title: words($('h3, h2', b)) || cardsNow(), step, q: words(q), opts, hint: words(hint), rest, acts: quizActs(b).map(words) });
  };
  X.quizPick = i => { const b = quizBox(), e = b && quizOpts(b)[i]; if (!e || e.getAttribute('aria-disabled') === 'true') return false; e.click(); return true; };
  X.quizAct = s => { const b = quizBox(), e = b && quizActs(b).find(x => words(x) === s); if (!e) return false; e.click(); return true; };
  const composer = () => X.gem ? $$('rich-textarea [contenteditable="true"], .ql-editor[contenteditable="true"], [data-test-id="prompt-input"][contenteditable="true"], [contenteditable="true"][role="textbox"]').find(e => !e.closest('immersive-panel, [class*="immersive-panel"]')) : $('#prompt-textarea, #mobile-composer-prompt, form [contenteditable="true"], form textarea');
  const sendBtn = () => X.gem ? $('[data-test-id="send-button-container"] button, button.send-button, button[data-test-id="send-button"], button[aria-label="Send message"], button[aria-label="Send"]') : ($('button[data-testid="send-button"], #composer-submit-button') || $('button[aria-label="Send message"], button[aria-label="Send prompt"]'));
  const stopBtn = () => X.gem ? $('button[aria-label="Stop response"], button.send-button.stop, [data-test-id="send-button-container"] mat-icon[fonticon="stop"], [data-test-id="send-button-container"] mat-icon[data-mat-icon-name="stop"]')
    : $('button[data-testid="stop-button"], button[aria-label="Stop streaming"], button[aria-label="Stop generating"], button[aria-label="Stop answering"], button[aria-label="Stop"]');
  const convId = () => { const m = X.gem ? /^\/(?:u\/\d+\/)?(?:app|gem\/[^/]+|notebooks?\/[^/]+)\/([0-9a-f]{8,})/.exec(location.pathname) : /\/u?c\/([\w-]+)/.exec(location.pathname); if (m || !X.gem) return m ? m[1] : '';
    const e = $('section[data-test-id="user-query"] [jslog*="BardVeMetadataKey:"]'); try { return /c_([0-9a-f]{8,})/.exec(atob(/BardVeMetadataKey:([\w+/=]+)/.exec(e.getAttribute('jslog'))[1]))[1]; } catch (x) { return ''; } };
  const signedIn = () => X.gem ? !!$('[data-test-id="conversation"], a[href*="SignOutOptions"]') || (!!composer() && !$('a[href*="ServiceLogin"], a[href*="gemini.google.com/signin"], [data-test-id="sign-in-button"], [data-test-id="mavatar-sign-in-button"]'))
    : !!$('[data-testid="profile-button"], [data-testid="accounts-profile-button"], a[href^="/c/"]') || (!!composer() && !$('[data-testid="login-button"], [data-login-button], [data-mobile-auth-entry-action="login"], a[href^="/auth/login"]'));
  const note = () => line($$('[role="alert"], snack-bar-container, .mat-mdc-snack-bar-label').filter(e => e.getClientRects().length).map(e => e.innerText).filter(Boolean).join(' ')).slice(0, 300);

  /** The state of the page with its last [n] messages. */
  // what came over the line is ahead of what the page has drawn
  const ahead = l => { const w = window.__booperWords; if (X.gem || !w || !w.text || Date.now() - w.at > 20000) return l;
    const s = boxed(w.text.replace(/\uE200[\s\S]*?(\uE201|$)/g, '').trim(), convId(), w.id || ''), e = l[l.length - 1]; if (!s || !e) return l;
    if (e.me) { if (w.on) l.push({ id: w.id || 'live', me: false, text: s, images: [], files: [], cards: [] }); }
    else if ((w.on || e.id === w.id) && s.length > e.text.length) e.text = s;
    return l; };
  X.snap = n => { const t = turns(); return JSON.stringify({ wall: wall(), host: location.hostname, path: location.pathname, id: convId(), box: !!composer(), busy: !!stopBtn() || !!$('li[data-message-role="assistant"]:not([data-message-complete])') || (X.gem && !!$('model-response .markdown[aria-busy="true"], section[data-test-id="model-response"][data-turn-status]:not([data-turn-status="settled"]):not([data-turn-status="error"])')), signed: signedIn(), count: t.length,
    mine: t.filter(isMe).length, note: note(), temp: /temporary-chat=true/.test(location.search) || !!$('[data-test-id="temp-chat-on"], .temp-chat-on, temp-chat-indicator'), msgs: ahead(t.slice(Math.max(0, t.length - n)).map((e, i) => turn(e, Math.max(0, t.length - n) + i))) }); };

  // ---------- longer work; answers come through the bridge
  const F = {};
  X.run = (no, name, a) => { Promise.resolve().then(() => F[name](a || {})).then(v => tell({ no, v: v === undefined ? null : v })).catch(e => tell({ no, err: String((e && e.message) || e) })); return true; };
  const tell = o => BooperNative.post('ai', JSON.stringify(o));

  // the page's own list of conversations
  function side() {
    const seen = {};
    return $$(X.gem ? '[data-test-id="conversation"], a[href*="/app/"]' : 'nav a[href*="/c/"], a[href^="/c/"]').map(el => {
      const a = el.closest('a') || $('a', el); let id = a ? (X.gem ? /\/app\/([0-9a-f]{8,})/ : /\/c\/([\w-]+)/).exec(a.getAttribute('href')) : null;
      if (!id && X.gem) id = /c_([0-9a-f]{8,})/.exec(el.getAttribute('jslog') || '');
      if (!id || seen[id[1]]) return null; seen[id[1]] = 1;
      const t = $('.conversation-title, [dir="auto"]', el) || el;
      return { id: id[1], title: named(t).slice(0, 200), at: 0, star: !!$('mat-icon[fonticon="push_pin"], mat-icon[data-mat-icon-name="push_pin"], .pin-icon', el), el };
    }).filter(r => r && r.title);
  }
  // the row's text without its icons: these are drawn from words ("more_vert"), which would end up in the title
  function named(t) {
    const icons = 'mat-icon, .mat-icon, .google-symbols, button, svg, [aria-hidden="true"]';
    const w = document.createTreeWalker(t, NodeFilter.SHOW_TEXT); let out = '';
    while (w.nextNode()) if (!w.currentNode.parentElement.closest(icons)) out += w.currentNode.nodeValue + ' ';
    return line(out).replace(/\b(more_vert|more_horiz|push_pin)\b/g, '').trim();
  }
  const plain = l => l.map(({ el, ...r }) => r);
  const openSide = async () => { if (side().length) return; const b = $('[data-test-id="side-nav-menu-button"], button[data-testid="open-sidebar-button"], button[aria-label="Open sidebar"], button[aria-label="Main menu"]'); if (b && $('bard-sidenav.collapsed, .sidenav-closed, bard-sidenav') || (!X.gem && b)) { click(b); await until(() => side().length, 4000); } };

  // ChatGPT: the page's own requests for the account's conversations
  let pass = null, passAt = 0;
  // the site asks for a person before it shows anything: only the person can answer that, on the site itself
  const wall = () => !X.gem && !composer() && (!!$('#challenge-form, #challenge-stage, #challenge-running, #cf-challenge-running, script[src*="/cdn-cgi/challenge-platform/h/"][src*="orchestrate"]') || !!window._cf_chl_opt || /^just a moment/i.test(document.title));
  async function key() {
    if (pass && Date.now() - passAt < 600000) return pass;
    if (wall()) throw new Error('human');
    const r = await fetch('/api/auth/session', { credentials: 'include' }); if (r.status === 403) throw new Error('human'); const j = await r.json();
    if (!j || !j.accessToken) throw new Error('signed out');
    passAt = Date.now(); X.user = j.user || {}; return pass = j.accessToken;
  }
  async function api(path, method, body) {
    const h = { Authorization: 'Bearer ' + await key() }; const acc = (/(?:^|; )_account=([^;]+)/.exec(document.cookie) || [])[1]; if (acc && acc !== 'personal') h['ChatGPT-Account-Id'] = decodeURIComponent(acc);
    if (body) h['Content-Type'] = 'application/json';
    const r = await fetch('/backend-api' + path, { method: method || 'GET', credentials: 'include', headers: h, body: body ? JSON.stringify(body) : undefined });
    if (r.status === 401) pass = null;
    if (r.status === 403 && (r.headers.get('cf-mitigated') === 'challenge' || /html/.test(r.headers.get('content-type') || ''))) throw new Error('human');
    if (!r.ok) throw new Error('HTTP ' + r.status);
    const t = await r.text(); return t ? JSON.parse(t) : {};
  }
  const when = t => typeof t === 'number' ? Math.round(t * 1000) : (Date.parse(t || '') || 0);
  const row = c => ({ id: c.id || c.conversation_id, title: c.title || '', at: when(c.update_time || c.create_time), star: !!(c.pinned_time || c.is_starred) });

  F.me = async () => {
    if (X.gem) { const a = $('a[aria-label*="Google"][href*="accounts.google.com"]'); const m = a ? /[\w.+-]+@[\w.-]+/.exec(a.getAttribute('aria-label')) : null; return { name: m ? m[0] : '' }; }
    await key(); return { name: X.user.email || X.user.name || '' };
  };
  // Gemini: the list its side bar is filled from, asked for directly; the side bar itself differs from page to page
  async function gemList() {
    const w = window.WIZ_global_data || {}; if (!w.SNlM0e) throw new Error('signed out');
    const prefix = (/^\/u\/\d+/.exec(location.pathname) || [''])[0];
    const out = [], seen = {};
    for (const pinned of [1, 0]) {
      const q = new URLSearchParams({ rpcids: 'MaZiqc', 'source-path': prefix + '/app', hl: 'en', rt: 'c', _reqid: String(100000 + Math.floor(Math.random() * 800000)) });
      if (w.cfb2h) q.set('bl', w.cfb2h); if (w.FdrFJe) q.set('f.sid', w.FdrFJe);
      const body = new URLSearchParams({ 'f.req': JSON.stringify([[['MaZiqc', JSON.stringify([200, null, [pinned, null, 1]]), null, 'generic']]]), at: w.SNlM0e });
      const res = await fetch(prefix + '/_/BardChatUi/data/batchexecute?' + q, { method: 'POST', credentials: 'include', headers: { 'X-Same-Domain': '1' }, body });
      if (!res.ok) throw new Error('HTTP ' + res.status);
      for (const row of (await res.text()).split('\n')) {
        if (row[0] !== '[') continue;
        let parts; try { parts = JSON.parse(row); } catch (e) { continue; }
        for (const part of parts) {
          if (!part || part[1] !== 'MaZiqc' || !part[2]) continue;
          let list; try { list = JSON.parse(part[2])[2]; } catch (e) { continue; }
          for (const c of list || []) {
            const id = String((c && c[0]) || '').replace(/^c_/, ''); if (!id || seen[id]) continue; seen[id] = 1;
            out.push({ id, title: c[1] || '', at: c[5] ? c[5][0] * 1000 : 0, star: !!c[2] });
          }
        }
      }
    }
    return out.sort((a, b) => b.at - a.at);
  }
  F.list = async a => {
    if (X.gem) try {
      const all = await gemList(); const from = a.from || 0;
      if (all.length) return { rows: all.slice(from, from + 50), more: all.length > from + 50 };
    } catch (e) { /* the side bar of the page is read instead */ }
    if (!X.gem) try {
      const j = await api('/conversations?offset=' + (a.from || 0) + '&limit=50&order=updated'); const l = (j.items || []).map(row);
      return { rows: l, more: (a.from || 0) + l.length < (j.total || 0) && l.length > 0 };
    } catch (e) { if (/signed out/.test(e.message)) throw e; await openSide(); const l = side(); if (!l.length) throw e; return { rows: a.from ? [] : plain(l), more: false }; }
    await openSide(); await until(() => side().length || $('a[href*="ServiceLogin"]'), 6000);
    if (a.from) {
      const l = side(); const n = l.length; const b = $('[data-test-id="show-more-button"], button.show-more-button'); if (b) click(b); if (l.length) l[l.length - 1].el.scrollIntoView();
      await until(() => side().length > n, 5000); const all = plain(side()); return { rows: all.slice(a.from), more: all.length > n };
    }
    const l = plain(side()); return { rows: l, more: l.length >= 5 };
  };
  F.find = async a => {
    if (X.gem) { const l = await gemList().catch(() => plain(side())); return { rows: l.filter(r => r.title.toLowerCase().includes(a.q.toLowerCase())) }; }
    const j = await api('/conversations/search?query=' + encodeURIComponent(a.q) + '&cursor='); return { rows: (j.items || []).map(row) };
  };
  // projects, own GPTs, gems, notebooks and the other places of the side bar
  F.places = async () => {
    if (!X.gem) {
      const j = await api('/gizmos/snorlax/sidebar?conversations_per_gizmo=0'); 
      return (j.items || []).map(i => (i.gizmo || {}).gizmo || i.gizmo || i).filter(g => g && g.id).map(g => ({ kind: 'project', title: (g.display || {}).name || g.name || '', path: '/g/' + (g.short_url || g.id) + '/project', id: g.id })).filter(p => p.title);
    }
    await openSide(); const seen = {};
    return $$('bard-sidenav a[href], side-navigation-v2 a[href], side-navigation-content a[href], side-nav-action-button a[href]').map(a => {
      const p = a.getAttribute('href');
      // an icon is a word in the page's symbol font: it is no part of the name
      const bare = a.cloneNode(true); bare.querySelectorAll('mat-icon, .google-symbols, .material-symbols-outlined').forEach(x => x.remove());
      const t = line(a.getAttribute('aria-label') || bare.textContent); if (!/^\//.test(p) || /^\/(app|u\/\d+\/app)(\/|$|\?)/.test(p) || seen[p] || !t) return null; seen[p] = 1;
      const kind = /^\/(u\/\d+\/)?gem\//.test(p) ? 'gem' : /notebook/.test(p) ? 'notebook' : 'page'; return { kind, title: t.slice(0, 80), path: p, id: '' };
    }).filter(Boolean);
  };
  // Codex: its cloud tasks, their answers and changes, and what is left of the limits
  F.codex = async a => {
    const j = await api('/wham/tasks/list?limit=30&task_filter=' + (a.old ? 'archived' : 'current') + (a.cursor ? '&cursor=' + encodeURIComponent(a.cursor) : ''));
    return { cursor: j.cursor || '', rows: (j.items || []).map(t => {
      const s = t.task_status_display || {}, l = s.latest_turn_status_display || {}, d = l.diff_stats || {};
      return { id: t.id, title: t.title || '', at: when(t.updated_at || t.created_at), state: String(l.turn_status || s.state || ''), where: String(s.environment_label || ''), plus: d.lines_added || 0, minus: d.lines_removed || 0, fresh: !!t.has_unread_turn };
    }) };
  };
  const said = l => (l || []).filter(i => i && i.type === 'message').map(i => (i.content || []).map(c => typeof c === 'string' ? c : (c && c.text) || '').join('\n')).filter(Boolean).join('\n\n');
  F.codexTask = async a => {
    const j = await api('/wham/tasks/' + encodeURIComponent(a.id)); const me = j.current_user_turn || {}, it = j.current_assistant_turn || {}, df = j.current_diff_task_turn || {};
    const out = [].concat(it.output_items || [], df.output_items || []); let diff = '';
    for (const o of out) { const d = o && (o.type === 'output_diff' ? o.diff : o.type === 'pr' ? (o.output_diff || {}).diff : ''); if (d) diff = d; }
    const e = it.error || df.error; const t = j.task || {};
    return { title: t.title || '', asked: said(me.input_items), answer: said(it.output_items) || said(df.output_items), diff: String(diff).slice(0, 400000), state: String(it.turn_status || df.turn_status || ''), err: e ? String(e.message || e.code || '') : '',
      pulls: (t.pull_requests || t.external_pull_requests || []).map(p => (p.pull_request || p).url).filter(u => /^https:\/\/github\.com\//.test(u || '')) };
  };
  F.codexPlaces = async () => {
    const j = await api('/wham/environments'); const l = Array.isArray(j) ? j : j.items || j.environments || [];
    return { rows: l.filter(e => e && e.id).map(e => ({ id: e.id, name: e.label || e.id, pin: !!e.is_pinned, branch: (Object.values(e.repo_map || {})[0] || {}).default_branch || '' })) };
  };
  F.codexNew = async a => {
    const j = await api('/wham/tasks', 'POST', { new_task: { environment_id: a.place, branch: a.branch, run_environment_in_qa_mode: false }, input_items: [{ type: 'message', role: 'user', content: [{ content_type: 'text', text: a.text }] }] });
    return { id: (j.task || {}).id || j.id || '' };
  };
  F.codexUse = async () => {
    const j = await api('/wham/usage'); const rows = [];
    const add = (name, r) => ['primary_window', 'secondary_window'].forEach(k => { const w = r && r[k]; if (w) rows.push({ name, percent: Math.round(w.used_percent || 0), secs: w.limit_window_seconds || 0, at: w.reset_at ? w.reset_at * 1000 : w.reset_after_seconds ? Date.now() + w.reset_after_seconds * 1000 : 0 }); });
    add('', j.rate_limit); (j.additional_rate_limits || []).forEach(x => add(x.limit_name || x.metered_feature || '', x.rate_limit));
    const c = j.credits || {}; return { plan: j.plan_type || '', rows, credits: c.unlimited ? 'unlimited' : c.has_credits || Number(c.balance) > 0 ? String(c.balance || '') : '' };
  };
  F.inside = async a => { const j = await api('/gizmos/' + a.id + '/conversations?cursor=0'); return { rows: (j.items || []).map(row) }; };

  // a whole conversation
  // a picture the account may see only with its sign-in: the page fetches it and hands it over, once
  const gotten = {};
  function keepPic(id, url, have) {
    const B = window.__booper; if (!B || !B.hash) return url;
    const key = B.hash('gpt' + id) + '.bin', name = 'bm:' + key;
    if (gotten[key] || (have || []).includes(name)) return name;
    gotten[key] = 1;
    (async () => {
      for (let i = 0; i < 3; i++) {
        try {
          const r = await fetch(url, { credentials: new URL(url, location.href).origin === location.origin ? 'include' : 'omit' }); if (!r.ok) throw new Error('HTTP ' + r.status);
          const b = await r.blob(); const data = await new Promise((ok, no) => { const f = new FileReader(); f.onload = () => ok(f.result); f.onerror = no; f.readAsDataURL(b); });
          BooperNative.post('media', JSON.stringify({ key, data })); return;
        } catch (e) { await sleep(1500); }
      }
      gotten[key] = 0;
    })();
    return name;
  }
  // questions with answers to choose from stand beside the text of a message, not in it
  const asksOf = meta => ((meta || {}).content_references || []).filter(r => r && r.type === 'client_defined_widget' && !/preview/.test(r.category || '') && r.data && r.data.is_streaming_preview !== true && Array.isArray(r.data.questions))
    .flatMap(r => r.data.questions).filter(q => q && q.question).map(q => ({ q: q.question, multi: q.type === 'multi_select', upload: !!q.image_upload,
      options: (q.visual_options ? q.visual_options.map(o => ({ t: o.label || '', pic: o.asset_id || '', url: o.image_url || '' })) : (q.options || []).map(o => ({ t: typeof o === 'string' ? o : (o || {}).label || (o || {}).title || '' }))).filter(o => o.t),
      own: q.allow_custom_text !== false, hint: q.free_text_placeholder || '' }));
  // files ChatGPT made are named by a place in its own machine: here they get an address the app knows how to fetch
  const boxed = (s, conv, msg) => String(s || '').replace(/\]\(sandbox:([^)\n]+)\)/g, (_, p) => '](https://made.booper.invalid/?c=' + encodeURIComponent(conv) + '&m=' + encodeURIComponent(msg) + '&p=' + encodeURIComponent(p.trim().replace(/^\/\/(?=\/)/, '')) + ')');
  F.made = async a => {
    let r; try { r = await api('/conversation/' + a.conv + '/interpreter/download?message_id=' + encodeURIComponent(a.msg) + '&sandbox_path=' + encodeURIComponent(a.path)); } catch (e) { throw /HTTP 404|HTTP 410/.test(e.message) ? new Error('gone') : e; }
    if (!r.download_url) throw new Error('gone');
    const url = new URL(r.download_url, location.href).href;
    try {
      const f = await fetch(url, { credentials: new URL(url).origin === location.origin ? 'include' : 'omit' }); if (!f.ok) return { url };
      const b = await f.blob(); if (b.size > 20e6) return { url };
      return { url, data: await new Promise((ok, no) => { const d = new FileReader(); d.onload = () => ok(d.result); d.onerror = no; d.readAsDataURL(b); }) };
    } catch (e) { return { url }; }
  };
  const clean = s => String(s || '').replace(/\uE200[\s\S]*?\uE201/g, '').replace(/【[^】]*】/g, '').trim();
  F.read = async a => {
    if (X.gem) return null;
    const j = await api('/conversation/' + a.id); const l = []; let n = (j.mapping || {})[j.current_node];
    while (n) { if (n.message) l.unshift(n.message); n = j.mapping[n.parent]; }
    const out = []; let asks = [], making = false;
    const drawn = m => !!(m.image_gen_async || m.image_gen_multi_stream || m.image_gen_task_id || m.ui_card_shimmer);
    for (const m of l) {
      const who = (m.author || {}).role, meta = m.metadata || {}, c = m.content || {}; if (meta.is_visually_hidden_from_conversation && !drawn(meta)) continue;
      const parts = c.parts || []; const text = boxed(clean(parts.filter(p => typeof p === 'string').join('\n')), a.id, m.id); const pics = parts.filter(p => p && p.content_type === 'image_asset_pointer').map(p => String(p.asset_pointer || '').replace(/^.*:\/\//, '').replace(/#/g, '*')).filter(Boolean);
      // a picture being made shows as a tool that has none yet
      if (who === 'user') { asks = []; making = false; } else if (pics.length) making = false; else if (who === 'tool' && drawn(meta)) making = !/fail|cancel|error/i.test(m.status || '');
      if (who === 'assistant') { const a = asksOf(meta); if (a.length) asks = a; }
      if (who === 'user') out.push({ id: m.id, me: true, text, files: (meta.attachments || []).filter(f => !pics.includes(f.id)).map(f => f.name).filter(Boolean), pics, images: [], at: when(m.create_time) });
      else if ((who === 'assistant' && (c.content_type === 'text' || c.content_type === 'multimodal_text') && (!m.recipient || m.recipient === 'all') && (text || pics.length)) || (who === 'tool' && pics.length)) {
        const p = out[out.length - 1];
        // what was said between two steps belongs to the same answer
        if (p && !p.me) { p.text = [p.text, who === 'tool' ? '' : text].filter(Boolean).join('\n\n'); p.pics.push(...pics); p.id = m.id; } else out.push({ id: m.id, me: false, text: who === 'tool' ? '' : text, files: [], pics, images: [], at: when(m.create_time) });
      }
    }
    // signed addresses of the pictures
    const link = async id => { const r = await api('/files/download/' + encodeURIComponent(id).replace(/%2A/g, '*') + '?conversation_id=' + a.id + '&inline=false'); return r.download_url ? new URL(r.download_url, location.href).href : ''; };
    const B = window.__booper;
    const one = async id => {
      // it is on the phone already
      const name = B && B.hash ? 'bm:' + B.hash('gpt' + id) + '.bin' : ''; if (name && (a.have || []).includes(name)) return name;
      try { const u = await link(id); return u ? keepPic(id, u, a.have) : ''; } catch (e) { return ''; }
    };
    await Promise.race([sleep(8000), Promise.all(out.slice(-30).filter(m => m.pics.length).map(async m => { const l = await Promise.all(m.pics.slice(0, 8).map(one)); m.images = l.filter(Boolean); })
      .concat(asks.flatMap(q => q.options).filter(o => o.pic || o.url).map(async o => { o.img = /^https:/.test(o.url) ? o.url : await one(String(o.pic).replace(/^.*:\/\//, '')); })))]);
    return { title: j.title || '', model: j.default_model_slug || '', asks, making, msgs: out.map(({ pics, ...m }) => m) };
  };

  F.models = async () => {
    if (!X.gem) { const j = await api('/models?history_and_training_disabled=false'); return (j.models || []).map(m => ({ id: m.slug, name: m.title || m.slug, about: m.description || '' })); }
    const b = $('[data-test-id="bard-mode-menu-button"] button, button[data-test-id="bard-mode-menu-button"], [data-test-id="bard-mode-menu-button"], bard-mode-switcher button'); if (!b) return [];
    const opts = () => $$('[data-test-id^="bard-mode-option"], .cdk-overlay-container [role="menuitemradio"], .cdk-overlay-container [role="menuitem"], .cdk-overlay-container [role="option"]').filter((e, i, l) => !l.some(o => o !== e && o.contains(e)));
    click(b); await until(() => opts().length, 3000); await sleep(250);
    const l = opts().map((e, i) => { const t = String(e.innerText || '').split('\n').map(line).filter(s => s && !/^[a-z_]+$/.test(s)); return { id: String(i), name: t[0] || '', about: t.slice(1).join(' · ').slice(0, 160), on: e.getAttribute('aria-checked') === 'true' || /is-selected|selected/.test(e.className) }; }).filter(m => m.name);
    X.pick = async i => { if (!opts().length) { click(b); await until(() => opts().length, 3000); } const o = opts()[+i]; if (o) click(o); await sleep(300); };
    const d = $('.cdk-overlay-backdrop'); if (d) d.click(); else document.body.dispatchEvent(new KeyboardEvent('keydown', { key: 'Escape', keyCode: 27, bubbles: true }));
    return l;
  };
  F.model = async a => { if (!X.pick) await F.models(); if (X.pick) await X.pick(a.id); };

  /** Shows conversation [id], a [path], or a new one, on the page. */
  X.go = (id, path, temp, model, hard) => {
    if (X.gem) {
      if (id) { if (convId() === id && !hard) return composer() ? 'here' : 'waits'; const r = hard ? null : side().find(s => s.id === id); if (r) { click(r.el.closest('a') || $('a', r.el) || r.el); return 'moved'; } location.href = '/app/' + id; return 'loads'; }
      if (path) { location.href = path; return 'loads'; }
      if (!hard && !convId() && !turns().length && !temp && !X.wasTemp && location.pathname.replace(/\/$/, '').endsWith('/app')) return composer() ? 'here' : 'waits';
      X.wasTemp = false; location.href = '/app?hl=en'; return 'loads';
    }
    if (id && convId() === id && !model && !hard) return 'here';
    if (!id && !path && !model && location.pathname === '/' && !turns().length && composer() && /temporary-chat=true/.test(location.search) === !!temp) return 'here';
    const q = []; if (temp) q.push('temporary-chat=true'); if (model) q.push('model=' + encodeURIComponent(model));
    const to = (id ? '/c/' + id : path || '/') + (q.length ? '?' + q.join('&') : '');
    if (location.pathname + location.search === to && !turns().length) return 'here';
    const a = id && !q.length && !hard ? $('a[href$="/c/' + id + '"]') : null; if (a) { click(a); return 'moved'; }
    // loading the whole site again takes many seconds: its own router goes there when it is told of a new address.
    // Only from a page without messages, so that those of another conversation are never taken for this one's
    if (id && !q.length && !hard && window.__reactRouterVersion && composer() && !turns().length) {
      const s = { usr: null, key: Math.random().toString(36).slice(2, 10), idx: ((history.state || {}).idx || 0) + 1 };
      history.pushState(s, '', to); dispatchEvent(new PopStateEvent('popstate', { state: s })); return 'turned';
    }
    location.href = to; return 'loads';
  };
  F.temp = async () => {
    if (!X.gem) return true;
    const b = await until(() => $('[data-test-id="temp-chat-button"] button, button[data-test-id="temp-chat-button"], [data-test-id="temp-chat-button"], button[aria-label="Temporary chat"]'), 6000);
    if (!b) throw new Error('no temporary chat'); click(b); X.wasTemp = true; await sleep(700); return true;
  };

  let got = [];
  X.part = (n, s) => { got[n] = s; return n; };
  X.clear = () => { got = []; X.files = []; return true; };
  X.file = (name, mime) => { const bin = atob(got.join('')); got = []; const u = new Uint8Array(bin.length); for (let i = 0; i < bin.length; i++) u[i] = bin.charCodeAt(i); (X.files = X.files || []).push(new File([u], name, { type: mime })); return X.files.length; };
  const ready = b => b && !b.disabled && b.getAttribute('aria-disabled') !== 'true';
  /** Writes into the message box. Editors take what was typed a moment later: only then it is known whether it worked. */
  async function fill(c, text) {
    c.focus();
    if (/^(TEXTAREA|INPUT)$/.test(c.tagName)) { Object.getOwnPropertyDescriptor(c.tagName === 'INPUT' ? HTMLInputElement.prototype : HTMLTextAreaElement.prototype, 'value').set.call(c, text); c.dispatchEvent(new Event('input', { bubbles: true })); return; }
    if (!text) return;
    const there = () => until(() => line(c.innerText), 700);
    const paste = () => { document.execCommand('selectAll', false, null); const dt = new DataTransfer(); dt.setData('text/plain', text); c.dispatchEvent(new ClipboardEvent('paste', { clipboardData: dt, bubbles: true, cancelable: true })); };
    const type = () => { document.execCommand('selectAll', false, null); document.execCommand('insertText', false, text); };
    // these two lose the line breaks of typed text
    const l = c.hasAttribute('data-lexical-editor') || c.classList.contains('ProseMirror') ? [paste, type] : [type, paste];
    for (const f of l) { f(); if (await there()) return; }
    c.innerText = text; c.dispatchEvent(new InputEvent('input', { bubbles: true, data: text, inputType: 'insertText' })); await sleep(80);
  }
  // the menu beside the message box: its tools are offered in the app too
  const plusBtn = () => X.gem ? $('button[aria-controls="upload-file-menu"], uploader button, [data-test-id="upload-menu-button"], button[aria-label*="pload"], button[aria-label*="Add files"]') : $('[data-testid="composer-plus-btn"], button[aria-label="Add files and more"]');
  const items = () => $$('[role="menuitem"], [role="menuitemradio"], [role="menuitemcheckbox"], .cdk-overlay-container [role="menu"] button, upload-card button, toolbox-drawer-item button').filter((e, i, l) => e.getClientRects().length && !l.some(o => o !== e && e.contains(o)));
  const name = e => String(e.getAttribute('aria-label') || e.innerText || '').split('\n').map(line).filter(s => s && !/^[a-z0-9_]+$/.test(s))[0] || '';
  const off = e => e.disabled || e.getAttribute('aria-disabled') === 'true' || e.hasAttribute('data-disabled');
  function shut(b) { const d = $('.cdk-overlay-backdrop'); if (d) d.click(); else if (items().length) { document.dispatchEvent(new KeyboardEvent('keydown', { key: 'Escape', keyCode: 27, bubbles: true })); if (items().length) click(b); } }
  F.tools = async () => {
    const b = plusBtn(); if (!b) return []; click(b); await until(() => items().length, 2500); await sleep(200);
    const l = items().filter(e => !off(e)).map(name).filter(n => n && !/upload|file|drive|photo|sign in|recent|more/i.test(n)); shut(b); return l.filter((n, i) => l.indexOf(n) === i);
  };
  F.tool = async a => { const b = plusBtn(); if (!b) throw new Error('no menu'); click(b); const it = await until(() => items().find(e => name(e) === a.name), 2500); if (!it) { shut(b); throw new Error('no menu'); } click(it); await sleep(400); };
  // Gemini opens the phone's file picker by itself: the files are put into its answer
  async function give(dt, pics) {
    let taken = false; const P = HTMLInputElement.prototype, was = P.click, show = P.showPicker;
    const put = function () { if (this.type !== 'file') return was.call(this); this.files = dt.files; taken = true; this.dispatchEvent(new Event('input', { bubbles: true })); this.dispatchEvent(new Event('change', { bubbles: true })); };
    P.click = put; P.showPicker = put;
    try {
      const hid = $(pics ? '[data-test-id="hidden-local-image-upload-button"]' : '[data-test-id="hidden-local-file-upload-button"]') || $('[data-test-id="hidden-local-file-upload-button"]');
      if (hid) { click(hid); if (await until(() => taken, 1500)) return true; }
      const plus = plusBtn(); if (!plus) return false;
      click(plus);
      const item = await until(() => $('[data-test-id="local-images-files-uploader-button"], [data-test-id="uploader-images-files-button-advanced"] button') || $$('[role="menuitem"], [role="menu"] button').find(e => /upload|file|photo/i.test(e.innerText) && !/drive|sign in/i.test(e.innerText)), 2500);
      if (!item || item.disabled || item.getAttribute('aria-disabled') === 'true') { shut(plus); return false; } click(item); return !!await until(() => taken, 2500);
    } finally { P.click = was; P.showPicker = show; }
  }
  F.fill = async a => { await fill(composer(), a.text); await sleep(200); return composer().innerText; };
  F.send = async a => {
    // the box is drawn a while after the page itself, and a menu that was left open keeps what is typed
    if (X.gem) $$('.cdk-overlay-backdrop').forEach(d => d.click());
    let c = composer(); if (!c && !X.gem && !wall()) document.body.dispatchEvent(new KeyboardEvent('keydown', { key: 'Escape', keyCode: 27, bubbles: true }));
    c = c || await until(composer, X.gem ? 12000 : 6000); if (!c) throw new Error(wall() ? 'human' : 'no box');
    const files = X.files || []; X.files = [];
    if (files.length) {
      const dt = new DataTransfer(); files.forEach(f => dt.items.add(f));
      const pics = files.every(f => f.type.startsWith('image/'));
      if (X.gem) { if (!await give(dt, pics)) { c.focus(); c.dispatchEvent(new ClipboardEvent('paste', { clipboardData: dt, bubbles: true, cancelable: true }));
        if (!await until(() => $('uploader-file-preview, uploader-file-preview-container *, [data-test-id*="file-preview"], [data-test-id*="attachment"], [data-testid*="attachment"]'), 4000)) throw new Error('file not taken'); } }
      else {
      const inp = (pics && $('#octane-mobile-composer-photos-input')) || $('#upload-files, #octane-mobile-composer-files-input') || $$('input[type="file"]').find(i => !i.accept || pics) || $('input[type="file"]');
      if (inp) { inp.files = dt.files; inp.dispatchEvent(new Event('input', { bubbles: true })); inp.dispatchEvent(new Event('change', { bubbles: true })); }
      else { c.focus(); c.dispatchEvent(new ClipboardEvent('paste', { clipboardData: dt, bubbles: true, cancelable: true })); }
      }
      await sleep(1500);
    }
    await fill(c, a.text);
    const was = turns().length, at = convId();
    // the message is on its way once the box is empty, an answer is being written, or the conversation grew
    const left = () => { const n = composer(); return !!a.text && !!n && !line(/^(TEXTAREA|INPUT)$/.test(n.tagName) ? n.value : n.innerText); };
    const gone = () => !!stopBtn() || turns().length > was || convId() !== at || left();
    // files go up first: the button waits for them
    const b = await until(() => { const s = sendBtn(); return ready(s) && !stopBtn() ? s : null; }, files.length ? 90000 : 6000);
    if (b) click(b); else if (files.length) throw new Error(note() || 'file not taken');
    if (await until(gone, b ? 8000 : 300)) return true;
    const n = composer() || c; n.focus(); ['keydown', 'keypress', 'keyup'].forEach(t => n.dispatchEvent(new KeyboardEvent(t, { key: 'Enter', code: 'Enter', keyCode: 13, which: 13, bubbles: true, cancelable: true })));
    if (await until(gone, 4000)) return true;
    const form = n.closest('form'); if (form && form.requestSubmit) { form.requestSubmit(); if (await until(gone, 5000)) return true; }
    throw new Error(note() || 'not sent');
  };
  // Gemini's second way: what the page itself sends when its button is pressed. The answer comes when it is complete.
  F.direct = async a => {
    const w = window.WIZ_global_data || {}; if (!X.gem) throw new Error('not sent'); if (!w.SNlM0e) throw new Error('signed out');
    const prefix = (/^\/u\/\d+/.exec(location.pathname) || [''])[0];
    const ask = async (path, more, req) => {
      const q = new URLSearchParams(Object.assign({ hl: 'en', _reqid: String(100000 + Math.floor(Math.random() * 800000)), rt: 'c' }, more)); if (w.cfb2h) q.set('bl', w.cfb2h); if (w.FdrFJe) q.set('f.sid', w.FdrFJe);
      const r = await fetch(prefix + '/_/BardChatUi/data/' + path + '?' + q, { method: 'POST', credentials: 'include', headers: { 'X-Same-Domain': '1' }, body: new URLSearchParams({ 'f.req': JSON.stringify(req), at: w.SNlM0e }) });
      if (!r.ok) throw new Error('HTTP ' + r.status); return r.text();
    };
    let at = null;
    if (a.id) {
      // an answer belongs to a conversation by the ids of the one before it
      const s = await ask('batchexecute', { rpcids: 'hNvQHb', 'source-path': prefix + '/app/' + a.id }, [[['hNvQHb', JSON.stringify(['c_' + a.id, 1, null, 1, [1], [4], null, 1]), null, 'generic']]]);
      const r = /[^\w]r_[0-9a-f]{10,}/.exec(s), rc = /rc_[0-9a-f]{10,}/.exec(s); if (!r || !rc) throw new Error('not sent');
      at = ['c_' + a.id, r[0].slice(1), rc[0]];
    }
    const s = await ask('assistant.lamda.BardFrontendService/StreamGenerate', {}, [null, JSON.stringify([[a.text], null, at])]);
    let id = '', text = '';
    for (const l of s.split('\n')) {
      if (l[0] !== '[') continue; let parts; try { parts = JSON.parse(l); } catch (e) { continue; }
      for (const p of parts) { if (!p || p[0] !== 'wrb.fr' || !p[2]) continue; let j; try { j = JSON.parse(p[2]); } catch (e) { continue; }
        if (j[1] && j[1][0]) id = String(j[1][0]).replace(/^c_/, ''); const t = j[4] && j[4][0] && j[4][0][1] && j[4][0][1][0]; if (t) text = t; }
    }
    if (!id) throw new Error('not sent');
    return { id, text };
  };
  X.stop = () => { const b = stopBtn(); if (b) click(b.closest('button') || b); return !!b; };
  X.older = () => { const t = turns()[0]; if (!t) return false; t.scrollIntoView(); let n = t; while ((n = n.parentElement)) if (n.scrollHeight > n.clientHeight + 40 && /auto|scroll/.test(getComputedStyle(n).overflowY)) { n.scrollTop = 0; break; } return true; };

  // rename and delete
  F.rename = async a => { if (!X.gem) return api('/conversation/' + a.id, 'PATCH', { title: a.title }); await menu(a.id, '[data-test-id="rename-button"]'); const i = await until(() => $('.cdk-overlay-container input, .cdk-overlay-container textarea'), 3000); if (!i) throw new Error('no menu');
    Object.getOwnPropertyDescriptor(i.tagName === 'INPUT' ? HTMLInputElement.prototype : HTMLTextAreaElement.prototype, 'value').set.call(i, a.title); i.dispatchEvent(new Event('input', { bubbles: true })); await sleep(200); await yes(); };
  F.remove = async a => { if (!X.gem) return api('/conversation/' + a.id, 'PATCH', { is_visible: false }); await menu(a.id, '[data-test-id="delete-button"]'); await yes(); };
  async function menu(id, item) {
    const r = side().find(s => s.id === id); if (!r) throw new Error('not in the list'); r.el.scrollIntoView();
    const box = r.el.closest('.conversation-items-container, .conversation-container') || r.el.parentElement; const b = $('[data-test-id="actions-menu-button"], button[aria-haspopup]', box) || $('button', box); if (!b) throw new Error('no menu'); click(b);
    const o = await until(() => $('.cdk-overlay-container ' + item), 3000); if (!o) throw new Error('no menu'); click(o); await sleep(400);
  }
  async function yes() { const b = await until(() => $('.cdk-overlay-container [data-test-id="confirm-button"], .cdk-overlay-container mat-dialog-actions button:last-of-type'), 4000); if (!b) throw new Error('no menu'); click(b); await sleep(700); }
  return X;
})();
