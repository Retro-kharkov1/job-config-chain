# config-template-sync MVP 1 report

| Field | Value |
|---|---|
| product | config-template-sync |
| mvp | MVP 1 |
| status | complete |
| merge_sha | 9a84370e91354fa3d32240b637127e56041eb8be |
| merge_date | 2026-12-03 |
| delivered | 62 |
| deferred | 0 |

## Delivered

| Title | Commit sha | Repository and branch |
|---|---|---|
| Close-window fixes and verification across the configuration pages, base chain, secrets manifest and deploy steps: page layout and scrolling, empty-state messages, base chain drag and scroll cap, compare, merged result refresh, validation messages, translations and help links | c4493a7 | config-template-sync, dev |
| Navigation to the environment configuration pages and the project overview | f737f79 | config-template-sync, dev |
| Job-level Config Templates association with a sidebar link, and form persistence on the job property | 546e76c | config-template-sync, dev |
| Automatic run identity binding for configuration pinning, on by default, replacing the manual version parameter | f57cb95 | config-template-sync, dev |
| Plugin menu icon renders correctly | 4bd310e | config-template-sync, dev |
| Purge confirmation shows the configuration set name | 33744b5 | config-template-sync, dev |
| Save-blocked notice is no longer clipped at the edge | d891a34 | config-template-sync, dev |
| Generate Template button on the configuration pages | 88c3d57 | config-template-sync, dev |
| Interface follows the Jenkins language selection | e56758c | config-template-sync, dev |
| Plugin entry moved from the top-right corner to the Manage Jenkins page | 67a7145 | config-template-sync, dev |
| Multi-base configuration chains with per-version pinning | cd440ce | config-template-sync, dev |
| Multi-format configuration content (JSON, XML, YAML), set per configuration set and inherited down the chain | 496103f | config-template-sync, dev |
| Accordion sections and scrollable tables on configuration set pages | 1f266bb | config-template-sync, dev |
| Pipeline version and base resolution controls, and the setup step | 29af99d | config-template-sync, dev |
| XML and YAML parity in the core step tests | 2539104 | config-template-sync, dev |
| Drag-and-drop reordering of base chain rows | a67dc10 | config-template-sync, dev |
| User guide for all processes, with screenshots of positive and negative cases | 9de054a | config-template-sync, dev |
| Editor block title and Generate Template button on one row | 1d2d139 | config-template-sync, dev |
| Monaco editors follow the Jenkins light and dark themes | 5560c53 | config-template-sync, dev |
| Delete, restore and permanent purge of a global configuration set | 9c8ef49 | config-template-sync, dev |
| Help pages served from plugin files, with a help file for each supported locale | 73586b5 | config-template-sync, dev |
| XML parsing hardened against external entity attacks | f8396f5 | config-template-sync, dev |
| Local test stand started under the product's own project name | c393440 | config-template-sync, dev |

## Owner section (Russian)

stand: up 9a84370

Стенд: http://localhost:28080 (Jenkins) — с установленным плагином. Вход не нужен: экрана входа на стенде нет.
Страница цепочек конфигурации: http://localhost:28080/manage/configChains/
Тестовые логины не заведены; пароли не используются, хранилище паролей не применяется.

### Наборы конфигурации и версии

- **What appeared:** общие и окружные наборы конфигурации с версиями. Каждое сохранение создаёт новую версию, активна всегда одна версия. История версий показывается в таблице с прокруткой, а пустые таблицы пишут, что данных пока нет.
- **Where to look:** http://localhost:28080/manage/configTemplates/ — список наборов; откройте общий набор.
- **Test accounts:** нет, вход не нужен; хранилище паролей: не применяется.
- **How to check:** 1. Откройте общий набор и сохраните изменение. 2. Проверьте историю версий: появилась новая строка. 3. Убедитесь, что помечена активной ровно одна версия. 4. Откройте набор без версий и проверьте сообщение в таблице версий.
- **Expected result:** каждое сохранение добавляет строку в историю; активна ровно одна версия; сообщение о пустой таблице видно там, где данных нет. Ошибка: сохранение не создаёт версию или активны две версии.

### Сравнение, активация и откат версий

