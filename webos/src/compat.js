/* What the browser in older LG TVs lacks (webOS 4 has Chrome 53, webOS 5 has Chrome 68), and storage. */

(() => {
  const add = (proto, name, value) => { if (!proto[name]) Object.defineProperty(proto, name, { value, writable: true, configurable: true }); };
  add(Array.prototype, 'flat', function flat(depth = 1) {
    return this.reduce((all, x) => all.concat(Array.isArray(x) && depth > 0 ? x.flat(depth - 1) : [x]), []);
  });
  add(Array.prototype, 'flatMap', function flatMap(fn) { return this.map(fn).flat(); });
  add(String.prototype, 'padStart', function padStart(n, c = ' ') { let s = String(this); while (s.length < n) s = c + s; return s; });
  add(Object, 'values', (o) => Object.keys(o).map((k) => o[k]));
  add(Object, 'entries', (o) => Object.keys(o).map((k) => [k, o[k]]));
  add(Promise.prototype, 'finally', function fin(fn) {
    return this.then((v) => Promise.resolve(fn()).then(() => v), (e) => Promise.resolve(fn()).then(() => { throw e; }));
  });
  add(Element.prototype, 'replaceWith', function replaceWith(el) { if (this.parentNode) this.parentNode.replaceChild(el, this); });

  if (!window.Intl.DisplayNames) {
    const names = { NL: 'Nederland', BE: 'België', GB: 'Verenigd Koninkrijk', US: 'Verenigde Staten', DE: 'Duitsland', FR: 'Frankrijk', ES: 'Spanje',
      IT: 'Italië', PT: 'Portugal', TR: 'Turkije', PL: 'Polen', RO: 'Roemenië', GR: 'Griekenland', SE: 'Zweden', NO: 'Noorwegen', DK: 'Denemarken',
      FI: 'Finland', AL: 'Albanië', RU: 'Rusland', IN: 'India', IR: 'Iran', MA: 'Marokko', CA: 'Canada', AU: 'Australië', AT: 'Oostenrijk',
      CH: 'Zwitserland', IE: 'Ierland', BR: 'Brazilië', MX: 'Mexico', AR: 'Argentinië', BG: 'Bulgarije', HU: 'Hongarije', CZ: 'Tsjechië', SK: 'Slowakije',
      HR: 'Kroatië', RS: 'Servië', BA: 'Bosnië en Herzegovina', SI: 'Slovenië', MK: 'Noord-Macedonië', UA: 'Oekraïne', IL: 'Israël', EG: 'Egypte',
      DZ: 'Algerije', TN: 'Tunesië', SA: 'Saoedi-Arabië', AE: 'Verenigde Arabische Emiraten', QA: 'Qatar', IQ: 'Irak', SY: 'Syrië', LB: 'Libanon',
      PK: 'Pakistan', BD: 'Bangladesh', AF: 'Afghanistan', CN: 'China', JP: 'Japan', KR: 'Zuid-Korea', TH: 'Thailand', VN: 'Vietnam', PH: 'Filipijnen',
      ID: 'Indonesië', MY: 'Maleisië', SR: 'Suriname', CW: 'Curaçao', ZA: 'Zuid-Afrika', NG: 'Nigeria', GH: 'Ghana', SO: 'Somalië', LU: 'Luxemburg',
      LT: 'Litouwen', LV: 'Letland', EE: 'Estland', IS: 'IJsland', MT: 'Malta', CY: 'Cyprus', AM: 'Armenië', AZ: 'Azerbeidzjan', GE: 'Georgië', KU: 'Koerdisch' };
    const languages = { en: 'Engels', ar: 'Arabisch', ku: 'Koerdisch', la: 'Latijn', fa: 'Perzisch', hi: 'Hindi', ur: 'Urdu' };
    window.Intl.DisplayNames = function DisplayNames(_, options) {
      this.of = (code) => (options.type === 'region' ? names[code] : languages[code]) || code;
    };
  }

  // The lists of an account can be tens of megabytes: too much for localStorage.
  const db = new Promise((done, fail) => {
    const req = indexedDB.open('parabol', 1);
    req.onupgradeneeded = () => req.result.createObjectStore('content');
    req.onsuccess = () => done(req.result);
    req.onerror = () => fail(req.error);
  });
  db.catch(() => {});
  const run = (mode, fn) => db.then((d) => new Promise((done, fail) => {
    const tx = d.transaction('content', mode);
    const req = fn(tx.objectStore('content'));
    tx.oncomplete = () => done(req.result);
    tx.onerror = tx.onabort = () => fail(tx.error);
  }));
  window.parabolAPI = {
    version: '__VERSION__',
    loadContent: (id) => run('readonly', (s) => s.get(id)),
    saveContent: (id, data) => run('readwrite', (s) => s.put(data, id)),
    deleteContent: (id) => run('readwrite', (s) => s.delete(id)),
  };
})();
