/* Parabol Desktop — Live TV (same as the Android app): the channel keeps playing behind the
 * guide, with the groups as chips. Picking a channel opens it full screen; Esc goes back to
 * the guide, and again to Home. */

const LiveState = {
  groupId: null,
  channelQuery: '',
  session: null, // { channels, index, groupId }
  keepSession: false,
  openFullscreen: false, // the session was picked on Home: open it full screen
};

SCREENS.live = () => {
  const el = h('div.screen.over-video.strong');
  const windowLength = 3 * 3600;
  let now = nowSeconds();
  let rowById = new Map();
  let renderedCount = 0;
  let channels = [];
  let listEl = null;
  let rulerEl = null;
  let headEl = null;
  let pointedId = null; // the channel that has (or last had) the focus: shown large above the guide
  let rowObserver = null;
  let sentinelObserver = null;

  if (LiveState.groupId === null) LiveState.groupId = M.lastLiveGroupId;

  const playing = () => (LiveState.session ? LiveState.session.channels[LiveState.session.index] : null);

  function channelsByGroup() {
    const map = new Map();
    M.liveStreams.forEach((s) => {
      const k = String(s.category_id);
      if (!map.has(k)) map.set(k, []);
      map.get(k).push(s);
    });
    return map;
  }

  function currentChannels(byGroup) {
    let list;
    if (LiveState.groupId === FAVORITES_GROUP) list = M.liveStreams.filter((s) => isFavorite('live:' + s.stream_id));
    else list = byGroup.get(String(LiveState.groupId)) || [];
    const q = LiveState.channelQuery.toLowerCase();
    return q ? list.filter((s) => String(s.name).toLowerCase().includes(q)) : list;
  }

  // ---------- Playback ----------

  function play(list, index, silent = false) {
    if (!list.length) return;
    LiveState.session = { channels: list, index, groupId: LiveState.groupId };
    LivePlayer.play(list[index], silent);
    loadShortEpg(list[index].stream_id);
    if (!silent) Store.setLastChannel(LiveState.groupId, list[index].stream_id);
    markPlayingRow();
    renderHead();
    if (silent) LivePlayer.setMode('behind'); else LivePlayer.enterFullscreen();
  }

  function zap(delta) {
    const s = LiveState.session;
    if (!s || s.channels.length < 2) return;
    const i = ((s.index + delta) % s.channels.length + s.channels.length) % s.channels.length;
    s.index = i;
    LivePlayer.play(s.channels[i]);
    loadShortEpg(s.channels[i].stream_id);
    Store.setLastChannel(s.groupId, s.channels[i].stream_id);
    LivePlayer.showBanner();
    renderHead();
    markPlayingRow();
  }

  function openGuide(channel) {
    LiveState.keepSession = !!LiveState.session && !LivePlayer.silent;
    Router.go('guide', { channel });
  }

  LivePlayer.onExitFullscreen = () => {
    const p = playing();
    if (!p) return;
    if (!Store.homeVideo) { LiveState.session = null; LivePlayer.stop(); renderHead(); markPlayingRow(); }
    const row = rowById.get(p.stream_id);
    if (row) { row.scrollIntoView({ block: 'center' }); row.focus({ preventScroll: true }); }
  };

  LivePlayer.bannerBuilder = () => {
    const s = LiveState.session;
    const ch = playing();
    if (!ch) return h('div');
    const epg = nowAndNext(ch.stream_id, nowSeconds());
    const c = epg.current;
    const nx = epg.next[0];
    return h('div.row.gap-16.grow', null,
      h('div.num', { text: String(ch.num || s.index + 1) }),
      channelLogo(ch, 56),
      h('div.grow', null,
        h('div.name.ellipsis', { text: ch.name }),
        c ? [h('div.line.ellipsis', { text: `${formatTime(startSec(c))} – ${formatTime(stopSec(c))}   ${decodeB64(c.title)}` }),
          progressBar(startSec(c), stopSec(c), nowSeconds())]
          : h('div.line', { style: { opacity: 0.7 }, text: epg.loaded ? 'Geen tv-gids beschikbaar' : '' }),
        nx ? h('div.next.ellipsis', { text: `Hierna  ${formatTime(startSec(nx))}  ${decodeB64(nx.title)}` }) : null
      )
    );
  };

  // ---------- Rendering ----------

  function render() {
    const byGroup = channelsByGroup();
    const counts = new Map();
    byGroup.forEach((v, k) => counts.set(k, v.length));
    const favCount = M.liveStreams.filter((s) => isFavorite('live:' + s.stream_id)).length;

    // Open on a group straight away so the channel list isn't empty.
    if (LiveState.groupId === null || (LiveState.groupId !== FAVORITES_GROUP && !visibleGroups('live', '').some((g) => String(g.category_id) === String(LiveState.groupId)))) {
      const first = visibleGroups('live', '')[0];
      LiveState.groupId = favCount ? FAVORITES_GROUP : first ? first.category_id : null;
    }
    M.lastLiveGroupId = LiveState.groupId;
    channels = currentChannels(byGroup);
    el.innerHTML = '';
    el.appendChild(topNav('live'));
    headEl = h('div.guide-head');
    el.appendChild(headEl);
    el.appendChild(groupChips({
      type: 'live',
      selectedId: LiveState.groupId,
      favoritesCount: favCount,
      counts,
      query: LiveState.channelQuery,
      placeholder: 'Zoek zenders…',
      onQuery: (q) => {
        LiveState.channelQuery = q;
        channels = currentChannels(channelsByGroup());
        renderList();
      },
      onSelect: (id) => {
        LiveState.groupId = id;
        LiveState.channelQuery = '';
        pointedId = null;
        render();
        const first = listEl.querySelector('.ch-row');
        if (first) first.focus();
      },
    }));
    rulerEl = h('div.ruler');
    listEl = h('div.list.guide-list');
    el.appendChild(rulerEl);
    el.appendChild(listEl);
    renderList();
    renderHead();
  }

  function renderList() {
    if (!listEl) return;
    const scroll = listEl.scrollTop;
    listEl.innerHTML = '';
    rowById = new Map();
    if (rowObserver) rowObserver.disconnect();
    if (sentinelObserver) sentinelObserver.disconnect();
    rulerEl.classList.toggle('hidden', !channels.length);
    renderRuler();

    if (!channels.length) {
      listEl.appendChild(h('div.empty', {
        text: LiveState.groupId === FAVORITES_GROUP && !LiveState.channelQuery
          ? 'Nog geen favorieten. Klik met rechts op een zender of gebruik de ster.'
          : 'Niets gevonden.',
      }));
      return;
    }
    rowObserver = new IntersectionObserver((entries) => {
      entries.forEach((en) => { if (en.isIntersecting) loadShortEpg(Number(en.target.dataset.id)); });
    }, { root: listEl, rootMargin: '200px' });
    renderedCount = 0;
    appendRows(Math.max(120, Math.ceil(scroll / 60) + 60));
    listEl.scrollTop = scroll;
  }

  function appendRows(n) {
    const end = Math.min(channels.length, renderedCount + n);
    const old = listEl.querySelector('.sentinel');
    if (old) old.remove();
    for (let i = renderedCount; i < end; i++) {
      const row = buildRow(channels[i], i);
      listEl.appendChild(row);
    }
    renderedCount = end;
    if (renderedCount < channels.length) {
      const sentinel = h('div.sentinel', { style: { height: '1px' } });
      listEl.appendChild(sentinel);
      if (sentinelObserver) sentinelObserver.disconnect();
      sentinelObserver = new IntersectionObserver((en) => { if (en[0].isIntersecting) appendRows(150); }, { root: listEl, rootMargin: '400px' });
      sentinelObserver.observe(sentinel);
    }
  }

  function windowStart() { return now - (now % 1800); }

  function renderRuler() {
    rulerEl.innerHTML = '';
    if (!Store.homeVideo) {
      rulerEl.appendChild(h('div.columns', null, ['Nu', 'Straks', 'Daarna'].map((t) => h('div', { text: t }))));
      return;
    }
    const inner = h('div.ruler-inner');
    const ws = windowStart();
    for (let t = ws; t < ws + windowLength; t += 1800) {
      inner.appendChild(h('div.t', { style: { left: ((t - ws) / windowLength * 100) + '%' }, text: formatTime(t) }));
    }
    inner.appendChild(h('div.now-line', { style: { left: ((now - ws) / windowLength * 100) + '%' } }));
    rulerEl.appendChild(inner);
  }

  function buildRow(ch, index) {
    const p = playing();
    const isPlaying = p && p.stream_id === ch.stream_id;
    const fav = isFavorite('live:' + ch.stream_id);
    const number = ch.num || index + 1;
    const row = h('button.ch-row' + (isPlaying ? '.playing' : ''), {
      'data-id': ch.stream_id,
      title: ch.name,
      onclick: () => play(channels, index),
      onfocus: () => { pointedId = ch.stream_id; renderHead(); },
      oncontextmenu: (e) => {
        e.preventDefault();
        toggleFavorite('live:' + ch.stream_id);
        toast(isFavorite('live:' + ch.stream_id) ? `${ch.name} toegevoegd aan favorieten` : `${ch.name} verwijderd uit favorieten`);
      },
    });

    row.appendChild(h('div.ch-ident', null,
      h('div.ch-num', { text: String(number) }),
      channelLogo(ch, 40),
      h('div.ch-name.grow', { text: ch.name }),
      fav ? h('span.fav-star', null, icon('star')) : null));
    row.appendChild(Store.homeVideo ? buildStrip(ch) : buildNowNext(ch));
    rowById.set(ch.stream_id, row);
    if (rowObserver) rowObserver.observe(row);
    return row;
  }

  /** Without video in the background: now, next and later as calm columns. */
  function buildNowNext(ch) {
    const epg = nowAndNext(ch.stream_id, now);
    return h('div.columns', null, [epg.current, epg.next[0], epg.next[1]].map((x, i) => h('div' + (i === 0 && x ? '.now' : ''), null,
      h('div.ttl.ellipsis', { text: x ? decodeB64(x.title) : i === 0 && epg.loaded ? 'Geen tv-gids' : '' }),
      x ? h('div.at', { text: formatTime(startSec(x)) }) : null)));
  }

  /** The coming programmes of one channel as blocks on the shared time window. */
  function buildStrip(ch) {
    const strip = h('div.strip');
    const ws = windowStart();
    const we = ws + windowLength;
    const cached = M.epgCache.get(ch.stream_id);
    const listings = cached ? cached.listings : null;
    const visible = (listings || []).filter((x) => stopSec(x) > ws && startSec(x) < we);
    if (!visible.length) strip.appendChild(h('div.no-epg', { text: listings ? 'Geen tv-gids' : '' }));
    visible.forEach((x) => {
      const s = Math.max(startSec(x), ws);
      const e = Math.min(stopSec(x), we);
      if (e <= s) return;
      const isNow = startSec(x) <= now && stopSec(x) > now;
      const left = (s - ws) / windowLength * 100;
      const width = (e - s) / windowLength * 100;
      // Start the title after the line that marks "now", unless that leaves no room for it.
      const nowAt = (now - ws) / windowLength * 100;
      const pad = isNow && left + width - nowAt > 6.5 ? `calc((100cqw * ${(nowAt - left) / 100}) + 12px)` : '12px';
      strip.appendChild(h('div.prog' + (isNow ? '.now' : ''), {
        style: { left: left + '%', width: `calc(${width}% - 4px)`, paddingLeft: pad },
        title: `${formatTime(startSec(x))} – ${formatTime(stopSec(x))}  ${decodeB64(x.title)}`,
      }, h('span', { text: decodeB64(x.title) })));
    });
    strip.appendChild(h('div.now-line', { style: { left: ((now - ws) / windowLength * 100) + '%' } }));
    return strip;
  }

  function refreshRow(streamId) {
    const row = rowById.get(streamId);
    if (!row) return;
    const index = channels.findIndex((c) => c.stream_id === streamId);
    if (index < 0) return;
    const focused = document.activeElement === row;
    const fresh = buildRow(channels[index], index);
    row.replaceWith(fresh);
    if (focused) fresh.focus({ preventScroll: true });
  }

  function markPlayingRow() {
    const p = playing();
    rowById.forEach((row, id) => {
      const on = p && p.stream_id === id;
      if (row.classList.contains('playing') !== !!on) refreshRow(id);
    });
  }

  /** The programme on the channel that has the focus, with the actions for that channel. */
  function renderHead() {
    if (!headEl) return;
    const focused = Array.from(headEl.querySelectorAll('button')).indexOf(document.activeElement);
    const ch = channels.find((c) => c.stream_id === pointedId) || playing() || channels[0];
    headEl.innerHTML = '';
    if (!ch) return;
    const c = nowAndNext(ch.stream_id, now).current;
    const key = 'live:' + ch.stream_id;
    const fav = isFavorite(key);
    headEl.appendChild(h('div.grow', null,
      h('div.sub.ellipsis', { text: c ? `${ch.name}  ·  ${formatTime(startSec(c))} – ${formatTime(stopSec(c))}` : 'Geen programma-informatie' }),
      h('div.title.ellipsis', { text: c ? decodeB64(c.title) : ch.name })));
    headEl.appendChild(h('button.pill.round', {
      title: fav ? 'Uit favorieten' : 'Aan favorieten toevoegen', 'aria-label': 'Favoriet', onclick: () => toggleFavorite(key),
    }, icon(fav ? 'star' : 'starOutline')));
    headEl.appendChild(h('button.pill', { onclick: () => openGuide(ch) }, icon('guide'), 'Tv-gids'));
    if (focused >= 0) headEl.querySelectorAll('button')[focused].focus();
  }

  // ---------- Updates ----------

  const off = onModelChange((what) => {
    if (what && what.epg !== undefined) {
      refreshRow(what.epg);
      renderHead();
      return;
    }
    if (what === 'data' || what === 'groups' || what === 'favorites') { const scroll = listEl.scrollTop; render(); listEl.scrollTop = scroll; }
    if (what === 'epgOffset') { renderList(); renderHead(); }
  });

  const tick = setInterval(() => {
    now = nowSeconds();
    renderRuler();
    Array.from(rowById.keys()).forEach(refreshRow); // keeps the focus and the scroll position
    renderHead();
  }, 60000);

  // ---------- Keys ----------

  function onKey(e) {
    if (LivePlayer.mode === 'fullscreen') {
      switch (e.key) {
        case 'ArrowUp': case 'PageUp': zap(1); return true;
        case 'ArrowDown': case 'PageDown': zap(-1); return true;
        case 'Enter': case ' ': case 'i': case 'ArrowLeft': case 'ArrowRight': LivePlayer.showBanner(); return true;
        case 'Escape': case 'Backspace': LivePlayer.exitFullscreen(); return true;
        default: return false;
      }
    }
    return zoneNavigate(e, ['.topnav button', '.guide-head button', '.chips button', '.ch-row']);
  }

  render();
  LiveState.keepSession = false;
  const picked = LiveState.openFullscreen;
  LiveState.openFullscreen = false;
  if (LiveState.session) {
    const { channels: list, index } = LiveState.session;
    if (picked) play(list, index);
    else { LivePlayer.play(list[index]); LivePlayer.setMode('behind'); } // back from the full guide
  } else if (previewAllowed()) {
    const start = startSession();
    if (start) {
      play(start.channels, start.index, true);
      LiveState.session.groupId = start.groupId;
    }
  }

  return {
    el,
    onKey,
    afterMount: () => {
      const p = playing();
      const target = (p && rowById.get(p.stream_id)) || (listEl && listEl.querySelector('.ch-row'));
      if (target) { target.scrollIntoView({ block: 'nearest' }); target.focus({ preventScroll: true }); }
    },
    onBack: () => {
      if (LivePlayer.mode === 'fullscreen') { LivePlayer.exitFullscreen(); return true; }
      return false;
    },
    destroy: () => {
      off();
      clearInterval(tick);
      if (rowObserver) rowObserver.disconnect();
      if (sentinelObserver) sentinelObserver.disconnect();
      LivePlayer.onExitFullscreen = null;
      if (LiveState.keepSession) {
        LivePlayer.pause();
        LivePlayer.setMode('hidden');
      } else {
        LiveState.session = null; // Home continues the video without sound; other screens stop it
      }
    },
  };
};
