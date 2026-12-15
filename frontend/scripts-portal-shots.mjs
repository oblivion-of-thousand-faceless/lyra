// A screenshot matrix for the client's portal: every screen, every skin, every width.
//
// The design bar in CLAUDE.md asks for one before anything is shown to Taras, and the portal now has
// enough screens that looking at them by hand in one window is how things get missed. Run it against a
// running app with a live portal token:
//
//   node scripts-portal-shots.mjs <portal-token> [skins...]
//
// The images land in ../.shots/ and are overwritten each run.
import { chromium, devices } from 'playwright';
import { mkdir } from 'node:fs/promises';

const token = process.argv[2];
if (!token) {
  console.error('usage: node scripts-portal-shots.mjs <portal-token> [skin ...]');
  process.exit(1);
}
const skins = process.argv.slice(3).length ? process.argv.slice(3) : ['night'];
const base = process.env.LYRA_URL || 'http://localhost:8810';
const out = new URL('../.shots/', import.meta.url).pathname;

const widths = [
  { name: '1440', viewport: { width: 1440, height: 980 } },
  { name: '1024', viewport: { width: 1024, height: 900 } },
  { name: '768', viewport: { width: 768, height: 900 } },
  { name: 'phone', ...devices['iPhone 13'] },
];
const screens = ['today', 'record', 'sessions', 'chat', 'support'];

await mkdir(out, { recursive: true });
const browser = await chromium.launch();

for (const skin of skins) {
  for (const w of widths) {
    const ctx = await browser.newContext({ ...w, deviceScaleFactor: 2, colorScheme: 'dark' });
    const page = await ctx.newPage();
    // the look is applied before the first paint, so it is set before the app is ever loaded
    await page.addInitScript((s) => {
      try { localStorage.setItem('lyra.theme', s); } catch { /* ignore */ }
    }, skin);
    for (const screen of screens) {
      await page.goto(`${base}/c/${token}#${screen}`, { waitUntil: 'networkidle' });
      // the trends view is a segment of the journal, not a screen of its own
      if (screen === 'record') {
        await page.getByRole('button', { name: 'Динаміка', exact: true }).click().catch(() => {});
        await page.waitForTimeout(400);
      }
      await page.screenshot({ path: `${out}${skin}-${w.name}-${screen}.png`, fullPage: true });
    }
    await ctx.close();
  }
}

await browser.close();
console.log(`screenshots in ${out}`);
