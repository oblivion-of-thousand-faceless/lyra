// the fold of the sidebar is read before the first paint, like the skin
try { if (localStorage.getItem('lyra.rail.portal') === '1') document.documentElement.setAttribute('data-rail', ''); } catch { /* ignore */ }
import { quietBackground } from '../lib/quiet';
import { StrictMode } from 'react';
import { createRoot } from 'react-dom/client';
import '../styles/index.css';
import { I18nProvider } from '../lib/i18n';
import { PortalApp } from './PortalApp';

createRoot(document.getElementById('root')!).render(
  <StrictMode>
    <I18nProvider>
      <PortalApp />
    </I18nProvider>
  </StrictMode>,
);

// motion is off before anything is drawn, not after it has already moved
if (quietBackground()) document.documentElement.toggleAttribute('data-quiet', true);
