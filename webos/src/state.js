/* What the screens need on top of the shared model: calm channel groups, Home, "Verder kijken", search. */

const Settings = {
  get(key, otherwise) { return localStorage.getItem('parabol_' + key) || otherwise; },
  set(key, value) { localStorage.setItem('parabol_' + key, value); },
  json(key, otherwise) { try { return JSON.parse(this.get(key, '')) || otherwise; } catch (e) { return otherwise; } },
  perAccount(key) { return `${key}_${Store.activeProfileId}`; },
};
const mine = (key, otherwise) => Settings.json(Settings.perAccount(key), otherwise);
const setMine = (key, value) => Settings.set(Settings.perAccount(key), JSON.stringify(value));

// ---------- Lists: only what is used, because a TV has little memory ----------

(() => {
  const slim = (name, fields) => {
    const get = Xtream[name];
    Xtream[name] = (id) => get.call(Xtream, id).then((list) => (Array.isArray(list) ? list.map((x) => {
      const out = {};
      fields.forEach((f) => { if (x[f] !== undefined && x[f] !== null && x[f] !== '') out[f] = x[f]; });
      return out;
    }) : list));
  };
  slim('getLiveStreams', ['num', 'name', 'stream_id', 'stream_icon', 'epg_channel_id', 'category_id', 'tv_archive', 'tv_archive_duration', 'direct_source']);
  slim('getVodStreams', ['name', 'stream_id', 'stream_icon', 'category_id', 'container_extension', 'added', 'rating', 'year', 'releaseDate', 'direct_source']);
  slim('getSeries', ['name', 'series_id', 'cover', 'category_id', 'last_modified', 'rating', 'releaseDate', 'release_date']);
})();

const DAY_MS = 24 * 3600000;
let titlesTriedAt = 0;
/** Once a day, but not while the app starts or something plays: a TV has its hands full then. A playlist is only read again with "Inhoud vernieuwen". */
function refreshOldTitles() {
  const s = Router.current;
  if (document.hidden || !s || s.name === 'player' || s.name === 'live') return;
  if (M.loading || refreshing || !Store.activeProfile() || Xtream.isM3u || Xtream.isDemo) return;
  if (Date.now() - mine('titlesAt', 0) < DAY_MS || Date.now() - titlesTriedAt < 3600000) return;
  titlesTriedAt = Date.now();
  refreshAll();
}
let refreshing = null;
function refreshAll() {
  if (refreshing) return refreshing;
  const account = Store.activeProfileId;
  refreshing = loadAll(true).then(() => { if (account === Store.activeProfileId && !M.loadError) setMine('titlesAt', Date.now()); })
    .catch(() => {}).then(() => { refreshing = null; emitChange('loading'); });
  emitChange('loading');
  return refreshing;
}

// ---------- Live TV ----------

let lineup = Lineup.empty();
let lineupRun = 0;
let lineupMadeFrom = [];
async function updateLineup() {
  const own = Settings.get('ownGroups', 'on') === 'on';
  const from = [M.liveStreams, JSON.stringify(M.liveCategories), Array.from(M.hiddenGroups).join(), own];
  if (from.every((x, i) => x === lineupMadeFrom[i])) return;
  lineupMadeFrom = from;
  const run = ++lineupRun;
  const next = await Lineup.build(visibleGroups('live', ''), M.liveStreams, own, () => run !== lineupRun);
  if (!next || run !== lineupRun) return;
  lineup = next;
  emitChange('lineup');
}
const channelById = (id) => M.liveStreams.find((c) => c.stream_id === id);
const versionsOf = (id) => Lineup.versions(lineup, id, Settings.json('heights', {}), (x) => (channelById(x) || {}).name);

/** Remembers the height of the picture, and gives a version that should be sharper than this one. */
function sharperVersion(id, height, failed) {
  if (!(height > 0) || versionsOf(id).length < 2) return null;
  const heights = Settings.json('heights', {});
  if (heights[id] !== height) { heights[id] = height; Settings.set('heights', JSON.stringify(heights)); }
  const versions = versionsOf(id);
  const now = versions.find((v) => v.id === id);
  const best = versions.find((v) => !failed.has(v.id));
  return best && now && best.score > now.score ? best.id : null;
}
const guideId = (id) => lineup.guides.get(id) || id;
/** The version of a channel that can be watched back, if there is one. */
const archiveOf = (id) => versionsOf(id).map((v) => channelById(v.id)).find((c) => c && +c.tv_archive === 1);

