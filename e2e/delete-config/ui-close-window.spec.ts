import { test, expect, type Browser, type Locator, type Page } from '@playwright/test';
import { isBenignConsoleText } from './benign-console';

// MVP 1 close window (2026-12-03). One test per review item, tagged @current. Each test asserts the acceptance
// criterion where it is measurable (computed style, bounding box, element presence or state) and saves <ITEM>.png
// into the evidence folder. Runs in the e2e service of compose project config-template-sync-test; the selectors are
// the element ids and classes of the jelly pages under src/main/resources (ui/ and adjuncts/).

const EVIDENCE = '/evidence';
const PROJECT_KEY = 'cw3-throwaway';
const ENV_KEY = 'dev';
// A Pipeline job with a three-reference base chain, seeded by the stack's init scripts. The job page exists only
// for WorkflowJob (ConfigTemplatesJobActionFactory), so a freestyle job has no configChains page and returns 404.
const JOB = 'config-template-sync-multichain-demo';
const ROOT_PATH = '/configChains/';
const SET_PATH = `/configChains/${PROJECT_KEY}/`;
const ENV_PATH = `${SET_PATH}${ENV_KEY}/`;
const JOB_PATH = `/job/${JOB}/configChains/`;
const DEMO_JOBS = [
  'config-template-sync-rebuild-demo',
  'config-template-sync-validation-demo',
  'config-template-sync-multichain-demo',
];

let contentCounter = 0;
// Each save gets new content, so every run adds a version and the compare and history checks have two rows.
function uniqueContent(): string {
  contentCounter += 1;
  return `{"name":"cw3","stamp":${Date.now()},"n":${contentCounter}}`;
}

let seeded: Promise<void> | undefined;

// The Config Set and the job are seeded once per run: the Config Set through the Monaco model API (the editor
// auto-indents typed keystrokes), the job through the Jenkins REST API with its crumb when one is issued.
function ensureSeeded(browser: Browser): Promise<void> {
  seeded ??= seedFixtures(browser);
  return seeded;
}

async function seedFixtures(browser: Browser): Promise<void> {
  const context = await browser.newContext();
  const page = await context.newPage();
  try {
    if ((await context.request.get(SET_PATH)).status() === 404) {
      await page.goto(ROOT_PATH);
      await page.locator('#newProjectKey').fill(PROJECT_KEY);
      await page.locator('#newConfigSetCreate').click();
      await page.waitForURL(new RegExp(PROJECT_KEY), { timeout: 60_000 });
    }
    await page.goto(SET_PATH);
    await saveContent(page, uniqueContent());
    await saveContent(page, uniqueContent());

    expect((await context.request.get(`/job/${JOB}/api/json`)).status(), 'the seeded demo job must exist').toBe(200);
  } finally {
    await context.close();
  }
}

async function setEditorValue(page: Page, value: string): Promise<void> {
  await page.waitForFunction(() =>
    ((window as any).monaco?.editor.getEditors() ?? []).some(
      (e: { getContainerDomNode(): HTMLElement }) => e.getContainerDomNode().id === 'monacoEditor',
    ),
  );
  await page.evaluate((text) => {
    const editors = (window as any).monaco.editor.getEditors() as Array<{
      getContainerDomNode(): HTMLElement;
      getModel(): { setValue(v: string): void } | null;
    }>;
    const editor = editors.find((e) => e.getContainerDomNode().id === 'monacoEditor');
    editor?.getModel()?.setValue(text);
  }, value);
}

async function saveContent(page: Page, content: string): Promise<void> {
  await setEditorValue(page, content);
  await page.locator('#noteField').fill('MVP1 close-window check');
  const saveResponse = page.waitForResponse((r) => r.request().method() === 'POST' && r.url().endsWith('/save'));
  await page.locator('#saveBtn').click();
  const body = (await (await saveResponse).json()) as { ok?: boolean; error?: string };
  expect(body.ok, body.error ?? 'save must succeed').toBe(true);
}

