import { test, expect, type Page } from '@playwright/test';
import { ConfigSetPage } from './config-set-page';
import { COLD_START_TIMEOUT_MS, JOB_PATH, jsonContent, seedConfigSet, uniqueKey } from './f1-fixtures';
import { withGuardedPage } from './guarded-page';

// F1f (UI-52): the Monaco editor theme follows the Jenkins light and dark themes, in both directions.
// The test stack installs no Jenkins theme plugin (docker/test-jenkins/plugins.txt), so the themes are emulated the way a
// theme plugin applies them: the Jenkins colour variables (--background, --input-color, --text-color) and the page
// background change under a data-theme attribute on <html>. The plugin reads the page's own colours and watches class,
// style and data-theme changes on <html> and <body>. A real theme plugin run is a separate check, not covered here.
// Expected: the editor background equals the page's --input-color in each theme, so the editor is dark in the dark
// theme and light in the light theme, switching live and at load.

type Mode = 'light' | 'dark';

const PALETTE: Record<Mode, { background: string; input: string; text: string }> = {
  light: { background: '#ffffff', input: '#f3f3f6', text: '#1b1b1b' },
  dark: { background: '#16161a', input: '#26262c', text: '#ececf1' },
};

const SET_KEY = uniqueKey('f1-theme');

function themeCss(mode: Mode): string {
  const p = PALETTE[mode];
  return (
    `html[data-theme="${mode}"]{--background:${p.background};--input-color:${p.input};--text-color:${p.text};` +
    `--card-border-color:#808080;color-scheme:${mode}}` +
    `html[data-theme="${mode}"] body{background-color:${p.background}}`
  );
}

async function switchTheme(page: Page, mode: Mode): Promise<void> {
  await page.evaluate(
    ({ css, name }) => {
      let style = document.getElementById('f1-theme-style');
      if (!style) {
        style = document.createElement('style');
        style.id = 'f1-theme-style';
        document.head.appendChild(style);
      }
      style.textContent = css;
      document.documentElement.setAttribute('data-theme', name);
    },
    { css: themeCss(mode), name: mode },
  );
}

async function startInTheme(page: Page, mode: Mode): Promise<void> {
  await page.addInitScript(
    ({ css, name }) => {
      // An init script runs before the document element exists, so the theme is applied the moment it appears,
      // which is what a theme plugin's head stylesheet achieves before any plugin script reads the page colours.
      const apply = () => {
        document.documentElement.setAttribute('data-theme', name);
        const style = document.createElement('style');
        style.id = 'f1-theme-style';
        style.textContent = css;
        document.documentElement.appendChild(style);
      };
      if (document.documentElement) {
        apply();
        return;
      }
      const observer = new MutationObserver(() => {
        if (!document.documentElement) return;
        observer.disconnect();
        apply();
      });
      observer.observe(document, { childList: true });
    },
    { css: themeCss(mode), name: mode },
  );
}

async function pageInputColor(page: Page): Promise<string> {
  return page.evaluate(() => {
    const probe = document.createElement('div');
    probe.style.backgroundColor = 'var(--input-color)';
    document.body.appendChild(probe);
    const color = getComputedStyle(probe).backgroundColor;
    probe.remove();
    return color;
  });
}

async function editorBackgrounds(page: Page, containers: string): Promise<string[]> {
  return page.evaluate(
    (selector) =>
      [...document.querySelectorAll(`${selector} .monaco-editor-background`)].map((el) => getComputedStyle(el).backgroundColor),
    containers,
  );
}

function luminance(rgb: string): number {
  const [r, g, b] = (rgb.match(/[\d.]+/g) ?? ['0', '0', '0']).map(Number);
  return (0.2126 * r + 0.7152 * g + 0.0722 * b) / 255;
}

