/* Live TV in a few calm groups: Dutch, sports (Dutch first), pay-per-view and Arabic (Morocco and Mecca).
 * A channel in several qualities is listed once. Same rules as Android's ChannelGroups. */

const Lineup = (() => {
  const { L } = Names;
  const word = (words) => new RegExp(`(?:^|[^${L}])(?:${words})(?![${L}])`, 'i');
  const dutch = word('NL|NLD|NEDERLANDS?E?|DUTCH|HOLLAND|NETHERLANDS');
  const ppv = new RegExp(`(?:^|[^${L}])PPV|pay[\\s-]?per[\\s-]?view`, 'i');
  const sportWord = word('espn|dazn|bein|viaplay|f1|formula ?1|motogp|nba|nfl|nhl|ufc|wwe|tennis|golf|darts|racing');
  const sportPart = /sport|voetbal|football|soccer|f[uú]tbol/i;
  const isSport = (s) => sportWord.test(s) || sportPart.test(s.replace(/(transport|paspoort|passport)/gi, ''));
  const moroccoGroup = /maro[ck]|morocco|marruecos/i;
  const moroccoName = /^2M( (monde|maroc|tv))?$|al[ -]?aoula|ar+[iy]+a?dia|as+adis+a|tamazight|medi ?1|laayoune|athaqafia|t[eé]l[eé] ?maroc|chada tv|al ?maghribia|maroc|morocco|marokko/i;
  const mecca = new RegExp(`mak+ah|mec+a(?![${L}])|mek+a(?![${L}])|mecque|ka'?aba|sau?di qur'?an|qur'?an (al )?kare+m|مكة|القرآن الكريم`, 'i');
  const less = /radio|24\s?[/-]\s?7/i;
  const LABELS = { 'own:nl': 'Nederlands', 'own:sport': 'Sport', 'own:ppv': 'PPV', 'own:ar': 'Arabisch' };

  const empty = () => ({ groups: [], channels: new Map(), alternatives: new Map(), guides: new Map(), main: new Map() });

  function merge(entries, out) {
    const byKey = new Map();
    entries.forEach((e) => { const k = (e.country || '') + '\n' + Names.key(e.name); if (byKey.has(k)) byKey.get(k).push(e); else byKey.set(k, [e]); });
    const used = new Set();
    return Array.from(byKey.values()).map((versions) => {
      const noGuide = (e) => (e.channel.epg_channel_id ? 0 : 1);
      const best = versions.map((e, i) => ({ e, i, q: Names.quality(e.channel.name) })).sort((a, b) => b.q - a.q || noGuide(a.e) - noGuide(b.e) || a.i - b.i).map((x) => x.e);
      const chosen = best[0];
      const id = chosen.channel.stream_id;
      const withGuide = noGuide(chosen) && best.find((e) => !noGuide(e));
      if (withGuide) out.guides.set(id, withGuide.channel.stream_id);
      const others = best.slice(1).map((e) => e.channel.stream_id).filter((x) => x !== id);
      if (others.length) { out.alternatives.set(id, others); others.forEach((o) => out.main.set(o, id)); }
      const k = Names.key(chosen.name);
      const name = !used.has(k) || !chosen.country ? chosen.name : `${chosen.name} (${chosen.country})`;
      used.add(k);
      return Object.assign({}, chosen.channel, { name });
    });
  }

  /** Null when there is nothing Dutch or Arabic: then the provider's own groups are better. [entries] have clean names. */
  function own(entries) {
    const dutchKeys = new Set(entries.filter((e) => e.country === 'NL').map((e) => Names.key(e.name)));
    entries.forEach((e) => { if (!e.country && Names.isQualityGroup(e.group) && dutchKeys.has(Names.key(e.name))) e.country = 'NL'; });
    const events = []; const sports = []; const home = []; const arabic = []; const meccan = [];
    entries.forEach((e) => {
      const raw = e.channel.name;
      if (ppv.test(e.group) || ppv.test(raw)) { events.push(e); return; }
      if (isSport(e.group) || isSport(raw)) sports.push(e);
      else if (e.country === 'NL') home.push(e);
      if (e.country === 'MA' || moroccoName.test(e.name)) arabic.push(e);
      else if (mecca.test(e.name)) meccan.push(e);
    });
    if (!home.length && !arabic.length && !meccan.length && !sports.some((e) => e.country === 'NL')) return null;
    const out = empty();
    const order = ['NL', 'BE', 'UK'];
    const rank = (e) => { const i = order.indexOf(e.country); return i < 0 ? order.length : i; };
    const stable = (list, by) => list.map((e, i) => [by(e), i, e]).sort((a, b) => a[0] - b[0] || a[1] - b[1]).map((x) => x[2]);
    const lists = {
      'own:nl': merge(stable(home, (e) => (less.test(e.group) ? 1 : 0)), out),
      'own:sport': merge(stable(sports, rank), out),
      'own:ppv': events.map((e) => Object.assign({}, e.channel, { name: e.name })),
      'own:ar': merge(arabic.concat(meccan), out),
    };
    Object.keys(lists).filter((id) => lists[id].length).forEach((id) => {
      out.groups.push({ category_id: id, category_name: LABELS[id] });
      out.channels.set(id, lists[id].map((c, i) => Object.assign(c, { num: i + 1 })));
    });
    return out;
  }

  /** In pieces, so the TV keeps responding. [stale] tells that a newer list came in. */
  async function build(categories, channels, useOwn, stale = () => false) {
    const groups = new Map(categories.map((c) => [String(c.category_id), String(c.category_name || '')]));
    const countries = new Map();
    groups.forEach((name, id) => countries.set(id, moroccoGroup.test(name) ? 'MA' : Names.code(name) || (dutch.test(name) ? 'NL' : null)));
    const entries = [];
    for (let i = 0; i < channels.length; i++) {
      if (i % 400 === 399) { await new Promise((r) => setTimeout(r, 0)); if (stale()) return null; }
      const c = channels[i];
      const id = String(c.category_id);
      if (!groups.has(id) || Names.isDivider(String(c.name || ''))) continue;
      entries.push({ channel: c, name: Names.channel(c.name), country: Names.code(c.name) || countries.get(id), group: groups.get(id), id });
    }
    const mine = useOwn && own(entries.filter((e) => !Names.isAdult(e.group)));
    if (mine) return mine;
    const out = empty();
    entries.forEach((e) => {
      if (!out.channels.has(e.id)) out.channels.set(e.id, []);
      out.channels.get(e.id).push(Object.assign({}, e.channel, { name: e.name }));
    });
    out.groups = categories.filter((c) => out.channels.has(String(c.category_id)));
    return out;
  }

  /** A channel in all its qualities, the best first; [heights] are the ones measured while watching. */
  function versions(lineup, id, heights, nameOf) {
    const main = lineup.main.get(id) || id;
    const ids = [main].concat(lineup.alternatives.get(main) || []);
    if (ids.length < 2) return [{ id, score: 0 }];
    return ids.map((x, i) => ({ id: x, i, score: heights[x] ? Names.measured(heights[x]) : Names.quality(nameOf(x)) }))
      .sort((a, b) => b.score - a.score || a.i - b.i);
  }

  return { empty, build, versions };
})();