// Opens one page in a fresh context, runs the item's checks, collects console and page errors, and always saves
// the screenshot and closes the context (browser hygiene), on success and on failure.
async function checkPage(
  browser: Browser,
  item: string,
  path: string,
  check: (page: Page) => Promise<void>,
): Promise<void> {
  await ensureSeeded(browser);
  const context = await browser.newContext({ viewport: { width: 1280, height: 800 } });
  const page = await context.newPage();
  const errors: string[] = [];
  page.on('pageerror', (error) => errors.push(String(error)));
  page.on('console', (message) => {
    if (message.type() === 'error' && !isBenignConsoleText(message.text())) errors.push(`console: ${message.text()}`);
  });
  try {
    await page.goto(path);
    await check(page);
    expect(errors, `console and page errors on ${path}`).toEqual([]);
  } finally {
    await page.screenshot({ path: `${EVIDENCE}/${item}.png`, fullPage: true }).catch(() => undefined);
    await context.close();
  }
}

// Box of a rendered element. `centre` is the vertical centre (top + height / 2): rows that centre their children
// (align-items: center) with different heights share a line by centre, not by top edge.
async function rowOf(locator: Locator): Promise<{ top: number; left: number; width: number; height: number; right: number; centre: number }> {
  const box = await locator.boundingBox();
  if (!box) throw new Error('element is not rendered');
  return { top: box.y, left: box.x, width: box.width, height: box.height, right: box.x + box.width, centre: box.y + box.height / 2 };
}

async function computed(locator: Locator, props: string[]): Promise<Record<string, string>> {
  return locator.evaluate((el, names: string[]) => {
    const style = getComputedStyle(el);
    return Object.fromEntries(names.map((name) => [name, style.getPropertyValue(name)]));
  }, props);
}

// Adds one secret binding through the manifest form and waits until its row (the remove button carries the path) shows.
async function addSecretRow(page: Page, path: string): Promise<void> {
  await page.locator('#secretPath').fill(path);
  await page.locator('#addSecretBtn').click();
  await expect(page.locator(`#secretsManifestTbody [data-secret-path="${path}"]`), 'the added secret row appears').toBeVisible({
    timeout: 10_000,
  });
}

// Removes a binding added by addSecretRow, so a rerun starts from the same manifest.
async function removeSecretRow(page: Page, path: string): Promise<void> {
  await page.locator(`#secretsManifestTbody [data-secret-path="${path}"]`).click();
  await expect(page.locator(`#secretsManifestTbody [data-secret-path="${path}"]`), 'the added secret row is removed').toHaveCount(0, {
    timeout: 10_000,
  });
}

// A cold Jenkins needs about 50 s for the first request and the first Monaco load; seeding in the first test would
// spend its 60 s budget, so it runs here under its own timeout.
const SEED_TIMEOUT_MS = 180_000;

test.beforeAll(async ({ browser }) => {
  test.setTimeout(SEED_TIMEOUT_MS);
  await ensureSeeded(browser);
});

