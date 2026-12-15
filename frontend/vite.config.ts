import { defineConfig } from 'vite';
import react from '@vitejs/plugin-react';
import tailwindcss from '@tailwindcss/vite';
import { VitePWA } from 'vite-plugin-pwa';
import { resolve } from 'node:path';

// Two entries: the therapist's practice (index.html) and the client's portal (portal.html).
// The portal is a page of its own, with none of the practice's code: the client does not even
// receive the JavaScript that knows how to call /api/clients.
export default defineConfig({
  plugins: [
    react(),
    tailwindcss(),
    VitePWA({
      // no inline registration script: the policy is script-src 'self', so main.tsx registers it
      injectRegister: null,
      // `prompt`, and main.tsx answers the prompt by reloading: with `autoUpdate` the new worker took
      // over silently and the running page kept its old modules until somebody came back tomorrow
      registerType: 'prompt',
      manifest: {
        name: 'LYRA — кабінет терапевта',
        short_name: 'LYRA',
        description: 'Clients, notes, sessions and homework between sessions',
        start_url: '/',
        display: 'standalone',
        orientation: 'portrait',
        background_color: '#eef3f8',
        theme_color: '#092732',
        lang: 'uk',
        icons: [
          { src: '/icons/icon-192.png', sizes: '192x192', type: 'image/png' },
          { src: '/icons/icon-512.png', sizes: '512x512', type: 'image/png', purpose: 'any maskable' },
        ],
      },
      workbox: {
        // the new worker takes the open tabs at once, so a reload after it lands runs the new shell
        clientsClaim: true,
        // the shell is cached; the API and the portal never are — data always comes from the server
        navigateFallback: '/index.html',
        navigateFallbackDenylist: [/^\/api\//, /^\/c\//, /^\/actuator/],
        runtimeCaching: [],
        globPatterns: ['**/*.{js,css,html,woff2,png,svg}'],
      },
    }),
  ],
  resolve: { alias: { '@': resolve(__dirname, 'src') } },
  build: {
    // fonts always as files: the CSP's `default-src 'self'` blocks a data: URI, and Vite inlines any subset under 4 KB
    assetsInlineLimit: 0,
    rollupOptions: {
      input: { main: resolve(__dirname, 'index.html'), portal: resolve(__dirname, 'portal.html') },
    },
  },
  server: {
    port: 5173,
    proxy: { '/api': 'http://localhost:8810' },
  },
  test: { environment: 'jsdom', globals: true },
});
