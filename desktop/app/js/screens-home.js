/* Parabol Desktop — Login and Home. */

SCREENS.login = (params) => {
  const name = h('input.input', { placeholder: 'Bijv. Thuis, Vakantiehuis' });
  const server = h('input.input', { placeholder: 'http://server.voorbeeld.com:8080', autofocus: true });
  const user = h('input.input', { autocomplete: 'off' });
  const pass = h('input.input', { type: 'password' });
  const playlist = h('input.input', { placeholder: 'https://…/playlist.m3u' });
  const guide = h('input.input', { placeholder: 'Leeg laten om de gids uit de afspeellijst te gebruiken' });
  const error = h('div.error-text');
  const button = h('button.btn', { style: { justifyContent: 'center', padding: '12px' } }, 'Verbinden');
  const adding = !!params.adding;
  let kind = 'xtream';

  const xtreamFields = h('div.login-fields', null,
    h('label', { text: 'Server-URL' }), server,
    h('label', { text: 'Gebruikersnaam' }), user,
    h('label', { text: 'Wachtwoord' }), pass);
  const m3uFields = h('div.login-fields.hidden', null,
    h('label', { text: 'Afspeellijst-link (M3U)' }), playlist,
    h('label', { text: 'Tv-gids-link (XMLTV, optioneel)' }), guide);
  const kindBtn = (key, label) => h('button.tab-pill' + (key === kind ? '.active' : ''), {
    onclick: () => {
      kind = key;
      kindRow.querySelectorAll('.tab-pill').forEach((b) => b.classList.toggle('active', b.dataset.kind === kind));
      xtreamFields.classList.toggle('hidden', kind !== 'xtream');
      m3uFields.classList.toggle('hidden', kind !== 'm3u');
      error.textContent = '';
    },
  }, label);
  const kindRow = h('div.row.gap-12', null, kindBtn('xtream', 'Xtream'), kindBtn('m3u', 'M3U-link'));
  kindRow.querySelectorAll('.tab-pill').forEach((b, i) => { b.dataset.kind = i === 0 ? 'xtream' : 'm3u'; });

  async function submit() {
    error.textContent = '';
    button.disabled = true;
    button.textContent = 'Verbinden…';
    try {
      if (!name.value.trim()) throw new Error('Geef het account een naam.');
      if (kind === 'm3u') await connectM3u(name.value.trim(), playlist.value, guide.value);
      else await connectAccount(name.value.trim(), server.value, user.value.trim(), pass.value);
      openHome();
    } catch (e) {
      error.textContent = e.message || 'Verbinden mislukt.';
    }
    button.disabled = false;
    button.textContent = 'Verbinden';
  }
  button.addEventListener('click', submit);
  [name, server, user, pass, playlist, guide].forEach((i) => i.addEventListener('keydown', (e) => { if (e.key === 'Enter') submit(); }));

  const el = h('div.login', null,
    h('div.login-card', null,
      h('div.login-brand', null, h('img', { src: 'img/logo.svg', alt: '' }), h('img.wordmark', { src: 'img/wordmark.svg', alt: 'Parabol' })),
      h('div.muted', { text: adding ? 'Voeg een extra account toe.' : 'Verbind met je aanbieder.' }),
      h('label', { text: 'Naam voor dit account' }), name,
      kindRow,
      xtreamFields,
      m3uFields,
      error,
      button,
      adding ? h('button.btn.btn-text', { onclick: () => Router.back() }, 'Annuleren') : null
    )
  );
  return { el, afterMount: () => name.focus(), onBack: () => !adding };
};

/**
 * Start screen: the TV is already on. The channel watched last plays (muted) behind the menu,
 * with what is on now on the favorite channels underneath.
 */
