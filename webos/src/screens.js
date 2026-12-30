/* Home, accounts, movies and series, title pages, search, settings. Same content and texts as the Android app. */

const TABS = [['home', 'Home'], ['live', 'Live tv'], ['movies', 'Films'], ['series', 'Series']];
const spinner = () => h('div.spinner');
const line = (sel, ...children) => h('div.line' + sel, null, ...children);

function clock() {
  const el = h('div.clock', { text: formatTime(nowSeconds()) });
  const t = setInterval(() => { if (!document.contains(el)) clearInterval(t); else el.textContent = formatTime(nowSeconds()); }, 10000);
  return el;
}
function navBar(current) {
  const profile = Store.activeProfile();
  return h('div.nav.line.bar.top', null,
    h('img.logo-mark', { src: 'img/logo.svg', alt: '' }),
    TABS.map(([name, label]) => choice('div.tab' + (name === current ? '.selected' : ''), { onOk: () => { if (name !== Router.current.name) Router.root(name); } }, label)),
    h('div.grow'),
    choice('div.pill.round', { 'aria-label': 'Zoeken', onOk: () => Router.open('search') }, icon('search')),
    choice('div.pill', { 'aria-label': 'Account wisselen', onOk: () => Router.open('accounts', { from: true }) }, icon('person'), h('span.ellipsis.account', { text: profile ? profile.name : '' })),
    choice('div.pill.round', { 'aria-label': 'Instellingen', onOk: () => Router.open('settings') }, icon('settings')),
    clock());
}
const header = (title, sub, ...extra) => h('div.head.line.top', null,
  choice('div.pill.round', { 'aria-label': 'Terug', onOk: back }, icon('back')), extra,
  h('div.grow', null, sub ? h('div.sub', { text: sub }) : null, h('h1.ellipsis', { text: title })));

/** A picture that only loads when it comes into view: lists can have thousands. */
const pictures = window.IntersectionObserver ? new IntersectionObserver((list) => list.forEach((x) => { if (x.isIntersecting !== false && x.intersectionRatio >= 0 && x.boundingClientRect.width) { pictures.unobserve(x.target); x.target.load(); } }), { rootMargin: '300px' }) : null;
const TINTS = ['#4B4180', '#7A4A24', '#3E6B3B', '#7C3434', '#6A3F6E', '#80601F', '#2F5C78', '#1F6B62'];
function artwork(url, text, sel = '') {
  const el = h('div.art' + sel);
  const name = () => { el.textContent = ''; el.style.background = TINTS[(text || '').length % TINTS.length]; el.appendChild(h('span', { text: text || '' })); };
  if (!url) { name(); return el; }
  el.load = () => { const img = h('img', { alt: text || '' }); img.onerror = name; img.src = url; el.appendChild(img); };
  if (pictures) pictures.observe(el); else el.load();
  return el;
}
function logo(channel) {
  const initials = (channel.name || '?').replace(/^[^A-Za-z0-9]+/, '').split(/\s+/).filter(Boolean).slice(0, 2).map((w) => w[0].toUpperCase()).join('') || '·';
  const el = h('div.logo.ph', { text: initials });
  if (!channel.stream_icon) return el;
  el.load = () => { const img = h('img', { alt: '' }); img.onload = () => { el.textContent = ''; el.classList.remove('ph'); el.appendChild(img); }; img.src = channel.stream_icon; };
  if (pictures) pictures.observe(el); else el.load();
  return el;
}
const bar = (part) => h('div.progress', null, h('div', { style: { width: (Math.max(0, Math.min(1, part)) * 100).toFixed(1) + '%' } }));

// ---------- Home ----------

/** A poster without its name: the name only shows when there is no picture. */
function poster({ key, name, image, caption, progress, rank, saved, sel = '', onOk, onHold }) {
  const art = choice('div.poster' + sel, { 'data-key': key, 'aria-label': name, onOk, onHold }, artwork(image, name),
    rank ? h('div.rank', { text: rank }) : null, saved ? h('div.saved', null, icon('star')) : null, progress ? bar(progress) : null);
  return h('div.tile', null, art, caption === undefined ? null : h('div.caption.ellipsis', { text: caption }));
}
/** Posters from left to right, a part at a time. [hint] tells what holding OK does, while the remote is on the row. */
function posterRow(title, items, make, hint) {
  const note = h('span.hint');
  const row = h('div.posters.scroll-x.line', null, items.map(make));
  row.addEventListener('focusin', (e) => { note.textContent = hint(e.target.getAttribute('data-key')); });
  row.addEventListener('focusout', () => { note.textContent = ''; });
  return h('div.row', null, h('div.row-title', null, h('h3', { text: title }), note), row);
}
const openTitle = (key) => Router.open(key.indexOf('vod:') === 0 ? 'movie' : 'show', { id: +key.split(':')[1] });

function watchingCaption(w) {
  const left = w.duration > 0 ? `nog ${Math.max(1, Math.floor((w.duration - w.position) / 60))} min` : '';
  const episode = w.episodeId ? `${!w.duration && !w.position ? 'Volgende: ' : ''}S${w.season} A${w.episode}` : '';
  return [episode, left].filter(Boolean).join(' · ');
}

