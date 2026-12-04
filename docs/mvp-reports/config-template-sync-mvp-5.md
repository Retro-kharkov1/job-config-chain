# config-template-sync MVP 5 report

| Field | Value |
|---|---|
| product | config-template-sync |
| mvp | MVP 5 |
| status | draft |
| merge_sha | <TBD> |
| merge_date | <TBD> |
| delivered | 26 |
| deferred | 5 |

## Delivered

Items marked "no code change" are proof or documentation items: the work is a recorded check or a corrected document in the project documentation, so there is no commit of their own.

| Title | Commit sha | Repository and branch |
|---|---|---|
| Hosting review points 1 to 5: the XML writing code is hardened against external DTD and stylesheet loading; a test run proves the output is byte-identical and external references are refused, and the six scan suppression comments are kept with a written justification | no code change | config-template-sync, dev |
| Hosting review point 6: the help helper without a POST guard is gone; no help route remains, and a stale mention in the test-net scripts was removed | 3754da2 | config-template-sync, dev |
| Hosting review point 7: help files are served from the plugin help folder and linked with the standard Jenkins help link; proven by the help and page-security tests | no code change | config-template-sync, dev |
| Alias and redirect check: the code registers no deprecated step names and no redirects from old addresses, as the non-functional requirements say | no code change | config-template-sync, dev |
| The reply for the hosting issue is corrected to match the code and carries real commit ids; it is a draft, not posted | no code change | config-template-sync, dev |
| A rule `*.sh text eol=lf` is added to the repository attributes, so a Windows working copy no longer breaks Linux shell runs | f157135 | config-template-sync, dev |
| The v0.1.0 release notes no longer promise deprecated step names | no code change | config-template-sync, dev |
| The hosting remediation plan no longer promises step aliases and redirects | no code change | config-template-sync, dev |
| A fresh requirements-versus-code assessment of the current code: 26 rows, 19 met, 7 partly met, 0 unmet; defects found were filed and fixed in this MVP | no code change | config-template-sync, dev |
| A Job's own config can no longer save a real value at a path that any base Config Set declares secret; the save is refused with the secret-path message | e9c73c6 | config-template-sync, dev |
| Activating or rolling back to a version that holds a real value at a path that is now declared secret is refused with a clear message | e9c73c6 | config-template-sync, dev |
| A redeploy whose recorded Job override version is missing now fails or warns visibly instead of silently dropping the override | e9c73c6 | config-template-sync, dev |
| Withdrawing or purging a Config Set that recorded deployments still use is warned about or blocked, so old-build replay is not broken | e9c73c6 | config-template-sync, dev |
| A step failure for a withdrawn Config Set now says the set is withdrawn and can be restored, instead of reading as not found | e9c73c6 | config-template-sync, dev |
| A Config Key is checked for allowed characters before it is used as a file name; an invalid key is refused with a message | e9c73c6 | config-template-sync, dev |
| A failed first save with an empty note no longer locks the content type of a Job's own config | e9c73c6 | config-template-sync, dev |
| Activation and Save versus Activate on the live page are verified in a browser | b3c70e2 | config-template-sync, dev |
| Click-to-compare is verified with real content | b3c70e2 | config-template-sync, dev |
| Diff mode is verified with real content | b3c70e2 | config-template-sync, dev |
| The common page layout is verified on every plugin page | b3c70e2 | config-template-sync, dev |
| The text of each validation message is verified | b3c70e2 | config-template-sync, dev |
| The editor theme following the Jenkins light and dark modes is verified in both directions | b3c70e2 | config-template-sync, dev |
| Swapping version rows while comparing changes only the version pane; before, it raised an editor error and rebuilt the comparison editor (found by the first browser run, fixed on the Config Set page and the Job page) | 5ded531 | config-template-sync, dev |
| The Job Config Chains page shows the job side panel with Config Templates highlighted, in the same position as on the job page; before, the panel was missing (found by the first browser run) | d645739 | config-template-sync, dev |
| The README screenshots are regenerated with the Config Chain names; no image shows an old name | fa32a79 | config-template-sync, dev |
| An automated upgrade test loads data saved by the previous release and checks that it loads and replays identically; it fails when previous-release data no longer loads | b80cfc6 | config-template-sync, dev |

## Owner section (Russian)

stand: <TBD after merge>

Вход не нужен: как на стенде MVP 3, экрана входа на стенде нет. Тестовые логины не заведены; пароли не используются, хранилище паролей не применяется. Адрес стенда будет указан в строке stand после слияния.