SCREENS.home = () => {
  const el = h('div.home.over-video');
  const MAX_ROW = 20;
  let session = null;
  let shown = new Set(); // channels on screen, to know which guide updates matter

  function openChannel(groupId, channels, index) {
    LiveState.session = { groupId, channels, index };
    LiveState.groupId = groupId;
    LiveState.openFullscreen = true;
    Router.tab('live');
  }

  function preview() {
    if (session && previewAllowed()) {
      const ch = session.channels[session.index];
      if (!LivePlayer.channel || LivePlayer.channel.stream_id !== ch.stream_id || !LivePlayer.silent) LivePlayer.play(ch, true);
      LivePlayer.setMode('behind');
    } else LivePlayer.stop();
  }

  function hero(ch, now) {
    const epg = nowAndNext(ch.stream_id, now);
    const c = epg.current;
    const nx = epg.next[0];
    const title = c ? decodeB64(c.title) : ch.name;
    const hasCatchup = (ch.tv_archive === 1 || ch.tv_archive === '1') && !Xtream.isM3u && !Xtream.isDemo;
    const size = title.length <= 18 ? '' : title.length <= 32 ? '.medium' : '.small';
    return h('div.hero', null,
      h('div.row.gap-12', null, channelLogo(ch, 40), c ? h('span.hero-channel', { text: ch.name }) : null),
      h('h1.hero-title' + size, { text: title }),
      c ? h('div.hero-time', null,
        h('span', { text: formatTime(startSec(c)) }), progressBar(startSec(c), stopSec(c), now), h('span', { text: formatTime(stopSec(c)) }),
        nx ? h('span.hero-next.ellipsis', { text: 'Straks: ' + decodeB64(nx.title) }) : null) : null,
      h('div.row.gap-12.hero-actions', null,
        h('button.pill.primary', { 'data-key': 'watch', onclick: () => openChannel(session.groupId, session.channels, session.index) },
          icon('play'), Store.getLastChannel() ? 'Verder kijken' : 'Kijken'),
        c && hasCatchup ? h('button.pill.big', {
          'data-key': 'start',
          onclick: () => {
            LivePlayer.stop(); // many subscriptions allow one stream at a time
            const minutes = Math.max(1, Math.round((stopSec(c) - startSec(c)) / 60));
            VodPlayer.play([{ url: Xtream.catchupUrl(ch.stream_id, c.start, startSec(c), minutes, M.epgOffset), title: `${ch.name} — ${title}` }], 0);
          },
        }, icon('history'), 'Vanaf het begin') : null));
  }

  function status() {
    if (M.loadError && !M.loading) {
      return h('div.home-status', null, h('div.banner-error', null,
        h('span.grow', { text: 'Laden van zenders, films en series is mislukt.' }),
        h('button.btn.btn-text', { onclick: () => loadAll() }, 'Opnieuw proberen')));
    }
    if (M.loading) return h('div.home-status', null, h('div.row.gap-12', null, h('div.spinner'), h('span', { text: 'Zenders, films en series laden…' })));
    if (Xtream.isDemo) {
      return h('div.home-status', { text: "Demo-account: verzonnen zenders en tv-gids. Video's: fragmenten uit open films van de Blender Foundation (CC BY), www.blender.org." });
    }
    // Only worth a line on Home when it is about to end; Settings always shows it.
    const exp = M.userInfo && parseInt(M.userInfo.exp_date, 10);
    return exp > 0 && exp - nowSeconds() < 14 * 86400 ? h('div.home-status', { text: 'Abonnement geldig tot ' + formatDate(exp) }) : null;
  }

  function render() {
    const now = nowSeconds();
    const focusKey = document.activeElement && document.activeElement.dataset ? document.activeElement.dataset.key : null;
    const oldRow = el.querySelector('.now-row');
    const scroll = oldRow ? oldRow.scrollLeft : 0;
    session = startSession();
    const ch = session && session.channels[session.index];
    const favorites = M.liveStreams.filter((s) => isFavorite('live:' + s.stream_id));
    // The row underneath: favorites, or (without favorites) the group of the channel above.
    const list = favorites.length ? favorites : session ? session.channels : [];
    const groupId = favorites.length ? FAVORITES_GROUP : session && session.groupId;
    const row = list.slice(0, MAX_ROW);
    shown = new Set(row.map((c) => c.stream_id));
    if (ch) shown.add(ch.stream_id);
    shown.forEach((id) => loadShortEpg(id));

    el.innerHTML = '';
    el.appendChild(topNav('home'));
    const bottom = h('div.home-bottom');
    if (ch) bottom.appendChild(hero(ch, now));
    const st = status();
    if (st) bottom.appendChild(st);
    if (row.length) {
      const group = M.liveCategories.find((g) => String(g.category_id) === String(groupId));
      bottom.appendChild(h('h2', { text: favorites.length ? 'Nu op je favorieten' : 'Nu in ' + (group ? group.category_name : '') }));
      bottom.appendChild(h('div.now-row', null, row.map((c, i) => {
        const cur = nowAndNext(c.stream_id, now).current;
        return h('button.now-card', { 'data-key': 'ch' + c.stream_id, title: c.name, onclick: () => openChannel(groupId, list, i) },
          h('div.row.gap-12', null, channelLogo(c, 36), h('span.ellipsis', { text: c.name })),
          h('div.grow'),
          h('div.ttl.ellipsis', { text: cur ? decodeB64(cur.title) : 'Geen programma-informatie' }),
          cur ? progressBar(startSec(cur), stopSec(cur), now) : null);
      })));
    }
    el.appendChild(bottom);
    const newRow = el.querySelector('.now-row');
    if (newRow) newRow.scrollLeft = scroll;
    const target = focusKey && el.querySelector(`[data-key="${CSS.escape(focusKey)}"]`);
    if (target) target.focus({ preventScroll: true });
    // The lists arrived after the screen opened: start on the main button.
    else if (document.activeElement === document.body) focusFirst();
  }

  function focusFirst() {
    const first = el.querySelector('.pill.primary') || el.querySelector('.nav-tab');
    if (first) first.focus({ preventScroll: true });
  }

  render();
  preview();
  const off = onModelChange((what) => {
    if (what && what.epg !== undefined) { if (shown.has(what.epg)) render(); return; }
    render();
    if (what === 'data' || what === 'positions') preview(); // "positions": the video player was closed
  });
  const tick = setInterval(render, 60000);
  return {
    el,
    destroy: () => { off(); clearInterval(tick); },
    afterMount: focusFirst,
    onKey: (e) => zoneNavigate(e, ['.topnav button', '.hero button', '.now-card']),
  };
};

