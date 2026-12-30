/* Live TV with its guide, the guide of one channel, and the player for movies and series. */

const HALF = 1800;
const range = (p) => `${formatTime(startSec(p))} – ${formatTime(stopSec(p))}`;
const programmeTitle = (p) => decodeB64(p.title) || 'Geen programma-informatie';
const tags = (labels) => labels.map((l) => h('span.label', { text: l }));

SCREENS.live = ({ session: wanted }) => {
  let group = null; let channels = []; let made = 0; let query = '';
  let playing = null; // { group, channels, index, muted }
  let version = null; let failed = new Set(); let switches = 0; let tsTried = false; let retries = 0;
  let full = false; let timer = null; let pointed = null; // { channel, programme }
  const about = h('div.live-about'); const actions = line('.live-actions'); const chips = h('div'); const list = h('div.channels'); const ruler = h('div.ruler');
  const banner = h('div.banner.hidden');
  const search = field('Zoek zenders', { onInput: (q) => { query = q; showChannels(); } }); search.classList.add('hidden', 'in-group');
  const scroller = h('div.scroll-y.channel-scroll', { 'data-above': 10, 'data-below': 30 }, list);
  const ui = h('div.live-ui', null, h('div.live-shade'), navBar('live'), h('div.live-head', null, about, actions), chips, search, ruler, scroller);
  const el = h('div.live', null, ui, banner);

  // ---------- Playing ----------

  const channelNow = () => playing && playing.channels[playing.index];
  function load(id, format = Settings.get('format', 'm3u8')) {
    version = id;
    Video.play(Xtream.liveUrl(id, format), { ready: checked, tracks: () => { checked(); drawBanner(); }, error: broken, state: () => { if (Video.el.readyState > 2) retries = 0; }, ended: () => { if (Xtream.isDemo) load(version); else broken(2); } }, { muted: playing.muted });
  }
  function play(next, muted) {
    failed = new Set(); switches = 0; tsTried = false; retries = 0;
    playing = Object.assign({}, next, { muted });
    const id = channelNow().stream_id;
    if (!muted) Store.setLastChannel(playing.group, id);
    load(versionsOf(id)[0].id);
    loadShortEpg(guideId(id));
    marks();
  }
  /** A name can promise more than the picture has. Then go on to a sharper version; next time it starts with that one. */
  function checked() {
    if (!playing || Xtream.isDemo) return;
    const sharper = sharperVersion(version, Video.facts().height, failed);
    if (sharper && switches < 4) { switches++; tsTried = false; load(sharper); }
  }
  function broken(code) {
    if (!playing) return;
    if (code === 2 && Video.el.currentTime > 5 && retries < 3) { retries++; clearTimeout(timer); timer = setTimeout(() => { if (playing) load(version); }, 1000 * retries); return; }
    // The provider may not have this channel as HLS.
    if (!tsTried && !Xtream.isM3u && !Xtream.isDemo) { tsTried = true; load(version, Settings.get('format', 'm3u8') === 'ts' ? 'm3u8' : 'ts'); return; }
    failed.add(version);
    // The same channel in another quality, but not all of them: a wrong password fails everywhere.
    const other = failed.size <= 3 && versionsOf(channelNow().stream_id).find((v) => !failed.has(v.id));
    if (other) { tsTried = false; load(other.id); return; }
    Video.stop();
    // A preview that doesn't work isn't worth a message: nobody asked for it.
    if (playing.muted) { playing = null; marks(); } else toast('Afspeelfout. Probeer het andere streamformaat in Instellingen.', 6000);
  }
  function watch(next) {
    const same = playing && Video.url && channelNow().stream_id === next.channels[next.index].stream_id;
    if (same) { playing = Object.assign({}, next, { muted: false }); Video.el.muted = false; Store.setLastChannel(next.group, channelNow().stream_id); marks(); } else play(next, false);
    setFull(true);
  }
  function zap(step) {
    if (playing.channels.length > 1) play(Object.assign({}, playing, { index: (playing.index + step + playing.channels.length) % playing.channels.length }), false);
    showBanner();
  }
  function setFull(on) {
    full = on;
    el.classList.toggle('full', on);
    if (on) { if (document.activeElement) document.activeElement.blur(); showBanner(); } else {
      banner.classList.add('hidden');
      if (playing && playing.group !== null && playing.group !== group) { group = playing.group; drawChips(); showChannels(); }
      const i = playing ? channels.findIndex((c) => c.stream_id === channelNow().stream_id) : -1;
      while (i >= made && made < channels.length) more();
      Focus.set(list.children[Math.max(0, i)]) || Focus.first();
    }
  }

  // ---------- Banner ----------

  let bannerTimer = null;
  function showBanner() { banner.classList.remove('hidden'); drawBanner(); clearTimeout(bannerTimer); bannerTimer = setTimeout(() => banner.classList.add('hidden'), 6000); }
  function drawBanner() {
    if (!full || !playing) return;
    const c = channelNow(); const { current, next } = nowAndNext(guideId(c.stream_id), nowSeconds());
    banner.innerHTML = '';
    appendChildren(banner, [h('div.number', { text: c.num || playing.index + 1 }), logo(c), h('div.grow.banner-text', null, h('div.banner-name.ellipsis', { text: c.name }),
      current ? [h('div.ellipsis', { text: `${range(current)}  ${programmeTitle(current)}` }), bar((nowSeconds() - startSec(current)) / (stopSec(current) - startSec(current)))] : h('div.muted', { text: 'Geen programma-informatie' }),
      next[0] ? h('div.small.ellipsis', { text: `Hierna  ${formatTime(startSec(next[0]))}  ${programmeTitle(next[0])}` }) : null), h('div.labels', null, tags(Video.labels()))]);
  }

  // ---------- Channels with what is on ----------

  let from = 0;
  const HOURS = 2.5 * 3600;
  function drawRuler() {
    from = Math.floor((nowSeconds() - 900) / HALF) * HALF;
    ruler.innerHTML = '';
    for (let t = from; t < from + HOURS; t += HALF) ruler.appendChild(h('span', { style: { left: ((t - from) / HOURS) * 100 + '%' }, text: formatTime(t) }));
  }
  function strip(row, c) {
    const box = row.lastChild; const { loaded, all = [] } = nowAndNext(guideId(c.stream_id), nowSeconds());
    const now = nowSeconds(); box.innerHTML = '';
    const shown = all.filter((p) => stopSec(p) > from && startSec(p) < from + HOURS);
    appendChildren(box, shown.map((p) => {
      const a = Math.max(from, startSec(p)); const b = Math.min(from + HOURS, stopSec(p)); const on = startSec(p) <= now && stopSec(p) > now;
      const width = ((b - a) / HOURS) * 100;
      return h('div.programme' + (on ? '.on' : '') + (pointed && pointed.channel === c && pointed.programme === p ? '.pointed' : ''), { style: { left: ((a - from) / HOURS) * 100 + '%', width: width + '%' } }, width > 5 ? h('span.ellipsis', { text: programmeTitle(p) }) : null);
    }));
    if (!shown.length) box.appendChild(h('div.programme.none', null, h('span', { text: loaded ? 'Geen programma-informatie' : 'Laden…' })));
    box.appendChild(h('div.now-line', { style: { left: ((now - from) / HOURS) * 100 + '%' } }));
  }
  const inView = window.IntersectionObserver ? new IntersectionObserver((seen) => seen.forEach((x) => { if (x.boundingClientRect.height && x.intersectionRatio > 0) { inView.unobserve(x.target); loadShortEpg(guideId(x.target.channel.stream_id)); } }), { root: null, rootMargin: '200px', threshold: 0.01 }) : null;
  function rowOf(c, i) {
    const row = choice('div.channel', { 'data-key': 'c' + c.stream_id, onOk: () => watch({ group, channels, index: channels.indexOf(c) }), onHold: () => { toggleLiveFavorite(c.stream_id); mark(row); toast(isLiveFavorite(c.stream_id) ? 'Toegevoegd aan favorieten' : 'Verwijderd uit favorieten'); } },
      h('div.channel-number', { text: c.num || i + 1 }), logo(c), h('div.channel-name.ellipsis', { text: c.name }), h('div.channel-star'), h('div.strip'));
    row.channel = c;
    strip(row, c); mark(row);
    if (inView) inView.observe(row); else loadShortEpg(guideId(c.stream_id));
    return row;
  }
  function mark(row) {
    const star = row.children[3]; star.innerHTML = '';
    if (isLiveFavorite(row.channel.stream_id)) star.appendChild(icon('star'));
    row.classList.toggle('playing', !!playing && channelNow().stream_id === row.channel.stream_id);
  }
  const marks = () => Array.from(list.querySelectorAll('.channel')).forEach(mark);
  function more() { const part = channels.slice(made, made + 30); appendChildren(list, part.map((c, i) => rowOf(c, made + i))); made += part.length; }
  function showChannels() {
    const q = Names.search(query);
    channels = liveGroup(group).filter((c) => !q || Names.search(c.name).indexOf(q) >= 0);
    made = 0; list.innerHTML = ''; scroller.scrollTop = 0; more();
    if (!channels.length) list.appendChild(h('p.muted.pad', { text: M.loading ? 'Laden…' : group === FAVORITES_GROUP && !q ? 'Nog geen favorieten. Houd een zender ingedrukt om hem toe te voegen.' : 'Niets gevonden.' }));
    point(channels[0]);
  }
  function drawChips() {
    redraw(chips, groupBar('live', lineup.groups, group, (id) => { group = id; query = ''; search.input.value = ''; search.classList.add('hidden'); drawChips(); showChannels(); },
      choice('div.pill.round', { 'aria-label': 'Zoek zenders', 'data-key': 'search', onOk: () => { search.classList.remove('hidden'); Focus.set(search); search.input.focus(); } }, icon('search'))));
  }

  /** What the remote is on is told at the top. */
  function point(channel, programme) {
    const before = pointed && pointed.channel;
    pointed = channel ? { channel, programme: programme || nowAndNext(guideId(channel.stream_id), nowSeconds()).current } : null;
    [before, channel].forEach((c) => { const row = c && Array.from(list.children).find((r) => r.channel === c); if (row) strip(row, c); });
    const p = pointed && pointed.programme;
    about.innerHTML = '';
    if (!channel) { actions.innerHTML = ''; return; }
    appendChildren(about, [h('div.muted.ellipsis', { text: channel.name + (p ? ` · ${range(p)}` : '') }), h('div.live-title.ellipsis', { text: p ? programmeTitle(p) : channel.name }), p && decodeB64(p.description) ? h('div.small.lines2', { text: decodeB64(p.description) }) : null]);
    const favorite = isLiveFavorite(channel.stream_id);
    redraw(actions, [choice('div.pill.round' + (favorite ? '.selected' : ''), { 'data-key': 'fav', 'aria-label': 'Favoriet', onOk: () => { toggleLiveFavorite(channel.stream_id); marks(); point(channel, p); } }, icon(favorite ? 'star' : 'starOutline')),
      choice('div.pill', { 'data-key': 'guide', onOk: () => openGuide(channel) }, icon('guide'), 'Tv-gids')]);
  }
  const openGuide = (channel) => Router.open('guide', { channel });
  function along(step) {
    const row = Focus.now(); if (!row || !row.channel) return false;
    const { all = [], current } = nowAndNext(guideId(row.channel.stream_id), nowSeconds());
    const shown = all.filter((p) => stopSec(p) > nowSeconds() && startSec(p) < from + HOURS);
    const next = shown[shown.indexOf((pointed && pointed.programme) || current) + step];
    if (next) point(row.channel, next);
    return true;
  }
  list.addEventListener('focusin', (e) => {
    const row = e.target; if (!row.channel) return;
    if (!pointed || pointed.channel !== row.channel) point(row.channel);
    if (Array.prototype.indexOf.call(list.children, row) >= made - 8) more();
  });
  scroller.addEventListener('scroll', () => { if (made < channels.length && scroller.scrollTop + scroller.clientHeight > scroller.scrollHeight - 300) more(); });

  function open() {
    const first = wanted || (playing ? null : firstSession());
    if (group === null || (group !== FAVORITES_GROUP && !lineup.groups.some((g) => String(g.category_id) === group))) group = first && first.group ? first.group : lineup.groups.length ? String(lineup.groups[0].category_id) : FAVORITES_GROUP;
    const had = !full && (!Focus.now() || list.contains(document.activeElement));
    drawChips(); showChannels();
    if (wanted) { const s = wanted; wanted = null; play(s, false); setFull(true); return; }
    if (first && Store.homeVideo && connectionFree() && Router.current && Router.current.el === el) play(first, true);
    if (had) { const i = first ? channels.findIndex((c) => c.stream_id === first.channels[first.index].stream_id) : 0; while (i >= made && made < channels.length) more(); Focus.set(list.children[Math.max(0, i)] && list.children[Math.max(0, i)].channel ? list.children[Math.max(0, i)] : null) || Focus.first(chips); }
  }
  const minute = setInterval(() => { const old = from; drawRuler(); if (old !== from || !el.classList.contains('gone')) Array.from(list.children).forEach((r) => { if (r.channel) { strip(r, r.channel); } }); if (full && !banner.classList.contains('hidden')) drawBanner(); }, 30000);
  const off = onModelChange((what) => {
    if (what === 'lineup' && (!playing || !lineup.groups.some((g) => String(g.category_id) === group) || !channels.length)) open();
    if (what && what.epg !== undefined) {
      Array.from(list.children).forEach((r) => { if (r.channel && guideId(r.channel.stream_id) === what.epg) { strip(r, r.channel); if (pointed && pointed.channel === r.channel && !pointed.programme) point(r.channel); } });
      if (playing && guideId(channelNow().stream_id) === what.epg) drawBanner();
    }
  });

  return {
    el, off,
    start() { drawRuler(); open(); },
    onKey(k) {
      if (full) {
        if (k === KEY.UP || k === KEY.CH_UP) zap(1); else if (k === KEY.DOWN || k === KEY.CH_DOWN) zap(-1);
        else if (k === KEY.BACK) setFull(false);
        else if ([KEY.OK, KEY.LEFT, KEY.RIGHT, 457].indexOf(k) >= 0) showBanner();
        else if (k === 458) openGuide(channelNow());
        else if (k === KEY.PLAY) Video.resume(); else if (k === KEY.STOP) { Video.stop(); playing = null; setFull(false); }
        else return false;
        return true;
      }
      if (k === KEY.LEFT || k === KEY.RIGHT) return along(k === KEY.LEFT ? -1 : 1);
      if (k === KEY.CH_UP || k === KEY.CH_DOWN) { if (Focus.now() && Focus.now().channel) { for (let i = 0; i < 6; i++) Focus.move(k === KEY.CH_UP ? KEY.UP : KEY.DOWN); } return true; }
      return false;
    },
    /** The pointer: a click on the picture shows what is on. */
    onClick() { if (full) showBanner(); },
    pause() { this.was = playing; Video.stop(); playing = null; },
    resume() { if (this.was) { const w = this.was; play(w, w.muted); if (full) showBanner(); } else marks(); },
    hidden() { this.was = playing; Video.stop(); },
    shown() { if (playing) play(playing, playing.muted); },
    destroy() { clearInterval(minute); clearTimeout(timer); clearTimeout(bannerTimer); if (inView) inView.disconnect(); Video.stop(); playing = null; },
  };
};

