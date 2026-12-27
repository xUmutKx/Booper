// Reads and presses the page of Gemini Notebook; Booper draws it itself.
(function () {
  if (window.__bnb) return;
  const $ = (s, r) => (r || document).querySelector(s);
  const $$ = (s, r) => [...(r || document).querySelectorAll(s)];
  const txt = e => e ? (e.textContent || '').replace(/\s+/g, ' ').trim() : '';
  const inline = n => {
    if (n.nodeType === 3) return n.textContent;
    if (n.nodeType !== 1 || /^(BUTTON|MAT-ICON|SVG)$/i.test(n.tagName)) return '';
    const t = [...n.childNodes].map(inline).join('');
    if (!t.trim()) return t;
    if (/^(B|STRONG)$/.test(n.tagName)) return '**' + t.trim() + '** ';
    if (/^(I|EM)$/.test(n.tagName)) return '*' + t.trim() + '* ';
    if (n.tagName === 'CODE') return '`' + t + '`';
    return t;
  };
  const md = el => {
    if (!el) return '';
    const parts = $$('.paragraph, table', el).filter(p => !p.closest('.thinking-chain') && (p.tagName === 'TABLE' || !p.closest('table')));
    if (!parts.length) return txt(el);
    return parts.map(p => {
      if (p.tagName === 'TABLE') {
        const rows = $$('tr', p).map(r => '| ' + $$('th,td', r).map(c => txt(c)).join(' | ') + ' |');
        if (rows.length) rows.splice(1, 0, '|' + ' --- |'.repeat($$('th,td', $('tr', p)).length));
        return rows.join('\n');
      }
      const t = inline(p).replace(/[ \t]+/g, ' ').trim();
      if (!t) return '';
      if (/heading/.test(p.className)) return '### ' + t;
      if (/list-item/.test(p.className)) return '- ' + t;
      return t;
    }).filter(Boolean).join('\n\n').replace(/(^- .*)\n\n(?=- )/gm, '$1\n');
  };
  const books = () => {
    const seen = {};
    return $$('a[href*="/notebook/"]').map(a => {
      const id = (/\/notebook\/([\w-]{8,})/.exec(a.getAttribute('href')) || [])[1];
      const copy = a.cloneNode(true);
      $$('.project-table-emoji, mat-icon', copy).forEach(x => x.remove());
      return { id, title: txt(copy) || a.getAttribute('aria-label') || '' };
    }).filter(b => b.id && b.title && !seen[b.id] && (seen[b.id] = true));
  };
  const sourceRows = () => $$('.single-source-container');
  const made = () => $$('artifact-library-item');
  // how much of the files went up: the page sends them itself, only their progress is counted
  const up = window.__bnbUp = { n: 0, m: {} };
  const big = b => b && (b.size || b.byteLength) || 0;
  const count = (size) => { const k = ++up.n; up.m[k] = { size, sent: 0, on: true }; return up.m[k]; };
  const XS = XMLHttpRequest.prototype.send;
  XMLHttpRequest.prototype.send = function (b) {
    const s = (window.Blob && b instanceof Blob) || b instanceof ArrayBuffer || ArrayBuffer.isView(b) ? big(b) : 0;
    if (s > 0) {
      const r = count(s);
      this.upload.addEventListener('progress', e => { r.sent = Math.min(s, e.loaded); });
      this.addEventListener('load', () => { r.sent = this.status < 400 ? s : 0; });
      this.addEventListener('loadend', () => { r.on = false; });
    }
    return XS.apply(this, arguments);
  };
  const F = window.fetch;
  window.fetch = function (u, o) {
    const b = o && o.body, s = (window.Blob && b instanceof Blob) || b instanceof ArrayBuffer || ArrayBuffer.isView(b) ? big(b) : 0;
    const p = F.apply(this, arguments);
    if (s > 0) { const r = count(s); p.then(() => { r.sent = s; r.on = false; }, () => { r.on = false; }); }
    return p;
  };
  const busyRow = e => !!$('mat-spinner, mat-progress-spinner, mat-progress-bar, [role="progressbar"], [class*="spinner"], [class*="loading"]', e);
  const seenNow = e => !!e.getClientRects().length;
  const items = () => $$('.cdk-overlay-container [role="menuitem"], .cdk-overlay-container [mat-menu-item]').filter(seenNow);
  window.__bnb = {
    resetUp() { up.m = {}; return true; },
    up() {
      const l = Object.values(up.m);
      return JSON.stringify({ active: l.filter(r => r.on).length, sent: l.reduce((a, r) => a + r.sent, 0), total: l.reduce((a, r) => a + r.size, 0), busy: sourceRows().filter(busyRow).length });
    },
    menu(i) { const e = made()[i], b = e && ($('button[aria-haspopup="menu"], .artifact-more-button', e)); if (b) b.click(); return !!b; },
    // the menu's own entry for downloading; asked a second time it takes the PDF among several kinds
    download(second) {
      const l = items(); if (!l.length) return 'wait';
      const pdf = l.find(e => /pdf/i.test(txt(e)));
      const e = second ? pdf : pdf || l.find(e => $$('mat-icon', e).some(i => /^(download|save_alt|file_download|file_save)$/.test(txt(i)))) || l.find(e => /download|indir/i.test(txt(e)));
      if (!e) return 'no';
      e.click(); return 'yes';
    },
    shut() { const b = $('.cdk-overlay-backdrop'); if (b) b.click(); return true; },
    snap() {
      return JSON.stringify({
        host: location.hostname, path: location.pathname,
        books: books(),
        title: txt($('.title-label-inner')),
        summary: txt($('.notebook-summary .summary-content')),
        box: !!$('textarea.query-box-input'),
        msgs: $$('chat-message').map(m => {
          const me = !!$('.from-user-container', m), c = $('.message-text-content', m);
          return { me, text: me ? txt(c) : md(c) };
        }).filter(m => m.text),
        sources: sourceRows().map(e => ({ title: txt($('.source-title', e)), on: !!($('input[type=checkbox]', e) || {}).checked, busy: busyRow(e) })),
        makes: $$('.create-artifact-button-container[aria-label]').map(e => e.getAttribute('aria-label')),
        made: made().map(e => ({ title: txt($('.artifact-title', e)), about: txt($('.artifact-details', e)) }))
      });
    },
    create() { const b = $('.new-notebook-holiday-wrap button, .create-notebook-button button'); if (b) b.click(); return !!b; },
    toggle(i) { const e = sourceRows()[i], c = e && $('input[type=checkbox]', e); if (c) c.click(); return !!c; },
    addSource() { const b = $('.add-source-button button'); if (b) b.click(); return !!b; },
    tab(n) { const b = $('#notebook-mobile-tab-' + n); if (b) b.click(); return !!b; },
    make(label) { const e = $$('.create-artifact-button-container[aria-label]').find(x => x.getAttribute('aria-label') === label); if (e) e.click(); return !!e; },
    open(i) { const e = made()[i], b = e && $('.artifact-stretched-button', e); if (b) b.click(); return !!b; },
    type(text) {
      const t = $('textarea.query-box-input');
      if (!t) return false;
      Object.getOwnPropertyDescriptor(HTMLTextAreaElement.prototype, 'value').set.call(t, text);
      t.dispatchEvent(new Event('input', { bubbles: true }));
      return true;
    },
    send() { const b = $('.submit-button button'); if (b && !b.disabled) { b.click(); return true; } return false; }
  };
})();
