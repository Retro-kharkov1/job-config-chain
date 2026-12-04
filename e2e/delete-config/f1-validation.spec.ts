import { test, expect, type Page } from '@playwright/test';
import { ConfigSetPage } from './config-set-page';
import { COLD_START_TIMEOUT_MS, jsonContent, uniqueKey } from './f1-fixtures';
import { withGuardedPage } from './guarded-page';

// F1e (UI-51): each validation message of the common Config Set page shows its specified text. The specified texts
// are the bundle entries of src/main/resources/io/jenkins/plugins/jobconfigchain/ui/Messages.properties
// (ConfigSetPage.SaveBlocked*, Page.PathAndCredentialRequired), model/Messages.properties (ChangeNote.Required,
// Xml.Malformed, SecretPath.MustHoldPlaceholder) and the user guide config-set-editor.md ("Save blocked: invalid JSON").
// A message carrying a parser detail is checked up to the detail, and the detail must not be empty.

const SEEDED_CREDENTIAL = 'test-app-dev-db-password';
const DASH = '—';

test.beforeEach(() => {
  test.setTimeout(COLD_START_TIMEOUT_MS);
});

async function expectSaveBlocked(page: Page, set: ConfigSetPage, draft: string, note: string, expected: string): Promise<void> {
  await set.setDraft(draft);
  const result = await set.save(note, 'save');
  expect(result.ok, 'the save is refused').toBe(false);
  expect(result.error, 'the refusal carries the specified text').toBe(expected);
  await expect(page.getByText(expected, { exact: true }).first(), 'the toast shows the specified text').toBeVisible();
  expect(await set.historyRows.count(), 'a blocked save creates no version').toBe(0);
}

async function expectSaveBlockedWithDetail(page: Page, set: ConfigSetPage, draft: string, prefix: string): Promise<void> {
  await set.setDraft(draft);
  const result = await set.save('F1 validation', 'save');
  expect(result.ok, 'the save is refused').toBe(false);
  expect(result.error, 'the refusal starts with the specified text').toContain(prefix);
  expect((result.error ?? '').slice(prefix.length).trim().length, 'the refusal names the parser detail').toBeGreaterThan(0);
  await expect(page.getByText(prefix, { exact: false }).first(), 'the toast shows the specified text').toBeVisible();
  expect(await set.historyRows.count(), 'a blocked save creates no version').toBe(0);
}

test.describe('F1e validation messages', () => {
  test('UI-51 @current invalid JSON syntax shows "Save blocked: invalid JSON" with the parser detail', async ({ browser }) => {
    await withGuardedPage(browser, 'F1e-1-invalid-json', async (page) => {
      const set = new ConfigSetPage(page);
      await set.goto(uniqueKey('f1-val-json'), 'JSON');
      await expectSaveBlockedWithDetail(page, set, '{"broken":', `Save blocked: invalid JSON ${DASH} `);
    });
  });

  test('UI-51 @current JSON without an object root shows the top-level object message', async ({ browser }) => {
    await withGuardedPage(browser, 'F1e-2-json-root', async (page) => {
      const set = new ConfigSetPage(page);
      await set.goto(uniqueKey('f1-val-root'), 'JSON');
      await expectSaveBlocked(
        page,
        set,
        '[1,2]',
        'F1 validation',
        `Save blocked: invalid JSON ${DASH} content must have a top-level object/root element`,
      );
    });
  });

  test('UI-51 @current an empty change note shows "Save blocked: Change note must not be empty"', async ({ browser }) => {
    await withGuardedPage(browser, 'F1e-3-empty-note', async (page) => {
      const set = new ConfigSetPage(page);
      await set.goto(uniqueKey('f1-val-note'), 'JSON');
      await expectSaveBlocked(page, set, jsonContent('x'), '', 'Save blocked: Change note must not be empty');
    });
  });

  test('UI-51 @current malformed XML shows "Save blocked: invalid XML" with the Malformed XML detail', async ({ browser }) => {
    await withGuardedPage(browser, 'F1e-4-invalid-xml', async (page) => {
      const set = new ConfigSetPage(page);
      await set.goto(uniqueKey('f1-val-xml'), 'XML');
      await expectSaveBlockedWithDetail(page, set, '<root><a>', `Save blocked: invalid XML ${DASH} Malformed XML: `);
    });
  });

  test('UI-51 @current malformed YAML shows "Save blocked: invalid YAML" with the parser detail', async ({ browser }) => {
    await withGuardedPage(browser, 'F1e-5-invalid-yaml', async (page) => {
      const set = new ConfigSetPage(page);
      await set.goto(uniqueKey('f1-val-yaml'), 'YAML');
      await expectSaveBlockedWithDetail(page, set, 'a: [1, 2', `Save blocked: invalid YAML ${DASH} `);
    });
  });

  test('UI-51 @current a real value at a secret path shows the placeholder message', async ({ browser }) => {
    await withGuardedPage(browser, 'F1e-6-secret-placeholder', async (page) => {
      const set = new ConfigSetPage(page);
      await set.goto(uniqueKey('f1-val-secret'), 'JSON');
      await page.locator('#secretPath').fill('db.password');
      await page.locator('#secretCredentialId').selectOption(SEEDED_CREDENTIAL);
      await page.locator('#addSecretBtn').click();
      await expect(page.locator('#secretsManifestTbody [data-secret-path="db.password"]'), 'the secret path is bound').toBeVisible();
      await expectSaveBlocked(
        page,
        set,
        '{"db":{"password":"realvalue"}}',
        'F1 validation',
        "Save blocked: Manifest-declared secret path 'db.password' must hold the placeholder '__SECRET__', not a real value",
      );
    });
  });

  test('UI-51 @current binding a credential with no path shows "Both a dotted path and a credential ID are required"', async ({
    browser,
  }) => {
    await withGuardedPage(browser, 'F1e-7-path-required', async (page) => {
      const set = new ConfigSetPage(page);
      await set.goto(uniqueKey('f1-val-path'), 'JSON');
      // The refusal is a native alert. The click does not resolve while the alert is open, so the dialog is accepted
      // inside the handler instead of after an awaited click.
      const dialogs: string[] = [];
      page.on('dialog', async (dialog) => {
        dialogs.push(dialog.message());
        await dialog.accept();
      });
      await page.locator('#addSecretBtn').click();
      await expect.poll(() => dialogs, 'the refusal dialog text').toEqual(['Both a dotted path and a credential ID are required']);
    });
  });
});
