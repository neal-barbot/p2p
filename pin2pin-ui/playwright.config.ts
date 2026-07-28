import { defineConfig } from "@playwright/test";

export default defineConfig({
  testDir: "./tests",
  testMatch: "**/*.spec.ts",
  use: {
    baseURL: "http://127.0.0.1:4174/pin2pin-v2/",
    trace: "retain-on-failure",
  },
  webServer: {
    command: "npx vite preview --host 127.0.0.1 --port 4174",
    url: "http://127.0.0.1:4174/pin2pin-v2/",
    reuseExistingServer: false,
  },
});
