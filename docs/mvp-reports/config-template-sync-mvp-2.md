# config-template-sync MVP 2 report

| Field | Value |
|---|---|
| product | config-template-sync |
| mvp | MVP 2 |
| status | complete |
| merge_sha | 161eb053ca193840ba0b3941e86e60ed280e3919 |
| merge_date | 2026-12-04 |
| delivered | 7 |
| deferred | 0 |

## Delivered

| Title | Commit sha | Repository and branch |
|---|---|---|
| Restore and Purge buttons per row on the root list, and the deleted-set banner, with stable element ids for the browser checks | c180837 (browser checks: bf5866d) | config-template-sync, dev |
| Schema-version framework for stored configuration sets: records carry a format version; older records are upgraded on load without being rewritten; records written by a newer plugin version are refused with a clear message and shown on the root list as unloadable rows with the found and the supported version; deployment bindings are preserved byte for byte | 5c4f59b | config-template-sync, dev |
| The common configuration page no longer shows the shared editor block twice | 0e8744c | config-template-sync, dev |
| Run output is kept out of version control | 8ea14b9 | config-template-sync, dev |
| The browser test build is kept in the repository instead of a temporary folder | 3aac60f | config-template-sync, dev |
| The secrets manifest button padding check is meaningful: it compares against the standard Jenkins button | d3c3ee8 (test commits: b7fe81f, 3e11283) | config-template-sync, dev |
| Repository settings record the development branch as dev (no code change in this repository) | none: no commit in this repository | config-template-sync, dev |

## Owner section (Russian)

stand: up 161eb05

Стенд: http://localhost:28080 (Jenkins) — обновляется на месте после слияния, с установленным плагином. Вход не нужен: экрана входа на стенде нет.
Список наборов (корневой список): http://localhost:28080/manage/configTemplates/
Тестовые логины не заведены; пароли не используются, хранилище паролей не применяется.

### Кнопки «Восстановить» и «Удалить окончательно» в списке

- **What appeared:** в корневом списке наборов у каждой удалённой строки есть свои кнопки Restore и Purge; над списком показывается баннер, что есть удалённые наборы.
- **Where to look:** http://localhost:28080/manage/configTemplates/ — корневой список. Пошаговое руководство: docs/user-guide/delete-restore-purge.md.
- **Test accounts:** нет, вход не нужен; хранилище паролей: не применяется.
- **How to check:** 1. Удалите набор, которым можно пожертвовать. 2. Вернитесь в корневой список: найдите баннер и строку удалённого набора. 3. Нажмите Restore в строке и проверьте, что набор вернулся со всеми версиями. 4. Удалите его снова и нажмите Purge в строке, подтвердите. 5. Создайте набор с тем же именем.
- **Expected result:** баннер виден, пока есть удалённые наборы, и исчезает, когда их нет; кнопки стоят в строке нужного набора; в подтверждении Purge стоит имя набора; после окончательного удаления имя свободно. Ошибка: кнопки нет в строке, действие применилось к другому набору или баннер остался без удалённых наборов.

### Записи, сохранённые более новой версией плагина

- **What appeared:** сохранённые наборы теперь несут номер версии формата. Более старые записи читаются и обновляются при загрузке, не перезаписываясь на диске. Запись, сохранённая более новой версией плагина, не загружается: в корневом списке она показана отдельной строкой «не загружается» с найденной и поддерживаемой версией формата, и выдаётся понятное сообщение. Привязки развёртывания сохраняются побайтово.
- **Where to look:** http://localhost:28080/manage/configTemplates/ — корневой список.
- **Test accounts:** нет, вход не нужен; хранилище паролей: не применяется.
- **How to check:** 1. Откройте корневой список. 2. Убедитесь, что все обычные наборы открываются и работают как раньше, в том числе старые. 3. Найдите строку «не загружается» (она есть, если на стенде лежит запись более новой версии: на обновлённом стенде такая запись не создавалась, поэтому строку можно увидеть только после добавления такой записи). 4. Прочитайте найденную и поддерживаемую версии и сообщение. 5. Откройте обычный набор и проверьте, что строка с проблемной записью не мешает работе списка.
- **Expected result:** проблемная запись не ломает список и не скрывается: видны её строка, найденная и поддерживаемая версии; остальные наборы доступны. Ошибка: список не открывается из-за одной записи, запись молча пропадает или сообщение не называет версии.