// ---------- The guide of one channel ----------

SCREENS.guide = ({ channel }) => {
  const list = h('div.scroll-y.guide-list', { 'data-above': 60 }, h('div.pad', null, spinner()));
  const el = h('div', null, h('div.dusk'), header(channel.name, 'Tv-gids', logo(channel)), list);
  const day = (t) => { const s = new Date(t * 1000).toLocaleDateString('nl-NL', { weekday: 'long', day: 'numeric', month: 'long' }); return s[0].toUpperCase() + s.slice(1); };
  function draw(listings) {
    const now = nowSeconds(); const archive = archiveOf(channel.stream_id); const all = withoutOverlaps(listings);
    list.innerHTML = '';
    if (!all.length) { list.appendChild(h('p.muted.pad', { text: 'Geen gidsgegevens beschikbaar voor dit kanaal.' })); return; }
    const at = Math.max(0, all.findIndex((p) => stopSec(p) > now));
    let opened = null;
    all.forEach((p, i) => {
      const start = startSec(p); const stop = stopSec(p); const on = start <= now && stop > now; const past = stop <= now;
      const back_ = past && archive && now - start <= (parseInt(archive.tv_archive_duration, 10) || 1) * 86400;
      if (!i || i === at || day(start) !== day(startSec(all[i - 1]))) list.appendChild(h('h3', { text: day(start) }));
      const text = decodeB64(p.description);
      const item = choice('div.guide-item' + (on ? '.on' : past ? '.past' : '') + (back_ ? '.back' : '') + (i === at ? '.start.open' : ''), {
        onOk: () => {
          if (back_) { Router.open('player', { items: [{ url: Xtream.catchupUrl(archive.stream_id, p.start, start, Math.max(1, Math.round((stop - start) / 60))), title: programmeTitle(p) }], index: 0 }); return; }
          const was = item === opened; if (opened) opened.classList.remove('open'); opened = was ? null : item; if (opened) opened.classList.add('open'); reveal(item);
        },
      }, h('div.guide-time', { text: formatTime(start) }), h('div.grow', null, h('div.strong', { text: programmeTitle(p) }), on ? [h('div.small', { text: `Nu · ${range(p)}` }), bar((now - start) / (stop - start))] : null,
        text ? h('div.small.story', { text }) : null, back_ ? h('div.accent.strong.with-icon', null, icon('replay'), 'Terugkijken') : null));
      if (i === at) opened = item;
      list.appendChild(item);
    });
    if (Router.current.el === el) Focus.set(list.querySelector('.start'));
  }
  Xtream.getFullEpg(guideId(channel.stream_id)).then((r) => draw(r && r.epg_listings), () => draw([]));
  return { el };
};

