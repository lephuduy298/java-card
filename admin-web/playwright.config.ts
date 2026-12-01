import { defineConfig } from '@playwright/test';
export default defineConfig({
  testDir: './e2e', timeout: 30000, fullyParallel: false, workers: 1, retries: 0,
  reporter: [['list']],
  use: {baseURL: process.env['E2E_BASE_URL'] ?? 'http://127.0.0.1:4200', channel: 'msedge', headless: true, viewport: {width:1440,height:1000}, trace:'off'},
  outputDir: 'test-results'
});