- **What appeared:** сравнение двух версий нажатием на строку версии (без галочек) и активация выбранной версии. Откат — это активация более ранней версии: она снова становится действующей. Кнопка режима редактирования видна только при двух и более версиях.
- **Where to look:** общий набор → история версий и блок редактора с режимом сравнения.
- **Test accounts:** нет, вход не нужен; хранилище паролей: не применяется.
- **How to check:** 1. Откройте набор с двумя версиями. 2. Нажмите строку одной версии, затем другой, чтобы сравнить их. 3. Активируйте более раннюю версию. 4. Сохраните изменение и активируйте новую версию.
- **Expected result:** сравнение показывает разницу между выбранными версиями; после активации действующей становится выбранная версия. Ошибка: сравнение работает через галочки, активна не та версия или кнопка режима редактирования видна при одной версии.

### Цепочка конфигурации задания: базовая цепочка и переопределение

- **What appeared:** на странице задания «Config Templates» можно задать базовую цепочку (наборы, от которых наследует задание) и переопределение. Строки цепочки переставляются перетаскиванием за значок захвата; объединённый результат пересчитывается при изменении текста в редакторе.
- **Where to look:** страница задания → пункт «Config Templates» в боковом меню задания.
- **Test accounts:** нет, вход не нужен; хранилище паролей: не применяется.
- **How to check:** 1. Откройте задание и пункт «Config Templates». 2. Перетащите строку базовой цепочки за значок захвата. 3. Измените текст переопределения и посмотрите объединённый результат. 4. Сохраните и перезагрузите страницу.
- **Expected result:** новый порядок строк сохраняется после перезагрузки; объединённый результат совпадает с текстом редактора; таблица цепочки прокручивается и не растёт без границ. Ошибка: строка не перетаскивается или после перезагрузки изменения пропадают.

### Манифест секретов

- **What appeared:** в наборе конфигурации есть список связей секретов: путь и учётные данные Jenkins. Строку можно добавить и удалить, не перезагружая страницу.
- **Where to look:** общий набор → блок «Манифест секретов».
- **Test accounts:** нет, вход не нужен; хранилище паролей: не применяется.
- **How to check:** 1. Добавьте связь: укажите путь и выберите учётные данные. 2. Проверьте, что строка появилась без перезагрузки. 3. Удалите строку. 4. Проверьте, что список обновился.
- **Expected result:** строка появляется и исчезает сразу; поля пути и учётных данных стоят в одной строке, кнопка добавления ниже. Ошибка: строка не удаляется или список обновляется только после перезагрузки.

### Шаги конвейера: генерация, проверка и подстановка

- **What appeared:** генерация готового JSON с токенами из активной версии (для набора или для объединённого результата), в том числе из несохранённого черновика. Проверка JSON, YAML и XML перед сохранением: при ошибке называется ключ проекта, окружение, файл, число ошибок и подсказка по исправлению. Подстановка при повторном запуске из прошлого прогона даёт тот же результат, побайтово.
- **Where to look:** кнопка «Generate Template» в блоке редактора; сообщение о проверке появляется при сохранении.
- **Test accounts:** нет, вход не нужен; хранилище паролей: не применяется.
- **How to check:** 1. Нажмите «Generate Template» и получите JSON. 2. Введите неверный JSON и сохраните. 3. Прочитайте сообщение об ошибке. 4. Исправьте текст и сохраните снова.
- **Expected result:** с неверным текстом сохранение отклоняется, а сообщение называет проект, окружение, файл, число ошибок и даёт подсказку. Кнопка «Generate Template» доступна и без сохранения. Ошибка: неверный текст сохраняется без проверки или кнопка неактивна.

### Повторная выкатка: воспроизведение конфигурации прошлого прогона

- **What appeared:** при повторной выкатке или повторном запуске из прошлого прогона задания используется конфигурация, с которой этот прогон был выпущен, а не текущая. Ручной параметр версии заменён автоматическим ключом привязки, он включён по умолчанию.
- **Where to look:** прогон задания в Jenkins, из которого запускается повторная выкатка.
- **Test accounts:** нет, вход не нужен; хранилище паролей: не применяется.
- **How to check:** 1. Запомните, какая версия набора была активна при прошлом прогоне. 2. Измените активную версию набора. 3. Повторно выкатите прошлый прогон. 4. Проверьте, какая конфигурация использована.
- **Expected result:** используется конфигурация прошлого прогона, а не текущая. Ошибка: используется текущая активная версия.

