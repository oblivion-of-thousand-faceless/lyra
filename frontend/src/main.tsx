import { StrictMode } from 'react';
import { createRoot } from 'react-dom/client';
import { registerSW } from 'virtual:pwa-register';
import App from './App';
import './styles/index.css';
import { applyTheme, readTheme } from './lib/theme';

applyTheme(readTheme());

// The service worker is registered here rather than inline in the HTML: CSP script-src 'self'.
// An update is applied automatically the next time the app is opened.
// A new build is taken up the moment it is found, and the page reloads itself once to run it. With
// `autoUpdate` alone the worker installed the new shell but kept serving the old one until the next
// visit: a menu item that was in the build was not on the screen, and no reload showed it (Taras,
// 2026-09-22, «знову нічого не бачу»). Reloading is safe here — nothing typed lives only in memory,
// drafts are kept — and it happens once per build, on the first load that finds it.
if (import.meta.env.PROD) {
  // `updateSW(true)` tells the waiting worker to take over (skipWaiting) and reloads once it has —
  // a plain reload under the old worker got the old shell again, because it was still the one serving
  const updateSW = registerSW({
    immediate: true,
    onRegisteredSW(_url, reg) { reg?.update(); },
    onNeedRefresh() { void updateSW(true); },
  });
}

createRoot(document.getElementById('root')!).render(
  <StrictMode>
    <App />
  </StrictMode>,
);
