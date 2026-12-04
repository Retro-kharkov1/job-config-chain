import type { Locator, Page } from '@playwright/test';

export interface SaveResult {
  ok?: boolean;
  error?: string;
}

export interface DiffState {
  original: string;
  modified: string;
  modifiedReadOnly: boolean;
  lineChanges: number;
  markedLines: number;
}

// Page object of the common Config Set page (/configChains/<key>/). Selectors are the element ids of
// CommonConfigSetPage/index.jelly and lib/jobconfigchain/editorBlock.jelly.
export class ConfigSetPage {
  readonly page: Page;
  readonly noteField: Locator;
  readonly saveBtn: Locator;
  readonly saveActivateBtn: Locator;
  readonly compareBanner: Locator;
  readonly compareBannerText: Locator;
  readonly backToEditingBtn: Locator;
  readonly loadComparedBtn: Locator;
  readonly modeEditBtn: Locator;
  readonly notExistYetBanner: Locator;
  readonly historyRows: Locator;

  constructor(page: Page) {
    this.page = page;
    this.noteField = page.locator('#noteField');
    this.saveBtn = page.locator('#saveBtn');
    this.saveActivateBtn = page.locator('#saveActivateBtn');
    this.compareBanner = page.locator('#compareBanner');
    this.compareBannerText = page.locator('#compareBannerText');
    this.backToEditingBtn = page.locator('#backToEditingBtn');
    this.loadComparedBtn = page.locator('#loadComparedBtn');
    this.modeEditBtn = page.locator('#modeEditBtn');
    this.notExistYetBanner = page.locator('#notExistYetBanner');
    this.historyRows = page.locator('[id^="historyRow-"]');
  }

  async goto(key: string, contentType?: 'JSON' | 'XML' | 'YAML'): Promise<void> {
    const query = contentType ? `?contentType=${contentType}` : '';
    await this.page.goto(`/configChains/${key}/${query}`);
    await this.waitForEditor();
  }

  row(version: number): Locator {
    return this.page.locator(`#historyRow-${version}`);
  }

  versionCell(version: number): Locator {
    return this.row(version).locator('td').first();
  }

  activeCell(version: number): Locator {
    return this.row(version).locator('td:nth-child(5)');
  }

  activateButton(version: number): Locator {
    return this.row(version).locator('.ctsync-activate-btn');
  }

  // Both the server-rendered rows and the rows the page rebuilds after a save mark the active version's button with
  // data-always-disabled, so it is the one hook that works for both.
  async activeVersions(): Promise<number[]> {
    return this.page.$$eval('[id^="historyRow-"]', (rows) =>
      rows
        .filter((row) => row.querySelector('.ctsync-activate-btn[data-always-disabled="true"]'))
        .map((row) => Number(row.id.replace('historyRow-', ''))),
    );
  }

  async waitForEditor(): Promise<void> {
    await this.page.waitForFunction(() =>
      ((window as any).monaco?.editor.getEditors() ?? []).some(
        (e: { getContainerDomNode(): HTMLElement }) => e.getContainerDomNode().id === 'monacoEditor',
      ),
    );
  }

  // The editor auto-indents typed keystrokes, so content goes in through the Monaco model API.
  async setDraft(text: string): Promise<void> {
    await this.waitForEditor();
    await this.page.evaluate((value) => {
      const editors = (window as any).monaco.editor.getEditors() as Array<{
        getContainerDomNode(): HTMLElement;
        getModel(): { setValue(v: string): void } | null;
      }>;
      editors.find((e) => e.getContainerDomNode().id === 'monacoEditor')?.getModel()?.setValue(value);
    }, text);
  }

  async draft(): Promise<string> {
    await this.waitForEditor();
    return this.page.evaluate(() => {
      const editors = (window as any).monaco.editor.getEditors() as Array<{
        getContainerDomNode(): HTMLElement;
        getValue(): string;
      }>;
      return editors.find((e) => e.getContainerDomNode().id === 'monacoEditor')?.getValue() ?? '';
    });
  }

  async save(note: string, mode: 'save' | 'saveActivate'): Promise<SaveResult> {
    await this.noteField.fill(note);
    const response = this.page.waitForResponse((r) => r.request().method() === 'POST' && r.url().endsWith('/save'));
    await (mode === 'save' ? this.saveBtn : this.saveActivateBtn).click();
    return (await (await response).json()) as SaveResult;
  }

  // State of the compare diff editor; null while the page is not in compare mode.
  async diffState(): Promise<DiffState | null> {
    return this.page.evaluate(() => {
      const monaco = (window as any).monaco;
      const diff = monaco.editor.getDiffEditors?.()[0];
      if (!diff) return null;
      return {
        original: diff.getOriginalEditor().getValue() as string,
        modified: diff.getModifiedEditor().getValue() as string,
        modifiedReadOnly: diff.getModifiedEditor().getOption(monaco.editor.EditorOption.readOnly) as boolean,
        lineChanges: (diff.getLineChanges()?.length ?? 0) as number,
        markedLines: document.querySelectorAll(
          '#monacoEditor .line-insert, #monacoEditor .line-delete, #monacoEditor .char-insert, #monacoEditor .char-delete',
        ).length,
      };
    });
  }
}