### Защита секретных путей: переопределение Job и откат

- **What appeared:** (а) переопределение конфигурации Job больше не принимает реальное значение по пути, который любой базовый набор конфигурации объявил секретным; (б) активация или откат к версии, где по теперь секретному пути лежит реальное значение, отклоняется.
- **Where to look:** страница общего набора конфигурации (/manage/configTemplates/) и страница конфигурации Job (/job/<job>/ — Config Templates).
- **Test accounts:** нет, вход не нужен; хранилище паролей: не применяется.
- **How to check:** 1. В базовом наборе объявите путь секретным в манифесте секретов. 2. В конфигурации Job попробуйте сохранить реальное значение по этому пути. 3. Для отката: в наборе, где одна из прежних версий содержит реальное значение по пути, объявленному секретным позже, попробуйте активировать эту версию.
- **Expected result:** сохранение и активация отклоняются с сообщением о секретном пути; активная версия не меняется. Ошибка: реальное значение сохранено или версия активирована без сообщения.

### Повтор развёртывания и вывод из использования набора конфигурации

- **What appeared:** (а) повторное развёртывание, у которого пропала записанная версия переопределения Job, теперь завершается с ошибкой или видимым предупреждением, а не молча теряет переопределение; (б) вывод из использования или окончательное удаление набора, на который ссылаются записанные развёртывания, сопровождается предупреждением или блокируется; (в) сбой шага для выведенного из использования набора сообщает, что набор выведен и его можно восстановить.
- **Where to look:** страница общего набора конфигурации (удаление, восстановление, окончательное удаление) и журнал сборки Job, использующего набор.
- **Test accounts:** нет, вход не нужен; хранилище паролей: не применяется.
- **How to check:** 1. Выполните сборку Job, использующего набор, чтобы записалось развёртывание. 2. Попробуйте вывести этот набор из использования. 3. После вывода запустите сборку, использующую набор, и прочитайте сообщение в журнале.
- **Expected result:** на шаге 2 вы видите предупреждение или блокировку со ссылкой на использование; на шаге 3 сообщение говорит, что набор выведен и может быть восстановлен. Ошибка: набор выведен без предупреждения, или сообщение читается как «не найден».

### Проверка ключа конфигурации и первое сохранение с пустой заметкой

- **What appeared:** (а) ключ конфигурации проверяется на допустимые символы до того, как станет именем файла; (б) неудачное первое сохранение с пустой заметкой больше не фиксирует тип содержимого собственной конфигурации Job.
- **Where to look:** страница конфигурации Job (/job/<job>/ — Config Templates) и список наборов на /manage/configTemplates/.
- **Test accounts:** нет, вход не нужен; хранилище паролей: не применяется.
- **How to check:** 1. Введите ключ конфигурации с недопустимым символом (например, слэш) и сохраните. 2. В собственной конфигурации Job, где ещё нет сохранённых версий, выберите тип содержимого, сохраните с пустой заметкой (будет отказ), затем смените тип и сохраните с заметкой.
- **Expected result:** недопустимый ключ отклоняется с сообщением; после отказа из-за пустой заметки тип содержимого можно сменить. Ошибка: ключ принят, или тип остался заблокированным.

### Сравнение версий: переключение строк

- **What appeared:** при сравнении версий переключение строки версии меняет только панель версии, без ошибки редактора и без пересборки окна сравнения (на странице набора и на странице Job).
- **Where to look:** страница общего набора конфигурации и страница конфигурации Job; нужны минимум две сохранённые версии.
- **Test accounts:** нет, вход не нужен; хранилище паролей: не применяется.
- **How to check:** 1. Откройте набор с несколькими версиями. 2. Нажмите строку одной версии, чтобы включить сравнение с черновиком. 3. Нажмите строки других версий по очереди. 4. Откройте консоль браузера.
- **Expected result:** сравнение переключается на выбранную версию, в консоли нет ошибок. Ошибка: окно сравнения мигает или пересобирается, в консоли появляется ошибка редактора.

### Боковая панель Job на странице Job Config Chains

- **What appeared:** страница Job Config Chains показывает боковую панель Job с подсвеченным пунктом Config Templates; панель и основная область стоят там же, где на странице Job.
- **Where to look:** страница конфигураций Job: /job/<job>/ — Config Templates.
- **Test accounts:** нет, вход не нужен; хранилище паролей: не применяется.
- **How to check:** 1. Откройте /job/<job>/. 2. Нажмите Config Templates в боковой панели. 3. Сравните положение боковой и основной панелей на двух страницах.
- **Expected result:** боковая панель на месте, пункт Config Templates подсвечен, положение совпадает со страницей Job. Ошибка: панели нет, или страница смещена.

