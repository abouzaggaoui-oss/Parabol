/* Remote control: moving between things to choose, holding OK, going back, and the screens. */

const KEY = { LEFT: 37, UP: 38, RIGHT: 39, DOWN: 40, OK: 13, BACK: 461, ESC: 27, CH_UP: 33, CH_DOWN: 34, PLAY: 415, PAUSE: 19, STOP: 413, FORWARD: 417, REWIND: 412, PLAY_PAUSE: 10252 };
const EDGE = 84;

Object.assign(ICONS, {
  replay: '<path d="M12 5V1L7 6l5 5V7c3.31 0 6 2.69 6 6s-2.69 6-6 6-6-2.69-6-6H4c0 4.42 3.58 8 8 8s8-3.58 8-8-3.58-8-8-8z"/>',
  add: '<path d="M19 13h-6v6h-2v-6H5v-2h6V5h2v6h6v2z"/>',
  remove: '<path d="M6 19a2 2 0 0 0 2 2h8a2 2 0 0 0 2-2V7H6v12zM19 4h-3.500l-1-1h-5l-1 1H5v2h14V4z"/>',
  info: '<path d="M12 2a10 10 0 1 0 0 20 10 10 0 0 0 0-20zm1 15h-2v-6h2v6zm0-8h-2V7h2v2z"/>',
  subtitles: '<path d="M20 4H4a2 2 0 0 0-2 2v12c0 1.1.900 2 2 2h16a2 2 0 0 0 2-2V6a2 2 0 0 0-2-2zM4 12h4v2H4v-2zm10 6H4v-2h10v2zm6 0h-4v-2h4v2zm0-4H10v-2h10v2z"/>',
  sound: '<path d="M3 9v6h4l5 5V4L7 9H3zm13.5 3A4.5 4.5 0 0 0 14 7.970v8.050A4.470 4.470 0 0 0 16.5 12zM14 3.230v2.060a7 7 0 0 1 0 13.420v2.060a9 9 0 0 0 0-17.540z"/>',
  ratio: '<path d="M19 12h-2v3h-3v2h5v-5zM7 9h3V7H5v5h2V9zm14-6H3a2 2 0 0 0-2 2v14c0 1.1.900 2 2 2h18a2 2 0 0 0 2-2V5a2 2 0 0 0-2-2zm0 16H3V5h18v14z"/>',
  size: '<path d="M9 4v3h5v12h3V7h5V4H9zm-6 8h3v7h3v-7h3V9H3v3z"/>',
  refresh: '<path d="M17.650 6.350A8 8 0 1 0 19.730 14h-2.080A6 6 0 1 1 12 6c1.660 0 3.140.690 4.220 1.780L13 11h7V4l-2.350 2.350z"/>',
  antenna: '<path d="M12 5a7 7 0 0 0-7 7h2a5 5 0 0 1 10 0h2a7 7 0 0 0-7-7zm1 9.290A2.5 2.5 0 1 0 11 14.290v3.300L7.590 21 9 22.410l3-3 3 3L16.410 21 13 17.590v-3.300zM12 1A11 11 0 0 0 1 12h2a9 9 0 0 1 18 0h2A11 11 0 0 0 12 1z"/>',
  code: '<path d="M9.4 16.6 4.8 12l4.6-4.600L8 6l-6 6 6 6 1.4-1.400zm5.2 0 4.6-4.6-4.6-4.600L16 6l6 6-6 6-1.4-1.400z"/>',
});

// ---------- Moving ----------

const Focus = {
  /** The top layer takes all keys: a dialog, or else the screen. */
  layer() { const d = document.getElementById('dialogHost'); return d.lastElementChild || (Router.current && Router.current.el); },
  items(root) { return Array.from((root || this.layer()).querySelectorAll('.f')).filter((x) => x.offsetWidth > 0); },
  now() { const a = document.activeElement; return a && a.classList.contains('f') && a.isConnected !== false && this.layer().contains(a) ? a : null; },
  set(el) {
    if (!el) return false;
    el.focus();
    reveal(el);
    return true;
  },
  first(root) { const r = root || this.layer(); if (!r) return false; return this.set(r.querySelector('.f.start') || this.items(r)[0]); },
  move(key) {
    const from = this.now();
    if (!from) return this.first();
    const zone = from.closest('.zone');
    const side = key === KEY.LEFT || key === KEY.RIGHT;
    const line = from.closest('.line');
    // Along a row first; at the end of a row nothing jumps to another line.
    if (side && line) { const next = nearest(from, this.items(line), key); if (next) return this.set(next); if (!zone) return true; }
    const inZone = zone && nearest(from, this.items(zone), key);
    const all = this.items();
    // Up and down in one of two columns stay in that column.
    const next = inZone || nearest(from, side || !zone ? all : all.filter((x) => !x.closest('.zone')), key);
    // The other column counts as beside this one, also where it is shorter.
    const sign = key === KEY.LEFT ? -1 : 1;
    const to = next ? next.closest('.zone') : side && zone && this.items().map((x) => x.closest('.zone'))
      .find((z) => z && z !== zone && (z.getBoundingClientRect().left - zone.getBoundingClientRect().left) * sign > 0);
    if (!next && !to) return true;
    if (side && to && to !== zone) return key === KEY.LEFT ? this.set(to.querySelector('.f.selected') || next) : this.first(to);
    return this.set(next);
  },
};

