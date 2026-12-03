import { test, expect, type Page } from '@playwright/test';

// UI-36: is there a delete control on a Config Set page, does it delete, is purge offered, is the set gone.
// Tagged @current: this is the current MVP test for UI-36 (and checks BUG-28, the literal {0} in the purge prompt).
// The delete control is rendered only for a Config Set that exists (saved), so the set is created AND saved first.

const EVIDENCE = '/evidence';
const PROJECT_KEY = 'ui36-throwaway';
const LIST_PATH = '/configChains/';
const SET_PATH = `/configChains/${PROJECT_KEY}/`;
// The value is set through the Monaco model API, not typed: keystrokes into the editor were auto-indented and
// auto-closed, so the saved body was not the text the spec inserted (runs j-20261202204722-d37b and j-20261202221528-5679).
const VALID_CONTENT = '{"name":"ui36-throwaway","value":1}';

// Reads the value of the Monaco editor that renders into #monacoEditor.
async function readEditorValue(page: Page): Promise<string> {
  return page.evaluate(() => {
    const editors = (window as any).monaco.editor.getEditors() as Array<{ getContainerDomNode(): HTMLElement; getValue(): string }>;
    const editor = editors.find((e) => e.getContainerDomNode().id === 'monacoEditor');
    return editor ? editor.getValue() : '';
  });
}

// Sets the editor model value directly; waits until the editor exists, then reads it back.
async function setEditorValue(page: Page, value: string): Promise<void> {
  await page.waitForFunction(() =>
    ((window as any).monaco?.editor.getEditors() ?? []).some(
      (e: { getContainerDomNode(): HTMLElement }) => e.getContainerDomNode().id === 'monacoEditor',
    ),
  );
  await page.evaluate((text) => {
    const editors = (window as any).monaco.editor.getEditors() as Array<{ getContainerDomNode(): HTMLElement; getModel(): { setValue(v: string): void } | null }>;
    const editor = editors.find((e) => e.getContainerDomNode().id === 'monacoEditor');
    editor?.getModel()?.setValue(text);
  }, value);
}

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

    await setEditorValue(page, VALID_CONTENT);
    expect(await readEditorValue(page), 'editor value before Save').toBe(VALID_CONTENT);
    await page.locator('#noteField').fill('UI-36 throwaway set');
    const saveResponse = page.waitForResponse((r) => r.request().method() === 'POST' && r.url().endsWith('/save'));
    await page.locator('#saveBtn').click();
    const saveBody = (await (await saveResponse).json()) as { ok?: boolean; error?: string };
    expect(saveBody.ok, saveBody.error ?? 'save must succeed').toBe(true);

    // Observation 1: the delete control after Save, without reload (the in-place insert path).
    const deleteButton = page.locator('#deleteConfigSetBtn');
    const shownInPlace = await deleteButton.waitFor({ state: 'visible', timeout: 10_000 }).then(() => true).catch(() => false);
    await page.screenshot({ path: `${EVIDENCE}/02a-after-save-no-reload.png`, fullPage: true });

    // Observation 2: the delete control after a reload of the saved Config Set page.
    await page.reload();
    const shownAfterReload = await deleteButton.waitFor({ state: 'visible', timeout: 30_000 }).then(() => true).catch(() => false);
    await page.screenshot({ path: `${EVIDENCE}/02b-after-reload.png`, fullPage: true });
    expect(
      shownInPlace || shownAfterReload,
      `delete control must exist on a saved Config Set page (in place: ${shownInPlace}, after reload: ${shownAfterReload})`,
    ).toBe(true);
    await expect(deleteButton, 'delete control must be visible after reload').toBeVisible();
    await deleteButton.click();

    // Confirm the soft delete by typing the Config Set name.
    await confirmTypedNameDialog(page, PROJECT_KEY);

    // A delete navigates to the list (?deleted=), not to the set page. The live table must no longer list the set;
    // its deleted row is held in a template and only enters the DOM when the "show deleted" toggle is used.
    await page.waitForURL(/configChains\/\?deleted=/, { timeout: 60_000 });
    await expect(page.locator('#commonConfigSetsTableWrap')).toBeVisible();
    await expect(
      page.locator(`#commonConfigSetsTableWrap a[href$="/${PROJECT_KEY}/"]`),
      'deleted set must not be listed as live',
    ).toHaveCount(0);
    await page.screenshot({ path: `${EVIDENCE}/03-list-after-delete.png`, fullPage: true });

    // Restore and purge are offered on the set page of a deleted set, so open that page.
    await page.goto(SET_PATH);
    await expect(page.locator('#restoreConfigSetBtn')).toBeVisible({ timeout: 30_000 });
    const purgeButton = page.locator('#purgeConfigSetBtn');
    await expect(purgeButton, 'purge control must be offered after delete').toBeVisible();
    await page.screenshot({ path: `${EVIDENCE}/04-deleted-set-restore-and-purge.png`, fullPage: true });

    // Purge prompt: BUG-28 check for a literal placeholder.
    await purgeButton.click();
    const purgeDialog = page.locator('dialog[open]').last();
    await expect(purgeDialog).toBeVisible();
    const purgeText = (await purgeDialog.textContent()) ?? '';
    expect(purgeText, 'purge prompt must not show a literal {0}').not.toContain('{0}');
    await page.screenshot({ path: `${EVIDENCE}/05-purge-prompt.png` });
    // The purge redirects to ?purged= only after the server answered ok, so this URL proves the submit succeeded.
    await confirmTypedNameDialog(page, PROJECT_KEY);
    await page.waitForURL(/configChains\/\?purged=/, { timeout: 60_000 });

    // Gone: the key has no Config Set any more. The set URL of an absent key renders the create-state editor
    // with HTTP 200 (ConfigTemplatesRootAction.getDynamic returns the common page for any key), so the check is
    // the page state, not the status: no delete, restore or purge control, no version history, and no live row.
    await page.goto(SET_PATH);
    await expect(page.locator('#restoreConfigSetBtn'), 'no restore control after purge').toHaveCount(0);
    await expect(page.locator('#purgeConfigSetBtn'), 'no purge control after purge').toHaveCount(0);
    await expect(page.locator('#deleteConfigSetBtn'), 'no delete control on a create-state page').toHaveCount(0);
    await expect(page.locator('#versionHistoryTbody [id^="historyRow-"]'), 'no version history after purge').toHaveCount(0);
    await page.goto(LIST_PATH);
    await expect(page.locator(`#commonConfigSetsTableWrap a[href$="/${PROJECT_KEY}/"]`), 'no live row after purge').toHaveCount(0);
    await page.screenshot({ path: `${EVIDENCE}/06-list-after-purge.png`, fullPage: true });

    expect(pageErrors, pageErrors.join('\n')).toEqual([]);
  } finally {
    await page.close();
  }
});