SCREENS.home = () => {
  const status = h('div.status');
  const body = h('div');
  const el = h('div', null, h('div.dusk'), h('div.scroll-y.fill', null, navBar('home'), status, body));
  let busy = false;

  async function goOn(w, node) {
    if (busy) return;
    busy = true; node.classList.add('busy');
    const found = await continueQueue(w).catch(() => null);
    busy = false; node.classList.remove('busy');
    if (Router.current.el !== el) return;
    if (found) Router.open('player', found);
    else if (w.key.indexOf('series:') === 0) openTitle(w.key);
    else toast('Je provider is niet bereikbaar. Controleer je internetverbinding.');
  }
  function askRemove(w) {
    dialog(`${Names.title(w.title)} verwijderen?`, 'Deze verdwijnt uit Verder kijken. Je vindt hem nog wel bij Films of Series.', [['Annuleren'], ['Verwijderen', () => {
      const list = getWatching(); const i = list.findIndex((x) => x.key === w.key);
      const next = list[i + 1] || list[i - 1];
      removeWatching(w.key); draw(next && 'watching:' + next.key);
    }]]);
  }
  function save(row, t) {
    const i = row.titles.indexOf(t); const next = row.kind === 'saved' && (row.titles[i + 1] || row.titles[i - 1]);
    toggleFavorite(t.key);
    draw(`${row.kind}:${(next || t).key}`);
  }
  function draw(goTo) {
    if (el.classList.contains('gone')) return;
    updateHome();
    const scroll = {}; Array.from(body.querySelectorAll('.row')).forEach((r) => { scroll[r.getAttribute('data-row')] = r.querySelector('.posters').scrollLeft; });
    const watching = getWatching();
    const rows = watching.length ? [Object.assign(posterRow('Verder kijken', watching, (w) => {
      const tile = poster({ key: 'watching:' + w.key, name: Names.title(w.title), image: w.image, caption: watchingCaption(w), progress: w.duration ? w.position / w.duration : 0, sel: '.large', onHold: () => askRemove(w), onOk: () => goOn(w, tile.firstChild) });
      return tile;
    }, () => 'Houd OK ingedrukt om te verwijderen'), { kind: 'watching' })] : [h('div.row-title', null, h('h3', { text: 'Verder kijken' })), h('p.empty-note', { text: 'Films en series die je start, komen hier te staan. Zo ga je verder waar je was.' })];
    homeRows.forEach((row) => rows.push(Object.assign(posterRow(row.label, row.titles, (t) => poster({
      key: `${row.kind}:${t.key}`, name: Names.title(t.name), image: Info.small(t.image), rank: row.kind === 'top' ? row.titles.indexOf(t) + 1 : 0, saved: isFavorite(t.key), onOk: () => openTitle(t.key), onHold: () => save(row, t),
    }), (key) => (isFavorite(key.slice(row.kind.length + 1)) ? 'Opgeslagen. Houd OK ingedrukt om te verwijderen' : 'Houd OK ingedrukt om op te slaan')), { kind: row.kind })));
    rows.forEach((r) => { if (r.kind) r.setAttribute('data-row', r.kind); });
    // The lists came in while nobody touched the remote yet: start on the posters.
    const first = body.querySelectorAll('.f').length === 0 && !this_.touched;
    redraw(body, rows);
    rows.forEach((r) => { if (r.kind && scroll[r.kind]) r.querySelector('.posters').scrollLeft = scroll[r.kind]; });
    if (goTo) { const node = Array.from(body.querySelectorAll('.f')).find((x) => x.getAttribute('data-key') === goTo); Focus.set(node) || Focus.first(body) || Focus.first(); }
    else if (first || !Focus.now()) Focus.first(body) || Focus.first();
  }
  function drawStatus() {
    const exp = M.userInfo && +M.userInfo.exp_date;
    redraw(status, M.loadError && !M.loading ? h('div.notice.line', null, h('span.grow', { text: 'Je provider is niet bereikbaar. Controleer je internetverbinding.' }), choice('div.pill', { onOk: () => loadAll() }, 'Opnieuw proberen'))
      : M.loading ? h('div.muted.with-spinner', null, spinner(), 'Content laden…')
        : Xtream.isDemo ? h('p.small', { text: "Demo-account: verzonnen zenders en tv-gids. Video's: fragmenten uit open films van de Blender Foundation (CC BY), www.blender.org." })
          : exp && exp - nowSeconds() < 14 * 86400 ? h('p.small', { text: `Abonnement geldig tot ${formatDate(exp)}` }) : null);
  }
  let timer = null;
  const this_ = { touched: false };
  const later = () => { clearTimeout(timer); timer = setTimeout(() => draw(), 50); };
  const off = onModelChange((what) => { if (what === 'data' || what === 'groups') later(); if (what === 'loading' || what === 'data') drawStatus(); });
  const hourly = setInterval(refreshOldTitles, 3600000);
  return {
    el, off,
    onKey() { this_.touched = true; return false; },
    start() { drawStatus(); draw(); setTimeout(refreshOldTitles, 5000); },
    resume() { draw(this.last && document.contains(this.last) ? this.last.getAttribute('data-key') : null); },
    destroy() { clearInterval(hourly); clearTimeout(timer); },
  };
};

// ---------- Accounts ----------

SCREENS.accounts = ({ from }) => {
  const profiles = Store.getProfiles();
  const colors = ['#FF6E40', '#9C8CFF', '#FF3D7F', '#4FD1C5', '#FFB52E'];
  const el = h('div.center', null, h('div.dusk.soft'), h('img.wordmark.corner', { src: 'img/wordmark.svg', alt: 'Parabol' }),
    h('h1.big', { text: 'Wie kijkt er?' }), h('p.muted', { text: 'Kies een account' }),
    line('.accounts',
      profiles.map((p, i) => choice('div.account-card' + (p.id === Store.activeProfileId ? '.start' : ''), {
        onOk: () => { if (!from || p.id !== Store.activeProfileId) activateProfile(p.id); Router.root('home'); },
      }, h('div.avatar', { style: { color: colors[i % colors.length], borderColor: colors[i % colors.length] }, text: (p.name || '?')[0].toUpperCase() }), h('div.ellipsis', { text: p.name }))),
      choice('div.account-card.new', { onOk: () => Router.open('login') }, h('div.avatar.plain', null, icon('add')), h('div', { text: 'Account toevoegen' }))));
  return { el };
};

