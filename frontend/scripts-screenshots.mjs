// Screenshots for the docs: the demo practice, light theme, Ukrainian. Desktop 1280×800 and iPhone 13.
import { chromium, devices } from '@playwright/test';

const BASE = 'http://localhost:8810';
// resolved against this file, not against whoever ran it: `node frontend/scripts-screenshots.mjs`
// from the repository root put thirty-one screenshots in a sibling of the repository and printed "done"
const OUT = new URL('../docs/screenshots/', import.meta.url).pathname;
const browser = await chromium.launch();

async function login(page) {
  await page.goto(`${BASE}/login`);
  await page.evaluate(() => { localStorage.setItem('lyra.lang', 'uk'); localStorage.setItem('lyra.theme', 'light'); });
  await page.goto(`${BASE}/login`);
  await page.getByLabel('Email').fill('demo@lyra.local');
  await page.getByLabel('Пароль', { exact: false }).fill('demo-demo-demo-1');
  await page.getByRole('button', { name: 'Увійти' }).click();
  await page.waitForURL((u) => u.pathname === '/');
  // the home screen's own wording has changed twice; a tile that is always there is a safer anchor
  await page.getByText('Клієнтів').first().waitFor();
}
const settle = (page, ms = 700) => page.waitForTimeout(ms);
const clientId = async (page) => { await page.goto(`${BASE}/clients`); await page.getByRole('link', { name: /Ніна/ }).first().click(); await page.waitForURL(/clients\/\d+/); return page.url().match(/clients\/(\d+)/)[1]; };