### Скриншоты в README

- **What appeared:** 5 изображений в README перегенерированы с именами Config Chain; остальные 35 изображений просмотрены, старых имён нет.
- **Where to look:** файл README.md в репозитории config-template-sync, ветка dev (после слияния — основная ветка).
- **Test accounts:** нет, вход не нужен; хранилище паролей: не применяется.
- **How to check:** 1. Откройте README.md. 2. Просмотрите все изображения.
- **Expected result:** на всех изображениях используются имена Config Chain, все ссылки на изображения открываются. Ошибка: на изображении видно старое имя или ссылка не открывается.

## What moved and why

All 26 items done in MVP 5 are delivered in this report. Five items are not done. They wait on external events, not on the work of this MVP, and are listed here as pending, not as delivered:

| Title | Moved to | Reason | Sha or date that allowed the move |
|---|---|---|---|
| The owner approves and posts the reply on the hosting issue (#5307 in the Jenkins repository-permissions repository) | pending external event | waits on the owner posting the reply; the corrected draft is ready | draft ready 2026-12-04 |
| Official Jenkins CD version format in the pom | pending external event | waits on hosting acceptance and the jenkinsci fork; the fork did not exist on 2026-12-04 | 2026-12-04 |
| The scm URLs point at the jenkinsci repository | pending external event | same as above | 2026-12-04 |
| The GitVersion and GitHub Packages publish workflow is retired, with one release path | pending external event | same as above | 2026-12-04 |
| The Jenkins Security Scan is re-requested on the hosting pull request and findings are dispositioned | pending external event | waits on hosting acceptance, the fork, the posted reply and the release-path change above | 2026-12-04 |

Decisions recorded in this MVP:

| Decision | In product words |
|---|---|
| D1 | A redeploy of a build from another Job keeps its current behaviour (it applies the current Job's own override). This is a known limitation; the replay process is protected and is not changed in this MVP. |
| D2 | An actor (who did it) on rollback and on binding writes is planned for a later release, as new optional stored fields. |
| D3 | Compare is version versus draft, started by clicking a version row. This is the owner-approved behaviour and stays. |
| D4 | The client-name check in the repository is pending the owner's term list. |
| Log prefix | The build-log prefix `[configTemplateSync]` is kept. |

## Close-window results

- Hosting proof run (hardening, help location, page security and the replay and resolution safety checks): 60 of 60 passed.
- Full unit test set of the new protections and the upgrade test: the single run reached its time limit after 19 of 20 test classes (200 tests, 0 failures). The 20th class was run separately in two halves, 25 of 25 each. Total 250 tests, 0 failures.
- Browser run of the F1 checks: part a 1 of 1 and the F1 checks 24 of 24 passed. The first run found two product defects (the version-swap editor error and the missing job side panel); both are fixed and the checks pass.
- All six F1 checks (activation and Save versus Activate, click-to-compare, diff mode, common page layout, validation message text, editor theme) are verified closed.
- README screenshots: 5 images regenerated; the 35 other images were viewed and show no old names.
- Owner stand update and the stand checks: not yet run; they follow the merge (see the stand line above).

## Findings for the owner's choice

| No. | Finding, in product words | Evidence | Status | Owner's choice |
|---|---|---|---|---|
| D4 | The check that no client name remains in the repository cannot be completed without the owner's list of terms to search for. | Requirements-versus-code assessment of 2026-12-04: the row "No client name anywhere in the repo" is partly met; the name-based search could not be run. | awaiting owner choice | |
| L1 | The build-log prefix `[configTemplateSync]` is kept as it is. Decide whether it stays or is renamed in a later release. | Decision recorded in this MVP. | awaiting owner choice | |

## Counts

| Measure | Value |
|---|---|
| items by state (open, in progress, review, done, closed) | done 26; open 5 (pending external events); in progress 0; review 0; closed 0 |
| deferred | 5 (pending external events) |
| moved, per reason | 5 (pending external event: hosting acceptance, jenkinsci fork, owner posting the reply) |
| run, review and verification findings, per kind | 2 open rows awaiting the owner (client-name term list 1; log prefix 1); 2 defects found by the first browser run, both fixed and verified; F1 closed (6 of 6 checks verified); proof run 60 of 60; test classes 20 of 20, 250 tests, 0 failures; browser runs part a 1 of 1, F1 24 of 24; README images 5 regenerated, 35 viewed |