SCREENS.login = () => {
  let kind = 'xtream'; let busy = false;
  const name = field('Naam voor dit account', { start: true });
  const server = field('Server-URL (bijv. http://server.com:8080)', { type: 'url' });
  const user = field('Gebruikersnaam');
  const password = field('Wachtwoord', { type: 'password' });
  const list = field('Afspeellijst-link (M3U)', { type: 'url' });
  const guide = field('Tv-gids-link (XMLTV, optioneel)', { type: 'url' });
  const error = h('p.error');
  const kinds = line('.kinds.bar');
  const fields = h('div');
  const button = choice('div.pill.primary.wide', { onOk: connect }, 'Verbinden');
  function draw() {
    redraw(kinds, [['xtream', 'Xtream'], ['m3u', 'M3U-link']].map(([k, label]) => choice('div.kind' + (k === kind ? '.selected' : ''), { 'data-key': k, onOk: () => { kind = k; draw(); } }, label)));
    redraw(fields, kind === 'xtream' ? [server, user, password] : [list, guide, h('p.small', { text: 'Leeg laten om de gids uit de afspeellijst te gebruiken.' })]);
  }
  async function connect() {
    if (busy) return;
    busy = true; error.textContent = ''; button.textContent = 'Verbinden…';
    const v = (f) => f.input.value.trim();
    // Connecting changes the address that is in use, so a mistake must not break the current account.
    const old = Store.activeProfile();
    try {
      if (kind === 'xtream') await connectAccount(v(name), v(server), v(user), password.input.value);
      else await connectM3u(v(name) || 'M3U', v(list), v(guide));
      setMine('titlesAt', Date.now());
      Router.root('home');
    } catch (e) {
      if (old) Xtream.configure(old.baseUrl, old.username, old.password, old.kind, old.epgUrl);
      error.textContent = e.message; button.textContent = 'Verbinden';
    }
    busy = false;
  }
  draw();
  const el = h('div.center.login.scroll-y', { 'data-above': 20 }, h('div.login-box', null, h('img.wordmark', { src: 'img/wordmark.svg', alt: 'Parabol' }), h('p.muted', { text: 'Verbind met je provider' }),
    name, kinds, fields, error, button, Router.stack.length ? choice('div.pill.plain.wide', { onOk: back }, 'Annuleren') : null));
  return { el };
};

// ---------- Groups as a row of buttons, with all of them behind the first one ----------

function groupBar(type, groups, selected, onSelect, extra) {
  const all = [[FAVORITES_GROUP, 'Favorieten']].concat(groups.map((g) => [String(g.category_id), String(g.category_name)]));
  return h('div.chips.scroll-x.line.bar', null,
    choice('div.pill.round', { 'aria-label': 'Alle groepen', 'data-key': 'all', onOk: () => groupsDialog(all, selected, onSelect) }, icon('grid')), extra,
    all.slice(0, 60).map(([id, label]) => choice('div.pill' + (id === selected ? '.selected' : ''), { 'data-key': 'g' + id, onOk: () => onSelect(id) }, id === FAVORITES_GROUP ? icon('star') : null, h('span', { text: label }))));
}
function groupsDialog(all, selected, onSelect) {
  const list = h('div.options.scroll-y', { 'data-above': 10, 'data-below': 10 });
  const draw = (q) => {
    list.innerHTML = '';
    const shown = all.filter((g) => !q || Names.search(g[1]).indexOf(Names.search(q)) >= 0).slice(0, 300);
    appendChildren(list, shown.length ? shown.map(([id, label]) => choice('div.option' + (id === selected ? '.selected.start' : ''), { onOk: () => { layer.close(); onSelect(id); } }, h('span.grow.ellipsis', { text: label }))) : [h('p.muted', { text: 'Niets gevonden.' })]);
  };
  draw('');
  const layer = dialog('Groepen', h('div', null, all.length > 8 ? field('Zoek groepen…', { onInput: draw }) : null, list), []);
  layer.classList.add('left');
  Focus.first(list);
}

// ---------- Movies and series ----------

