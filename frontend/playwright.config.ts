import { defineConfig } from "@playwright/test";

const baseURL = "http://127.0.0.1:3197";

export default defineConfig({
  testDir: "./tests",
  outputDir: "../logs/registration-browser",
  timeout: 60_000,
  use: {
    baseURL,
    channel: process.env.PLAYWRIGHT_CHANNEL || undefined,
    screenshot: "only-on-failure",
  },
  webServer: {
    command: "node node_modules/next/dist/bin/next dev --webpack --hostname 127.0.0.1 --port 3197",
    url: baseURL + "/register",
    timeout: 120_000,
  },
});
