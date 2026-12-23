// Reddit's chat is made of web components, each with its own hidden tree: everything here looks inside them.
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
