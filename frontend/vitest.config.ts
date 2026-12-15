import { defineConfig } from 'vitest/config';
import { fileURLToPath } from 'node:url';

// Unit tests live beside the code in src; Playwright runs the e2e suite separately.
export default defineConfig({
  resolve: { alias: { '@': fileURLToPath(new URL('./src', import.meta.url)) } },
  test: { include: ['src/**/*.test.ts'], environment: 'node' },
});