### Удаление, восстановление и окончательное удаление

- **What appeared:** глобальный набор конфигурации удаляется с сохранением истории. Удалённый набор можно восстановить целиком или удалить окончательно; после окончательного удаления его имя свободно для нового набора.
- **Where to look:** http://localhost:28080/manage/configTemplates/ — список наборов; действия удаления, восстановления и окончательного удаления. Пошаговое руководство: docs/user-guide/delete-restore-purge.md.
- **Test accounts:** нет, вход не нужен; хранилище паролей: не применяется.
- **How to check:** 1. Удалите набор, которым можно пожертвовать. 2. Восстановите его и проверьте историю версий. 3. Удалите снова и выполните окончательное удаление. 4. Создайте новый набор с тем же именем.
- **Expected result:** история сохраняется при удалении; восстановленный набор содержит все версии; в подтверждении окончательного удаления стоит имя набора, а не «{0}»; уведомления о сохранении не обрезаются справа. Ошибка: после удаления пропадает история, имя не освобождается или в подтверждении показано «{0}».

## What moved and why

| Title | Moved to | Reason | Sha or date that allowed the move |
|---|---|---|---|
| The common configuration page shows the shared editor block a second time | the first phase of the next MVP (MVP 2) | found in the close window, not a blocker | 2026-12-03 |

## Close-window results

- Stand acceptance on the owner stand at 9a84370 (http://localhost:28080): six of six checks passed. The service is running and healthy; the login page answers; the configuration chain plugin is active and enabled; the plugin on the stand is the same build as the one produced from this release; the Config Chains page answers; the running image is at revision 9a84370. The build and start check of the stand at the development tip also passed.
- Unit suite on the development branch, run 2026-12-02: 50 test classes, all green; 1025 tests, 0 failures, 0 errors.
- The job action test class, run again after the base chain drag fix: first half 25 of 25 green; second half 25 of 25 green, 0 failures.
- Browser run on the live pages, 2026-12-03 (final run): 22 passed, 0 failed, 1 skipped. The skipped check covered environment pages, which the product no longer has. The base chain grip drag check passes in the final run. One earlier run of the day failed that check because of the test's viewport setting; the test was corrected.
- Fixed at the close of MVP 1: an XML base with no environment patch keeps its folded base in the effective configuration; table scrolling on the common page, and the phantom overflow that came with it; row toggle fill; editor title row; grip drag arming on the base chain; cross-links and translations on the common page; delete, restore and purge of a configuration set.
- Not yet recorded as passed: six visual and live checks, and the live confirmation run of delete, restore and purge. Both are listed under Findings for the owner's choice.
- Schema-version framework code is MVP 2 work. MVP 1 records the decisions on how a configuration record written by a newer plugin version is handled, and the lazy, load-without-write rule for older records; the code that enforces the downgrade handling is not part of MVP 1.

## Findings for the owner's choice

| No. | Finding, in product words | Evidence | Status | Owner's choice |
|---|---|---|---|---|
| F1 | Six checks are not yet recorded as passed: activation on the page and the difference between Save and Activate; click-to-compare and diff mode with real content; the common page layout; the text of the validation message; the Monaco theme following Jenkins light and dark modes. | Browser run 2026-12-03 (22 passed, 0 failed, 1 skipped): these six checks are not among the recorded passes. | awaiting owner choice | |
| F2 | The live confirmation run of delete, restore and purge of a configuration set has not been performed. | Unit suite 2026-12-02 (1025 tests, 0 failures) covers the flow; no live run is recorded. | awaiting owner choice | |

## Counts

| Measure | Value |
|---|---|
| items by state (open, in progress, review, done, closed) | done 62; open 0; in progress 0; review 0; closed 0 |
| deferred | 0 |
| moved, per reason | 1 (found in the close window, not a blocker) |
| run, review and verification findings, per kind | 2 open rows: checks not yet recorded as passed 1; live run not performed 1 |
