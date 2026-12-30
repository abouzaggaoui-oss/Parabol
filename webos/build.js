/* Makes dist/: one script for old browsers (webOS 4 has Chrome 53) out of the shared desktop files and src/. */
const fs = require('fs');
const path = require('path');
const esbuild = require('esbuild');

const here = (...p) => path.join(__dirname, ...p);
const read = (...p) => fs.readFileSync(here(...p), 'utf8');
const { version } = JSON.parse(read('package.json'));
const shared = (f) => read('../desktop/app/js', f + '.js');

const ui = shared('ui');
const script = [
  read('src/compat.js'),
  'var fflate = (() => { const exports = {}; const module = { exports };' + read('node_modules/fflate/umd/index.js') + '; return module.exports.Gunzip ? module.exports : exports.Gunzip ? exports : self.fflate; })();',
  read('src/tv.js'),
  shared('store'), shared('demo'), shared('m3u'), shared('xtream'),
  ui.slice(0, ui.indexOf('// ---------- Images ----------')), "const FAVORITES_GROUP = '__favorites__';",
  ui.slice(ui.indexOf('let toastTimer'), ui.indexOf('function topBar(')),
  shared('contentloader'), shared('model'),
  ...['names', 'lineup', 'homerows', 'state', 'nav', 'screens', 'live', 'app'].map((f) => read('src', f + '.js')),
].join('\n').replace(/__VERSION__/g, version);

const old = { target: 'chrome53', charset: 'utf8', legalComments: 'inline' };
fs.rmSync(here('dist'), { recursive: true, force: true });
fs.mkdirSync(here('dist/fonts'), { recursive: true });
fs.mkdirSync(here('dist/img'));
const out = (f, text) => fs.writeFileSync(here('dist', f), text);
// In a function: nothing in here is of use to anything outside.
out('app.js', esbuild.transformSync(`(function () {\n${script}\n})();`, { ...old, loader: 'js' }).code);
out('style.css', esbuild.transformSync(read('src/style.css'), { ...old, loader: 'css' }).code);
out('appinfo.json', read('src/appinfo.json').replace('__VERSION__', version));
const licenses = ['NOTICES.txt', 'GPL-3.0.txt', 'Apache-2.0.txt', 'InstrumentSans-OFL.txt'].map((f) => read('../docs/licenses', f)).join('\n\n').replace(/\f/g, '');
const fflate = `fflate (MIT License)\n\n${read('node_modules/fflate/LICENSE')}`;
out('index.html', read('src/index.html').replace('__LICENSES__', () => `${licenses}\n\n${fflate}`.replace(/<(?=\/script|!--)/gi, '< ')));
for (const w of [400, 500, 600]) {
  fs.copyFileSync(here(`../desktop/app/fonts/instrument-sans-latin-${w}-normal.woff2`), here(`dist/fonts/${w}.woff2`));
  if (w !== 500) fs.copyFileSync(here(`../desktop/app/fonts/instrument-sans-latin-ext-${w}-normal.woff2`), here(`dist/fonts/ext-${w}.woff2`));
}
for (const f of ['logo.svg', 'wordmark.svg']) fs.copyFileSync(here('../desktop/app/img', f), here('dist/img', f));
for (const f of fs.readdirSync(here('assets'))) fs.copyFileSync(here('assets', f), here('dist', f));
console.log(`Parabol ${version} for webOS: ${(fs.statSync(here('dist/app.js')).size / 1024).toFixed(0)} kB of script`);
