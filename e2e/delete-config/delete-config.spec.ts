import { test, expect, type Locator, type Page } from '@playwright/test';
import { isBenignConsoleText } from './benign-console';

// UI-36: is there a delete control on a Config Set page, does it delete, is purge offered, is the set gone.
// UI-21: the same run also writes the user-guide screenshots of every delete, restore and purge state.
// Tagged @current: this is the current MVP test for UI-36 (and checks BUG-28, the literal {0} in the purge prompt).
// The delete control is rendered only for a Config Set that exists (saved), so the set is created AND saved first.
// The flow is delete -> restore -> delete -> purge, so each state the user guide shows is reached once.

const EVIDENCE = '/evidence';
// BUG-36: compose.e2e.yml mounts GUIDE_SHOTS_DIR here. By default it is <evidence>/guide-shots (git-ignored);
// only a run started with GUIDE_SHOTS=1 mounts docs/user-guide and so refreshes the tracked guide images.
const USER_GUIDE = '/userguide';
const PROJECT_KEY = 'sample-config';
const CHANGE_NOTE = 'First version';
const WRONG_NAME = 'sample-config-typo';
const LIST_PATH = '/configChains/';
const SET_PATH = `/configChains/${PROJECT_KEY}/`;
const SET_LINK = `a[href$="/${PROJECT_KEY}/"]`;
const LIVE_ROW_LINK = `#commonConfigSetsTableWrap ${SET_LINK}`;
// The value is set through the Monaco model API, not typed: keystrokes into the editor were auto-indented and
// auto-closed, so the saved body was not the text the spec inserted (runs j-20261202204722-d37b and j-20261202221528-5679).
const VALID_CONTENT = `{"name":"${PROJECT_KEY}","value":1}`;
const DEFAULT_VIEWPORT_WIDTH = 1280;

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

// Crops a user-guide capture to the region from the top of one element to the bottom of another. The page is
// scrolled to the top first so the element boxes are page coordinates, which is what a full-page clip expects.
async function cropShot(page: Page, path: string, from: Locator, to: Locator, padTop = 120, padBottom = 20): Promise<void> {
  await page.evaluate(() => window.scrollTo(0, 0));
  const top = await from.boundingBox();
  const bottom = await to.boundingBox();
  if (!top || !bottom) {
    throw new Error(`crop region is not laid out for ${path}`);
  }
  const y = Math.max(0, top.y - padTop);
  const width = (await page.viewportSize())?.width ?? DEFAULT_VIEWPORT_WIDTH;
  const height = bottom.y + bottom.height + padBottom - y;
  await page.screenshot({ path, fullPage: true, clip: { x: 0, y, width, height } });
}

// Creates the throwaway Config Set and saves one valid version with the change note.
async function createAndSaveSet(page: Page): Promise<void> {
  await page.locator('#newProjectKey').fill(PROJECT_KEY);
  await page.locator('#newConfigSetCreate').click();
  await page.waitForURL(new RegExp(PROJECT_KEY), { timeout: 60_000 });

  await setEditorValue(page, VALID_CONTENT);
  expect(await readEditorValue(page), 'editor value before Save').toBe(VALID_CONTENT);
  await page.locator('#noteField').fill(CHANGE_NOTE);
  const saveResponse = page.waitForResponse((r) => r.request().method() === 'POST' && r.url().endsWith('/save'));
  await page.locator('#saveBtn').click();
  const saveBody = (await (await saveResponse).json()) as { ok?: boolean; error?: string };
  expect(saveBody.ok, saveBody.error ?? 'save must succeed').toBe(true);
}

// Deletes the open live Config Set and confirms by typing its name; the page then lands on the list with ?deleted=.
async function deleteOpenSet(page: Page): Promise<void> {
  await page.locator('#deleteConfigSetBtn').click();
  await confirmTypedNameDialog(page, PROJECT_KEY);
  // A delete navigates to the list (?deleted=), not to the set page. The live table must no longer list the set;
  // its deleted row is held in a template and only enters the DOM when the "show deleted" toggle is used.
  await page.waitForURL(/configChains\/\?deleted=/, { timeout: 60_000 });
  await expect(page.locator('#commonConfigSetsTableWrap')).toBeVisible();
  await expect(page.locator(LIVE_ROW_LINK), 'deleted set must not be listed as live').toHaveCount(0);
}

// Ticks "Show deleted" and checks the deleted row offers both Restore and Purge, by their per-set id hooks.
async function showDeletedRow(page: Page): Promise<void> {
  await page.locator('#showDeletedToggle').check();
  await expect(
    page.locator(`#commonConfigSetsTableWrap #restoreBtn-${PROJECT_KEY}`),
    'deleted row must offer Restore',
  ).toBeVisible();
  await expect(
    page.locator(`#commonConfigSetsTableWrap #purgeBtn-${PROJECT_KEY}`),
    'deleted row must offer Purge',
  ).toBeVisible();
}

// Restore reloads the set page: the live header carries Delete again and the Restore control is gone.
async function restoreDeletedSet(page: Page): Promise<void> {
  await page.locator('#restoreConfigSetBtn').click();
  await expect(page.locator('#deleteConfigSetBtn'), 'delete control back after restore').toBeVisible({ timeout: 30_000 });
  await expect(page.locator('#restoreConfigSetBtn')).toHaveCount(0);
}

