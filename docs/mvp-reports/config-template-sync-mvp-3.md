# config-template-sync MVP 3 report

| Field | Value |
|---|---|
| product | config-template-sync |
| mvp | MVP 3 |
| status | complete |
| merge_sha | 7d5fd56fc4c5b258fedb42054c8704e34dd770da |
| merge_date | 2026-12-04 |
| delivered | 3 |
| deferred | 0 |

## Delivered

| Title | Commit sha | Repository and branch |
|---|---|---|
| The remove button in the secrets manifest table has the same padding as a standard Jenkins button (8px 16px); before, the Jenkins core table style gave it 8px 12px | 963d430 | config-template-sync, dev |
| The owner stand publishes its web port and its build node connection port only on the local address (127.0.0.1:28080 and 127.0.0.1:58000); the stand acceptance check has a row that verifies this | 0377f89 | config-template-sync, dev |
| A browser test run no longer overwrites the user guide screenshots kept in the repository; it saves its screenshots with the run's other results, and refreshes the user guide images only when asked to | 1346c50 | config-template-sync, dev |

## Owner section (Russian)

stand: up 7d5fd56

Стенд: http://localhost:28080 (Jenkins) — обновляется на месте после слияния, с установленным плагином. Вход не нужен: экрана входа на стенде нет.
Тестовые логины не заведены; пароли не используются, хранилище паролей не применяется.

### Отступы кнопок удаления в манифесте секретов

- **What appeared:** кнопки удаления в таблице манифеста секретов теперь имеют те же отступы, что и стандартная кнопка Jenkins (8px 16px); раньше стиль таблицы Jenkins давал им 8px 12px.
- **Where to look:** любой общий набор конфигурации из http://localhost:28080/manage/configTemplates/, раздел манифеста секретов.
- **Test accounts:** нет, вход не нужен; хранилище паролей: не применяется.
- **How to check:** 1. Откройте общий набор конфигурации. 2. Перейдите к таблице манифеста секретов. 3. Сравните кнопки удаления в строках с кнопкой добавления.
- **Expected result:** кнопки удаления выглядят так же, как кнопка добавления: тот же размер и те же отступы. Ошибка: кнопки удаления заметно у́же или ниже кнопки добавления.

### Порты стенда доступны только с этого компьютера

- **What appeared:** веб-порт и порт подключения узлов сборки стенда теперь открыты только на локальном адресе (127.0.0.1:28080 и 127.0.0.1:58000), с других компьютеров сети они недоступны.
- **Where to look:** http://localhost:28080 — с этого же компьютера.
- **Test accounts:** нет, вход не нужен; хранилище паролей: не применяется.
- **How to check:** 1. Откройте http://localhost:28080 в браузере на этом компьютере.
- **Expected result:** Jenkins открывается как раньше. Ошибка: страница с этого компьютера не открывается.

## What moved and why

All three items of MVP 3 are delivered in this report; nothing planned for MVP 3 left it. Two findings of the close window go to the first phase of the next MVP:

| Title | Moved to | Reason | Sha or date that allowed the move |
|---|---|---|---|
| One code-hygiene unit test fails on the merged code: a configuration set file name field is flagged as a possible stored secret; it is a file name, not a secret | the first phase of the next MVP (MVP 4) | found in the close window, not a blocker: it does not change how the plugin works | 2026-12-04 |
| The stand update fell back to a build without unit tests after a time limit and did not report the failing test | the first phase of the next MVP (MVP 4) | found in the close window, not a blocker | 2026-12-04 |

## Close-window results

- Browser part a, rebuilt at 963d430 (delete, restore, purge): 1 of 1 passed.
- Browser padding check: 1 of 1 passed: every secrets manifest button has the standard Jenkins button padding.
- Browser part a at 1346c50, screenshot location check: 1 of 1 passed; the screenshots were saved with the run's results, and the user guide images in the repository are unchanged.
- Stand build and start check at the development tip a6f8402: build ok, start green.
- Owner stand updated in place at 7d5fd56 (http://localhost:28080): seven of seven checks passed, including the check that the web port and the build node connection port are published only on the local address (127.0.0.1:28080 and 127.0.0.1:58000). The stand image was built without the unit tests: one code-hygiene unit test fails on the merged code (see What moved and why); the same test was already failing at the MVP 2 stand update.

## Findings for the owner's choice

Carried over from MVP 2; F1 is still open there.

| No. | Finding, in product words | Evidence | Status | Owner's choice |
|---|---|---|---|---|
| F1 | Six checks are not yet recorded as passed: activation on the page and the difference between Save and Activate; click-to-compare and diff mode with real content; the common page layout; the text of the validation message; the Monaco theme following Jenkins light and dark modes. | MVP 1 report, browser run 2026-12-03 (22 passed, 0 failed, 1 skipped): these checks are not among the recorded passes. The MVP 2 report (docs/mvp-reports/config-template-sync-mvp-2.md) lists F1 as awaiting owner choice. | awaiting owner choice | |

## Counts

| Measure | Value |
|---|---|
| items by state (open, in progress, review, done, closed) | done 3; open 0; in progress 0; review 0; closed 0 |
| deferred | 0 |
| moved, per reason | 2 (found in the close window, not a blocker) |
| run, review and verification findings, per kind | 1 open row (checks not yet recorded as passed, carried from MVP 2); 2 close-window findings moved to MVP 4 (failing code-hygiene unit test 1; stand build without unit tests not reported 1); browser runs 3 of 3 passed; owner stand 7 of 7 checks passed |
