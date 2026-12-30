/* Same examples as the Android tests, so both apps keep the same rules. */
const test = require('node:test');
const assert = require('node:assert');
const fs = require('fs');
const path = require('path');
const read = (f) => fs.readFileSync(path.join(__dirname, '../src', f), 'utf8');
const { Names, Lineup, HomeRows } = new Function(`${read('names.js')}${read('lineup.js')}${read('homerows.js')}return { Names, Lineup, HomeRows };`)();
const kotlin = fs.readFileSync(path.join(__dirname, '../../app/src/test/java/app/parabol/ChannelGroupsTest.kt'), 'utf8');

test('channel names: the examples of Android', () => {
  const block = kotlin.slice(kotlin.indexOf('mapOf('), kotlin.indexOf(').forEach { (raw, clean)'));
  const pairs = [...block.matchAll(/"([^"]*)" to "([^"]*)"/g)];
  assert.ok(pairs.length > 40);
  pairs.forEach(([, raw, clean]) => assert.equal(Names.channel(raw), clean, raw));
});

test('titles and years', () => {
  assert.equal(Names.title('NL | 4K HDR10+ Stad van Glas'), 'Stad van Glas');
  assert.equal(Names.title('Stad van Glas (2019) [NL]'), 'Stad van Glas (2019)');
  assert.equal(Names.year('Stad (2019)'), 2019);
  assert.equal(Names.year('1917'), null);
  assert.equal(Names.year('Vrouw 1984', '2020-05-01'), 2020);
  assert.equal(Names.same('NL | Avengers: Endgame (2019) 4K'), 'avengers endgame');
});

const cats = ['NL | Algemeen', 'UK | Sports', 'NL | Sport', 'AR | Maroc', 'AR | Islamic', 'PPV Events', 'IN | Hindi', 'NL | XXX', 'NL | Radio', '4K | UHD']
  .map((n, i) => ({ category_id: String(i), category_name: n }));
let next = 0;
const ch = (g, name, epg) => ({ name, stream_id: ++next, category_id: String(g), epg_channel_id: epg });
const names = (l, id) => (l.channels.get(id) || []).map((c) => c.name);

test('four groups', async () => {
  const l = await Lineup.build(cats, [
    ch(8, 'NL | Radio 2'), ch(0, '##### NEDERLAND #####'), ch(0, 'NL | NPO 1 HD'), ch(0, 'NL | RTL 4 FHD'), ch(0, 'NL | Transport TV'),
    ch(1, 'UK | Sky Sports 1'), ch(2, 'NL | Ziggo Sport'), ch(0, 'NL | ESPN 1 HD'), ch(1, 'UK | ESPN 1'),
    ch(3, '2M HD'), ch(3, 'MA | Al Aoula'), ch(4, 'AR | Makkah TV'), ch(4, 'AR | Iqraa'), ch(4, 'AR | Saudi Quran HD'),
    ch(5, 'PPV 1: Bokser A - Bokser B'), ch(6, 'IN | Star Plus'), ch(7, 'NL | Naughty'),
  ], true);
  assert.deepEqual(l.groups.map((g) => g.category_name), ['Nederlands', 'Sport', 'PPV', 'Arabisch']);
  assert.deepEqual(names(l, 'own:nl'), ['NPO 1', 'RTL 4', 'Transport TV', 'Radio 2']);
  assert.deepEqual(names(l, 'own:sport'), ['Ziggo Sport', 'ESPN 1', 'Sky Sports 1', 'ESPN 1 (UK)']);
  assert.deepEqual(names(l, 'own:ar'), ['2M', 'Al Aoula', 'Makkah TV', 'Saudi Quran']);
});

test('every quality once, Full HD first, and what was measured counts more', async () => {
  const list = [ch(0, 'NL | NPO 1 SD', 'npo1'), ch(9, '4K-NPO 1'), ch(0, 'NPO1 FHD'), ch(0, 'NL | NPO 1 HD')];
  const [sd, uhd, fhd, hd] = list.map((c) => c.stream_id);
  const l = await Lineup.build(cats, list, true);
  assert.equal(names(l, 'own:nl').length, 1);
  assert.equal(l.guides.get(fhd), sd);
  const nameOf = (id) => list.find((c) => c.stream_id === id).name;
  const order = (heights) => Lineup.versions(l, sd, heights, nameOf).map((v) => v.id);
  assert.deepEqual(order({}), [fhd, uhd, hd, sd]);
  assert.deepEqual(order({ [fhd]: 720 }), [uhd, fhd, hd, sd]);
  assert.deepEqual(order({ [fhd]: 720, [uhd]: 1080 }), [uhd, fhd, hd, sd]);
});

test('others keep the groups of their provider, and so does who switches ours off', async () => {
  const l = await Lineup.build(cats, [ch(6, 'IN | Star Plus HD')], true);
  assert.deepEqual([l.groups[0].category_id, names(l, '6')], ['6', ['Star Plus']]);
  const off = await Lineup.build(cats, [ch(0, 'NL | NPO 1 HD'), ch(0, 'NL | NPO 1 SD')], false);
  assert.equal(names(off, '0').length, 2);
});

test('rows on Home', () => {
  const now = new Date(2026, 9, 15, 12).getTime();
  const movie = (id, name, group = 'vod:1', o = {}) => ({ key: 'vod:' + id, name, group, score: o.score || 0, added: now / 1000 - (o.days === undefined ? 1 : o.days) * 86400, year: () => o.year || Names.year(name) });
  const groups = { 'vod:1': 'NL | Films', 'vod:2': 'NL | BIOSCOOP', 'vod:3': 'IN | Bollywood' };
  const movies = [];
  for (let i = 1; i <= 20; i++) movies.push(movie(i, 'Film ' + i, 'vod:1', { days: i, year: 2026, score: 5 + i / 10 }));
  for (let i = 31; i <= 34; i++) movies.push(movie(i, 'Bios ' + i, 'vod:2', { days: i }));
  for (let i = 41; i <= 80; i++) movies.push(movie(i, 'Ver ' + i, 'vod:3', { days: 0, score: 9 }));
  ['Joker (2019)', 'Barbie', 'Oppenheimer', 'Titanic', 'De Leeuwenkoning (1994)'].forEach((n, i) => movies.push(movie(90 + i, n, 'vod:1', { days: 300 })));
  const rows = HomeRows.build({ groups, movies, series: [], saved: [movies[0]], watched: [{ key: 'vod:1', title: 'Film 1' }], now });
  assert.deepEqual(rows.map((r) => r.kind), ['recommended', 'top', 'newMovies', 'cinema', 'saved', 'blockbusters']);
  const row = (k) => rows.find((r) => r.kind === k).titles;
  assert.ok(row('recommended').length === 15 && row('recommended').every((t) => t.key !== 'vod:1' && t.group === 'vod:1'));
  assert.ok(row('top').length === 10 && row('top').every((t) => t.group !== 'vod:3'));
  assert.equal(row('newMovies')[0].name, 'Film 1');
  assert.deepEqual(row('blockbusters').map((t) => t.name).sort(), ['Barbie', 'Joker (2019)', 'Oppenheimer']);
});
