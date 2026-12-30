/* The TV itself: system services, requests that its browser refuses, and playing a video. */

const TV = (() => {
  const Bridge = window.WebOSServiceBridge || window.PalmServiceBridge;
  const isTv = !!Bridge;
  const open = new Set(); // a bridge without a reference is cleaned up before it answers

  /** Resolves with the first answer. With [onEvent] it goes on listening; the returned promise then has .cancel(). */
  function luna(uri, params, onEvent) {
    let bridge;
    const promise = new Promise((done, fail) => {
      if (!isTv) { fail(new Error('no tv')); return; }
      bridge = new Bridge();
      open.add(bridge);
      bridge.onservicecallback = (text) => {
        let r; try { r = JSON.parse(text); } catch (e) { r = { returnValue: false }; }
        if (!onEvent) open.delete(bridge);
        if (r.returnValue === false || r.errorCode) { open.delete(bridge); fail(new Error(r.errorText || 'service')); return; }
        done(r);
        if (onEvent) onEvent(r);
      };
      bridge.call('luna://' + uri, JSON.stringify(params || {}));
    });
    promise.cancel = () => { if (bridge) { open.delete(bridge); if (bridge.cancel) bridge.cancel(); } };
    return promise;
  }

  // ---------- Requests ----------

  let relay = null; // address of our own service, once it turned out to be needed
  const direct = window.fetch.bind(window);
  const startRelay = () => luna('app.parabol.tv.service/start', {}).then((r) => { relay = r.base; return relay; });
  if (isTv) {
    window.fetch = async (url, options) => {
      if (relay) {
        try { return await direct(relay + encodeURIComponent(url), options); } catch (e) { relay = null; } // the TV may have stopped it
      }
      try { return await direct(url, options); } catch (e) {
        if (!/^https?:/.test(url)) throw e;
        return direct(await startRelay() + encodeURIComponent(url), options);
      }
    };
  }

  /** Back to the TV's own home screen. */
  function leave() {
    const system = window.webOSSystem || window.PalmSystem;
    if (system && system.platformBack) system.platformBack(); else window.close();
  }

  return { isTv, luna, leave };
})();

/** The guide of a playlist, in pieces of text. It is often a .gz file, which older TVs can't open by themselves. */
window.guideChunks = async function* guideChunks(url) {
  const res = await fetch(url);
  if (!res.ok) throw new Error('HTTP ' + res.status);
  const reader = res.body.getReader();
  const text = new TextDecoder('utf-8');
  let out = [];
  let gunzip = null;
  for (let first = true; ; first = false) {
    const r = await reader.read();
    const data = r.value || new Uint8Array(0);
    if (first && data[0] === 0x1f && data[1] === 0x8b) gunzip = new fflate.Gunzip((part) => { out.push(part); });
    if (gunzip) { if (data.length) gunzip.push(data, false); } else if (data.length) out.push(data);
    for (const part of out) yield text.decode(part, { stream: true });
    out = [];
    if (r.done) return;
  }
};