function liveGroup(id) {
  if (id !== FAVORITES_GROUP) return lineup.channels.get(String(id)) || [];
  const all = uniqueBy([].concat(...Array.from(lineup.channels.values())), (c) => c.stream_id);
  const shown = all.filter((c) => isFavorite('live:' + c.stream_id) || (lineup.alternatives.get(c.stream_id) || []).some((o) => isFavorite('live:' + o)));
  return shown;
}
const isLiveFavorite = (id) => versionsOf(id).some((v) => isFavorite('live:' + v.id));
function toggleLiveFavorite(id) {
  const saved = versionsOf(id).filter((v) => isFavorite('live:' + v.id));
  if (saved.length) saved.forEach((v) => toggleFavorite('live:' + v.id)); else toggleFavorite('live:' + id);
}
/** A channel with the others of its group, to go through with channel up/down. */
function sessionFor(channel) {
  const main = lineup.main.get(channel.stream_id) || channel.stream_id;
  for (const g of lineup.groups) {
    const channels = liveGroup(g.category_id);
    const index = channels.findIndex((c) => c.stream_id === main);
    if (index >= 0) return { group: String(g.category_id), channels, index };
  }
  return { group: null, channels: [channel], index: 0 };
}
/** The channel watched last, else the first favorite, else the first one. */
function firstSession() {
  const last = Store.getLastChannel();
  const at = (group, id) => { const channels = liveGroup(group); const i = channels.findIndex((c) => c.stream_id === id); return i < 0 ? null : { group, channels, index: i }; };
  const found = last && (at(last.groupId, last.streamId) || (channelById(last.streamId) && sessionFor(channelById(last.streamId))));
  if (found && found.group) return found;
  const group = [FAVORITES_GROUP].concat(lineup.groups.map((g) => String(g.category_id))).find((g) => liveGroup(g).length);
  return group ? { group, channels: liveGroup(group), index: 0 } : null;
}
/** Reading a file for its quality takes a connection, which someone else in the house may need. */
function connectionFree() {
  if (!M.userInfo) return false;
  const max = parseInt(M.userInfo.max_connections, 10); const active = parseInt(M.userInfo.active_cons, 10);
  return !(max > 0) || isNaN(active) || active < max;
}

// ---------- Home ----------

let homeRows = [];
const asMovie = (x) => ({ key: 'vod:' + x.stream_id, name: x.name || '', image: x.stream_icon, group: 'vod:' + x.category_id, score: parseFloat(x.rating) || 0, added: +x.added || 0, year: () => Names.year(x.name || '', x.year, x.releaseDate) });

let homeMadeFrom = [];
let homeAccount = '';
/** True when the rows are others than before. Until the lists are read, Home shows what it showed last time. */
function updateHome() {
  const other = homeAccount !== Store.activeProfileId;
  if (other) { homeAccount = Store.activeProfileId; homeRows = mine('home', []); homeMadeFrom = []; }
  if (!M.vodStreams.length && (M.loading || !M.snapshot)) return other;
  const watched = uniqueBy(getWatched().concat(getWatching()), (w) => w.key);
  // Sorting tens of thousands of movies takes a while, so only when something changed.
  const from = [M.vodStreams, JSON.stringify(M.vodCategories), Array.from(M.hiddenGroups).join(), watched.map((w) => w.key).join(), new Date().toDateString()];
  if (from.every((x, i) => x === homeMadeFrom[i])) return other;
  homeMadeFrom = from;
  const groups = {};
  visibleGroups('vod', '').filter((g) => !Names.isAdult(g.category_name)).forEach((g) => { groups['vod:' + g.category_id] = String(g.category_name); });
  const movies = M.vodStreams.filter((x) => groups['vod:' + x.category_id] !== undefined).map(asMovie);
  const rows = HomeRows.build({ groups, movies, watched });
  if (JSON.stringify(rows) === JSON.stringify(homeRows)) return other;
  homeRows = rows;
  if (movies.length) setMine('home', rows);
  return true;
}

// ---------- "Verder kijken"; never holds a link, since those contain the password ----------

const getWatching = () => mine('watching', []);
/** The last ones watched, also when finished: what Home recommends comes from here. */
const getWatched = () => mine('watched', []);
const without = (list, key) => list.filter((x) => x.key !== key);
const onTop = (list, item) => [item].concat(without(list, item.key)).slice(0, 20);
const started = (s) => s >= 30;
const atEnd = (s, duration) => duration > 0 && s > duration - 120;

