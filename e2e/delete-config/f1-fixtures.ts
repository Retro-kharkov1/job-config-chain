import type { Browser } from '@playwright/test';
import { ConfigSetPage } from './config-set-page';

// A cold Jenkins needs about 50 s for the first request and the first Monaco load, so a hook that opens the first
// page runs under this budget instead of the 60 s test default.
export const COLD_START_TIMEOUT_MS = 180_000;

export const DEMO_JOB = 'config-template-sync-multichain-demo';
export const ROOT_PATH = '/configChains/';
export const JOB_PATH = `/job/${DEMO_JOB}/configChains/`;

// Each run uses its own Config Set keys, so a rerun never meets the versions of an earlier one.
export function uniqueKey(prefix: string): string {
  return `${prefix}-${Date.now().toString(36)}`;
}

export function jsonContent(marker: string): string {
  return JSON.stringify({ name: 'f1', stage: marker });
}

export interface SeedVersion {
  content: string;
  activate: boolean;
}

// Creates a JSON Config Set through the page's own Save and Save & Activate, one version per entry.
export async function seedConfigSet(browser: Browser, key: string, versions: SeedVersion[]): Promise<void> {
  const context = await browser.newContext({ viewport: { width: 1280, height: 800 } });
  try {
    const page = new ConfigSetPage(await context.newPage());
    await page.goto(key, 'JSON');
    for (const version of versions) {
      await page.setDraft(version.content);
      const result = await page.save('F1 seed', version.activate ? 'saveActivate' : 'save');
      if (!result.ok) throw new Error(`seed save failed: ${result.error}`);
    }
  } finally {
    await context.close();
  }
}