test.describe('common Config Set page', () => {
  test('BUG-02 @current secrets manifest path input and credential select share one line, with even button padding', async ({ browser }) => {
    await checkPage(browser, 'BUG-02', SET_PATH, async (page) => {
      await page.locator('#secretsManifestDetails').evaluate((d: HTMLDetailsElement) => {
        d.open = true;
      });
      // The add button sits below the field row by design (.ctsync-secret-form is a column); the item asks that the
      // input fields share one line, so the credential select is the element to compare against.
      const input = await rowOf(page.locator('#secretPath'));
      const credential = await rowOf(page.locator('#secretCredentialId'));
      expect(Math.abs(input.centre - credential.centre), 'path input and credential select share one line (centre)').toBeLessThanOrEqual(4);
      // The consistency asked for is between the buttons of the secrets manifest: every visible button carries the
      // same computed padding values as the others. A comparison needs two buttons, so one secret row is added first
      // (the add button plus its remove button) and removed again after the check.
      const secretPath = `cw3.padding.${Date.now()}`;
      await addSecretRow(page, secretPath);
      try {
        const buttons = page.locator('#secretsManifestDetails button:visible');
        const count = await buttons.count();
        expect(count, 'secrets manifest has at least two buttons to compare').toBeGreaterThanOrEqual(2);
        const sides = ['padding-top', 'padding-right', 'padding-bottom', 'padding-left'];
        // The product CSS declares no padding for these buttons (ctsyncCommonStyle.css: nothing re-skins jenkins-button),
        // so the expected padding is the one the Jenkins .jenkins-button style gives a button outside the product page.
        const reference = await page.evaluate((names: string[]) => {
          const probe = document.createElement('button');
          probe.className = 'jenkins-button';
          document.body.appendChild(probe);
          const style = getComputedStyle(probe);
          const values = Object.fromEntries(names.map((name) => [name, style.getPropertyValue(name)]));
          probe.remove();
          return values;
        }, sides);
        for (const side of sides) {
          expect(parseFloat(reference[side]), `reference jenkins-button ${side} is above 0px: ${reference[side]}`).toBeGreaterThan(0);
        }
        const paddings: string[] = [];
        for (let i = 0; i < count; i++) {
          const padding = await computed(buttons.nth(i), sides);
          for (const side of sides) {
            expect(parseFloat(padding[side]), `button ${i} ${side} is above 0px: ${padding[side]}`).toBeGreaterThan(0);
          }
          expect(padding, `button ${i} padding equals the jenkins-button reference`).toEqual(reference);
          paddings.push(JSON.stringify(padding));
        }
        expect(new Set(paddings).size, `button padding equal across the buttons: ${paddings.join(' | ')}`).toBe(1);
      } finally {
        await removeSecretRow(page, secretPath);
      }
    });
  });

  test('BUG-03 @current a click on a version row opens compare, with no checkbox selection step', async ({ browser }) => {
    await checkPage(browser, 'BUG-03', SET_PATH, async (page) => {
      expect(await page.locator('#versionHistoryTbody input[type="checkbox"]').count(), 'no checkbox selection').toBe(0);
      await page.locator('[id^="historyRow-"]').first().click();
      await expect(page.locator('#compareBanner'), 'a click opens compare at once').toBeVisible();
    });
  });

  test('BUG-04 @current compare mode shows an explicit Back to editing button that is enabled', async ({ browser }) => {
    await checkPage(browser, 'BUG-04', SET_PATH, async (page) => {
      await page.locator('[id^="historyRow-"]').first().click();
      await expect(page.locator('#backToEditingBtn'), 'Back to editing is offered in compare mode').toBeVisible();
      await expect(page.locator('#backToEditingBtn')).toBeEnabled();
    });
  });

  test('UI-08 @current framed sections render in the order secrets manifest, version history, editor, and the version history table scrolls within a cap', async ({
    browser,
  }) => {
    await checkPage(browser, 'UI-08', SET_PATH, async (page) => {
      const tops = await page.evaluate(() =>
        ['secretsManifestDetails', 'versionHistoryDetails', 'editorDetails'].map(
          (id) => document.getElementById(id)?.getBoundingClientRect().top ?? -1,
        ),
      );
      expect(tops[0] >= 0 && tops[0] < tops[1] && tops[1] < tops[2], `section order by top ${tops}`).toBe(true);
      const wrap = await computed(page.locator('#versionHistoryTableWrap'), ['max-height', 'overflow-y']);
      expect(wrap['overflow-y'], 'version history wrap scrolls').toBe('auto');
      expect(wrap['max-height'], 'version history wrap is capped in px').toMatch(/^\d+(\.\d+)?px$/);
    });
  });

  test('UI-13 @current the save button shows a pointer cursor and scroll-table headers are sticky', async ({ browser }) => {
    await checkPage(browser, 'UI-13', SET_PATH, async (page) => {
      expect((await computed(page.locator('#saveBtn'), ['cursor'])).cursor, 'save button cursor').toBe('pointer');
      expect(
        (await computed(page.locator('.ctsync-scroll-table thead th').first(), ['position'])).position,
        'scroll-table header position',
      ).toBe('sticky');
    });
  });

  test('BUG-16 @current the scroll frame carries the border and radius, and the table does not', async ({ browser }) => {
    await checkPage(browser, 'BUG-16', SET_PATH, async (page) => {
      const wrap = await computed(page.locator('#versionHistoryTableWrap'), ['border-top-width', 'border-top-left-radius', 'overflow-y']);
      expect(wrap['border-top-width'], 'wrap owns the border').not.toBe('0px');
      expect(wrap['border-top-left-radius'], 'wrap owns the radius').not.toBe('0px');
      expect(wrap['overflow-y'], 'wrap owns the scroll').toBe('auto');
      const table = await computed(page.locator('#versionHistoryTableWrap table').first(), ['border-top-left-radius']);
      expect(table['border-top-left-radius'], 'table strips its own radius').toBe('0px');
    });
  });

  test('BUG-18 @current the version history wrap has no phantom overflow for a few rows', async ({ browser }) => {
    await checkPage(browser, 'BUG-18', SET_PATH, async (page) => {
      const overflow = await page
        .locator('#versionHistoryTableWrap')
        .evaluate((el) => el.scrollHeight - el.clientHeight);
      expect(overflow, 'no scroll range for a handful of rows').toBeLessThanOrEqual(1);
    });
  });

  test('UI-24 @current the editor title and its button share one flex row', async ({ browser }) => {
    await checkPage(browser, 'UI-24', SET_PATH, async (page) => {
      const row = page.locator('#editorDetails .ctsync-section-title-row').first();
      expect((await computed(row, ['display'])).display, 'title row is flex').toBe('flex');
      const centres = await row.evaluate((el) =>
        [...el.children].map((k) => {
          const box = k.getBoundingClientRect();
          return box.top + box.height / 2;
        }),
      );
      expect(centres.length, 'title and button are both in the row').toBeGreaterThanOrEqual(2);
      expect(Math.max(...centres) - Math.min(...centres), `children vertical centres ${centres}`).toBeLessThanOrEqual(2);
    });
  });

  test('UI-30 @current the Monaco editor background matches the page background lightness', async ({ browser }) => {
    await checkPage(browser, 'UI-30', SET_PATH, async (page) => {
      const pageDark = await page.evaluate(function () {
        let node: Element | null = document.body;
        while (node) {
          const parts = getComputedStyle(node).backgroundColor.match(/[\d.]+/g);
          if (parts && parts.length >= 3 && (parts.length < 4 || Number(parts[3]) > 0)) {
            const [r, g, b] = parts.map(Number);
            return (0.2126 * r + 0.7152 * g + 0.0722 * b) / 255 < 0.5;
          }
          node = node.parentElement;
        }
        return null;
      });
      const editorDark = await page.locator('#monacoEditor .monaco-editor').first().evaluate(function (el) {
        let node: Element | null = el;
        while (node) {
          const parts = getComputedStyle(node).backgroundColor.match(/[\d.]+/g);
          if (parts && parts.length >= 3 && (parts.length < 4 || Number(parts[3]) > 0)) {
            const [r, g, b] = parts.map(Number);
            return (0.2126 * r + 0.7152 * g + 0.0722 * b) / 255 < 0.5;
          }
          node = node.parentElement;
        }
        return null;
      });
      expect(editorDark, 'editor background resolved').not.toBeNull();
      expect(editorDark, 'editor theme follows the page (dark or light)').toBe(pageDark);
    });
  });

  test('BUG-29 @current the save-blocked notice is fully inside the viewport and not clipped', async ({ browser }) => {
    await checkPage(browser, 'BUG-29', SET_PATH, async (page) => {
      await setEditorValue(page, '{"broken":');
      await page.locator('#saveBtn').click();
      const notice = page.getByText(/Save blocked/).first();
      await expect(notice, 'save-blocked notice is shown').toBeVisible();
      const box = await rowOf(notice);
      const viewport = page.viewportSize();
      expect(box.right, 'notice right edge inside the viewport').toBeLessThanOrEqual(viewport?.width ?? 1280);
      const clipped = await notice.evaluate((el) => el.scrollWidth > el.clientWidth);
      expect(clipped, 'notice text is not clipped').toBe(false);
    });
  });
});

