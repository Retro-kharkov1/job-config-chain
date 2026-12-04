import { test, expect } from '@playwright/test';
import { ConfigSetPage } from './config-set-page';
import { COLD_START_TIMEOUT_MS, jsonContent, uniqueKey } from './f1-fixtures';
import { withGuardedPage } from './guarded-page';

// F1a (UI-47): activation, and the difference between Save and Activate, on the live common Config Set page.
// Expected behaviour: user guide version-history-and-compare.md and the MVP 1 report section "Compare, activate and
// roll back versions". Save adds a version and leaves the active pointer alone; Save & Activate adds a version and
// makes it active; Activate repoints the active version without creating one; the active row's button is disabled;
// while an activation is in flight the other Activate buttons are disabled. The steps share one Config Set, in order.

const KEY = uniqueKey('f1-act');

test.describe.serial('F1a activation and Save versus Activate', () => {
  test.beforeEach(() => {
    test.setTimeout(COLD_START_TIMEOUT_MS);
  });

  test('UI-47 @current Save adds version 1 and leaves it inactive', async ({ browser }) => {
    await withGuardedPage(browser, 'F1a-1-save', async (page) => {
      const set = new ConfigSetPage(page);
      await set.goto(KEY, 'JSON');
      await expect(set.notExistYetBanner, 'a Config Set that was never saved says it does not exist yet').toBeVisible();
      await set.setDraft(jsonContent('one'));
      const result = await set.save('F1 first save', 'save');
      expect(result.ok, result.error ?? 'save must succeed').toBe(true);
      await expect(set.row(1), 'the saved version is listed').toBeVisible();
      expect(await set.activeVersions(), 'Save activates nothing').toEqual([]);
      await expect(set.activateButton(1), 'the inactive version offers Activate').toBeEnabled();
      await expect(set.activeCell(1), 'no active marker on the saved version').not.toContainText('active');
      await expect(page.getByText('Version saved').first(), 'the Save toast text').toBeVisible();
      await expect(set.notExistYetBanner, 'the not-yet-exists banner goes after the first save').toBeHidden();
    });
  });

  test('UI-47 @current Activate makes version 1 active, disables its button, and survives a reload', async ({ browser }) => {
    await withGuardedPage(browser, 'F1a-2-activate', async (page) => {
      const set = new ConfigSetPage(page);
      await set.goto(KEY);
      const response = page.waitForResponse((r) => r.request().method() === 'POST' && r.url().endsWith('/activate'));
      await set.activateButton(1).click();
      await response;
      await expect.poll(() => set.activeVersions(), 'v1 becomes the active version').toEqual([1]);
      await expect(set.activateButton(1), 'the active version cannot be activated again').toBeDisabled();
      await expect(set.activeCell(1)).toContainText('active');
      expect(await set.historyRows.count(), 'Activate creates no version').toBe(1);

      await page.reload();
      await set.waitForEditor();
      expect(await set.activeVersions(), 'the active pointer is stored, not only drawn').toEqual([1]);
    });
  });

  test('UI-47 @current Save keeps version 1 active; Save & Activate moves the marker to version 3', async ({ browser }) => {
    await withGuardedPage(browser, 'F1a-3-save-and-activate', async (page) => {
      const set = new ConfigSetPage(page);
      await set.goto(KEY);

      await set.setDraft(jsonContent('two'));
      const saved = await set.save('F1 second save', 'save');
      expect(saved.ok, saved.error ?? 'save must succeed').toBe(true);
      await expect(set.row(2)).toBeVisible();
      expect(await set.activeVersions(), 'Save leaves the active pointer on v1').toEqual([1]);
      await expect(set.activateButton(2), 'the new inactive version offers Activate').toBeEnabled();

      await set.setDraft(jsonContent('three'));
      const activated = await set.save('F1 third save', 'saveActivate');
      expect(activated.ok, activated.error ?? 'save and activate must succeed').toBe(true);
      await expect(set.row(3)).toBeVisible();
      expect(await set.activeVersions(), 'Save & Activate makes the new version active').toEqual([3]);
      await expect(set.activateButton(1), 'v1 is activatable again').toBeEnabled();
      await expect(page.getByText('Saved and activated').first(), 'the Save & Activate toast text').toBeVisible();
      expect(await set.historyRows.count(), 'three versions exist').toBe(3);
    });
  });

  test('UI-47 @current Activate on version 2 rolls back without a new version, other buttons are disabled while it runs', async ({
    browser,
  }) => {
    await withGuardedPage(browser, 'F1a-4-rollback', async (page) => {
      const set = new ConfigSetPage(page);
      await set.goto(KEY);

      let release!: () => void;
      const gate = new Promise<void>((resolve) => {
        release = resolve;
      });
      await page.route(
        (url) => url.pathname.endsWith('/activate'),
        async (route) => {
          await gate;
          await route.continue();
        },
      );

      await set.activateButton(2).click();
      await expect(set.activateButton(1), 'another Activate button is disabled while the activation is in flight').toBeDisabled();
      release();

      await expect.poll(() => set.activeVersions(), 'v2 becomes active').toEqual([2]);
      await expect(set.activateButton(1), 'the buttons are enabled again once it finished').toBeEnabled();
      await expect(set.activateButton(3)).toBeEnabled();
      expect(await set.historyRows.count(), 'rollback creates no version').toBe(3);

      await page.reload();
      await set.waitForEditor();
      expect(await set.activeVersions(), 'the rollback is stored').toEqual([2]);
    });
  });
});