function stoppedWatching(item, position, duration, next) {
  const list = getWatching();
  if (atEnd(position, duration)) setMine('watching', next ? onTop(list, Object.assign({}, next, { position: 0, duration: 0 })) : without(list, item.key));
  else if (started(position)) setMine('watching', onTop(list, Object.assign({}, item, { position, duration: duration || 0 })));
  else if (item.key.indexOf('vod:') === 0) setMine('watching', without(list, item.key));
  if (started(position)) setMine('watched', onTop(getWatched(), { key: item.key, title: item.title }));
  Store.setPosition(positionKey(item), started(position) && !atEnd(position, duration) ? position : 0);
}
function movedTo(item) { setMine('watching', onTop(getWatching(), Object.assign({}, item, { position: 0, duration: 0 }))); }
function removeWatching(key) {
  setMine('watching', without(getWatching(), key));
  setMine('watched', without(getWatched(), key)); // nothing is recommended because of it either
}
const positionKey = (item) => `${Store.activeProfileId}_${item.key}${item.episodeId ? ':' + item.episodeId : ''}`;

const movieItem = (x) => ({ url: Xtream.movieUrl(x.stream_id, x.container_extension), title: Names.title(x.name), watching: { key: 'vod:' + x.stream_id, title: x.name, image: x.stream_icon, extension: x.container_extension } });

function seasonsOf(info) {
  const e = (info && info.episodes) || {};
  // Some providers send a list of seasons instead of numbered ones.
  const seasons = Array.isArray(e) ? e.map((list, i) => [String((arr(list)[0] || {}).season || i + 1), arr(list)]) : Object.keys(e).map((k) => [k, arr(e[k])]);
  return seasons.filter((s) => s[1].length).sort((a, b) => (parseInt(a[0], 10) || 999) - (parseInt(b[0], 10) || 999));
}
function episodeItems(id, info) {
  const listed = M.seriesList.find((s) => s.series_id === id) || {};
  const detail = (info && info.info) || {};
  return [].concat(...seasonsOf(info).map(([season, list]) => list.map((e) => ({
    url: Xtream.episodeUrl(e.id, e.container_extension, e.direct_source),
    title: `${Names.title(listed.name || detail.name)} · S${season} A${e.episode_num}`,
    watching: { key: 'series:' + id, title: listed.name || detail.name, image: listed.cover || detail.cover, episodeId: String(e.id), season, episode: e.episode_num },
  }))));
}
/** What to play to go on with [item]: { items, index }, or null when it can't be found any more. */
async function continueQueue(item) {
  const id = +item.key.split(':')[1];
  if (item.key.indexOf('vod:') === 0) {
    const play = movieItem({ stream_id: id, name: item.title, stream_icon: item.image, container_extension: item.extension });
    return play.url ? { items: [play], index: 0 } : null;
  }
  const items = episodeItems(id, await Xtream.getSeriesInfo(id));
  const index = items.findIndex((x) => x.watching.episodeId === item.episodeId);
  return index < 0 ? null : { items, index };
}

// ---------- What a movie or episode is about; providers mix text, numbers and lists in the same field ----------

