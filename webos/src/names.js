/* Names without what providers put around them; same rules as Android's ChannelName, TitleText and TitleYear.
 * No \p{…} or look-behind in here: the browser of older TVs doesn't know those. */

const Names = (() => {
  const W = 'A-Za-z0-9\\u00AA\\u00B5\\u00BA\\u00C0-\\u00D6\\u00D8-\\u00F6\\u00F8-\\u02FF\\u0370-\\u1FFF\\u3040-\\uD7FF';
  const L = W.replace('0-9', '');
  const N = `[^${W}]`;

  // ---------- Channels ----------

  const PICTURE = '8K|4K|UHD|FHD|QHD|HEVC|H\\.?26[45]|(?:FULL|ULTRA)[\\s-]?HD|(?:3840|2160|1440|1080|720)[pi]';
  const TAGS = `${PICTURE}|HD|SD|LQ|HQ|RAW|HDR(?:10\\+?)?|(?:2160|1440|1080|720|576|480)[pi]?|(?:25|30|50|60)\\s?FPS|VIP|BACKUP|BKP|LOW`;
  const CODES = new Set(('AD AE AF AG AI AL AM AO AQ AR AS AT AU AW AX AZ BA BB BD BE BF BG BH BI BJ BL BM BN BO BQ BR BS BT BV BW BY BZ CA CC CD CF CG CH CI CK CL ' +
    'CM CN CO CR CU CV CW CX CY CZ DE DJ DK DM DO DZ EC EE EG EH ER ES ET FI FJ FK FM FO FR GA GB GD GE GF GG GH GI GL GM GN GP GQ GR GS GT GU GW GY HK HM HN HR HT HU ' +
    'ID IE IL IM IN IO IQ IR IS IT JE JM JO JP KE KG KH KI KM KN KP KR KW KY KZ LA LB LC LI LK LR LS LT LU LV LY MA MC MD ME MF MG MH MK ML MM MN MO MP MQ MR MS MT MU ' +
    'MV MW MX MY MZ NA NC NE NF NG NI NL NO NP NR NU NZ OM PA PE PF PG PH PK PL PM PN PR PS PT PW PY QA RE RO RS RU RW SA SB SC SE SG SH SI SJ SK SL SM SN SO SR SS ST ' +
    'SV SX SY SZ TC TF TG TH TJ TK TL TM TN TO TR TT TW TZ UA UG UK UM US UY UZ VA VC VE VG VI VN VU WF WS YE YT ZA ZM ZW EN KU FA HI UR DA EL HE JA KO ZH CS BN TA TE PA').split(' '));
  const LONG = { NLD: 'NL', DUT: 'NL', BEL: 'BE', ENG: 'UK', GB: 'UK', EN: 'UK', USA: 'US', GER: 'DE', FRA: 'FR', MAR: 'MA', ARA: 'AR', ARB: 'AR', KSA: 'SA' };

  const raised = /[\u1D2C-\u1D6A\u2070-\u209F\u00B2\u00B3\u00B9]+/g;
  const symbols = /[\u00A6\u00A9\u00AE\u00B0\u2100-\u214F\u2190-\u24FF\u2580-\u2BFF\uD800-\uDFFF\u200B-\u200F\uFE0F]+/g;
  const prefix = new RegExp(`^${N}*([A-Z]{2,3})\\s*[|:┃│\\])•–—-]+\\s*(?=\\S)`);
  const barePrefix = /^(NL|AR|MA)\s+(?=\S)/;
  const leading = new RegExp(`^${N}*(?:(?:${PICTURE}|HD|SD|HDR(?:10)?|(?:25|30|50|60)\\s?FPS)(?![${W}])|(?:${TAGS})\\s*[|:┃│\\])•–—-])${N}*(?=[${W}])`, 'i');
  const gluedCode = new RegExp(`^(${N}*(?:NL|BE|UK|DE|MA|AR))(?=(?:${PICTURE}|HD)(?![${W}]))`);
  const inside = new RegExp(`([${W}])${N}+(?:${PICTURE}|HD)(?=${N}+[${W}])`, 'gi');
  const dutchAtEnd = new RegExp(`${N}NL(?:${N}+(?:${TAGS}))*${N}*$`);
  const onlyTags = new RegExp(`^${N}*(?:(?:${TAGS}|[A-Z]{2})(?![${W}])${N}*)+$`, 'i');
  const trailingBrackets = new RegExp(`\\s*[(\\[](?:(?:${TAGS}|[A-Z]{2,3})[\\s,/+-]*)+[)\\]]$`, 'i');
  const trailing = new RegExp(`([${W}+!)])[^${W}+!()\\[\\]]+(?:${TAGS}|NL)$`, 'i');
  const edges = new RegExp(`^[^${W}(]+|[^${W}+!)?&.]+$`, 'g');
  const divider = new RegExp(`^[^${W}\\s]{2,}.*[^${W}\\s]{2,}$`);
  const pictureWord = new RegExp(`(?:^|${N})(?:${PICTURE}|HD)(?![${W}])`, 'i');
  const notWord = new RegExp(`${N}+`);
  const letter = new RegExp(`[${W}]`);

  const ascii = /^[\x00-\x7F]*$/;
  const plain = (name) => (ascii.test(name) ? name : name.replace(raised, ' $&').normalize('NFKC')).trim();
  const withoutTags = (text) => { for (;;) { const t = text.replace(leading, ''); if (t === text) return t; text = t; } };
  const country = (code) => LONG[code] || (CODES.has(code) ? code : null);
  const bare = (name) => withoutTags(plain(name).replace(symbols, ' ').trim().replace(gluedCode, '$1 | '));

  function channel(name) {
    name = String(name || '');
    let text = bare(name);
    const m = prefix.exec(text);
    text = withoutTags(m && country(m[1]) ? text.slice(m[0].length) : text.replace(barePrefix, ''));
    const parts = text.split(/[|┃│]/).map((x) => x.trim()).filter(Boolean);
    text = parts.filter((p, i) => i === 0 || !onlyTags.test(p)).join(' ');
    for (;;) {
      const next = text.trim().replace(trailingBrackets, '').replace(trailing, '$1').replace(edges, '').replace(inside, '$1').trim();
      if (next === text || !next) break;
      text = next;
    }
    return text.replace(/\s+/g, ' ') || name.trim();
  }

  function code(name) {
    const text = bare(String(name || ''));
    const m = prefix.exec(text) || barePrefix.exec(text);
    return (m && country(m[1])) || (dutchAtEnd.test(text) ? 'NL' : null);
  }

  const isDivider = (name) => divider.test(name.trim()) || !letter.test(name);
  const key = (clean) => clean.toLowerCase().replace(new RegExp(`[^${W}+]+`, 'g'), '');

  /** What the name promises. Full HD first: 4K often stutters, and SD is a last resort. */
  function quality(name) {
    const text = plain(String(name || '')).toUpperCase();
    const words = text.split(notWord);
    const has = (...tags) => tags.some((t) => words.indexOf(t) >= 0);
    let base = 50;
    if (has('LQ', 'LOW', 'SD', '480P', '576P')) base = 5;
    else if (has('FHD', '1080P', '1080I', '1080') || /FULL[\s-]?HD/.test(text)) base = 80;
    else if (has('4K', 'UHD', '8K', '2160P', '3840P')) base = 70;
    else if (has('HD', 'HQ', '720P', '720')) base = 38;
    return base - (has('BACKUP', 'BKP') ? 3 : 0) - (has('RAW', 'HEVC', 'H265') ? 1 : 0);
  }
  /** On the same scale: what really came in. */
  const measured = (height) => (height > 1500 ? 90 : height >= 1000 ? 100 : height >= 700 ? 40 : 10);

  // ---------- Movies and series ----------

  const Q = '8K|4K|UHD|FHD|QHD|HD|SD|2160p|1080p|720p|HEVC|[HX]\\.?26[45]|HDR10\\+?|HDR|DV|DOLBY VISION|DOLBY ATMOS|ATMOS|3D|60FPS|MULTI(?:[- ]?SUBS?)?|VIP';
  const G = 'NL|BE|VL|EN|ENG|UK|US|USA|DE|FR|ES|IT|PT|BR|TR|AR|PL|RO|GR|SE|NO|DK|FI|SC|EX|EXYU|AL|RU|IN|IR|MA|CA|AU|LAT|LA';
  const end = '(?=[\\s|\\]):,-]|$)';
  const tOnly = new RegExp(`^[\\s\\[(]*(?:(?:${Q}|${G})${end}[\\s\\])/+,-]*)+$`, 'i');
  const tLead = new RegExp(`^(?:[\\[(](?:${Q}|${G})[\\])]\\s*|(?:${Q})${end}[\\s:-]*|(?:${G})\\s*[:-]\\s+)`, 'i');
  const tTrail = new RegExp(`\\s*(?:[\\[(](?:(?:${Q}|${G})[\\s,/+-]*)+[\\])]|[\\s-]+(?:${Q}))$`, 'i');

  function title(name) {
    name = String(name || '');
    const parts = name.split(/[|┃│]/).map((x) => x.trim()).filter(Boolean);
    const kept = parts.filter((p) => !tOnly.test(p));
    return (kept.length ? kept : parts.slice(-1)).map((text) => {
      for (;;) {
        const next = text.replace(tLead, '').replace(tTrail, '').trim();
        if (next === text || !next) return text;
        text = next;
      }
    }).join(' ').trim() || name.trim();
  }

  const inBrackets = /[([]\s*((?:19|20)\d\d)\s*(?:[-–]\s*(?:\d{4})?\s*)?[)\]]/g;
  function year(name, ...given) {
    const max = new Date().getFullYear() + 1;
    const ok = (y) => (y && +y <= max ? +y : null);
    let m; let last = null;
    inBrackets.lastIndex = 0;
    while ((m = inBrackets.exec(name))) last = m[1];
    if (ok(last)) return +last;
    for (const g of given) { const y = /(?:19|20)\d\d/.exec(g || ''); if (y && ok(y[0])) return +y[0]; }
    if (!/(?:19|20)\d\d/.test(name)) return null;
    const e = /[^\s:.,–-][\s:.,–-]+((?:19|20)\d\d)$/.exec(title(name));
    return e ? ok(e[1]) : null;
  }

  /** "NL | Avengers: Endgame (2019) 4K" is "avengers endgame". */
  const other = new RegExp(`[^${W}]+`, 'g');
  function same(name) {
    const text = title(name).replace(/[([]\s*(?:19|20)\d\d[^)\]]*[)\]]/g, ' ').toLowerCase().replace(/&/g, ' and ').replace(/['’]/g, '');
    return text.replace(other, ' ').trim() || String(name).trim().toLowerCase();
  }

  const adult = /(^|[^a-z])(xxx|adults?|erotic\w*|erotiek|porn\w*|sex|18\s?\+|\+\s?18)([^a-z]|$)/i;

  /** For searching: lower case, without accents and punctuation. */
  const search = (s) => (ascii.test(s) ? s : s.normalize('NFD').replace(/[\u0300-\u036f]/g, '')).toLowerCase().replace(other, ' ').trim();

  return { L, W, channel, code, isDivider, key, quality, measured, isQualityGroup: (n) => pictureWord.test(n), title, year, same, search, isAdult: (n) => adult.test(n || '') };
})();
