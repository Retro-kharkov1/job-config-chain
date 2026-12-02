import { defineConfig } from '@playwright/test';

// Runs inside the Playwright Linux container (compose service `e2e`), never on the host.
export default defineConfig({
  testDir: '.',
  testMatch: '*.spec.ts',
  timeout: 300_000,
  retries: 0,
  workers: 1,
  outputDir: '/evidence/test-results',
  reporter: [['list'], ['json', { outputFile: '/evidence/results.json' }]],
  use: {
    baseURL: process.env.BASE_URL,
    headless: true,
    trace: 'retain-on-failure',
    screenshot: 'only-on-failure',
    video: 'off',
  },
});
