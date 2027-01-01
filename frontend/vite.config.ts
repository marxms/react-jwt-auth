import { defineConfig } from "vitest/config";
import react from "@vitejs/plugin-react";

export default defineConfig({
  plugins: [react()],
  server: {
    port: 5173,
    // The SPA calls the backend through a relative /api base URL; the dev server proxies it
    // to Spring Boot on :8080 so no CORS round-trip is needed during development.
    proxy: {
      "/api": {
        target: "http://localhost:8080",
        changeOrigin: true,
      },
    },
  },
  test: {
    environment: "jsdom",
    globals: true,
    setupFiles: "./src/setupTests.ts",
    restoreMocks: true,
    clearMocks: true,
  },
});