const Info = (() => {
  const text = (o, ...names) => {
    for (const n of names) {
      let v = o && o[n]; if (Array.isArray(v)) v = v[0];
      v = v === null || v === undefined || typeof v === 'object' ? '' : String(v).trim();
      if (v && !/^(n\/a|null)$/i.test(v)) return v;
    }
    return null;
  };
  const number = (o, ...names) => { const n = parseFloat((text(o, ...names) || '').replace(',', '.')); return isFinite(n) ? n : 0; };
  const picture = (url) => (url && /^http/.test(url) ? url : null);
  function minutes(o) {
    if (number(o, 'duration_secs') >= 60) return Math.floor(number(o, 'duration_secs') / 60);
    const clock = /^(\d+):(\d+):\d+/.exec(text(o, 'duration') || '');
    return clock ? +clock[1] * 60 + +clock[2] : Math.max(0, Math.floor(number(o, 'episode_run_time', 'runtime')));
  }
  function of(o) {
    if (!o || typeof o !== 'object') return {};
    const v = Array.isArray(o.video) ? null : o.video; const a = Array.isArray(o.audio) ? null : o.audio;
    const score = number(o, 'rating');
    return {
      plot: text(o, 'plot', 'description'), genre: text(o, 'genre'),
      year: (/(19|20)\d\d/.exec(text(o, 'releasedate', 'release_date', 'releaseDate', 'year') || '') || [])[0],
      minutes: minutes(o), score: score > 0 && score <= 10 ? score : null,
      cast: text(o, 'cast', 'actors'), director: text(o, 'director'),
      backdrop: picture(text(o, 'backdrop_path')), image: picture(text(o, 'movie_image', 'cover_big', 'cover')),
      quality: labels({ width: number(v, 'width'), height: number(v, 'height'), transfer: text(v, 'color_transfer'), codec: text(a, 'codec_name'), channels: number(a, 'channels') }),
    };
  }
  /** "Full HD", "Dolby Digital 5.1". By width or height: wide-screen movies have fewer lines. */
  function labels({ width = 0, height = 0, transfer, codec, channels = 0 }) {
    const video = !width && !height ? null : width >= 3200 || height >= 1700 ? '4K' : width >= 2200 || height >= 1300 ? '1440p'
      : width >= 1800 || height >= 1000 ? 'Full HD' : width >= 1200 || height >= 700 ? 'HD' : 'SD';
    const hdr = transfer === 'smpte2084' ? 'HDR' : transfer === 'arib-std-b67' ? 'HLG' : null;
    const c = String(codec || '').toLowerCase().replace(/^.*\//, '').replace(/[^a-z0-9]/g, '');
    const known = [[/eac3joc|atmos/, 'Dolby Atmos'], [/eac3|ac3plus|ddp/, 'Dolby Digital Plus'], [/ac3/, 'Dolby Digital'], [/ac4/, 'Dolby AC-4'], [/truehd/, 'Dolby TrueHD'],
      [/dts|^dca$/, 'DTS'], [/aac|mp4a/, 'AAC'], [/opus/, 'Opus'], [/flac/, 'FLAC'], [/^mp2$|mpegl2/, 'MP2'], [/^mp3$|^mpeg$/, 'MP3']].find((k) => k[0].test(c));
    const layout = channels <= 0 ? null : { 1: 'mono', 2: 'stereo', 6: '5.1', 8: '7.1' }[channels] || channels + ' ch';
    return [video, hdr, [known && known[1], layout].filter(Boolean).join(' ')].filter(Boolean);
  }
  const small = (url) => (url ? url.replace(/^(https?:\/\/image\.tmdb\.org\/t\/p\/)[^/]+\//, '$1w300/') : url);
  const duration = (m) => (m < 60 ? `${m} min` : `${Math.floor(m / 60)} u ${m % 60} min`);
  return { of, labels, small, duration };
})();

// ---------- Search; same rules as Android's ContentSearch ----------

const Search = (() => {
  const NUMBERS = { een: '1', twee: '2', drie: '3', vier: '4', vijf: '5', zes: '6', zeven: '7', acht: '8', negen: '9', tien: '10', one: '1', two: '2', three: '3', four: '4', five: '5', six: '6', seven: '7', eight: '8', nine: '9', ten: '10' };
  function normalize(s) {
    const words = Names.search(s.replace(/\+/g, ' plus ')).replace(/(\d)(?=[^\d\s])/g, '$1 ').replace(/([^\d\s])(?=\d)/g, '$1 ').split(' ').filter(Boolean);
    const kept = words.filter((w) => w !== 'en' && w !== 'and');
    return (kept.length ? kept : words).map((w) => NUMBERS[w] || w).join(' ');
  }
  const index = (items) => items.map((item) => ({ item, text: normalize(item.name || '') }));
  function score(e, text, words, joined) {
    if (e.text === text) return 0;
    const padded = ` ${e.text} `;
    if (padded.indexOf(` ${text} `) >= 0) return 1;
    if (words.every((w) => padded.indexOf(/^\d/.test(w) ? ` ${w} ` : ` ${w}`) >= 0)) return 2;
    return joined.length >= 4 && !/\d$/.test(joined) && e.text.replace(/ /g, '').indexOf(joined) >= 0 ? 3 : null;
  }
  function find(entries, query, max = 30) {
    const text = normalize(query);
    if (!text) return [];
    const words = text.split(' '); const joined = text.replace(/ /g, '');
    const out = [];
    entries.forEach((e, i) => { const s = score(e, text, words, joined); if (s !== null) out.push([s, e.text.length, i, e.item]); });
    return out.sort((a, b) => a[0] - b[0] || a[1] - b[1] || a[2] - b[2]).slice(0, max).map((x) => x[3]);
  }
  /** The voice button of the remote puts whole sentences in the field: "zoek naar ...". */
  const lead = /^(zoek( naar| op)?|ik wil( graag)?( naar)?|kijk( naar)?|zet|speel|start|open|search( for)?|find|play|watch)\s+/i;
  const spoken = (s) => (lead.test(s) ? s.replace(lead, '').replace(/\s+(kijken|zien|aan|op|af)[.?!]?$/i, '').trim() : s);
  return { index, find, spoken, normalize };
})();
