import { defineConfig,loadEnv } from 'vite';
import { readPublicConfig } from './src/billing/config.ts';
export default defineConfig(({mode}) => ({
  publicDir: false,
  define: {'process.env.NODE_ENV': JSON.stringify('production'),__PINGMEE_PUBLIC_CONFIG__:JSON.stringify(readPublicConfig(loadEnv(mode,process.cwd(),'VITE_')))},
  build: {
    outDir: 'dist', emptyOutDir: true, sourcemap: false, minify: 'oxc',
    rollupOptions:{input:{'site-client':'src/client.ts',walkthrough:'src/demo/client.tsx','home-motion':'src/demo/home-motion.mjs'},output:{entryFileNames:chunk=>chunk.name==='walkthrough'?'assets/walkthrough.js':'assets/[name]-[hash].js',chunkFileNames:'assets/[name]-[hash].js'}},
  },
  preview: { host: '0.0.0.0' },
}));
