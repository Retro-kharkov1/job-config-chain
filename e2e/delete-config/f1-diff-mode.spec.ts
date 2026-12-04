import { test, expect } from '@playwright/test';
import { ConfigSetPage } from './config-set-page';
import { COLD_START_TIMEOUT_MS, jsonContent, seedConfigSet, uniqueKey } from './f1-fixtures';
import { withGuardedPage } from './guarded-page';

// F1c (UI-49): diff mode with real content. Compare mode renders a read-only side-by-side Monaco diff (draft on the
// left, the stored version on the right; user guide: "a red/green diff of the draft against version 1"). The check is
// on what the diff holds and draws for two Config Set versions whose content really differs, not on the banner.

const KEY = uniqueKey('f1-diff');

test.describe('F1c diff mode', () => {
  test.beforeAll(async ({ browser }) => {
    test.setTimeout(COLD_START_TIMEOUT_MS);
    await seedConfigSet(browser, KEY, [
      { content: jsonContent('alphaMarker'), activate: false },
      { content: jsonContent('betaMarker'), activate: true },
    ]);
  });

  test('UI-49 @current the diff holds the draft and the stored version and marks the differing lines', async ({ browser }) => {
    await withGuardedPage(browser, 'F1c-1-diff-content', async (page) => {
      const set = new ConfigSetPage(page);
      await set.goto(KEY);
      await set.setDraft(jsonContent('draftMarker'));
      await set.versionCell(1).click();

      await expect
        .poll(async () => {
          const state = await set.diffState();
          return (state?.lineChanges ?? 0) > 0 && (state?.markedLines ?? 0) > 0;
        }, 'the diff computes line changes and draws them')
        .toBe(true);
      const state = (await set.diffState())!;
      expect(state.original, 'draft side').toContain('draftMarker');
      expect(state.original, 'draft side holds no version text').not.toContain('alphaMarker');
      expect(state.modified, 'version side').toContain('alphaMarker');
      expect(state.modified, 'version side holds no draft text').not.toContain('draftMarker');
      expect(state.modifiedReadOnly, 'the compared version cannot be edited').toBe(true);
    });
  });

  test('UI-49 @current the diff is side by side: two panes of real size on one line', async ({ browser }) => {
    await withGuardedPage(browser, 'F1c-2-diff-layout', async (page) => {
      const set = new ConfigSetPage(page);
      await set.goto(KEY);
      await set.setDraft(jsonContent('draftMarker'));
      await set.versionCell(2).click();

      const original = page.locator('#monacoEditor .editor.original');
      const modified = page.locator('#monacoEditor .editor.modified');
      await expect(original).toBeVisible();
      await expect(modified).toBeVisible();
      const left = await original.boundingBox();
      const right = await modified.boundingBox();
      expect(left && right, 'both panes are rendered').toBeTruthy();
      expect(left!.width, 'draft pane width').toBeGreaterThan(100);
      expect(right!.width, 'version pane width').toBeGreaterThan(100);
      expect(Math.abs(left!.y - right!.y), 'panes share one top edge').toBeLessThanOrEqual(2);
      expect(right!.x, 'version pane is to the right of the draft pane').toBeGreaterThanOrEqual(left!.x + left!.width - 2);
    });
  });
});
