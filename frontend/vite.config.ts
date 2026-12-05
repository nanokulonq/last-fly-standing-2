import { defineConfig, loadEnv } from 'vite';
import { musicCatalogPlugin } from './musicCatalog.mjs';
export default defineConfig(({ mode }) => {
  const target = loadEnv(mode, '.', '').BACKEND_URL || 'http://localhost:8090';
  return {
    plugins: [musicCatalogPlugin()],
    server: {
      host: '0.0.0.0',
      fs: { allow: ['.', '../music'] },
      proxy: { '/ws': { target, ws: true, xfwd: true }, '/api': { target, changeOrigin: false, xfwd: true } },
    },
  };
});
