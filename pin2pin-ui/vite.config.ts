import { defineConfig } from "vite";

export default defineConfig({
  base: "/pin2pin-v2/",
  build: {
    outDir: "../src/main/resources/static/pin2pin-v2",
    emptyOutDir: true,
    rollupOptions: {
      output: {
        entryFileNames: "assets/pin2pin-ui.[hash].js",
        assetFileNames: "assets/pin2pin-ui.[hash][extname]",
      },
    },
  },
});
