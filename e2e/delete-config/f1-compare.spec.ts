import { test, expect } from '@playwright/test';
import { ConfigSetPage } from './config-set-page';
import { COLD_START_TIMEOUT_MS, jsonContent, seedConfigSet, uniqueKey } from './f1-fixtures';
import { withGuardedPage } from './guarded-page';

// F1b (UI-48): click-to-compare with real content. User guide version-history-and-compare.md: click any row to diff
// the editor's draft (unsaved edits included) against that version; click the row again, or Back to editing, to
// return with the draft untouched; Load into editor copies the compared version into the draft and activates nothing.
// The Config Set is seeded with two versions of different content, v2 active.

const KEY = uniqueKey('f1-cmp');
const DRAFT = jsonContent('draftMarker');

function stageOf(text: string): string {
  return (JSON.parse(text) as { stage: string }).stage;
}

test.describe.serial('F1b click-to-compare', () => {
  test.beforeAll(async ({ browser }) => {
    test.setTimeout(COLD_START_TIMEOUT_MS);
    await seedConfigSet(browser, KEY, [
      { content: jsonContent('alphaMarker'), activate: false },
      { content: jsonContent('betaMarker'), activate: true },
    ]);
  });

  test('UI-48 @current a click on a version row opens compare with the version named, no checkbox step', async ({ browser }) => {
    await withGuardedPage(browser, 'F1b-1-click-opens-compare', async (page) => {
      const set = new ConfigSetPage(page);
      await set.goto(KEY);
      expect(await page.locator('#versionHistoryTbody input[type="checkbox"]').count(), 'no checkbox selection').toBe(0);
      await expect(set.compareBanner, 'compare is closed before the click').toBeHidden();
      await set.versionCell(1).click();
      await expect(set.compareBanner, 'one click opens compare').toBeVisible();
      await expect(set.compareBannerText).toHaveText('Comparing the current (unsaved) draft against v1.');
      await expect(set.row(1), 'the compared row is marked').toHaveClass(/ctsync-history-row--selected/);
      await expect(set.loadComparedBtn).toBeEnabled();
      await expect(set.backToEditingBtn).toBeEnabled();
    });
  });

  test('UI-48 @current compare shows the unsaved draft against the clicked version and swaps only the version pane', async ({
    browser,
  }) => {
    await withGuardedPage(browser, 'F1b-2-real-content', async (page) => {
      const set = new ConfigSetPage(page);
      await set.goto(KEY);
      await set.setDraft(DRAFT);

      await set.versionCell(1).click();
      await expect.poll(async () => (await set.diffState())?.modified ?? '', 'right pane holds version 1').toContain('alphaMarker');
      let state = await set.diffState();
      expect(stageOf(state!.original), 'left pane is the unsaved draft').toBe('draftMarker');
      expect(stageOf(state!.modified), 'right pane is the stored content of v1').toBe('alphaMarker');

      await set.versionCell(2).click();
      await expect(set.compareBannerText).toHaveText('Comparing the current (unsaved) draft against v2.');
      await expect.poll(async () => (await set.diffState())?.modified ?? '', 'right pane swaps to version 2').toContain('betaMarker');
      state = await set.diffState();
      expect(stageOf(state!.original), 'left pane stays the draft').toBe('draftMarker');
      expect(stageOf(state!.modified)).toBe('betaMarker');
    });
  });

  test('UI-48 @current clicking the selected row again and Back to editing both return to the unchanged draft', async ({ browser }) => {
    await withGuardedPage(browser, 'F1b-3-leave-compare', async (page) => {
      const set = new ConfigSetPage(page);
      await set.goto(KEY);
      await set.setDraft(DRAFT);

      await set.versionCell(1).click();
      await expect(set.compareBanner).toBeVisible();
      await set.versionCell(1).click();
      await expect(set.compareBanner, 'the second click on the row leaves compare').toBeHidden();
      expect(stageOf(await set.draft()), 'the draft is as it was').toBe('draftMarker');

      await set.versionCell(2).click();
      await expect(set.compareBanner).toBeVisible();
      await set.backToEditingBtn.click();
      await expect(set.compareBanner, 'Back to editing leaves compare').toBeHidden();
      expect(stageOf(await set.draft()), 'the draft is as it was').toBe('draftMarker');
      await expect(set.row(2), 'the selection is cleared').not.toHaveClass(/ctsync-history-row--selected/);
    });
  });

  test('UI-48 @current Load into editor copies the compared version into the draft and activates nothing', async ({ browser }) => {
    await withGuardedPage(browser, 'F1b-4-load-into-editor', async (page) => {
      const set = new ConfigSetPage(page);
      await set.goto(KEY);
      await set.setDraft(DRAFT);

      await set.versionCell(1).click();
      await expect(set.compareBanner).toBeVisible();
      await set.loadComparedBtn.click();
      await expect(set.compareBanner, 'Load into editor returns to editing').toBeHidden();
      await expect.poll(async () => stageOf(await set.draft()), 'the draft now holds version 1').toBe('alphaMarker');
      expect(await set.activeVersions(), 'nothing was activated').toEqual([2]);
      expect(await set.historyRows.count(), 'no version was created').toBe(2);
    });
  });
});
