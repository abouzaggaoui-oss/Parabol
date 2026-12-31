/* Starts the app. */

(() => {
  applySize();
  Video.init();
  fitPicture('original');
  listenToRemote();
  if (TV.isTv) TV.luna('com.webos.service.tv.systemproperty/getSystemInfo', { keys: ['modelName', 'sdkVersion'] }).then((r) => { TV.model = [r.modelName, r.sdkVersion && `webOS ${r.sdkVersion}`].filter(Boolean).join(' · '); }, () => {});

  document.addEventListener('click', (e) => { const s = Router.current; if (s && s.onClick && !e.target.closest('.f')) s.onClick(); });
  document.addEventListener('mousemove', () => { document.body.classList.remove('remote'); const s = Router.current; if (s && s.onMove) s.onMove(); });
  // The TV takes the video away when another app comes up.
  document.addEventListener('visibilitychange', () => { const s = Router.current; if (!s) return; if (document.hidden) { if (s.hidden) s.hidden(); } else { if (s.shown) s.shown(); } });
  // Turning the TV off doesn't always close the screens.
  window.addEventListener('pagehide', () => { const s = Router.current; if (s && s.hidden) s.hidden(); });

  setInterval(refreshOldTitles, 30000);

  let timer = null;
  onModelChange((what) => { if (what === 'data' && !M.loading && M.vodStreams.length && !mine('titlesAt', 0)) setMine('titlesAt', Date.now()); });
  onModelChange((what) => { if (what === 'data' || what === 'groups') { clearTimeout(timer); timer = setTimeout(updateLineup, 30); } });

  const profiles = Store.getProfiles();
  if (!profiles.length) Router.root('login');
  else if (profiles.length > 1) Router.root('accounts');
  else { activateProfile(profiles[0].id); Router.root('home'); }
})();