async function expectEditorsFollow(page: Page, containers: string, mode: Mode): Promise<void> {
  await expect
    .poll(
      async () => {
        const expected = await pageInputColor(page);
        const backgrounds = await editorBackgrounds(page, containers);
        return backgrounds.length > 0 && backgrounds.every((bg) => bg === expected);
      },
      { message: `every editor background equals the ${mode} theme input colour` },
    )
    .toBe(true);
  const [first] = await editorBackgrounds(page, containers);
  expect(luminance(first) < 0.5, `editor is ${mode}: ${first}`).toBe(mode === 'dark');
}

test.describe('F1f Monaco theme follows Jenkins light and dark', () => {
  test.beforeAll(async ({ browser }) => {
    test.setTimeout(COLD_START_TIMEOUT_MS);
    await seedConfigSet(browser, SET_KEY, [{ content: jsonContent('theme'), activate: true }]);
  });

  test.beforeEach(() => {
    test.setTimeout(COLD_START_TIMEOUT_MS);
  });

  test('UI-52 @current light to dark and back to light, switched live on the Config Set page', async ({ browser }) => {
    await withGuardedPage(browser, 'F1f-1-live-switch', async (page) => {
      const set = new ConfigSetPage(page);
      await set.goto(SET_KEY);
      await switchTheme(page, 'light');
      await expectEditorsFollow(page, '#monacoEditor', 'light');
      await page.screenshot({ path: '/evidence/F1f-1-light.png' });
      await switchTheme(page, 'dark');
      await expectEditorsFollow(page, '#monacoEditor', 'dark');
      await page.screenshot({ path: '/evidence/F1f-1-dark.png' });
      await switchTheme(page, 'light');
      await expectEditorsFollow(page, '#monacoEditor', 'light');
    });
  });

  test('UI-52 @current a page that loads dark starts with a dark editor and switches to light and back', async ({ browser }) => {
    await withGuardedPage(browser, 'F1f-2-dark-at-load', async (page) => {
      await startInTheme(page, 'dark');
      const set = new ConfigSetPage(page);
      await set.goto(SET_KEY);
      await expectEditorsFollow(page, '#monacoEditor', 'dark');
      await switchTheme(page, 'light');
      await expectEditorsFollow(page, '#monacoEditor', 'light');
      await switchTheme(page, 'dark');
      await expectEditorsFollow(page, '#monacoEditor', 'dark');
    });
  });

  test('UI-52 @current the compare diff editor follows the theme', async ({ browser }) => {
    await withGuardedPage(browser, 'F1f-3-diff-editor', async (page) => {
      const set = new ConfigSetPage(page);
      await set.goto(SET_KEY);
      await switchTheme(page, 'dark');
      await expectEditorsFollow(page, '#monacoEditor', 'dark');
      await set.versionCell(1).click();
      await expect(set.compareBanner).toBeVisible();
      await expectEditorsFollow(page, '#monacoEditor', 'dark');
      await switchTheme(page, 'light');
      await expectEditorsFollow(page, '#monacoEditor', 'light');
    });
  });

  test('UI-52 @current the three editors of the job page follow the theme in both directions', async ({ browser }) => {
    await withGuardedPage(browser, 'F1f-4-job-page', async (page) => {
      await page.goto(JOB_PATH);
      const editors = '#mergedBasesEditor, #overrideEditor, #mergedEditor';
      await expect(page.locator('#mergedEditor .monaco-editor-background').first()).toBeAttached({ timeout: 60_000 });
      await switchTheme(page, 'dark');
      await expectEditorsFollow(page, '#mergedBasesEditor', 'dark');
      await expectEditorsFollow(page, '#overrideEditor', 'dark');
      await expectEditorsFollow(page, '#mergedEditor', 'dark');
      await switchTheme(page, 'light');
      await expectEditorsFollow(page, '#mergedBasesEditor', 'light');
      await expectEditorsFollow(page, '#overrideEditor', 'light');
      await expectEditorsFollow(page, '#mergedEditor', 'light');
      expect(await page.locator(editors).count(), 'the three editor frames exist').toBe(3);
    });
  });
});
