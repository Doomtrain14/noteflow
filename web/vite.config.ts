import fs from 'node:fs';
import path from 'node:path';
import { defineConfig } from 'vite';
import react from '@vitejs/plugin-react';
import { VitePWA } from 'vite-plugin-pwa';

function readRootVersion(): string {
  const candidates = [
    path.resolve(__dirname, '../VERSION'),
    path.resolve('/VERSION'),
  ];
  for (const p of candidates) {
    if (fs.existsSync(p)) {
      const v = fs.readFileSync(p, 'utf8').trim();
      if (v) return v;
    }
  }
  return '0.1.0';
}

export default defineConfig({
  define: {
    __APP_VERSION__: JSON.stringify(readRootVersion()),
  },
  plugins: [
    react(),
    VitePWA({
      registerType: 'autoUpdate',
      includeAssets: ['noteflow-icon.svg', 'fonts/outfit_variable.ttf'],
      manifest: {
        name: 'NoteFlow',
        short_name: 'NoteFlow',
        description: 'Fast, private, cross-platform note taking.',
        theme_color: '#448AFF',
        background_color: '#F6F7F9',
        display: 'standalone',
        icons: [
          {
            src: '/noteflow-icon.svg',
            sizes: '512x512',
            type: 'image/svg+xml',
            purpose: 'any maskable',
          },
        ],
      },
    }),
  ],
  server: {
    port: 5173,
    proxy: {
      '/api': {
        target: process.env.VITE_PB_URL || 'http://localhost:8090',
        changeOrigin: true,
      },
    },
  },
});