// ---------- Movies and series ----------

const SIZES_OF_PICTURE = [['original', 'Origineel'], ['fill', 'Schermvullend (randen vallen weg)'], ['zoom', 'Extra inzoomen (bij balken in de film zelf)'], ['stretch', 'Uitrekken (beeld vervormt)'], ['classic', '4:3']];
/** Sizes the element itself, because older TVs only place the video by that. */
function fitPicture(size) {
  const v = Video.el; const W = window.innerWidth; const H = window.innerHeight; const ratio = v.videoWidth && v.videoHeight ? v.videoWidth / v.videoHeight : W / H;
  let w = W; let hgt = H;
  if (size === 'fill' || size === 'zoom') { const s = (size === 'zoom' ? 1.33 : 1); w = Math.max(W, H * ratio) * s; hgt = w / ratio; }
  if (size === 'classic') w = (H * 4) / 3;
  Object.assign(v.style, { width: Math.round(w) + 'px', height: Math.round(hgt) + 'px', left: Math.round((W - w) / 2) + 'px', top: Math.round((H - hgt) / 2) + 'px', objectFit: size === 'stretch' || size === 'classic' ? 'fill' : 'contain' });
}

SCREENS.player = ({ items, index, fromStart }) => {
  const title = h('div.grow.ellipsis'); const quality = h('div.muted'); const times = h('span'); const line_ = h('div'); const cursor = h('div.seek', null, line_);
  const wait = h('div.wait', null, spinner());
  let attempts = 0; let lastAt = 0; let timer = null; let hide = null; let ready = false; let seekTo = null; let seekTimer = null; let shown = false; let subtitlesDone = false; let position = 0; let duration = 0; let failed = false;
  const item = () => items[index];
  const playButton = choice('div.pill.round.start', { 'aria-label': 'Afspelen of pauzeren', onOk: toggle });
  const seekBar = choice('div.seek-bar', { 'aria-label': 'Spoelen', onOk: toggle }, cursor);
  const controls = h('div.controls', null, h('div.player-top', null, title, quality), h('div.player-bottom', null, seekBar, line('.player-buttons', times, h('div.grow'),
    items.length > 1 ? choice('div.pill.round', { 'aria-label': 'Vorige', onOk: () => go(-1) }, icon('prev')) : null,
    choice('div.pill.round', { 'aria-label': '10 seconden terug', onOk: () => skip(-10) }, icon('replay10')), playButton, choice('div.pill.round', { 'aria-label': '30 seconden vooruit', onOk: () => skip(30) }, icon('forward30')),
    items.length > 1 ? choice('div.pill.round', { 'aria-label': 'Volgende', onOk: () => go(1) }, icon('next')) : null, h('div.grow'),
    choice('div.pill.round', { 'aria-label': 'Ondertiteling', onOk: () => tracks('Ondertiteling', Video.subtitles, [[-1, 'Uit']]) }, icon('subtitles')),
    choice('div.pill.round', { 'aria-label': 'Beeldformaat', onOk: () => choose('Beeldformaat', SIZES_OF_PICTURE, Settings.get('picture', 'original'), (v) => { Settings.set('picture', v); fitPicture(v); show(); }) }, icon('ratio')),
    choice('div.pill.round', { 'aria-label': 'Geluidsspoor', onOk: () => tracks('Geluidsspoor', Video.audio, []) }, icon('sound')))));
  const el = h('div.player.quiet', null, wait, controls);

  function tracks(name, kind, extra) {
    const list = kind.list();
    if (!list.length) { toast(name === 'Ondertiteling' ? 'In deze video zit geen ondertiteling die je tv kan tonen.' : 'Deze video heeft maar één geluidsspoor.'); return; }
    choose(name, extra.concat(list.map((t) => [t.index, t.name])), kind.now, (i) => { subtitlesDone = true; kind.choose(i); show(); });
  }
  function load(at) {
    ready = false; seekTo = null; failed = false; wait.classList.remove('hidden');
    title.textContent = item().title;
    Video.play(item().url, {
      ready: () => { ready = true; wait.classList.add('hidden'); fitPicture(Settings.get('picture', 'original')); draw(); },
      tracks: () => { quality.textContent = Video.labels().join('  ·  '); fitPicture(Settings.get('picture', 'original')); startSubtitles(); },
      time: draw, state: () => { wait.classList.toggle('hidden', !!failed || Video.el.readyState > 2 || Video.el.paused); draw(); }, error: broken, ended: () => { if (index < items.length - 1) go(1, true); else { position = duration; Router.back(); } },
    }, { at });
  }
  /** Once per movie or episode, so a choice made while watching stays. */
  function startSubtitles() {
    const want = Settings.get('subtitles', 'auto'); const list = Video.subtitles.list();
    if (subtitlesDone || want === 'auto' || (!list.length && want !== 'off')) return;
    const found = list.find((t) => t.language === (want === 'nl' ? 'Nederlands' : 'Engels'));
    subtitlesDone = true;
    Video.subtitles.choose(want !== 'off' && found ? found.index : -1);
  }
  function begin(at) { attempts = 0; subtitlesDone = false; position = at; duration = 0; load(at); show(); }
  function broken(code) {
    // Cut off: providers do this when they are busy, or still count an earlier stream.
    if (Math.abs(position - lastAt) > 30) attempts = 0;
    lastAt = position;
    if ((code === 2 || (code === 4 && !ready && attempts < 1)) && attempts < 3) { const at = position; clearTimeout(timer); wait.classList.remove('hidden'); timer = setTimeout(() => load(at), [1000, 3000, 6000][attempts++]); return; }
    failed = true; wait.classList.add('hidden');
    toast(code === 3 ? 'Deze video gebruikt een formaat dat je tv niet kan afspelen.' : code === 2 ? 'De video kwam niet verder binnen. Mogelijk is je aanbieder overbelast of is het bestand beschadigd.' : 'Deze video kan niet worden afgespeeld. Mogelijk kent je tv het formaat niet, of weigert je aanbieder de video.', 8000);
    draw(); show();
  }
  function draw() {
    const v = Video.el;
    if (ready && !failed && !v.seeking) { position = v.currentTime; if (isFinite(v.duration) && v.duration > 0) duration = v.duration; }
    const at = seekTo === null ? position : seekTo;
    const t = (s) => { s = Math.max(0, Math.floor(s)); return (s >= 3600 ? Math.floor(s / 3600) + ':' + pad2(Math.floor(s / 60) % 60) : pad2(Math.floor(s / 60))) + ':' + pad2(s % 60); };
    times.textContent = `${t(at)}  ·  ${t(duration)}`;
    line_.style.width = (duration ? (at / duration) * 100 : 0) + '%';
    const paused = v.paused || failed;
    if (playButton.paused !== paused) { playButton.paused = paused; playButton.innerHTML = ''; playButton.appendChild(icon(paused ? 'play' : 'pause')); }
  }
  function show(on = seekBar) {
    clearTimeout(hide);
    if (!shown) { shown = true; el.classList.remove('quiet'); Focus.set(on || playButton); }
    hide = setTimeout(() => { if (!Video.el.paused && !failed && !document.getElementById('dialogHost').lastElementChild) quiet(); }, 4500);
  }
  function quiet() { shown = false; el.classList.add('quiet'); if (document.activeElement) document.activeElement.blur(); }
  function toggle() { if (failed) { attempts = 0; load(position); return; } if (Video.el.paused) Video.resume(); else Video.el.pause(); show(); }
  /** Holding the button goes faster; the video only jumps when it is released. */
  let run = 0; let runAt = 0;
  function skip(step) {
    if (!ready || failed) return;
    run = Date.now() - runAt < 400 ? run + 1 : 0; runAt = Date.now();
    const to = (seekTo === null ? position : seekTo) + step * (run > 25 ? 6 : run > 8 ? 3 : 1);
    seekTo = Math.max(0, duration ? Math.min(duration - 1, to) : to);
    clearTimeout(seekTimer);
    seekTimer = setTimeout(() => { position = seekTo; Video.el.currentTime = seekTo; seekTo = null; }, 450);
    draw(); show();
  }
  /** The place in this one is kept before going to another. */
  function keep(finished) { const w = item().watching; if (w && (ready || position)) stoppedWatching(w, finished ? duration || position : position, duration, items[index + 1] && items[index + 1].watching); }
  function go(step, finished) {
    const next = index + step; if (!items[next]) return;
    keep(finished); index = next;
    if (item().watching) movedTo(item().watching);
    begin(item().watching ? Store.getPosition(positionKey(item().watching)) : 0);
  }
  return {
    el,
    start() {
      const w = item().watching;
      // The place on Home, or else where this episode was left.
      const known = w && getWatching().find((x) => x.key === w.key && (x.episodeId || '') === (w.episodeId || ''));
      begin(fromStart || !w ? 0 : (known && known.position) || Store.getPosition(positionKey(w)));
    },
    onKey(k) {
      if (k === KEY.PLAY) { if (failed) toggle(); else Video.resume(); show(); } else if (k === KEY.PAUSE) { Video.el.pause(); show(); } else if (k === KEY.PLAY_PAUSE) toggle();
      else if (k === KEY.STOP) Router.back();
      else if (k === KEY.FORWARD) skip(30); else if (k === KEY.REWIND) skip(-10);
      else if (k === KEY.CH_UP) go(1); else if (k === KEY.CH_DOWN) go(-1);
      else if (!shown && k === KEY.BACK) return false;
      else if (!shown) { if (k === KEY.LEFT || k === KEY.RIGHT) skip(k === KEY.LEFT ? -10 : 30); else if (k === KEY.OK) show(playButton); else show(); }
      else if (k === KEY.BACK) { if (Video.el.paused || failed) return false; quiet(); } else if (Focus.now() === seekBar && (k === KEY.LEFT || k === KEY.RIGHT)) skip(k === KEY.LEFT ? -10 : 30);
      else { show(); return false; }
      return true;
    },
    onClick() { if (!shown) show(playButton); },
    onMove() { show(playButton); },
    hidden() { keep(); this.at = position; Video.stop(); },
    shown() { load(this.at || 0); show(); },
    destroy() { keep(); clearTimeout(timer); clearTimeout(hide); clearTimeout(seekTimer); Video.stop(); fitPicture('original'); },
  };
};
