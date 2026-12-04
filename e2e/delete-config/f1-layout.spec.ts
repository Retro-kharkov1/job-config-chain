import { test, expect, type Page } from '@playwright/test';
import { COLD_START_TIMEOUT_MS, DEMO_JOB, JOB_PATH, ROOT_PATH, jsonContent, seedConfigSet, uniqueKey } from './f1-fixtures';
import { withGuardedPage } from './guarded-page';

// F1d (UI-50): the common page layout of every plugin page matches the Jenkins common page. The plugin pages are the
// three jelly pages under src/main/resources/io/jenkins/plugins/jobconfigchain/ui/: the Config Chains list
// (ConfigTemplatesRootAction), the Config Set page (CommonConfigSetPage) and the job page (ConfigTemplatesJobAction).
// Each is compared with a Jenkins core page at the same viewport: Manage Jenkins for the two Manage Jenkins sub-pages,
// the job's own page for the job page. The criteria are the chrome the common page supplies: header, breadcrumb bar,
// main panel, footer, the title suffix, the app-bar title typography, the body typography, no sideways overflow, and
// for the job page the side panel position.
// ASSUMPTION (not verified before the first run): /manage/ and /job/<job>/ carry the chrome and an app-bar title.

const SET_KEY = uniqueKey('f1-layout');
const MANAGE_PATH = '/manage/';
const JOB_CORE_PATH = `/job/${DEMO_JOB}/`;
const TOLERANCE_PX = 1;

interface Box {
  x: number;
  y: number;
  w: number;
  h: number;
}

interface Chrome {
  header: Box | null;
  breadcrumb: Box | null;
  main: Box | null;
  sidePanel: Box | null;
  footerPresent: boolean;
  title: string;
  appBarTitleCount: number;
  appBarTitleFont: { size: string; weight: string } | null;
  body: { fontFamily: string; fontSize: string; color: string; background: string };
  overflowX: number;
}

async function chromeOf(page: Page): Promise<Chrome> {
  return page.evaluate(() => {
    const box = (selector: string) => {
      const el = document.querySelector(selector);
      if (!el) return null;
      const r = el.getBoundingClientRect();
      return { x: r.x, y: r.y, w: r.width, h: r.height };
    };
    const titles = document.querySelectorAll('#main-panel .jenkins-app-bar h1');
    const bodyStyle = getComputedStyle(document.body);
    const titleStyle = titles.length > 0 ? getComputedStyle(titles[0]) : null;
    return {
      header: box('#page-header'),
      breadcrumb: box('#breadcrumbBar'),
      main: box('#main-panel'),
      sidePanel: box('#side-panel'),
      footerPresent: document.querySelector('.page-footer, footer') !== null,
      title: document.title,
      appBarTitleCount: titles.length,
      appBarTitleFont: titleStyle ? { size: titleStyle.fontSize, weight: titleStyle.fontWeight } : null,
      body: {
        fontFamily: bodyStyle.fontFamily,
        fontSize: bodyStyle.fontSize,
        color: bodyStyle.color,
        background: bodyStyle.backgroundColor,
      },
      overflowX: document.documentElement.scrollWidth - document.documentElement.clientWidth,
    };
  });
}

function expectSameBox(actual: Box | null, reference: Box | null, name: string, axes: Array<keyof Box>): void {
  expect(reference, `reference page has ${name}`).not.toBeNull();
  expect(actual, `plugin page has ${name}`).not.toBeNull();
  for (const axis of axes) {
    expect(Math.abs(actual![axis] - reference![axis]), `${name} ${axis}: plugin ${actual![axis]}, Jenkins ${reference![axis]}`).toBeLessThanOrEqual(
      TOLERANCE_PX,
    );
  }
}

async function expectMatchesCommonPage(page: Page, pluginPath: string, referencePath: string, withSidePanel: boolean): Promise<void> {
  await page.goto(pluginPath);
  await page.locator('#main-panel').waitFor();
  const plugin = await chromeOf(page);

  const referencePage = await page.context().newPage();
  let reference: Chrome;
  try {
    await referencePage.goto(referencePath);
    await referencePage.locator('#main-panel').waitFor();
    reference = await chromeOf(referencePage);
  } finally {
    await referencePage.close();
  }

  expectSameBox(plugin.header, reference.header, 'page header', ['x', 'y', 'h']);
  expectSameBox(plugin.breadcrumb, reference.breadcrumb, 'breadcrumb bar', ['x', 'y', 'h']);
  expect(plugin.footerPresent, 'footer is present').toBe(true);
  expect(plugin.title, 'title carries the Jenkins suffix').toMatch(/\[Jenkins\]\s*$/);
  expect(plugin.appBarTitleCount, 'exactly one app-bar title in the main panel').toBe(1);
  expect(reference.appBarTitleFont, 'reference page has an app-bar title').not.toBeNull();
  expect(plugin.appBarTitleFont, 'app-bar title typography equals the Jenkins one').toEqual(reference.appBarTitleFont);
  expect(plugin.body, 'body typography and colours equal the Jenkins ones').toEqual(reference.body);
  expect(plugin.overflowX, 'no sideways page overflow').toBeLessThanOrEqual(0);
  if (withSidePanel) {
    expectSameBox(plugin.sidePanel, reference.sidePanel, 'side panel', ['x', 'y', 'w']);
    expectSameBox(plugin.main, reference.main, 'main panel', ['x', 'y']);
  }
}

test.describe('F1d common page layout on every plugin page', () => {
  test.beforeAll(async ({ browser }) => {
    test.setTimeout(COLD_START_TIMEOUT_MS);
    await seedConfigSet(browser, SET_KEY, [{ content: jsonContent('layout'), activate: true }]);
  });

  test('UI-50 @current the Config Chains list matches the Jenkins common page', async ({ browser }) => {
    await withGuardedPage(browser, 'F1d-1-root-list', (page) => expectMatchesCommonPage(page, ROOT_PATH, MANAGE_PATH, false));
  });

  test('UI-50 @current the Config Set page matches the Jenkins common page', async ({ browser }) => {
    await withGuardedPage(browser, 'F1d-2-config-set', (page) =>
      expectMatchesCommonPage(page, `${ROOT_PATH}${SET_KEY}/`, MANAGE_PATH, false),
    );
  });

  test('UI-50 @current the job Config Chains page matches the Jenkins job page layout', async ({ browser }) => {
    await withGuardedPage(browser, 'F1d-3-job-page', (page) => expectMatchesCommonPage(page, JOB_PATH, JOB_CORE_PATH, true));
  });
});
