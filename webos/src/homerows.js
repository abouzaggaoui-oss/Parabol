/* The rows of posters on Home, from the provider's own lists; same rules as Android's HomeRows and Suggestions. */

const HomeRows = (() => {
  const DAY = 86400;
  const MAX = 15; const MIN = 3; const OWN = 10; const POOL = 1500; const SOURCES = 5;
  const language = new RegExp(`(^|[^${Names.L}])(NL|NLD|BE|VL|DUTCH|NEDERLANDSE?|NEDERLAND|VLAAMSE?)([^${Names.L}]|$)`, 'i');

  function random(seed) { // mulberry32
    let a = seed | 0;
    return () => { a = (a + 0x6D2B79F5) | 0; let t = Math.imul(a ^ (a >>> 15), 1 | a); t = (t + Math.imul(t ^ (t >>> 7), 61 | t)) ^ t; return ((t ^ (t >>> 14)) >>> 0) / 4294967296; };
  }
  function shuffled(list, seed) {
    const r = random(seed); const out = list.slice();
    for (let i = out.length - 1; i > 0; i--) { const j = Math.floor(r() * (i + 1)); const x = out[i]; out[i] = out[j]; out[j] = x; }
    return out;
  }
  const by = (list, value) => list.map((t, i) => [value(t) || 0, i, t]).sort((a, b) => b[0] - a[0] || a[1] - b[1]).map((x) => x[2]);
  const ifFewer = (list, other, than = MIN) => (list.length >= than ? list : other);
  /** The same movie often comes in several languages and qualities at once. */
  function pick(list, count) {
    const seen = new Set(); const out = [];
    for (const t of list) {
      if (out.length >= count) break;
      const k = Names.same(t.name);
      if (seen.has(k) || Names.isAdult(t.name)) continue;
      seen.add(k); out.push(t);
    }
    return out;
  }

  /** From the groups of the movies watched last, taking turns; [more] fills the row. */
  function recommended(watched, movies, seed, more) {
    const keys = new Set(watched.map((w) => w.key));
    const seen = new Map(movies.filter((m) => keys.has(m.key)).map((m) => [m.key, m]));
    const groups = watched.map((w) => seen.get(w.key)).filter((t) => t && t.group && !Names.isAdult(t.name)).slice(0, SOURCES).map((t) => t.group);
    const lists = {};
    groups.forEach((g, i) => { if (!lists[g]) lists[g] = by(shuffled(movies.filter((m) => m.group === g), seed + i), (t) => (t.score >= 6 && t.score <= 10 ? 1 : 0)); });
    const names = new Set(watched.map((w) => Names.same(w.title)));
    const fits = (t) => { const k = Names.same(t.name); if (keys.has(t.key) || names.has(k) || Names.isAdult(t.name)) return false; names.add(k); return true; };
    const out = [];
    while (out.length < MAX && groups.some((g) => lists[g].length)) {
      groups.forEach((g) => { while (lists[g].length) { const t = lists[g].shift(); if (fits(t)) { out.push(t); break; } } });
    }
    for (const t of shuffled(more, seed)) { if (out.length >= MAX) break; if (fits(t)) out.push(t); }
    return out.slice(0, MAX);
  }

  /** [groups]: name per group id, only of groups that may be shown. */
  function build({ groups, movies, watched, now = Date.now() }) {
    const at = new Date(now); const seconds = now / 1000; const seed = Math.floor(seconds / DAY);
    const thisYear = at.getFullYear();
    const isNew = (t) => { const y = t.year(); return y >= (at.getMonth() < 6 ? thisYear - 1 : thisYear) && y <= thisYear + 1; };
    const ownIds = new Set(Object.keys(groups).filter((id) => language.test(groups[id])));
    const own = (list) => ifFewer(list.filter((t) => ownIds.has(t.group)), list, OWN);

    const newest = (list) => {
      const recent = own(by(list.filter((t) => t.added > 0 && t.added <= seconds + DAY), (t) => t.added)).slice(0, POOL);
      return pick(ifFewer(recent.filter(isNew), recent), MAX);
    };
    const good = own(movies.filter((t) => t.score >= 7 && t.score <= 9.4));
    return [
      { kind: 'recommended', label: 'Aanbevolen films', titles: recommended(watched, movies, seed, good) },
      { kind: 'newMovies', label: 'Nieuwe films', titles: newest(movies) },
    ].filter((r) => r.titles.length >= MIN);
  }

  return { build };
})();
