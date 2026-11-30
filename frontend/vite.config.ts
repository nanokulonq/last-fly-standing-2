import { defineConfig, loadEnv } from 'vite';
export default defineConfig(({ mode }) => {
  const target = loadEnv(mode, '.', '').BACKEND_URL || 'http://localhost:8090';
  return {
    server: {
      host: '0.0.0.0',
      fs: { allow: ['.', '../music'] },
      proxy: { '/ws': { target, ws: true }, '/api': target },
    },
  };
});