/** The closest one in a direction: first the nearest line, on that line the one straight ahead. */
function nearest(from, list, key) {
  const a = from.getBoundingClientRect();
  const side = key === KEY.LEFT || key === KEY.RIGHT;
  const sign = key === KEY.LEFT || key === KEY.UP ? -1 : 1;
  const ahead = [];
  list.forEach((el) => {
    if (el === from) return;
    const b = el.getBoundingClientRect();
    const gap = side ? (sign > 0 ? b.left - a.right : a.left - b.right) : (sign > 0 ? b.top - a.bottom : a.top - b.bottom);
    if (gap < -8) return;
    const beside = side ? Math.max(0, Math.max(a.top, b.top) - Math.min(a.bottom, b.bottom)) : 0;
    if (side && beside > 0 && Math.min(a.bottom, b.bottom) - Math.max(a.top, b.top) < 4) return;
    ahead.push({ el, gap: Math.max(0, gap), b });
  });
  if (!ahead.length) return null;
  const least = Math.min(...ahead.map((x) => x.gap));
  if (side) return ahead.sort((x, y) => x.gap - y.gap)[0].el;
  const line = ahead.filter((x) => x.gap <= least + 24);
  const middle = (a.left + a.right) / 2;
  const off = (b) => (b.left <= middle && b.right >= middle ? 0 : Math.min(Math.abs(b.left - middle), Math.abs(b.right - middle)));
  const best = line.sort((x, y) => off(x.b) - off(y.b))[0].el;
  // Going to a bar with a chosen one (tabs, groups) lands on that one.
  const bar = best.closest('.bar');
  const chosen = bar && bar !== from.closest('.bar') && bar.querySelector('.f.selected');
  return chosen || best;
}

/** Scrolls just enough to show [el] with some room around it. */
function reveal(el) {
  for (let p = el.parentElement; p; p = p.parentElement) {
    const x = p.classList.contains('scroll-x'); const y = p.classList.contains('scroll-y');
    if (!x && !y) continue;
    const a = el.getBoundingClientRect(); const b = p.getBoundingClientRect();
    if (x) {
      const room = EDGE;
      if (a.left < b.left + room) p.scrollLeft -= b.left + room - a.left; else if (a.right > b.right - room) p.scrollLeft += a.right - (b.right - room);
    } else {
      const above = +(p.dataset.above || 130); const below = +(p.dataset.below || 90);
      const start = el.closest('.top') ? p.scrollTop + a.top : 0;
      if (el.closest('.top')) p.scrollTop -= start;
      else if (a.top < b.top + above) p.scrollTop -= b.top + above - a.top;
      else if (a.bottom > b.bottom - below) p.scrollTop += Math.min(a.bottom - (b.bottom - below), a.top - b.top - above);
    }
  }
}

/** Something to choose. [hold]: holding OK, or the button of the pointer. */
function choice(tag, props, ...children) {
  const p = Object.assign({}, props); const { onOk, onHold } = p;
  delete p.onOk; delete p.onHold;
  const el = h(tag, Object.assign({ tabIndex: 0 }, p), ...children);
  el.classList.add('f');
  el.ok = onOk; el.hold = onHold;
  return el;
}

// ---------- Keys ----------

const Hold = { el: null, timer: null, done: false };
function pressOk(el) {
  if (Hold.el) return; // keeps coming in while the button is held
  Hold.el = el; Hold.done = false;
  if (el.hold) Hold.timer = setTimeout(() => { Hold.done = true; el.hold(); }, 600);
}
function releaseOk() {
  const { el, done } = Hold;
  clearTimeout(Hold.timer); Hold.el = null;
  if (el && !done && el.ok && document.contains(el)) el.ok();
}

const typing = () => { const a = document.activeElement; return a && a.tagName === 'INPUT' ? a : null; };

function onKeyDown(e) {
  let k = e.keyCode;
  if (k === KEY.ESC || (k === 8 && !typing())) k = KEY.BACK; // for trying it out in a browser
  document.body.classList.add('remote');
  const input = typing();
  if (input) {
    if (k === KEY.BACK || k === KEY.UP || k === KEY.DOWN || k === KEY.OK) {
      e.preventDefault();
      const field = input.closest('.f');
      input.blur();
      field.focus();
      if (k === KEY.OK && field.done) field.done();
      else if (k !== KEY.BACK) Focus.move(k === KEY.UP ? KEY.UP : KEY.DOWN);
    }
    return;
  }
  const dialog = document.getElementById('dialogHost').lastElementChild;
  const screen = Router.current;
  if (!dialog && screen && screen.onKey && screen.onKey(k, e)) { e.preventDefault(); return; }
  if (k === KEY.BACK) { e.preventDefault(); if (!e.repeat) back(); return; }
  if (k >= KEY.LEFT && k <= KEY.DOWN) { e.preventDefault(); Focus.move(k); return; }
  if (k === KEY.OK) { e.preventDefault(); const el = Focus.now(); if (el) pressOk(el); else Focus.first(); }
}