function browse(type) {
  const isVod = type === 'vod';
  const keyOf = (x) => (isVod ? 'vod:' + x.stream_id : 'series:' + x.series_id);
  const items = () => (isVod ? M.vodStreams : M.seriesList);
  const remember = 'group_' + type;
  let group = mine(remember, null); let query = ''; let shown = []; let made = 0;
  const chips = h('div'); const title = h('h2.ellipsis'); const count = h('span.hint'); const grid = h('div.grid');
  const search = field('Zoek titels', { onInput: (q) => { query = q; list(); } }); search.classList.add('hidden', 'in-group');
  const el = h('div', null, h('div.dusk'), h('div.scroll-y.fill', null, navBar(isVod ? 'movies' : 'series'), chips, search, h('div.row-title', null, title, count), grid));
  const groups = () => visibleGroups(type, '').filter((g) => filled.has(String(g.category_id)));
  let filled = new Set();

  function more() {
    const part = shown.slice(made, made + 36); made += part.length;
    appendChildren(grid, part.map((x) => {
      const key = keyOf(x); const name = Names.title(x.name || '');
      const tile = poster({ key, name, image: Info.small(isVod ? x.stream_icon : x.cover), caption: name, saved: isFavorite(key), onOk: () => openTitle(key), onHold: () => {
        toggleFavorite(key);
        const old = tile.querySelector('.saved');
        if (old) old.remove(); else tile.firstChild.appendChild(h('div.saved', null, icon('star')));
      } });
      return tile;
    }));
  }
  function list() {
    const q = Names.search(query);
    shown = uniqueBy(items().filter((x) => (group === FAVORITES_GROUP ? isFavorite(keyOf(x)) && !isGroupHidden(type, x.category_id) : String(x.category_id) === group) && (!q || Names.search(x.name || '').indexOf(q) >= 0)), keyOf);
    made = 0; grid.innerHTML = ''; more();
    const g = groups().find((x) => String(x.category_id) === group);
    title.textContent = group === FAVORITES_GROUP ? 'Favorieten' : g ? g.category_name : '';
    count.textContent = `${shown.length} titels`;
    if (!shown.length) grid.appendChild(h('p.muted', null, M.loading ? 'Laden…' : group === FAVORITES_GROUP && !q ? 'Nog geen favorieten. Houd een titel ingedrukt om hem toe te voegen.' : 'Niets gevonden.'));
  }
  function draw() {
    filled = new Set(items().map((x) => String(x.category_id)));
    const known = groups();
    if (group !== FAVORITES_GROUP && !known.some((g) => String(g.category_id) === group)) group = known.length ? String(known[0].category_id) : FAVORITES_GROUP;
    redraw(chips, groupBar(type, known, group, (id) => { group = id; setMine(remember, id); query = ''; search.input.value = ''; search.classList.add('hidden'); draw(); },
      choice('div.pill.round', { 'aria-label': 'Zoek titels', 'data-key': 'search', onOk: () => { search.classList.remove('hidden'); Focus.set(search); search.input.focus(); } }, icon('search'))));
    const chosen = chips.querySelector('.selected'); if (chosen) reveal(chosen);
    list();
  }
  grid.addEventListener('focusin', (e) => { const i = Array.prototype.indexOf.call(grid.children, e.target.parentNode); if (i >= made - 14) more(); });
  const scroller = el.lastChild;
  scroller.addEventListener('scroll', () => { if (made < shown.length && scroller.scrollTop + scroller.clientHeight > scroller.scrollHeight - 600) more(); });
  const off = onModelChange((what) => { if (what === 'data') { const had = grid.contains(document.activeElement); draw(); if (had) Focus.first(grid); } });
  return { el, off, start() { draw(); Focus.first(grid.querySelector('.f') ? grid : chips); } };
}
SCREENS.movies = () => browse('vod');
SCREENS.series = () => browse('series');

// ---------- The page of a movie or series ----------

const measured = new Map(); // quality per link that was looked at, for as long as the app runs
/** Reads the beginning of a file to tell its picture and sound, when the provider doesn't say. */
function readQuality(url, done) {
  if (measured.has(url)) { done(measured.get(url)); return () => {}; }
  if (!url || !connectionFree()) { done([]); return () => {}; }
  let ended = false; let timer = null;
  const finish = () => { if (ended) return; ended = true; clearTimeout(timer); const found = Video.labels(); if (Video.url === url) Video.stop(); measured.set(url, found); done(found); };
  timer = setTimeout(finish, 12000);
  // The sound is told a moment after the picture.
  Video.play(url, { ready: () => { clearTimeout(timer); timer = setTimeout(finish, TV.isTv ? 1500 : 0); }, error: finish }, { muted: true, preload: true });
  return () => { ended = true; clearTimeout(timer); if (Video.url === url) Video.stop(); };
}

function titlePage({ key, name, image, compact }) {
  let info = {}; let quality = null; let loading = true; let reading = false;
  const text = h('div.grow.facts'); const more = h('div'); const cover = h('div.cover' + (compact ? '.compact' : ''), null, artwork(image, name)); const back_ = h('div');
  const buttons = line('.buttons');
  const el = h('div', null, h('div.dusk'), back_, h('div.scroll-y.fill', { 'data-above': 60 }, h('div.head.top', null, choice('div.pill.round', { 'aria-label': 'Terug', onOk: back }, icon('back'))), h('div.title-top', null, cover, text), more));
  const page = {
    el, more,
    set(change) { ({ info = info, quality = quality, loading = loading, reading = reading } = change); page.draw(); },
    /** [label, icon, action] for playing, and perhaps from the start. */
    play: null, fromStart: null,
    draw() {
      redraw(buttons, [
        page.play && choice('div.pill.primary.start', { 'data-key': 'play', onOk: page.play[1] }, icon('play'), page.play[0]),
        page.fromStart && choice('div.pill', { 'data-key': 'start', onOk: page.fromStart }, icon('replay'), 'Vanaf het begin'),
        choice('div.pill.round', { 'data-key': 'fav', 'aria-label': isFavorite(key) ? 'Verwijderen uit favorieten' : 'Toevoegen aan favorieten', onOk: () => { toggleFavorite(key); page.draw(); } }, icon(isFavorite(key) ? 'star' : 'starOutline')),
      ]);
      const had = buttons.contains(document.activeElement) && document.activeElement;
      const labels = quality && quality.length ? quality : info.quality && info.quality.length ? info.quality : null;
      text.innerHTML = '';
      appendChildren(text, [
        h('h1.big.lines3', { text: name }),
        h('p.muted.large', { text: [info.year, info.minutes ? Info.duration(info.minutes) : null, info.genre].filter(Boolean).join('  ·  ') }),
        h('div.labels', null, info.score ? h('span.score', null, icon('star'), `Score ${info.score.toFixed(1).replace('.', ',')}`) : null,
          labels ? labels.map((l) => h('span.label', { text: l })) : loading ? null : h('span.muted', { text: reading ? 'Beeld en geluid ophalen…' : 'Beeld en geluid: zichtbaar tijdens het afspelen' })),
        buttons,
        info.plot ? h('p.plot' + (compact ? '.lines3' : ''), { text: info.plot }) : loading ? spinner() : h('p.muted', { text: 'Je aanbieder geeft geen beschrijving bij deze titel.' }),
        info.director ? h('p.muted.lines2', { text: `Regie: ${info.director}` }) : null, info.cast ? h('p.muted.lines2', { text: `Met: ${info.cast}` }) : null,
      ]);
      if (had) had.focus();
      if (info.backdrop && !back_.firstChild) appendChildren(back_, [h('div.backdrop-art', { style: { backgroundImage: `url("${info.backdrop.replace(/["\\\n]/g, '')}")` } }), h('div.backdrop-shade')]);
      if (!image && info.image) { image = info.image; cover.innerHTML = ''; cover.appendChild(artwork(image, name)); }
    },
  };
  return page;
}

