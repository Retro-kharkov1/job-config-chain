import { test, expect, type Page } from '@playwright/test';

// UI-36: is there a delete control on a Config Set page, does it delete, is purge offered, is the set gone.
// Tagged @current: this is the current MVP test for UI-36 (and checks BUG-28, the literal {0} in the purge prompt).
// The delete control is rendered only for a Config Set that exists (saved), so the set is created AND saved first.

const EVIDENCE = '/evidence';
const PROJECT_KEY = 'ui36-throwaway';
const LIST_PATH = '/configChains/';
const SET_PATH = `/configChains/${PROJECT_KEY}/`;
const VALID_CONTENT = '{\n  "name": "ui36-throwaway",\n  "value": 1\n}';

// The core confirm dialog is a native <dialog>; its OK button stays disabled until the exact name is typed.
async function confirmTypedNameDialog(page: Page, typedName: string): Promise<void> {
  const dialog = page.locator('dialog[open]').last();
  await expect(dialog).toBeVisible();
  await dialog.locator('input').first().fill(typedName);
  await dialog.locator('button.jenkins-button--primary').first().click();
}

test('@current delete and purge a throwaway Config Set from its page', async ({ page, request }) => {
  const baseUrl = process.env.BASE_URL ?? 'http://jenkins:8080';
  const pageErrors: string[] = [];
  page.on('pageerror', (error) => pageErrors.push(String(error)));
  page.on('console', (message) => {
    if (message.type() === 'error') pageErrors.push(`console: ${message.text()}`);
  });

  try {
    // Jenkins may still be starting; Playwright re-polls this assertion inside the test.
    await expect
      .poll(async () => (await request.get(`${baseUrl}/login`)).status(), { timeout: 240_000 })
      .toBe(200);

    await page.goto(LIST_PATH);
    await page.screenshot({ path: `${EVIDENCE}/01-config-templates-list.png`, fullPage: true });

    // Create the throwaway Config Set, then save valid content so the set exists.
    await page.locator('#newProjectKey').fill(PROJECT_KEY);
    await page.locator('#newConfigSetCreate').click();
    await page.waitForURL(new RegExp(`${PROJECT_KEY}`), { timeout: 60_000 });

    await page.locator('#monacoEditor').click();
    await page.keyboard.press('Control+A');
    await page.keyboard.insertText(VALID_CONTENT);
    await page.locator('#noteField').fill('UI-36 throwaway set');
    await page.locator('#saveBtn').click();

    // Delete control on the saved Config Set page.
    const deleteButton = page.locator('#deleteConfigSetBtn');
    await expect(deleteButton, 'delete control must exist on a saved Config Set page').toBeVisible({ timeout: 30_000 });
    await page.screenshot({ path: `${EVIDENCE}/02-config-set-page-with-delete.png`, fullPage: true });
    await deleteButton.click();

    // Confirm the soft delete by typing the Config Set name.
    await confirmTypedNameDialog(page, PROJECT_KEY);

    // Soft-deleted: restore and purge are offered.
    await expect(page.locator('#restoreConfigSetBtn')).toBeVisible({ timeout: 30_000 });
    const purgeButton = page.locator('#purgeConfigSetBtn');
    await expect(purgeButton, 'purge control must be offered after delete').toBeVisible();
    await page.screenshot({ path: `${EVIDENCE}/03-deleted-state-restore-and-purge.png`, fullPage: true });

    // Purge prompt: BUG-28 check for a literal placeholder.
    await purgeButton.click();
    const purgeDialog = page.locator('dialog[open]').last();
    await expect(purgeDialog).toBeVisible();
    const purgeText = (await purgeDialog.textContent()) ?? '';
    expect(purgeText, 'purge prompt must not show a literal {0}').not.toContain('{0}');
    await page.screenshot({ path: `${EVIDENCE}/04-purge-prompt.png` });
    await confirmTypedNameDialog(page, PROJECT_KEY);

    // Gone: the Config Set page no longer exists.
    await expect
      .poll(async () => (await request.get(`${baseUrl}${SET_PATH}`)).status(), { timeout: 30_000 })
      .toBe(404);
    await page.goto(LIST_PATH);
    await page.screenshot({ path: `${EVIDENCE}/05-list-after-purge.png`, fullPage: true });

    expect(pageErrors, pageErrors.join('\n')).toEqual([]);
  } finally {
    await page.close();
  }
});