test('@current delete, restore, delete and purge a sample Config Set from its page', async ({ page, request }) => {
  const baseUrl = process.env.BASE_URL ?? 'http://jenkins:8080';
  const pageErrors: string[] = [];
  page.on('pageerror', (error) => pageErrors.push(String(error)));
  page.on('console', (message) => {
    if (message.type() === 'error' && !isBenignConsoleText(message.text())) pageErrors.push(`console: ${message.text()}`);
  });

  const headerRow = page.locator('#pageHeaderBtnRow');
  const deleteButton = page.locator('#deleteConfigSetBtn');
  const purgeButton = page.locator('#purgeConfigSetBtn');
  const tableWrap = page.locator('#commonConfigSetsTableWrap');
  const showDeletedToggle = page.locator('#showDeletedToggle');
  const historyBody = page.locator('#versionHistoryTbody');

  try {
    // Jenkins is already up when the stack is ready; the poll only covers a late start and must fit the test timeout.
    await expect
      .poll(async () => (await request.get(`${baseUrl}/login`)).status(), { timeout: 30_000 })
      .toBe(200);

    await page.goto(LIST_PATH);
    await page.screenshot({ path: `${EVIDENCE}/01-config-templates-list.png`, fullPage: true });

    await createAndSaveSet(page);

    // Observation 1: the delete control after Save, without reload (the in-place insert path).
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
    await cropShot(page, `${USER_GUIDE}/delete-set-button.png`, headerRow, headerRow);

    // First delete: the list shows the banner and the "Show deleted" checkbox; the deleted row offers Restore and Purge.
    await deleteOpenSet(page);
    await page.screenshot({ path: `${EVIDENCE}/03-list-after-delete.png`, fullPage: true });
    await cropShot(page, `${USER_GUIDE}/list-after-delete.png`, showDeletedToggle, tableWrap);
    await showDeletedRow(page);
    await cropShot(page, `${USER_GUIDE}/list-show-deleted-ticked.png`, showDeletedToggle, tableWrap);

    // Open the deleted set from its row. Restore and purge are offered on the set page of a deleted set.
    await page.locator(SET_LINK).first().click();
    await page.waitForURL(new RegExp(`/${PROJECT_KEY}/$`), { timeout: 60_000 });
    await expect(page.locator('#restoreConfigSetBtn')).toBeVisible({ timeout: 30_000 });
    await expect(purgeButton, 'purge control must be offered after delete').toBeVisible();
    await expect(page.locator('#deletedSetBanner'), 'deleted set page shows the deleted banner').toBeVisible();
    await page.screenshot({ path: `${EVIDENCE}/04-deleted-set-restore-and-purge.png`, fullPage: true });
    await cropShot(page, `${USER_GUIDE}/deleted-set-restore-and-purge.png`, headerRow, headerRow, 120, 200);

    // Restore: the set is live again and its version history is intact.
    await restoreDeletedSet(page);
    await expect(page.locator('#deletedSetBanner'), 'live set page has no deleted banner').toHaveCount(0);
    await expect(historyBody.locator('[id^="historyRow-"]').first(), 'version history kept after restore').toBeVisible();
    await cropShot(page, `${USER_GUIDE}/restore-result.png`, headerRow, historyBody);

    // Second delete, then purge from the deleted set's page.
    await deleteOpenSet(page);
    await page.goto(SET_PATH);
    await expect(purgeButton, 'purge control must be offered after the second delete').toBeVisible({ timeout: 30_000 });

    // Purge prompt: BUG-28 check for a literal placeholder.
    await purgeButton.click();
    const purgeDialog = page.locator('dialog[open]').last();
    await expect(purgeDialog).toBeVisible();
    const purgeText = (await purgeDialog.textContent()) ?? '';
    expect(purgeText, 'purge prompt must not show a literal {0}').not.toContain('{0}');
    await page.screenshot({ path: `${EVIDENCE}/05-purge-prompt.png` });
    await purgeDialog.screenshot({ path: `${USER_GUIDE}/purge-confirmation-prompt.png` });

    // A wrong name must leave the confirm button disabled.
    await purgeDialog.locator('input').first().fill(WRONG_NAME);
    await expect(purgeDialog.locator('button[data-id="ok"]'), 'confirm must stay disabled for a wrong name').toBeDisabled();
    await purgeDialog.screenshot({ path: `${USER_GUIDE}/purge-name-mismatch.png` });

    // The purge redirects to ?purged= only after the server answered ok, so this URL proves the submit succeeded.
    await confirmTypedNameDialog(page, PROJECT_KEY);
    await page.waitForURL(/configChains\/\?purged=/, { timeout: 60_000 });
    await cropShot(page, `${USER_GUIDE}/list-after-purge.png`, tableWrap, tableWrap, 200, 20);

    // Gone: the key has no Config Set any more. The set URL of an absent key renders the create-state editor
    // with HTTP 200 (ConfigTemplatesRootAction.getDynamic returns the common page for any key), so the check is
    // the page state, not the status: no delete, restore or purge control, no version history, and no live row.
    await page.goto(SET_PATH);
    await expect(page.locator('#restoreConfigSetBtn'), 'no restore control after purge').toHaveCount(0);
    await expect(page.locator('#purgeConfigSetBtn'), 'no purge control after purge').toHaveCount(0);
    await expect(page.locator('#deleteConfigSetBtn'), 'no delete control on a create-state page').toHaveCount(0);
    await expect(page.locator('#versionHistoryTbody [id^="historyRow-"]'), 'no version history after purge').toHaveCount(0);
    await page.goto(LIST_PATH);
    await expect(page.locator(LIVE_ROW_LINK), 'no live row after purge').toHaveCount(0);
    await page.screenshot({ path: `${EVIDENCE}/06-list-after-purge.png`, fullPage: true });

    expect(pageErrors, pageErrors.join('\n')).toEqual([]);
  } finally {
    await page.close();
  }
});