// The env page was removed with ConfigSetRole.ENV (2026-09-14); its URL now returns 404. UI-05 targets it and stays
// skipped as superseded. BUG-14 and BUG-22 moved to the job Config Chains page (merge block in
// lib/jobconfigchain/editorBlock.jelly) and run there. BUG-05 targets the common page and runs.
test.describe('env page', () => {
  test('BUG-05 @current the common Config Set page shows the Jobs that use this Config Set section', async ({ browser }) => {
    await checkPage(browser, 'BUG-05', SET_PATH, async (page) => {
      await expect(page.locator('#usedByDetails'), 'used-by section renders').toBeVisible();
      const listOrNone = page.locator('#usedByList, #usedByNone').first();
      await expect(listOrNone, 'used-by list or the empty notice is shown').toBeVisible();
    });
  });

  test.skip('UI-05 @current the env page shows the three-panel merge workspace and a common-version dropdown', async ({ browser }) => {
    await checkPage(browser, 'UI-05', ENV_PATH, async (page) => {
      await expect(page.locator('.ctsync-merge-top').first(), 'merge workspace renders').toBeVisible();
      await expect(page.locator('select').first(), 'common-version dropdown exists').toBeVisible();
    });
  });

  test('BUG-14 @current the compare banner sits outside the merge grid and the two pane headers align', async ({ browser }) => {
    await checkPage(browser, 'BUG-14', JOB_PATH, async (page) => {
      expect(await page.locator('.ctsync-merge-top #compareBanner').count(), 'banner is outside the merge grid').toBe(0);
      const heads = await page.locator('.ctsync-merge-top h3').evaluateAll((els) => els.slice(0, 2).map((e) => e.getBoundingClientRect().top));
      expect(heads.length, 'two pane headers').toBe(2);
      expect(Math.abs(heads[0] - heads[1]), `header tops ${heads}`).toBeLessThanOrEqual(2);
    });
  });

  test('BUG-22 @current the merged bases editor is 380px high', async ({ browser }) => {
    await checkPage(browser, 'BUG-22', JOB_PATH, async (page) => {
      expect((await computed(page.locator('#mergedBasesEditor'), ['height'])).height, 'merged bases height').toBe('380px');
    });
  });
});

