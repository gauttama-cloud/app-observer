import { defineConfig } from "vite";
import preact from "@preact/preset-vite";

const base = process.env.BASE_PATH?.replace(/\/?$/, "/") || "/";

export default defineConfig({
  plugins: [preact()],
  root: "web",
  base,
  build: {
    outDir: "../dist/web",
    emptyOutDir: true,
  },
  server: {
    proxy: {
      "/api": "http://127.0.0.1:8090",
    },
  },
});