SCREENS.movie = ({ id }) => {
  const movie = M.vodStreams.find((x) => x.stream_id === id) || { stream_id: id, name: '' };
  const page = titlePage({ key: 'vod:' + id, name: Names.title(movie.name || ''), image: movie.stream_icon });
  const item = movieItem(movie); let stop = () => {}; let gone = false;
  const start = (fromStart) => Router.open('player', { items: [item], index: 0, fromStart });
  function buttons() {
    const w = getWatching().find((x) => x.key === 'vod:' + id);
    page.play = [w && w.position ? `Verder kijken${w.duration ? ` · nog ${Math.max(1, Math.floor((w.duration - w.position) / 60))} min` : ''}` : 'Afspelen', () => start(false)];
    page.fromStart = w && w.position ? () => start(true) : null;
    page.draw();
  }
  return {
    el: page.el,
    start() {
      buttons();
      Xtream.call('get_vod_info', { vod_id: id }).catch(() => null).then((r) => {
        if (gone) return;
        const info = Info.of(r && r.info);
        const known = info.quality && info.quality.length;
        page.set({ info, loading: false, reading: !known });
        if (!known && Router.current.el === page.el) stop = readQuality(item.url, (quality) => { if (!gone) page.set({ quality, reading: false }); });
        else if (!known) page.set({ reading: false });
      });
    },
    pause() { stop(); page.set({ reading: false }); },
    resume() { page.set({ quality: measured.get(item.url) }); buttons(); if (!Focus.now()) Focus.first(); },
    destroy() { gone = true; stop(); },
  };
};

SCREENS.show = ({ id }) => {
  const listed = M.seriesList.find((x) => x.series_id === id) || { name: '' };
  const key = 'series:' + id;
  const page = titlePage({ key, name: Names.title(listed.name || ''), image: listed.cover, compact: true });
  let series = null; let season = null; let items = []; let stop = () => {}; let gone = false; let read = null;
  const going = () => getWatching().find((x) => x.key === key);
  const play = (episodeId, fromStart) => { const index = items.findIndex((x) => x.watching.episodeId === episodeId); if (index >= 0) Router.open('player', { items, index, fromStart }); };

  function tile(e) {
    const info = Info.of(e.info); const w = going(); const now = w && w.episodeId === String(e.id);
    return choice('div.episode' + (now ? '.now' : ''), { 'data-key': 'e' + e.id, onOk: () => play(String(e.id)) },
      withPictures ? h('div.shot', null, artwork(Info.small(info.image), String(e.episode_num || '')), now && w.duration ? bar(w.position / w.duration) : null) : null,
      h('div.episode-text', null, h('div.ellipsis.strong', { text: [e.episode_num, Names.title(e.title || '')].filter(Boolean).join('. ') }),
        h('div.ellipsis.small', { text: [info.minutes ? Info.duration(info.minutes) : null].concat(info.quality || []).filter(Boolean).join(' · ') || ' ' }),
        withPlots ? h('div.small.lines3.story', { text: info.plot || '' }) : null));
  }
  let withPictures = false; let withPlots = false;
  function episodes() {
    const all = seasonsOf(series);
    if (!all.length) { redraw(page.more, h('p.muted.pad', { text: series ? 'Niets gevonden.' : 'Je provider is niet bereikbaar. Controleer je internetverbinding.' })); return; }
    const list = (all.find((s) => s[0] === season) || all[0])[1];
    withPictures = list.some((e) => Info.of(e.info).image); withPlots = list.some((e) => Info.of(e.info).plot);
    const row = h('div.episodes.scroll-x.line', null, list.map(tile));
    redraw(page.more, [
      all.length > 1 ? h('div.chips.scroll-x.line.bar', null, all.map(([s]) => choice('div.pill' + (s === season ? '.selected' : ''), { 'data-key': 's' + s, onOk: () => { season = s; episodes(); } }, `Seizoen ${s}`))) : null,
      h('div.row-title', null, h('h3', { text: `Seizoen ${season} · ${list.length} afleveringen` })), row]);
    const now = row.querySelector('.now'); if (now) row.scrollLeft = now.offsetLeft - EDGE;
  }
  function buttons() {
    const w = going(); const first = items[0] && items[0].watching;
    const at = w && items.some((x) => x.watching.episodeId === w.episodeId) ? w : first;
    page.play = at ? [`${w && at === w ? 'Verder kijken' : 'Afspelen'} · S${at.season} A${at.episode}`, () => play(at.episodeId)] : null;
    page.fromStart = w && at === w && w.position ? () => play(at.episodeId, true) : null;
    page.draw();
  }
  return {
    el: page.el,
    start() {
      page.draw();
      Xtream.getSeriesInfo(id).catch(() => null).then((r) => {
        if (gone) return;
        series = r; items = episodeItems(id, r);
        const w = going(); const all = seasonsOf(r);
        season = w && all.some((s) => s[0] === w.season) ? w.season : all.length ? all[0][0] : null;
        const info = Info.of(r && r.info);
        const known = [].concat(...all.map((s) => s[1])).map((e) => Info.of(e.info).quality).find((q) => q && q.length);
        episodes(); buttons();
        read = items[0] && items[0].url;
        page.set({ info, quality: known, loading: false, reading: !known && !!read });
        if (!known && read && Router.current.el === page.el) stop = readQuality(read, (quality) => { if (!gone) page.set({ quality, reading: false }); });
        const play_ = page.el.querySelector('.start'); if (play_ && Router.current.el === page.el && !page.more.contains(document.activeElement)) Focus.set(play_);
      });
    },
    pause() { stop(); page.set({ reading: false }); },
    resume() { const w = going(); if (w) season = w.season; episodes(); buttons(); const at = w && Array.from(page.more.querySelectorAll('.f')).find((x) => x.classList.contains('now')); if (this.last && !document.contains(this.last)) Focus.set(at) || Focus.first(); },
    destroy() { gone = true; stop(); },
  };
};