test.describe('job page', () => {
  test('BUG-15 @current the base chain row toggle is a 26px filled circle at rest', async ({ browser }) => {
    await checkPage(browser, 'BUG-15', JOB_PATH, async (page) => {
      const toggle = page.locator('.ctsync-basechain-row-toggle').first();
      const box = await rowOf(toggle);
      expect(box.width, 'toggle width').toBe(26);
      expect(box.height, 'toggle height').toBe(26);
      const bg = (await computed(toggle, ['background-color']))['background-color'];
      expect(['transparent', 'rgba(0, 0, 0, 0)'], 'toggle has a visible background at rest').not.toContain(bg);
    });
  });

  test('UI-19 @current dragging a base chain row by its grip changes the row order', async ({ browser }) => {
    await checkPage(browser, 'UI-19', JOB_PATH, async (page) => {
      // The grip is the only drag source: press on the grip of the second row, move onto the first row, release.
      const grips = page.locator('.ctsync-basechain-drag-handle');
      expect(await grips.count(), 'two base chain rows are needed to drag').toBeGreaterThanOrEqual(2);
      const rows = page.locator('tr', { has: page.locator('.ctsync-basechain-row-toggle') });
      // Each row is keyed by its project select's selected value; the select's text lists every option.
      const rowKeys = async (): Promise<string[]> => {
        const keys: string[] = [];
        const count = await rows.count();
        for (let i = 0; i < count; i++) {
          keys.push(await rows.nth(i).locator('select').first().inputValue());
        }
        return keys;
      };
      const before = await rowKeys();
      // The mouse API takes viewport coordinates and does not scroll. At load the rows sit below the 800px
      // viewport, so a press there lands on nothing and the grip never arms: centre the target row first.
      await rows.nth(0).evaluate((row) => row.scrollIntoView({ block: 'center' }));
      const source = await rowOf(grips.nth(1));
      const target = await rowOf(rows.nth(0));
      await page.mouse.move(source.left + source.width / 2, source.centre);
      await page.mouse.down();
      await page.mouse.move(target.left + target.width / 2, target.centre, { steps: 10 });
      await page.mouse.up();
      expect(await rowKeys(), 'row order after the drag').not.toEqual(before);
    });
  });

  test('BUG-17 @current the base chain table is capped and scrolls', async ({ browser }) => {
    await checkPage(browser, 'BUG-17', JOB_PATH, async (page) => {
      const wrap = page.locator('.ctsync-scroll-table', { has: page.locator('.ctsync-basechain-row-toggle') }).first();
      const style = await computed(wrap, ['max-height', 'overflow-y']);
      expect(style['max-height'], 'base chain table has a height cap').not.toBe('none');
      expect(style['overflow-y'], 'base chain table scrolls').toBe('auto');
    });
  });

  test('UI-22 @current the open-in-new-tab link is a round icon button, not a bare arrow glyph', async ({ browser }) => {
    await checkPage(browser, 'UI-22', JOB_PATH, async (page) => {
      const link = page.locator('.ctsync-basechain-open-link').first();
      expect(await link.locator('svg').count(), 'icon is an svg').toBeGreaterThanOrEqual(1);
      expect(await link.evaluate((el) => el.textContent ?? ''), 'no bare arrow glyph').not.toContain('↗');
      expect((await computed(link, ['border-top-left-radius'])
        )['border-top-left-radius'], 'round corners').not.toBe('0px');
    });
  });

  test('BUG-20 @current the base chain table takes at least 95 percent of its container width', async ({ browser }) => {
    await checkPage(browser, 'BUG-20', JOB_PATH, async (page) => {
      const ratio = await page
        .locator('.ctsync-scroll-table', { has: page.locator('.ctsync-basechain-row-toggle') })
        .first()
        .evaluate((el) => el.getBoundingClientRect().width / (el.parentElement?.getBoundingClientRect().width || 1));
      expect(ratio, 'width ratio to container').toBeGreaterThanOrEqual(0.95);
    });
  });

  test('BUG-21 @current the open link sits on the select row and has a visible resting border', async ({ browser }) => {
    await checkPage(browser, 'BUG-21', JOB_PATH, async (page) => {
      const row = page.locator('tr', { has: page.locator('.ctsync-basechain-open-link') }).first();
      const select = await rowOf(row.locator('select').first());
      const link = await rowOf(row.locator('.ctsync-basechain-open-link').first());
      expect(Math.abs(select.centre - link.centre), 'link on the same row as the select (vertical centre)').toBeLessThanOrEqual(2);
      const border = (await computed(row.locator('.ctsync-basechain-open-link').first(), ['border-top-style']))['border-top-style'];
      expect(border, 'resting border is visible').not.toBe('none');
    });
  });
});

