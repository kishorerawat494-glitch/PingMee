import { defineConfig } from 'vite';
export default defineConfig({
  publicDir: false,
  define: {'process.env.NODE_ENV': JSON.stringify('production')},
  build: {
    outDir: 'dist', emptyOutDir: true, sourcemap: false, minify: 'oxc',
    rollupOptions:{input:'src/demo/client.tsx',output:{entryFileNames:'assets/walkthrough.js',chunkFileNames:'assets/[name]-[hash].js'}},
  },
  preview: { host: '0.0.0.0' },
});