/** The one video element: a TV can only play one video at a time. */
const Video = (() => {
  let el; let on = {}; let source = null; let watch = null; let token = 0;

  function init() {
    el = document.getElementById('video');
    const run = (name, ...args) => { if (on[name]) on[name](...args); };
    el.addEventListener('error', () => { if (el.getAttribute('src')) run('error', el.error ? el.error.code : 0); });
    el.addEventListener('ended', () => run('ended'));
    el.addEventListener('timeupdate', () => run('time'));
    ['play', 'pause', 'playing', 'waiting', 'seeked'].forEach((n) => el.addEventListener(n, () => { if (n === 'playing') subscribe(); run('state'); }));
    el.addEventListener('loadedmetadata', () => { subscribe(); run('ready'); run('tracks'); });
    // A provider can change the picture during a broadcast.
    el.addEventListener('resize', () => run('tracks'));
  }

  /** Languages and quality are only known to the TV's own media service, not to the browser. */
  function subscribe() {
    const mine = token;
    if (!TV.isTv || watch || !el.mediaId) return;
    watch = TV.luna('com.webos.media/subscribe', { mediaId: el.mediaId, subscribe: true }, (r) => {
      if (mine !== token || !r.sourceInfo) return;
      const p = arr(r.sourceInfo.programInfo)[0];
      if (!p) return;
      source = p;
      if (on.tracks) on.tracks();
    });
    watch.catch(() => {});
  }

  function play(url, handlers, { at = 0, muted = false, preload = false } = {}) {
    stop();
    on = handlers || {};
    audio.now = 0; subtitles.now = -1;
    el.muted = muted;
    el.preload = 'auto';
    el.src = url;
    if (at > 0) el.addEventListener('loadedmetadata', function seek() { el.removeEventListener('loadedmetadata', seek); if (el.getAttribute('src') === url) el.currentTime = at; });
    el.load();
    if (!preload) resume();
  }
  function resume() { const p = el.play(); if (p && p.catch) p.catch(() => {}); }
  function stop() {
    token++;
    on = {}; source = null;
    if (watch) { watch.cancel(); watch = null; }
    if (el.getAttribute('src')) { el.pause(); el.removeAttribute('src'); el.load(); } // gives the connection back
  }

  function facts() {
    const v = source ? arr(source.videoTrackInfo)[0] || {} : {}; const a = source ? arr(source.audioTrackInfo)[audio.now] || arr(source.audioTrackInfo)[0] || {} : {};
    return { width: v.width || el.videoWidth, height: v.height || el.videoHeight, codec: a.codec, channels: a.channels };
  }

  const LANGUAGES = { nl: 'Nederlands', nld: 'Nederlands', dut: 'Nederlands', en: 'Engels', eng: 'Engels', de: 'Duits', ger: 'Duits', deu: 'Duits', fr: 'Frans', fre: 'Frans', fra: 'Frans',
    es: 'Spaans', spa: 'Spaans', it: 'Italiaans', ita: 'Italiaans', tr: 'Turks', tur: 'Turks', ar: 'Arabisch', ara: 'Arabisch', pt: 'Portugees', por: 'Portugees', pl: 'Pools', pol: 'Pools',
    ru: 'Russisch', rus: 'Russisch', ja: 'Japans', jpn: 'Japans', ko: 'Koreaans', kor: 'Koreaans', sv: 'Zweeds', swe: 'Zweeds', da: 'Deens', dan: 'Deens', no: 'Noors', nor: 'Noors', fi: 'Fins', fin: 'Fins' };
  const code = (l) => String(l || '').toLowerCase().split(/[-_]/)[0];
  function named(list, kind) {
    const count = {};
    return list.map((t, i) => {
      const name = t.label || LANGUAGES[code(t.language)] || (code(t.language) && !/^(und|unk)/.test(code(t.language)) ? String(t.language).toUpperCase() : `${kind} ${i + 1}`);
      count[name] = (count[name] || 0) + 1;
      return { index: i, language: LANGUAGES[code(t.language)], name: count[name] > 1 ? `${name} ${count[name]}` : name };
    });
  }

  const select = (type, index) => TV.luna('com.webos.media/selectTrack', { type, mediaId: el.mediaId, index }).catch(() => {});
  const audio = {
    now: 0,
    list: () => named(source ? arr(source.audioTrackInfo) : Array.from(el.audioTracks || []), 'Geluid'),
    choose(i) {
      audio.now = i;
      if (TV.isTv && el.mediaId) select('audio', i);
      else Array.from(el.audioTracks || []).forEach((t, k) => { t.enabled = k === i; });
      if (on.tracks) on.tracks();
    },
  };
  const subtitles = {
    now: -1,
    list: () => named(source ? arr(source.subtitleTrackInfo) : Array.from(el.textTracks || []), 'Ondertiteling'),
    /** -1 is off. */
    choose(i) {
      subtitles.now = i;
      if (TV.isTv && el.mediaId) {
        const enable = () => TV.luna('com.webos.media/setSubtitleEnable', { mediaId: el.mediaId, enable: i >= 0 }).catch(() => {});
        if (i >= 0) select('text', i).then(enable); else enable();
      } else Array.from(el.textTracks || []).forEach((t, k) => { t.mode = k === i ? 'showing' : 'disabled'; });
    },
  };

  return {
    init, play, stop, resume, audio, subtitles, facts,
    labels: () => Info.labels(facts()),
    get el() { return el; },
    get url() { return el.getAttribute('src'); },
  };
})();
