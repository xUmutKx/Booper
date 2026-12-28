// Runs before Duet's own page starts, in a window nobody sees: notes how the page asks Claude and what it is told, and can write into its box.
(function () {
  if (window.__duet || !/(^|\.)claude\.ai$/.test(location.hostname)) return;
  const D = window.__duet = { threads: [], heads: {}, sent: null, shape: null, no: 0 };
  // out of sight there are no frames: a timer stands in for them
  const raf = window.requestAnimationFrame.bind(window);
  window.requestAnimationFrame = f => { let done = false; const go = t => { if (!done) { done = true; f(t); } }; setTimeout(() => go(performance.now()), 40); return raf(go); };
  const plain = h => { const o = {}; try { new Headers(h || {}).forEach((v, k) => { if (/^(anthropic-|x-organization-uuid)/.test(k) && !/device|signature|trace/.test(k)) o[k] = v; }); } catch (e) {} return o; };
  const f0 = window.fetch;
  window.fetch = function (a, b) {
    const p = f0.apply(this, arguments);
    try {
      const url = new URL(String((a && a.url) || a), location.href), path = url.pathname;
      if (/\/v1\/code\/channels\//.test(path)) {
        const method = String((b && b.method) || (a && a.method) || 'GET').toUpperCase(), heads = plain((b && b.headers) || (a && a.headers));
        if (method === 'GET' && /\/threads$/.test(path)) p.then(r => { if (r.ok) r.clone().json().then(j => { D.threads.push(j); D.heads = heads; D.query = url.search; }); }).catch(() => {});
        if (method === 'POST' && /\/messages$/.test(path)) {
          const no = ++D.no, note = t => p.then(r => { D.sent = { no, status: r.status }; if (r.ok) { D.heads = heads; try { D.shape = JSON.parse(t); } catch (e) {} } }, () => { D.sent = { no, status: 0 }; });
          if (b && typeof b.body === 'string') note(b.body); else note('');
        }
      }
    } catch (e) {}
    return p;
  };
  const box = () => document.querySelector('div[contenteditable="true"].ProseMirror, [data-testid="chat-input"], div[contenteditable="true"][role="textbox"], div[contenteditable="true"], textarea');
  const words = c => String((c.tagName === 'TEXTAREA' ? c.value : c.innerText) || '').replace(/\s+/g, ' ').trim();
  D.ready = () => box() ? 'y' : '';
  D.write = text => {
    const c = box(); if (!c) return ''; c.focus();
    if (c.tagName === 'TEXTAREA') { Object.getOwnPropertyDescriptor(HTMLTextAreaElement.prototype, 'value').set.call(c, text); c.dispatchEvent(new Event('input', { bubbles: true })); }
    else {
      document.execCommand('selectAll', false, null); document.execCommand('insertText', false, text);
      if (!words(c)) { const d = new DataTransfer(); d.setData('text/plain', text); c.dispatchEvent(new ClipboardEvent('paste', { clipboardData: d, bubbles: true, cancelable: true })); }
    }
    return words(c) === text.replace(/\s+/g, ' ').trim() ? 'y' : words(c) ? 'other' : '';
  };
  D.press = () => {
    const b = Array.from(document.querySelectorAll('button[aria-label], button[type="submit"]')).find(x => /^(send|gönder)/i.test(x.getAttribute('aria-label') || (x.type === 'submit' ? 'send' : '')) && !x.disabled);
    if (b) { b.click(); return 'y'; }
    const c = box(); if (c) c.dispatchEvent(new KeyboardEvent('keydown', { key: 'Enter', code: 'Enter', keyCode: 13, which: 13, bubbles: true, cancelable: true }));
    return 'enter';
  };
  D.state = () => { const c = box(); return JSON.stringify({ sent: D.sent, left: !!c && !words(c), heads: D.heads, query: D.query || '', shape: D.shape, threads: D.threads.length }); };
  D.list = () => JSON.stringify(D.threads);
})();
