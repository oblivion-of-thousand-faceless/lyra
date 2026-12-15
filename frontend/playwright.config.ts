import { defineConfig, devices } from '@playwright/test';

// Smoke e2e against the running application (Spring + Postgres) on :8810.
// Every run registers a new therapist: multi-tenancy keeps the data of one run out of the next.
export default defineConfig({
  testDir: './e2e',
  timeout: 90_000,
  expect: { timeout: 15_000 },
  retries: 1,
  workers: 1,
  fullyParallel: false,
  use: { baseURL: process.env.E2E_BASE_URL || 'http://localhost:8810', screenshot: 'only-on-failure', locale: 'uk-UA' },
  projects: [
    { name: 'desktop', use: { ...devices['Desktop Chrome'], viewport: { width: 1280, height: 900 } } },
    { name: 'mobile', use: { ...devices['iPhone 13'], defaultBrowserType: 'chromium' } },
  ],
  outputDir: '../.e2e-out',
});