// ---------- Search ----------

SCREENS.search = () => {
  let index = null; let timer = null;
  const results = h('div');
  const input = field('Zender, film of serie', { start: true, onInput: () => { clearTimeout(timer); timer = setTimeout(find, 250); }, onDone: () => { find(); if (!Focus.first(results)) input.focus(); } });
  const el = h('div', null, h('div.scroll-y.fill', { 'data-above': 150 }, h('div.head.line.top', null, choice('div.pill.round', { 'aria-label': 'Terug', onOk: back }, icon('back')), input), results));
  function build() {
    const known = new Set(); const live = [];
    lineup.channels.forEach((list) => list.forEach((c) => { if (!known.has(c.stream_id)) { known.add(c.stream_id); live.push(c); } }));
    lineup.main.forEach((_, id) => known.add(id));
    M.liveStreams.forEach((c) => { if (!known.has(c.stream_id) && !isGroupHidden('live', c.category_id) && !Names.isDivider(c.name || '')) live.push(Object.assign({}, c, { name: Names.channel(c.name) })); });
    index = { live: Search.index(live), vod: Search.index(M.vodStreams.filter((x) => !isGroupHidden('vod', x.category_id))), series: Search.index(M.seriesList.filter((x) => !isGroupHidden('series', x.category_id))) };
  }
  const section = (label, found, make) => (found.length ? [h('div.row-title', null, h('h3', { text: label }), h('span.hint', { text: found.length })), h('div.posters.scroll-x.line', null, found.map(make))] : null);
  function channelCard(c) {
    const now = nowAndNext(guideId(c.stream_id), nowSeconds()).current;
    return choice('div.now-card', { 'data-key': 'live:' + c.stream_id, onOk: () => Router.open('live', { session: sessionFor(c) }) },
      h('div.with-logo', null, logo(c), h('span.ellipsis', { text: c.name })), h('div.strong.ellipsis', { text: now ? decodeB64(now.title) : 'Geen programma-informatie' }), now ? bar((nowSeconds() - startSec(now)) / (stopSec(now) - startSec(now))) : null);
  }
  function find() {
    clearTimeout(timer);
    if (!index) build();
    const q = input.input.value.trim();
    if (!q) { redraw(results, h('p.muted.pad', { text: 'Kies het veld en zeg wat je zoekt met de microfoon op het toetsenbord van je tv, of typ het.' })); return; }
    const look = (text) => ['live', 'vod', 'series'].map((k) => Search.find(index[k], text));
    let found = look(q);
    if (!found.some((f) => f.length) && Search.spoken(q) !== q) found = look(Search.spoken(q));
    const [live, vod, series] = found;
    live.slice(0, 8).forEach((c) => loadShortEpg(guideId(c.stream_id)));
    const title = (key, image) => (x) => { const name = Names.title(x.name || ''); return poster({ key: key(x), name, image: Info.small(image(x)), caption: name, saved: isFavorite(key(x)), onOk: () => openTitle(key(x)) }); };
    redraw(results, live.length + vod.length + series.length ? [
      section('Live tv', live, channelCard), section('Films', vod, title((x) => 'vod:' + x.stream_id, (x) => x.stream_icon)), section('Series', series, title((x) => 'series:' + x.series_id, (x) => x.cover)),
    ] : h('p.muted.pad', { text: `Niets gevonden voor ‘${q}’.` }));
  }
  let epg = null;
  const off = onModelChange((what) => { if (what === 'data' || what === 'lineup') index = null; if (what && what.epg && !el.classList.contains('gone')) { clearTimeout(epg); epg = setTimeout(find, 300); } });
  return { el, off, start() { find(); Focus.set(input); }, destroy() { clearTimeout(timer); clearTimeout(epg); } };
};

// ---------- Settings ----------

const SIZES = { small: 18, normal: 20, large: 22.5 };
function applySize() { document.documentElement.style.fontSize = (SIZES[Settings.get('size', 'normal')] || 20) + 'px'; }

