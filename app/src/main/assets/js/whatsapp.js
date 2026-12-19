Object.assign(B.A, {
  rowSel: '#pane-side [role="listitem"], #pane-side [role="row"]',
  loggedInSel: '#pane-side, #side',
  loginHint: 'Login required',
  rowTitle(el) { const t = el.querySelector('span[title]'); return t ? t.getAttribute('title') : B.parseRow(el).title; },
  rowId(el) { return this.rowTitle(el); },
  rowPreview(el) { const s = B.$$('span[title]', el); return s.length > 1 ? s[s.length - 1].getAttribute('title') : ''; },
  rowUnread(el) { const u = el.querySelector('span[aria-label*="unread" i], span[aria-label*="okunmamış" i]'); return u ? (parseInt(B.txt(u)) || 1) : 0; },
  rowMuted(el) { return !!el.querySelector('span[data-icon*="muted"]'); },
  open(id) {
    const r = this.findRow(id);
    if (r) { B.fire(r.querySelector('[tabindex="-1"], [role="gridcell"], div[tabindex]') || r); return; }
    const s = B.$('#side div[contenteditable="true"]'); if (s) { B.typeInto(s, id); setTimeout(() => { const r2 = this.findRow(id); if (r2) B.fire(r2); }, 1200); }
  },
  close() { document.dispatchEvent(new KeyboardEvent('keydown', { key: 'Escape', code: 'Escape', keyCode: 27, bubbles: true })); },
  msgPane() { return B.$('#main'); },
  messages() {
    const main = B.$('#main'); if (!main) return [];
    return B.$$('div[data-id]', main).filter(e => e.querySelector('.message-in, .message-out')).map(e => {
      const id = e.getAttribute('data-id');
      const out = !!e.querySelector('.message-out') || id.startsWith('true_');
      const pre = e.querySelector('[data-pre-plain-text]'); const ppt = pre ? pre.getAttribute('data-pre-plain-text') : '';
      const time = (ppt.match(/\[(\d{1,2}[:.]\d{2})/) || [])[1] || '';
      const date = (ppt.match(/,\s*([\d./-]{6,10})\]/) || [])[1] || '';
      const sender = out ? '' : ((ppt.match(/\]\s*([^:]+):\s*$/) || [])[1] || '');
      const tx = e.querySelector('span.selectable-text, .copyable-text span[dir]');
      let text = tx ? B.txt(tx) : '';
      const media = B.$$('img[src^="blob:"]', e).filter(i => i.naturalWidth > 80).map(i => ({ type: 'image', src: i.src, w: i.naturalWidth, h: i.naturalHeight }));
      const au = e.querySelector('[data-icon*="audio-play"], [data-icon*="ptt"], [data-icon*="audio"], audio');
      if (!text && au) { const d = (B.txt(e).match(/\b\d{1,2}:\d{2}\b/) || [''])[0]; media.push({ type: 'audio', src: '', dur: d }); }
      if (!text && !media.length && e.querySelector('[data-icon*="video"], video')) text = '🎬 Video';
      if (!text && !media.length && e.querySelector('[data-icon*="document"], [data-icon*="doc"]')) text = '📄 ' + B.txt(e).split('\n')[0];
      if (!text && !media.length) { const st = e.querySelector('img[src^="blob:"]'); if (st) media.push({ type: 'sticker', src: st.src }); }
      const q = e.querySelector('[aria-label*="Quoted" i], [aria-label*="Alıntı" i]');
      const re = e.querySelector('button[aria-label*="reaction" i], [aria-label*="tepki" i]');
      return { id, out, text, time, date, sender, media, quote: q ? B.txt(q).slice(0, 140) : '', react: re ? B.txt(re) : '' };
    }).filter(m => m.text || m.media.length);
  },
  findMsg(id) { return B.$('#main div[data-id="' + CSS.escape(id) + '"]'); },
  composer() { return B.$('#main footer div[contenteditable="true"]'); },
  sendBtn() { const i = B.$('#main footer span[data-icon="send"], #main footer span[data-icon="wds-ic-send-filled"], #main footer button[aria-label="Send"], #main footer button[aria-label="Gönder"]'); return i; },
  mediaSendSel: 'div[role="button"][aria-label="Send"], div[role="button"][aria-label="Gönder"], span[data-icon="send"], span[data-icon="wds-ic-send-filled"]',
  captionBox() { return B.$('div[contenteditable="true"][aria-placeholder*="caption" i], div[contenteditable="true"][aria-placeholder*="açıklama" i]'); },
  scroller() { const m = B.$('#main'); if (!m) return null; const f = m.querySelector('[data-id]'); let n = f; while (n && n !== m) { if (n.scrollHeight > n.clientHeight + 20 && /(auto|scroll)/.test(getComputedStyle(n).overflowY)) return n; n = n.parentElement; } return null; }
});
