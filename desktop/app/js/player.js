/* Parabol Desktop — video playback.
 *  LivePlayer: one <video> for Live TV that plays behind Home and the guide or in full screen,
 *              so switching between them never restarts the stream.
 *  VodPlayer:  full-window player for movies, episodes and catch-up (seek bar,
 *              subtitles, audio track, resume position, previous/next episode). */

/** Attaches a URL to a <video>: HLS via hls.js, MPEG-TS via mpegts.js, anything else natively. */
function createEngine(video, url, { live, onFatal }) {
  const isHls = /\.m3u8(\?|$)/i.test(url);
  const isTs = /\.ts(\?|$)/i.test(url);
  if (isHls && window.Hls && Hls.isSupported()) {
    const hls = new Hls({ enableWorker: true, lowLatencyMode: false, backBufferLength: 30 });
    let recovered = false;
    hls.on(Hls.Events.ERROR, (_e, data) => {
      if (!data.fatal) return;
      if (data.type === Hls.ErrorTypes.MEDIA_ERROR && !recovered) { recovered = true; hls.recoverMediaError(); return; }
      onFatal && onFatal(data);
    });
    hls.loadSource(url);
    hls.attachMedia(video);
    hls.on(Hls.Events.MANIFEST_PARSED, () => video.play().catch(() => {}));
    return { destroy: () => hls.destroy() };
  }
  if (isTs && window.mpegts && mpegts.getFeatureList().mseLivePlayback) {
    const p = mpegts.createPlayer({ type: 'mpegts', isLive: !!live, url }, {
      enableWorker: false, lazyLoad: !live, liveBufferLatencyChasing: !!live, autoCleanupSourceBuffer: true,
    });
    p.on(mpegts.Events.ERROR, (type, detail) => onFatal && onFatal({ type, detail }));
    p.attachMediaElement(video);
    p.load();
    const r = p.play();
    if (r && r.catch) r.catch(() => {});
    return { destroy: () => { try { p.pause(); p.unload(); p.detachMediaElement(); p.destroy(); } catch (e) { /* already gone */ } } };
  }
  video.src = url;
  video.play().catch(() => {});
  video.onerror = () => onFatal && onFatal({ type: 'native' });
  return { destroy: () => { video.onerror = null; video.removeAttribute('src'); video.load(); } };
}

// ======================================================================
// Live TV
// ======================================================================

const LivePlayer = {
  layer: null,
  video: null,
  engine: null,
  channel: null,
  mode: 'hidden', // hidden | behind | fullscreen
  silent: false,  // started by itself behind the menus: no sound, and no error message
  bannerTimer: null,
  uiTimer: null,
  onExitFullscreen: null, // set by the Live TV screen
  bannerBuilder: null,    // () => Node, set by the Live TV screen

  init() {
    this.layer = document.getElementById('liveLayer');
    this.video = document.getElementById('liveVideo');
    const back = document.getElementById('liveBackBtn');
    back.appendChild(icon('back'));
    back.addEventListener('click', (e) => { e.stopPropagation(); this.exitFullscreen(); });

    this.layer.addEventListener('click', () => {
      if (this.mode === 'fullscreen') this.showBanner();
    });
    this.layer.addEventListener('dblclick', () => { if (this.mode === 'fullscreen') this.exitFullscreen(); });
    this.layer.addEventListener('mousemove', () => { if (this.mode === 'fullscreen') this.showUi(); });

    // Leaving OS full screen (Esc, green button on macOS) also leaves our full-screen mode.
    document.addEventListener('fullscreenchange', () => {
      if (!document.fullscreenElement && this.mode === 'fullscreen') this.exitFullscreen(true);
    });
    // Behind the menus the video only shows once there is a picture (until then: dusk colors).
    this.video.addEventListener('playing', () => this.layer.classList.add('started'));
  },

  /** Plays a channel; one that already plays continues, only the sound changes. */
  play(channel, silent = false) {
    this.silent = silent;
    this.video.muted = silent;
    if (this.engine && this.channel && this.channel.stream_id === channel.stream_id) {
      this.video.play().catch(() => {});
      return;
    }
    this.channel = channel;
    this.stopEngine();
    const start = (ext) => {
      this.engine = createEngine(this.video, Xtream.liveUrl(channel.stream_id, ext), {
        live: true,
        onFatal: () => {
          if (this.channel !== channel) return;
          if (ext === 'm3u8') { this.stopEngine(); start('ts'); return; } // provider doesn't serve HLS for it
          if (this.silent) { this.stop(); return; }
          toast('Deze zender kan niet worden afgespeeld.');
        },
      });
    };
    start('m3u8');
  },

  stopEngine() {
    this.layer.classList.remove('started');
    if (this.engine) { this.engine.destroy(); this.engine = null; }
    this.video.pause();
    this.video.removeAttribute('src');
    this.video.load();
  },

  stop() {
    this.stopEngine();
    this.channel = null;
    this.setMode('hidden');
  },

  pause() { this.video.pause(); },
  resume() { if (this.channel) this.video.play().catch(() => {}); },

  setMode(mode) {
    this.mode = mode;
    this.layer.classList.toggle('hidden', mode === 'hidden');
    this.layer.classList.toggle('fullscreen', mode === 'fullscreen');
    this.layer.classList.toggle('behind', mode === 'behind');
    this.layer.classList.remove('show-banner', 'show-ui');
  },

  enterFullscreen() {
    if (!this.channel) return;
    this.setMode('fullscreen');
    if (!document.fullscreenElement) document.documentElement.requestFullscreen().catch(() => {});
    this.showBanner();
  },

  exitFullscreen(fromOs) {
    if (this.mode !== 'fullscreen') return;
    if (!fromOs && document.fullscreenElement) document.exitFullscreen().catch(() => {});
    this.setMode('behind');
    if (this.onExitFullscreen) this.onExitFullscreen();
  },

  showBanner() {
    const banner = document.getElementById('liveBanner');
    banner.innerHTML = '';
    if (this.bannerBuilder) banner.appendChild(this.bannerBuilder());
    this.layer.classList.add('show-banner');
    clearTimeout(this.bannerTimer);
    this.bannerTimer = setTimeout(() => this.layer.classList.remove('show-banner'), 3000);
  },

  showUi() {
    this.layer.classList.add('show-ui');
    clearTimeout(this.uiTimer);
    this.uiTimer = setTimeout(() => this.layer.classList.remove('show-ui'), 2500);
  },
};