SCREENS.settings = () => {
  let current = 'accounts'; let details = false;
  const menu = h('div.menu.zone'); const content = h('div.settings.zone');
  const el = h('div', null, h('div.dusk'), header('Instellingen'), h('div.two', null, menu, h('div.scroll-y.settings-scroll', { 'data-above': 20, 'data-below': 40 }, content)));
  const row = (key, ic, title, text, onOk, end) => choice('div.setting', { 'data-key': key, onOk }, icon(ic), h('div.grow', null, h('div.strong', { text: title }), text ? h('div.small.pre', { text }) : null), end);
  const toggle = (on) => h('div.switch' + (on ? '.on' : ''), { 'aria-label': on ? 'Aan' : 'Uit' }, h('div'));
  const options = (ic, title, text, list, now, set) => h('div.setting.open', null, icon(ic), h('div.grow', null, h('div.strong', { text: title }), h('div.small', { text }),
    line('.options-row', list.map(([v, label]) => choice('div.pill' + (v === now ? '.selected' : ''), { 'data-key': title + v, onOk: () => { set(v); draw(); } }, v === now ? icon('check') : null, label)))));
  const host = (p) => { try { return new URL(p.baseUrl).hostname; } catch (e) { return ''; } };

  const SECTIONS = {
    accounts: ['person', 'Accounts', 'Wie er kijkt en via welke aanbieder', () => Store.getProfiles().map((p) => {
      const active = p.id === Store.activeProfileId; const exp = active && M.userInfo && +M.userInfo.exp_date;
      return line('.account-row', row('a' + p.id, 'person', p.name, [[p.kind === 'm3u' ? 'M3U-link' : p.username, host(p)].filter(Boolean).join(' · '), exp ? `Abonnement tot ${formatDate(exp)}` : ''].filter(Boolean).join('\n'),
        () => { if (!active) { activateProfile(p.id); Router.root('home'); } }, active ? h('span.accent', { text: 'Actief' }) : null),
      choice('div.pill.round', { 'aria-label': 'Verwijderen', 'data-key': 'd' + p.id, onOk: () => dialog(`${p.name} verwijderen?`, 'Hiermee verwijder je ook de favorieten en verborgen groepen van dit account.', [['Annuleren'], ['Verwijderen', () => removeAccount(p.id)]]) }, icon('remove')));
    }).concat([row('new', 'add', 'Account toevoegen', '', () => Router.open('login'))])],
    titles: ['movie', 'Films en series', 'Ondertiteling', () => [options('subtitles', 'Ondertiteling bij het starten', 'Zit deze taal in de film of aflevering, dan staat de ondertiteling meteen aan. Tijdens het kijken kun je altijd wisselen.',
      [['auto', 'Automatisch'], ['nl', 'Nederlands'], ['en', 'Engels'], ['off', 'Uit']], Settings.get('subtitles', 'auto'), (v) => Settings.set('subtitles', v))]],
    live: ['liveTv', 'Live tv', 'Beeld en ontvangst', () => {
      const own = Settings.get('ownGroups', 'on') === 'on';
      return [
        row('own', 'grid', 'Rustige zendergroepen', 'Alleen Nederlands, Sport, PPV en Arabisch (Marokko en Mekka), met elke zender één keer. Zet dit uit om alle groepen van je aanbieder te zien.', () => { Settings.set('ownGroups', own ? 'off' : 'on'); updateLineup(); draw(); }, toggle(own)),
        row('back', 'liveTv', 'Beeld op de achtergrond', 'Speel je laatste zender zonder geluid af achter de gids van Live tv. Niet als alle verbindingen van je abonnement in gebruik zijn.', () => { Store.homeVideo = !Store.homeVideo; draw(); }, toggle(Store.homeVideo)),
        options('antenna', 'Live-streamformaat', 'Wissel als live kanalen niet afspelen.', [['m3u8', 'HLS'], ['ts', 'MPEG-TS']], Settings.get('format', 'm3u8'), (v) => Settings.set('format', v)),
      ];
    }],
    content: ['grid', 'Inhoud en groepen', 'Wat je te zien krijgt', () => {
      const total = ['live', 'vod', 'series'].reduce((n, t) => n + categoriesOf(t).length, 0); const visible = ['live', 'vod', 'series'].reduce((n, t) => n + visibleGroups(t, '').length, 0);
      return [
        row('groups', 'visibility', 'Groepen beheren', 'Kies welke landen en groepen je ziet bij Live tv, Films en Series.' + (total ? `\n${visible} van ${total} groepen zichtbaar` : ''), () => Router.open('groups'), icon('chevron')),
        row('refresh', 'refresh', 'Inhoud vernieuwen', refreshing || M.loading ? 'Bezig met ophalen…' : 'Haalt zenders, films en series opnieuw op bij je aanbieder.', () => refreshAll()),
      ];
    }],
    display: ['size', 'Weergave', "Grootte van de menu's", () => [options('size', 'Menugrootte', "Hoe groot menu's en tekst op deze tv worden getoond.", [['small', 'Klein'], ['normal', 'Normaal'], ['large', 'Groot']], Settings.get('size', 'normal'), (v) => { Settings.set('size', v); applySize(); })]],
    about: ['info', 'Over Parabol', 'Open source en licenties', () => [
      row('licenses', 'code', 'Open source en licenties', 'Parabol is vrije software (GPL-3.0). Bekijk waar de broncode staat en welke onderdelen erin zitten.', () => Router.open('licenses'), icon('chevron')),
      row('version', 'info', `Versie ${parabolAPI.version} voor LG webOS`, details ? [`Browser: ${(/Chrome\/[\d.]+/.exec(navigator.userAgent) || ['onbekend'])[0]} · scherm ${window.innerWidth}×${window.innerHeight}`,
        `Lijsten: ${M.liveStreams.length} zenders, ${M.vodStreams.length} films, ${M.seriesList.length} series`, TV.model ? `Tv: ${TV.model}` : ''].filter(Boolean).join('\n') : 'Technische gegevens. Handig als er iets niet werkt.', () => { details = !details; draw(); }),
    ]],
  };
  function removeAccount(id) {
    const active = id === Store.activeProfileId;
    Store.removeProfile(id);
    Object.keys(localStorage).filter((k) => k.indexOf(id) >= 0).forEach((k) => localStorage.removeItem(k));
    parabolAPI.deleteContent(id).catch(() => {});
    if (!active) { draw(); return; }
    const next = Store.getProfiles()[0];
    if (next) { activateProfile(next.id); Router.root('home'); } else Router.root('login');
  }
  function draw() { redraw(content, SECTIONS[current][3]()); }
  Object.keys(SECTIONS).forEach((k) => {
    const [ic, title, hint] = SECTIONS[k];
    const item = choice('div.menu-item' + (k === current ? '.selected.start' : ''), { onOk: () => Focus.first(content) }, icon(ic), h('div', null, h('div.strong', { text: title }), h('div.small', { text: hint })));
    item.addEventListener('focus', () => { if (current === k) return; menu.querySelector('.selected').classList.remove('selected', 'start'); item.classList.add('selected', 'start'); current = k; draw(); });
    menu.appendChild(item);
  });
  const off = onModelChange((what) => { if (what === 'loading' || what === 'data') draw(); });
  return { el, off, start: draw, resume: draw, onBack() { if (content.contains(document.activeElement)) { Focus.set(menu.querySelector('.selected')); return true; } return false; } };
};

