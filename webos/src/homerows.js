/* The rows of posters on Home, from the provider's own lists; same rules as Android's HomeRows and Suggestions. */

const HomeRows = (() => {
  const DAY = 86400;
  const MAX = 15; const TOP = 10; const MIN = 3; const OWN = 10; const POOL = 1500; const SOURCES = 5;
  const cinemaGroup = /bioscoop|cinema|in theat(er|re)s|kino/i;
  const topGroup = /\btop\s?(10|20|40|50)\b|trending|populair|popular/i;
  const blockbusterGroup = /block\s?buster|box\s?office|kaskraker/i;
  const language = new RegExp(`(^|[^${Names.L}])(NL|NLD|BE|VL|DUTCH|NEDERLANDSE?|NEDERLAND|VLAAMSE?)([^${Names.L}]|$)`, 'i');

  /** 0: there is also an older movie with this name, so only the provider's own year tells which one it is. */
  const BLOCKBUSTERS = new Map();
  `0: The Lion King|De Leeuwenkoning|Aladdin|Beauty and the Beast|Belle en het Beest|The Jungle Book|Dune|It|A Star Is Born|The Little Mermaid|De Kleine Zeemeermin|Lilo & Stitch|How to Train Your Dragon|Hoe Tem Je Een Draak|Superman|Wicked
2016: Captain America Civil War|Rogue One|Rogue One A Star Wars Story|Finding Dory|Zootopia|Zootropolis|The Secret Life of Pets|Huisdiergeheimen|Batman v Superman Dawn of Justice|Deadpool|Fantastic Beasts and Where to Find Them|Suicide Squad|Sing|Moana|Vaiana|Doctor Strange
2017: Star Wars The Last Jedi|The Fate of the Furious|Fast & Furious 8|Despicable Me 3|Verschrikkelijke Ikke 3|Jumanji Welcome to the Jungle|Spider-Man Homecoming|Guardians of the Galaxy Vol 2|Thor Ragnarok|Wonder Woman|Coco|Justice League|Logan|Dunkirk|Pirates of the Caribbean Dead Men Tell No Tales|Pirates of the Caribbean Salazar's Revenge
2018: Avengers Infinity War|Black Panther|Jurassic World Fallen Kingdom|Incredibles 2|Aquaman|Bohemian Rhapsody|Venom|Mission Impossible Fallout|Deadpool 2|Fantastic Beasts The Crimes of Grindelwald|Ant-Man and the Wasp|The Meg|Ralph Breaks the Internet
2019: Avengers Endgame|Frozen II|Frozen 2|Spider-Man Far from Home|Captain Marvel|Joker|Star Wars The Rise of Skywalker|Toy Story 4|Jumanji The Next Level|Fast & Furious Hobbs & Shaw|Fast & Furious Presents Hobbs & Shaw|1917
2020: Tenet|Bad Boys for Life|Sonic the Hedgehog
2021: Spider-Man No Way Home|No Time to Die|F9|Fast & Furious 9|Venom Let There Be Carnage|Godzilla vs Kong|Shang-Chi and the Legend of the Ten Rings|Eternals|Black Widow
2022: Avatar The Way of Water|Top Gun Maverick|Jurassic World Dominion|Doctor Strange in the Multiverse of Madness|Minions The Rise of Gru|Black Panther Wakanda Forever|The Batman|Thor Love and Thunder|Puss in Boots The Last Wish|Sonic the Hedgehog 2|Uncharted
2023: Barbie|The Super Mario Bros Movie|Oppenheimer|Guardians of the Galaxy Vol 3|Fast X|Spider-Man Across the Spider-Verse|Wonka|Mission Impossible Dead Reckoning|Mission Impossible Dead Reckoning Part One|Elemental
2024: Inside Out 2|Binnenstebuiten 2|Deadpool & Wolverine|Moana 2|Vaiana 2|Despicable Me 4|Verschrikkelijke Ikke 4|Mufasa The Lion King|Dune Part Two|Godzilla x Kong The New Empire|Kung Fu Panda 4|Venom The Last Dance|Beetlejuice Beetlejuice|Bad Boys Ride or Die|Twisters|Gladiator II|Sonic the Hedgehog 3|Kingdom of the Planet of the Apes
2025: Zootopia 2|Zootropolis 2|A Minecraft Movie|Jurassic World Rebirth|F1|F1 The Movie|Mission Impossible The Final Reckoning|Avatar Fire and Ash|The Fantastic Four First Steps|Wicked For Good|Captain America Brave New World|Thunderbolts`.split('\n').forEach((line) => {
    const at = line.indexOf(': ');
    line.slice(at + 2).split('|').forEach((n) => BLOCKBUSTERS.set(Names.same(n), +line.slice(0, at)));
  });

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
  function pick(list, count, skip = new Set()) {
    const seen = new Set(skip); const out = [];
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
  function build({ groups, movies, series, saved, watched, now = Date.now() }) {
    const at = new Date(now); const seconds = now / 1000; const seed = Math.floor(seconds / DAY);
    const thisYear = at.getFullYear();
    const isNew = (t) => { const y = t.year(); return y >= (at.getMonth() < 6 ? thisYear - 1 : thisYear) && y <= thisYear + 1; };
    const ownIds = new Set(Object.keys(groups).filter((id) => language.test(groups[id])));
    const own = (list) => ifFewer(list.filter((t) => ownIds.has(t.group)), list, OWN);
    const inGroup = (list, kind) => list.filter((t) => kind.test(groups[t.group] || ''));

    const cinema = pick(own(by(inGroup(movies, cinemaGroup), (t) => t.added)), MAX);
    const newest = (list, skip) => {
      const recent = own(by(list.filter((t) => t.added > 0 && t.added <= seconds + DAY), (t) => t.added)).slice(0, POOL);
      return pick(ifFewer(recent.filter(isNew), recent), MAX, skip);
    };
    const top = () => {
      const listed = pick(own(inGroup(movies, topGroup)), TOP);
      if (listed.length === TOP) return listed;
      const monday = new Date(at.getFullYear(), at.getMonth(), at.getDate() - ((at.getDay() + 6) % 7)).getTime() / 1000;
      const pool = own(by(movies.filter((t) => t.added > 0 && t.added <= monday && t.score >= 1 && t.score <= 9.4), (t) => t.added)).slice(0, POOL);
      const lately = ifFewer(ifFewer(pool.filter(isNew), pool.filter((t) => t.added > monday - 90 * DAY), TOP), pool, TOP);
      return pick(by(lately, (t) => t.score), TOP);
    };
    const blockbusters = () => {
      const recent = (t) => { const y = t.year() || BLOCKBUSTERS.get(Names.same(t.name)) || 0; return y >= thisYear - 10 && y <= thisYear + 1; };
      const listed = own(inGroup(movies, blockbusterGroup).filter(recent));
      const found = ifFewer(listed, listed.length >= MIN ? [] : own(movies.filter((t) => BLOCKBUSTERS.has(Names.same(t.name)) && recent(t))));
      return shuffled(pick(found, Infinity), seed).slice(0, MAX);
    };
    const good = own(movies.filter((t) => t.score >= 7 && t.score <= 9.4));
    return [
      { kind: 'recommended', label: 'Aanbevolen films', titles: recommended(watched, movies, seed, good) },
      { kind: 'top', label: 'Top 10 films van de week', titles: top() },
      { kind: 'newMovies', label: 'Nieuwe films', titles: newest(movies, new Set(cinema.map((t) => Names.same(t.name)))) },
      { kind: 'newSeries', label: 'Nieuwe series', titles: newest(series) },
      { kind: 'cinema', label: 'Bioscoop', titles: cinema },
      { kind: 'saved', label: "Opgeslagen video's", titles: saved.filter((t) => !Names.isAdult(t.name)).slice(0, 40) },
      { kind: 'blockbusters', label: 'Blockbusters van de laatste 10 jaar', titles: blockbusters() },
    ].filter((r) => r.titles.length >= (r.kind === 'saved' ? 1 : MIN));
  }

  return { build };
})();
