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
  window.__bnb = {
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
        sources: sourceRows().map(e => ({ title: txt($('.source-title', e)), on: !!($('input[type=checkbox]', e) || {}).checked })),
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