SCREENS.groups = () => {
  let type = 'live'; let query = '';
  const summary = h('div.pill.info'); const tabs = line('.chips.bar'); const countries = h('div.cards'); const single = h('div.cards');
  const search = field('Zoek groepen…', { onInput: (q) => { query = q; draw(); } });
  const el = h('div', null, h('div.scroll-y.fill', null, h('div.head.line.top', null, choice('div.pill.round', { 'aria-label': 'Terug', onOk: back }, icon('back')), h('h1.grow', { text: 'Groepen beheren' }), summary), tabs,
    h('div.pad', null, h('h3', { text: 'Welke landen wil je zien?' }), h('p.small', { text: 'Eén klik zet alle groepen van een land aan of uit.' })), countries,
    h('div.pad', null, h('h3', { text: 'Losse groepen' }), h('p.small', { text: 'Alles tonen en Alles verbergen werken op de groepen die je ziet, dus ook op een zoekresultaat.' }), search,
      line('.buttons', choice('div.pill', { onOk: () => setGroupsHidden(type, shown(), false) }, 'Alles tonen'), choice('div.pill', { onOk: () => setGroupsHidden(type, shown(), true) }, 'Alles verbergen'))), single));
  const shown = () => uniqueBy(categoriesOf(type), (c) => c.category_id).filter((c) => !query || Names.search(String(c.category_name)).indexOf(Names.search(query)) >= 0);
  const toggle = (on, partly) => h('div.switch' + (on ? '.on' : '') + (partly ? '.partly' : ''), null, h('div'));
  function draw() {
    redraw(tabs, [['live', 'Live tv'], ['vod', 'Films'], ['series', 'Series']].map(([t, label]) => choice('div.pill' + (t === type ? '.selected' : ''), { 'data-key': t, onOk: () => { type = t; draw(); } }, `${label} · ${categoriesOf(t).length}`)));
    const all = shown();
    summary.innerHTML = ''; appendChildren(summary, [icon('visibility'), `${visibleGroups(type, '').length} van ${uniqueBy(categoriesOf(type), (c) => c.category_id).length} groepen zichtbaar`]);
    redraw(countries, countryGroups(type).map((c) => choice('div.card', { 'data-key': 'c' + c.code, onOk: () => toggleCountry(type, c) }, h('div.code' + (c.visible ? '.on' : ''), { text: c.code || '–' }),
      h('div.grow', null, h('div.strong.ellipsis', { text: countryName(c.code) }), h('div.small', { text: c.visible === c.total ? `${c.total} groepen · alles zichtbaar` : c.visible ? `${c.visible} van ${c.total} zichtbaar · deels` : `${c.total} groepen · verborgen` })), toggle(c.visible, c.visible && c.visible < c.total))));
    redraw(single, all.length ? all.slice(0, 600).map((c) => choice('div.card', { 'data-key': 's' + c.category_id, onOk: () => toggleGroupHidden(type, c.category_id) }, h('div.grow.ellipsis', { text: c.category_name }), toggle(!isGroupHidden(type, c.category_id)))) : h('p.muted', { text: categoriesOf(type).length ? 'Niets gevonden.' : 'Nog geen groepen geladen.' }));
  }
  const off = onModelChange((what) => { if (what === 'groups' || what === 'data') draw(); });
  return { el, off, start() { draw(); Focus.first(tabs); } };
};

SCREENS.licenses = () => {
  const parts = document.getElementById('licenses').textContent.split(/\n\s*\n/).filter((p) => p.trim());
  // In parts that can be chosen, so a remote can scroll through the text.
  return { el: h('div', null, header('Open source en licenties'), h('div.scroll-y.license-text', { 'data-above': 20 }, parts.map((p, i) => choice('div.part' + (i ? '' : '.start'), null, p)))) };
};