test.describe('root list and Jenkins shell', () => {
  test('UI-18 @current the four demo areas are seeded: jobs exist and the Config Sets are listed', async ({ browser }) => {
    await checkPage(browser, 'UI-18', ROOT_PATH, async (page) => {
      const response = await page.request.get('/api/json?tree=jobs[name]');
      const names = ((await response.json()) as { jobs: Array<{ name: string }> }).jobs.map((j) => j.name);
      for (const demo of DEMO_JOBS) {
        expect(names, `demo job ${demo} is seeded`).toContain(demo);
      }
      await expect(page.locator('a[href$="/test-app-xml/"]').first(), 'test-app-xml Config Set listed').toBeVisible();
      await expect(page.locator('a[href$="/test-app-yaml/"]').first(), 'test-app-yaml Config Set listed').toBeVisible();
    });
  });

  test('BUG-25 @current the plugin declares ionicons-api so the layers icon resolves', async ({ browser }) => {
    await checkPage(browser, 'BUG-25', ROOT_PATH, async (page) => {
      // depth=2 expands plugins[].dependencies[] so that each entry carries its shortName (run j-20261203011735-e922
      // read 8 undefined names at depth=1). The live shape is not re-verified here: no job was started.
      const response = await page.request.get('/pluginManager/api/json?depth=2');
      const plugins = ((await response.json()) as {
        plugins: Array<{ shortName: string; dependencies: Array<{ shortName: string }> }>;
      }).plugins;
      const plugin = plugins.find((p) => p.shortName === 'job-config-chain');
      expect(plugin, 'job-config-chain is installed').toBeDefined();
      expect(
        plugin?.dependencies.map((d) => d.shortName),
        'plugin dependencies include ionicons-api',
      ).toContain('ionicons-api');
    });
  });
});
