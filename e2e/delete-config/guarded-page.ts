import { expect, type Browser, type BrowserContextOptions, type Page } from '@playwright/test';
import { isBenignConsoleText } from './benign-console';

const EVIDENCE = '/evidence';

// Opens one page in a fresh context, runs the check, fails on console and uncaught page errors, and always saves the
// screenshot and closes the context (browser hygiene), on success and on failure.
export async function withGuardedPage(
  browser: Browser,
  shot: string,
  check: (page: Page) => Promise<void>,
  options: BrowserContextOptions = {},
): Promise<void> {
  const context = await browser.newContext({ viewport: { width: 1280, height: 800 }, ...options });
  const page = await context.newPage();
  const errors: string[] = [];
  page.on('pageerror', (error) => errors.push(String(error)));
  page.on('console', (message) => {
    if (message.type() === 'error' && !isBenignConsoleText(message.text())) errors.push(`console: ${message.text()}`);
  });
  try {
    await check(page);
    expect(errors, 'console and page errors').toEqual([]);
  } finally {
    await page.screenshot({ path: `${EVIDENCE}/${shot}.png`, fullPage: true }).catch(() => undefined);
    await context.close();
  }
}