// ---------------- Account choice (before Home when there are several accounts) ----------------

const AVATAR_COLORS = ['#FF6E40', '#B794FF', '#FF5C93', '#FFB08C', '#E07BE8', '#9A8BFF', '#FF8A80', '#F3A6D0'];

SCREENS.accounts = () => {
  const el = h('div.accounts');
  const profiles = Store.getProfiles();
  const lastId = Store.activeProfileId;
  const grid = h('div.account-grid');

  profiles.forEach((p, i) => {
    const color = AVATAR_COLORS[i % AVATAR_COLORS.length];
    grid.appendChild(h('button.account-tile' + (p.id === lastId ? '.last' : ''), {
      style: { '--c': color },
      title: 'Open ' + p.name,
      onclick: () => { activateProfile(p.id); Router.go('home'); },
    },
      h('div.avatar', { text: (p.name || '?').trim().charAt(0).toUpperCase() || '?' }),
      h('div.name.ellipsis', { text: p.name }),
    ));
  });
  grid.appendChild(h('button.account-tile.add', { onclick: () => Router.go('login', { adding: true }) },
    h('div.avatar', { text: '+' }),
    h('div.name', { text: 'Account toevoegen' })));

  el.appendChild(h('div.home-header', null,
    h('img', { src: 'img/logo.svg', alt: '' }),
    h('img.wordmark', { src: 'img/wordmark.svg', alt: 'Parabol' }),
    h('div.grow'),
    clockEl(),
    iconButton('settings', 'Instellingen', () => Router.go('settings'))));
  el.appendChild(h('div.accounts-title', { text: 'Wie kijkt er?' }));
  el.appendChild(h('div.accounts-sub', { text: 'Kies een account' }));
  el.appendChild(grid);

  return {
    el,
    afterMount: () => {
      const last = grid.querySelector('.account-tile.last') || grid.querySelector('.account-tile');
      if (last) last.focus();
    },
    onKey: (e) => {
      if (!['ArrowLeft', 'ArrowRight'].includes(e.key)) return false;
      const tiles = Array.from(grid.querySelectorAll('.account-tile'));
      const i = tiles.indexOf(document.activeElement);
      const next = tiles[i + (e.key === 'ArrowRight' ? 1 : -1)];
      if (next) next.focus();
      return true;
    },
  };
};