function back() {
  const dialog = document.getElementById('dialogHost').lastElementChild;
  if (dialog) { dialog.close(); return; }
  const screen = Router.current;
  if (screen && screen.onBack && screen.onBack()) return;
  Router.back();
}

function listenToRemote() {
  document.addEventListener('keydown', onKeyDown);
  document.addEventListener('keyup', (e) => { if (e.keyCode === KEY.OK) releaseOk(); });
  // The pointer of LG's Magic Remote.
  document.addEventListener('mouseover', (e) => {
    const el = e.target.closest && e.target.closest('.f');
    if (el && el !== document.activeElement && !typing() && Focus.layer().contains(el)) el.focus();
  });
  document.addEventListener('mousedown', (e) => { const el = e.target.closest('.f'); if (el && !typing()) { e.preventDefault(); el.focus(); pressOk(el); } });
  document.addEventListener('mouseup', releaseOk);
  document.addEventListener('wheel', (e) => { const p = e.target.closest && e.target.closest('.scroll-y'); if (p) p.scrollTop += e.deltaY; });
}

// ---------- Screens ----------

const Router = {
  stack: [],
  get current() { return this.stack[this.stack.length - 1]; },
  make(name, params) { const s = SCREENS[name](params || {}); s.name = name; s.el.classList.add('screen'); return s; },
  show(s) {
    document.getElementById('root').appendChild(s.el);
    s.el.classList.remove('gone');
    this.stack.push(s);
    if (s.start) s.start();
    if (!Focus.now()) Focus.first();
  },
  /** On top: going back returns to the same spot. */
  open(name, params) {
    const s = this.current;
    if (s) { s.last = Focus.now(); if (s.pause) s.pause(); s.el.classList.add('gone'); }
    this.show(this.make(name, params));
  },
  drop() { const s = this.stack.pop(); if (s.off) s.off(); if (s.destroy) s.destroy(); s.el.remove(); },
  /** Instead of everything that is open: the tabs. */
  root(name, params) { while (this.stack.length) this.drop(); this.show(this.make(name, params)); },
  back() {
    if (this.stack.length > 1) {
      this.drop();
      const s = this.current;
      s.el.classList.remove('gone');
      if (s.last && document.contains(s.last)) Focus.set(s.last); else Focus.first();
      if (s.resume) s.resume();
    } else if (this.current.name === 'home' || this.current.name === 'accounts' || this.current.name === 'login') {
      dialog('Parabol afsluiten?', '', [['Annuleren'], ['Afsluiten', TV.leave]]);
    } else this.root('home');
  },
};

// ---------- Dialogs ----------

/** [buttons]: [label, action]; the last one is the one that does something. */
function dialog(title, body, buttons) {
  const before = Focus.now();
  const box = h('div.dialog', null, h('h2', { text: title }), typeof body === 'string' ? (body ? h('p', { text: body }) : null) : body,
    h('div.actions.line', null, (buttons || []).map(([label, action], i) => choice('div.pill' + (i === buttons.length - 1 ? '.primary.start' : ''), {
      onOk: () => { layer.close(); if (action) action(); },
    }, label))));
  const layer = h('div.backdrop', null, box);
  layer.close = () => { layer.remove(); if (before && document.contains(before)) Focus.set(before); else Focus.first(); };
  document.getElementById('dialogHost').appendChild(layer);
  Focus.first(layer);
  return layer;
}

/** One out of a list. [options]: [value, label]. */
function choose(title, options, current, onChoose) {
  const layer = dialog(title, h('div.options.scroll-y', { 'data-above': 10, 'data-below': 10 }, options.map(([value, label]) => choice('div.option' + (value === current ? '.selected.start' : ''), {
    onOk: () => { layer.close(); onChoose(value); },
  }, h('span.grow.ellipsis', { text: label }), value === current ? icon('check') : null))), []);
}

/** A text field: OK opens the keyboard of the TV, which also has the voice button. */
function field(placeholder, { value = '', type = 'text', start = false, onInput, onDone } = {}) {
  const input = h('input', { type, placeholder, value, tabIndex: -1, autocomplete: 'off', autocapitalize: 'off', spellcheck: 'false' });
  input.value = value;
  const el = choice('div.field' + (start ? '.start' : ''), { onOk: () => { input.focus(); } }, input);
  el.input = input;
  el.done = onDone || (() => Focus.move(KEY.DOWN));
  if (onInput) input.addEventListener('input', () => onInput(input.value));
  return el;
}

/** Keeps a part of the screen up to date; the remote stays on the same thing. */
function redraw(host, children, keep = true) {
  const at = keep && host.contains(document.activeElement) ? document.activeElement.getAttribute('data-key') : null;
  const had = host.contains(document.activeElement);
  host.innerHTML = '';
  appendChildren(host, [children]);
  if (!had) return;
  const same = at && Array.from(host.querySelectorAll('.f')).find((x) => x.getAttribute('data-key') === at);
  if (same) same.focus(); else if (!Focus.first(host)) Focus.first();
}
