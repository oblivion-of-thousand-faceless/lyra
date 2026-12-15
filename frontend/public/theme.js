/* Runs before the first paint, from its own file because the page's policy allows no inline script.
   It decides the look from what the person chose last time, so nothing flashes in the wrong colours
   and a skin survives a reload — a stylesheet cannot read storage, and React arrives too late. */
(function () {
  try {
    /* scoped by role, like every other key holding somebody's choice: the portal is /c/{token}, and
       a client picking a skin there must not repaint the therapist's cabinet in the same browser */
    var key = location.pathname.indexOf('/c/') === 0 ? 'lyra.theme.portal' : 'lyra.theme';
    var chosen = localStorage.getItem(key) || 'system';
    var skins = { night: 'dark', cyber: 'dark', paws: 'light', forest: 'light', season: 'light' };
    /* «Пори року» is whichever season it is: the same table as `seasonOf` in lib/theme.ts */
    var season = ['winter', 'winter', 'spring', 'spring', 'spring', 'summer', 'summer', 'summer', 'autumn', 'autumn', 'autumn', 'winter'][new Date().getMonth()];
    var root = document.documentElement;
    if (skins[chosen]) {
      root.setAttribute('data-skin', chosen === 'season' ? season : chosen);
      root.setAttribute('data-theme', skins[chosen]);
    } else if (chosen === 'light' || chosen === 'dark') {
      root.setAttribute('data-theme', chosen);
    }
    var mode = skins[chosen] || chosen;
    if (mode === 'dark' || mode === 'light') root.style.colorScheme = mode;
  } catch (e) { /* private mode: the system preference decides */ }
})();