// --- desktop ---
{
  const ctx = await browser.newContext({ viewport: { width: 1280, height: 800 }, deviceScaleFactor: 2, locale: 'uk-UA', colorScheme: 'light' });
  const page = await ctx.newPage();
  await page.goto(`${BASE}/login`);
  await page.evaluate(() => { localStorage.setItem('lyra.lang', 'uk'); localStorage.setItem('lyra.theme', 'light'); });
  await page.goto(`${BASE}/login`); await settle(page);
  await page.screenshot({ path: `${OUT}/d-login.png` });
  await login(page); await settle(page, 1200);
  await page.screenshot({ path: `${OUT}/d-today.png`, fullPage: true });
  // the feed: a client tab with an attention flag
  const flagged = page.getByRole('tab').filter({ hasText: 'Андрій' }).first();
  if (await flagged.count()) { await flagged.click(); await settle(page, 700); }
  await page.screenshot({ path: `${OUT}/d-feed.png` });
  // quick capture
  await page.keyboard.press('n'); await settle(page, 500);
  await page.screenshot({ path: `${OUT}/d-capture.png` });
  await page.keyboard.press('Escape');
  await page.keyboard.press('Meta+k'); await settle(page, 300);
  await page.keyboard.type('тривог'); await settle(page, 900);
  await page.screenshot({ path: `${OUT}/d-search.png` });
  await page.keyboard.press('Escape');
  await page.goto(`${BASE}/clients`); await settle(page, 1000);
  await page.screenshot({ path: `${OUT}/d-clients.png` });
  const id = await clientId(page); await settle(page, 1200);
  await page.screenshot({ path: `${OUT}/d-client.png`, fullPage: true });
  // there are five tabs; full page, because "Between sessions" and "Profile" are long
  for (const tab of ['between', 'measures', 'profile']) {
    await page.goto(`${BASE}/clients/${id}?tab=${tab}`); await settle(page, 1400);
    await page.screenshot({ path: `${OUT}/d-client-${tab}.png`, fullPage: tab !== 'measures' });
  }
  await page.goto(`${BASE}/clients/${id}?tab=sessions`); await settle(page, 1200);
  await page.screenshot({ path: `${OUT}/d-client-sessions.png` });
  const sessions = await (await page.request.get(`${BASE}/api/clients/${id}/sessions`)).json();
  await page.goto(`${BASE}/clients/${id}/sessions/${sessions[0].id}`); await settle(page, 1500);
  await page.screenshot({ path: `${OUT}/d-session.png`, fullPage: true });
  await page.goto(`${BASE}/calendar`); await settle(page, 1200);
  await page.screenshot({ path: `${OUT}/d-calendar.png` });
  await page.goto(`${BASE}/settings`); await settle(page, 1200);
  await page.screenshot({ path: `${OUT}/d-settings.png`, fullPage: true });
  await page.getByRole('button', { name: 'Увімкнути' }).click(); await settle(page, 900);
  await page.screenshot({ path: `${OUT}/d-2fa.png` });
  await page.keyboard.press('Escape');
  // dark theme
  await page.evaluate(() => localStorage.setItem('lyra.theme', 'dark'));
  await page.goto(`${BASE}/`); await settle(page, 1200);
  await page.screenshot({ path: `${OUT}/d-today-dark.png` });
  await page.evaluate(() => localStorage.setItem('lyra.theme', 'light'));
  // the portal (desktop) — the link
  const cookies = await ctx.cookies(); const xsrf = decodeURIComponent(cookies.find((c) => c.name === 'XSRF-TOKEN').value);
  const r = await page.request.post(`${BASE}/api/clients/${id}/access`, { data: {}, headers: { 'X-XSRF-TOKEN': xsrf } });
  const { url } = await r.json();
  await ctx.close();

  // --- phone ---
  const m = await browser.newContext({ ...devices['iPhone 13'], locale: 'uk-UA', colorScheme: 'light' });
  const mp = await m.newPage();
  await mp.goto(`${BASE}/login`);
  await mp.evaluate(() => { localStorage.setItem('lyra.lang', 'uk'); localStorage.setItem('lyra.theme', 'light'); });
  await login(mp); await settle(mp, 1200);
  await mp.screenshot({ path: `${OUT}/m-today.png` });
  await mp.goto(`${BASE}/clients/${id}`); await settle(mp, 1200);
  await mp.screenshot({ path: `${OUT}/m-client.png` });
  await mp.goto(`${BASE}/clients/${id}?tab=measures`); await settle(mp, 1200);
  await mp.screenshot({ path: `${OUT}/m-measures.png` });
  await mp.goto(`${BASE}/clients/${id}?tab=between`); await settle(mp, 1200);
  await mp.screenshot({ path: `${OUT}/m-client-between.png` });
  await mp.goto(`${BASE}/calendar`); await settle(mp, 1200);
  await mp.screenshot({ path: `${OUT}/m-calendar.png` });
  // the portal's own places, as the shell names them: today · conversation · journal · sessions,
  // with the crisis corner and the account menu reached from the shell rather than from a tab
  // on a full-page shot a fixed bar is painted in the middle of the page, so it is hidden where the
  // picture is of the whole screen and kept where the picture is of one screenful
  const hideNav = () => mp.addStyleTag({ content: 'nav[aria-label="Розділи"] { display: none }' });
  await mp.goto(url); await settle(mp, 1400); await hideNav();
  await mp.screenshot({ path: `${OUT}/m-portal.png`, fullPage: true });
  for (const [tab, full] of [['record', true], ['sessions', true], ['chat', false]]) {
    await mp.goto(`${url}#${tab}`); await mp.reload(); await settle(mp, 1400);
    if (full) await hideNav();
    await mp.screenshot({ path: `${OUT}/m-portal-${tab}.png`, fullPage: full });
  }
  // the check-in is quiet until it is tapped: both states are worth a picture
  await mp.goto(url); await settle(mp, 1000);
  const checkin = mp.getByRole('button', { name: 'Як ви сьогодні?' }).first();
  if (await checkin.count()) { await checkin.click(); await settle(mp, 700); }
  await mp.screenshot({ path: `${OUT}/m-portal-mood.png` });
  await mp.goto(`${url}#support`); await settle(mp, 1000);
  await mp.screenshot({ path: `${OUT}/m-portal-safety.png`, fullPage: true });
  await m.close();

  // --- the portal on a desktop: it is a web application, not a phone application on a big screen ---
  const w = await browser.newContext({ viewport: { width: 1280, height: 900 }, deviceScaleFactor: 2, locale: 'uk-UA', colorScheme: 'light' });
  const wp = await w.newPage();
  for (const [name, hash] of [['today', ''], ['record', '#record'], ['sessions', '#sessions'], ['progress', '#record/progress']]) {
    await wp.goto(`${url}${hash}`); await settle(wp, 1400);
    await wp.screenshot({ path: `${OUT}/d-portal-${name}.png` });
  }
  await w.close();
}
await browser.close();
console.log('done');