### Страница общей конфигурации без дубля блока редактора

- **What appeared:** на странице общей конфигурации общий блок редактора показывается один раз.
- **Where to look:** общий набор из http://localhost:28080/manage/configTemplates/.
- **Test accounts:** нет, вход не нужен; хранилище паролей: не применяется.
- **How to check:** 1. Откройте общий набор. 2. Пролистайте страницу и посчитайте блоки редактора.
- **Expected result:** один блок редактора на странице. Ошибка: блок показан второй раз.

### Внутренние изменения

Для следующих изменений на стенде смотреть нечего; см. строки в таблице Delivered: хранение результатов прогонов вне системы контроля версий, хранение сборки для браузерных проверок в репозитории, осмысленная проверка отступов кнопки манифеста секретов, настройки репозитория (ветка dev). Их проверка описана в разделе Close-window results.

## What moved and why

| Title | Moved to | Reason | Sha or date that allowed the move |
|---|---|---|---|
| The remove button in the secrets manifest table has padding 8px 12px, while the standard Jenkins button has 8px 16px | the first phase of the next MVP (MVP 3) | found in the close window; visual only, no business process is affected, not a blocker | 2026-12-03 |
| Owner stand ports bound to the local address only | the first phase of the next MVP (MVP 3) | follow-up, not a blocker | 2026-12-03 |

## Close-window results

Results of 2026-12-03.

- Configuration pages test class: 54 of 54 green, in two runs (18 and 36).
- Job action test class: 50 of 50 green, in two halves of 25.
- Configuration set lifecycle test class: 23 of 23 green.
- Schema-version and deployment-binding test classes: all green.
- Static analysis: 0 findings.
- Browser run on the live pages:

| Part | Scope | Result |
|---|---|---|
| a | delete, restore and purge of a configuration set | 1 of 1 passed |
| b | common configuration page | 10 of 11; the one failure is the padding deviation described below |
| c | environment, job and root list pages | 11 passed, 1 skipped (the skipped check covers environment pages, which the product no longer has) |

- Part b, first run: 10 of 11. The common page padding check hit its time limit because its test data was prepared inside the test while Jenkins was still starting. Resolution: the data is now prepared once before the tests (test change only). On the rerun that check reached its assertions.
- Part b, rerun of the padding check: it failed on a real deviation. The remove button in the secrets manifest table has padding 8px 12px against 8px 16px on the standard Jenkins button. Resolution: moved to MVP 3, not a blocker, because it is visual and no business process is affected (see What moved and why). The check stays as written and will pass once the button is fixed.

## Findings for the owner's choice

Carried over from MVP 1; F2 is now passed and is not carried.

| No. | Finding, in product words | Evidence | Status | Owner's choice |
|---|---|---|---|---|
| F1 | Six checks are not yet recorded as passed: activation on the page and the difference between Save and Activate; click-to-compare and diff mode with real content; the common page layout; the text of the validation message; the Monaco theme following Jenkins light and dark modes. | MVP 1 report, browser run 2026-12-03 (22 passed, 0 failed, 1 skipped): these checks are not among the recorded passes. The MVP 2 browser run covers the common page in part b (10 of 11, the one failure being the button padding) but does not record the other checks. | awaiting owner choice | |

F2 of MVP 1 (live run of delete, restore and purge): passed. Browser run part a covered delete, restore and purge live, 1 of 1.

## Counts

| Measure | Value |
|---|---|
| items by state (open, in progress, review, done, closed) | done 7; open 0; in progress 0; review 0; closed 0 |
| deferred | 0 |
| moved, per reason | 2 (found in the close window, not a blocker: 1; follow-up, not a blocker: 1) |
| run, review and verification findings, per kind | 1 open row (checks not yet recorded as passed); 1 visual deviation moved to MVP 3; browser run part c 11 passed, 1 skipped |
