# Hide from Continue Implementation Plan

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development (recommended) or superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** Управлять воспроизведением из «Продолжить слушать» и убирать отдельную книгу с отменой на телефоне и ТВ, не теряя позицию.

**Architecture:** `ContinueVisibility` хранит отдельную локальную пометку по URL. Домашний экран и Watch Next используют один фильтр; `MediaPlayerService` снимает пометку только при успешном явном старте этой книги. Сервис сообщает экрану согласованное состояние текущей книги и принимает адресную команду паузы. UI телефона и ТВ отличаются только способом показать отмену и управлением фокусом.

**Tech Stack:** Java, AndroidX RecyclerView, Material Snackbar, SharedPreferences, Media3, AndroidJUnitRunner, Android TV D-pad.

**Spec:** [Дизайн функции](../specs/2026-12-06-hide-from-continue-design.md).

## Global Constraints

- Минимальная версия приложения остаётся API 24; новых зависимостей нет. Watch Next — только на Android TV API 26+.
- История, прогресс, закладки, избранное и загрузки не меняются. Пометки не синхронизируются между устройствами; меню лаунчера и Android Auto не меняются.
- Текст: «Убрать из „Продолжить“», «Книга убрана из списка», «Отменить»; новые строки в `values/strings.xml`, существующий `R.string.undo` переиспользовать.
- ТВ: стрелки и OK, без таймера отмены и без обязательного долгого нажатия. OK на карточке по-прежнему открывает книгу.
- ▶/⏸ на каждой доступной строке — действие, а не только индикатор; пауза не должна остановить другую книгу.
- Задачи 1 → 2 → 3 → 4 по порядку; отдельный агент на задачу, независимая проверка перед следующей. Коммиты только с файлами соответствующей задачи, не напрямую в `master`.

## Review Focus

1. Поздний старт аудио не снимает более свежую пометку скрытия (задачи 1, 2).
2. Скрытие первого элемента не сокращает выдачу, если за лимитом есть следующая книга (задача 1).
3. На ТВ у книги без кнопки ▶ меню всё равно достижимо; после удаления последней фокус не пропадает (задача 3).
4. Два скрытия подряд и повторный вход на экран не возвращают не ту книгу (задача 3).
5. Синхронизация лаунчера после быстрых скрытия/отмены не оставляет устаревший результат (задача 4).
6. Смена книги между показом ⏸ и нажатием не ставит на паузу новую книгу; загрузка, потеря аудиофокуса и внешние команды отражаются как в плеере (задача 3).

---

### Задача 1. Локальное скрытие и общая выборка

**Файлы:**
- Создать `app/src/main/java/com/fanok/audiobooks/model/ContinueVisibility.java`.
- Изменить `app/src/main/java/com/fanok/audiobooks/model/ContinueModel.java` и только ветку `CONTINUE` в `app/src/main/java/com/fanok/audiobooks/service/MediaPlayerService.java`.
- Изменить `app/src/main/res/xml/backup_rules.xml` и `app/src/main/res/xml/data_extraction_rules.xml`: исключить локальный файл пометок.
- Тест: `app/src/androidTest/java/com/fanok/audiobooks/model/ContinueVisibilityTest.java`.

**Интерфейсы:** `public static String hide(Context context, String bookUrl)` выдаёт новый непрозрачный токен скрытия; `@Nullable public static String hiddenToken(Context context, String bookUrl)`; `public static boolean reveal(Context context, String bookUrl, @Nullable String expectedToken)` возвращает `true`, только если снята именно эта пометка. `ContinueModel.load(Context, int)` учитывает скрытие; `ContinueModel.loadForMediaBrowser(Context, int)` сохраняет старое поведение для ветки медиабраузера.

Для обновления открытого экрана предоставить `public static void addListener(Context context, SharedPreferences.OnSharedPreferenceChangeListener listener)` и парный `removeListener` с теми же аргументами; слушатель получает изменённый URL на основном потоке.

- [x] Написать `hiddenBookIsSkippedBeforeLimitAndCanBeRestored`: посеять две начатые книги, более новую A и B, с ненулевым положением. `load(context, 1)` даёт A, после скрытия — B, медиабраузер по-прежнему даёт A; после отмены — A, глава и секунды неизменны, история сохранена.
- [x] Написать `oldTokenCannotRevealNewHide`: два последовательных скрытия A дают разные токены; `reveal(A, first) == false`, `reveal(A, null) == false`, `hiddenToken(A) == second`; повторное чтение через другой `Context` видит `second`, `reveal(A, second) == true`, затем токена нет.
- [x] Запустить на подключённом устройстве `.\gradlew.bat :app:connectedDebugAndroidTest '-Pandroid.testInstrumentationRunnerArguments.class=com.fanok.audiobooks.model.ContinueVisibilityTest'`. Ожидаем RED: новый контракт отсутствует; после заглушек — проверки скрытия не проходят.
- [x] Реализовать контракт: отдельный приватный файл SharedPreferences `continue_visibility`, ключ — тот же точный URL, что у истории и плеера; значение — UUID. Сериализовать `hide` и сравнение/удаление в `reveal` одним общим замком, пользоваться `apply()`; для одной выборки взять один снимок ключей, отфильтровать до лимита и чтения позиции. Остальные правила, порядок и `ParentalControl` оставить как есть. Исключить `continue_visibility.xml` из Auto Backup и переноса между устройствами на API 31+.
- [x] Повторить команду задачи: GREEN для обоих тестов; очистка тестовых строк и пометок обязательна. Закоммитить: `feat: persist books hidden from continue listening`.

### Задача 2. Возвращение после явного успешного запуска

**Файлы:** `app/src/main/java/com/fanok/audiobooks/service/MediaPlayerService.java`, `app/src/androidTest/java/com/fanok/audiobooks/service/MediaPlayerServiceTest.java`.

**Интерфейсы:** использует `hiddenToken` и `reveal` из задачи 1, `WatchNext.sync(Context)` — уже существующий метод. Внутренние точки: `armContinueReveal(@Nullable String requestedBookUrl)` и `consumeContinueReveal()` в `MediaPlayerService`; ожидание хранит URL и токен команды, не только флаг.

- [x] Расширить существующий тест с `MockWebServer`: `hiddenBookReturnsOnlyWhenExplicitPlaybackStarts` проверяет, что подготовка через `Request(play=false)` и заблокированная выдача аудио после `play()` не снимают токен. После выдачи исправного источника и `player.isPlaying()` токен исчезает, позиция не сбрасывается. `autoAdvanceAndStaleStartDoNotRevealHiddenBook` проверяет автоматическую смену главы после скрытия уже играющей книги и повторное скрытие при задержанном явном старте: новая пометка остаётся. `cancelledStartDoesNotRevealWrongBook` проверяет `pause()` или подмену запроса до появления аудио: ожидание A не срабатывает на B; загрузка A на паузе не снимает пометку.
- [x] Запустить `.\gradlew.bat :app:connectedDebugAndroidTest '-Pandroid.testInstrumentationRunnerArguments.class=com.fanok.audiobooks.service.MediaPlayerServiceTest'`; RED: явный успешный старт не снимает токен.
- [x] Привязать ожидание к входящему `ACTION_START` с `Request.play`, к явному `play()` (включая восстановление последней книги) и к `select(index, true)` / прямому `playFromMediaId` для другого URL. При холодном старте определить URL там, где `restoreBook` уже выбрал его, но до постановки чтения в очередь. Не записывать повторно токен при внутреннем `apply` после `restoreBook`. Развести `public void play()` и `private void play(boolean explicit)`; вызовы из `onShake`, `flipListener` и ветки неизвестного URL в `restoreBook` не создают ожидание. Автопереход, retry и восстановление фокуса сами его не заводят. Пауза, остановка, окончательный отказ загрузки и замена запроса сбрасывают ожидание. Не оставлять ожидание на будущее после дублирующего Play для уже играющей книги.
- [x] В `onIsPlayingChanged(true)` однократно забрать ожидание для совпадающего `bookUrl`; вызвать `reveal(context, url, capturedToken)`; только если она вернула `true`, вызвать `WatchNext.sync`. Не менять существующие checkpoint, seek и порядок команд.
- [x] Повторить команду задачи: GREEN для новых и существующих тестов сервиса. Закоммитить: `feat: restore hidden books when explicit playback starts`.

### Задача 3. Меню, отмена и D-pad внутри приложения

**Файлы:**
- `app/src/main/java/com/fanok/audiobooks/fragment/HomeFragment.java`.
- `app/src/main/java/com/fanok/audiobooks/service/MediaPlayerService.java`, `app/src/androidTest/java/com/fanok/audiobooks/service/MediaPlayerServiceTest.java`.
- `app/src/main/res/layout/item_continue.xml`, `app/src/main/res/layout/fragment_home.xml`, `app/src/main/res/values/strings.xml`.
- Тест: `app/src/androidTest/java/com/fanok/audiobooks/fragment/HomeContinueTest.java`.

**Интерфейсы:** `HomeFragment.hideFromContinue(@NonNull BookPOJO book)` сохраняет токен и запускает перезагрузку; `HomeFragment.undoHideFromContinue()` отменяет только текущую пометку по токену. Разметка: `continueMore`, `homeContinueUndoBar`, `homeContinueUndo`; существующие `continueCard`, `continuePlay` и `homeOpenCatalog` не переименовывать.

Сервис публикует атомарный неизменяемый `ContinuePlaybackState` с `@Nullable String bookUrl` и `boolean showsPause`: идентификатор восстанавливаемой книги при явной загрузке либо текущей книги, и тот же результат, что у `showsPause()` в плеере. Предоставить подписку нескольких слушателей с немедленным снимком на главном потоке и снятием подписки; не заменять единственный `SessionListener`, занятый виджетами. Публиковать при смене URL, восстановлении, изменении состояния, остановке и уничтожении сервиса. Команда `ACTION_PAUSE` с `EXTRA_BOOK_URL` адресно проверяет на потоке сервиса текущий либо восстанавливаемый URL; несовпадение — no-op. Существующая команда без URL сохраняет прежнее поведение уведомлений и других клиентов.

- [x] Написать `phoneMenuHidesAndUndoRestoresBook`: `continueMore` → «Убрать из „Продолжить“» → строки нет → «Отменить» → строка есть. `lastUndoRestoresOnlyLastHiddenBook`: скрыть A, затем B; отменить, B есть, A нет; после повторного входа старое действие отмены недоступно, A всё ещё скрыта.
- [x] Написать `openScreenRefreshesWhenPlayerRevealsBook`: скрыть A, снять пометку напрямую через `ContinueVisibility.reveal` как это делает сервис; A возвращается без переоткрытия экрана, устаревшая кнопка отмены для A исчезает.
- [x] Написать `playPauseFollowsPlayerAndExternalCommands`: при запуске A её кнопка показывает ⏸, B — ▶; при паузе из уведомления A показывает ▶, при воспроизведении B только B показывает ⏸; повторный вход на экран даёт тот же результат. Нажатие ⏸ ставит A на паузу, следующее ▶ продолжает её; доступное имя сообщает действие и название. При открытии без работающего сервиса все кнопки показывают ▶, сервис не запускается только ради наблюдения.
- [x] В `MediaPlayerServiceTest` добавить `targetedPauseCannotPauseDifferentBook`: запросить паузу для A после переключения на B и убедиться, что B продолжает играть; адресная пауза совпадающей восстанавливаемой книги отменяет её запуск. Проверить `ContinuePlaybackState` при загрузке, паузе, смене URL, остановке и подавлении аудиофокуса: значения совпадают с состоянием существующей кнопки плеера, новый слушатель не вытесняет слушатель виджетов.
- [x] Написать `tvRemotePlayPauseAndMenu`: у книги с главами `RIGHT` с карточки ставит фокус на `continuePlay`, `CENTER` запускает/приостанавливает её; ещё `RIGHT` ведёт на `continueMore`, `LEFT` возвращает на кнопку. У книги без сохранённого списка глав `RIGHT` ведёт прямо на `continueMore`.
- [x] Написать `tvRemoteReachesMenuWithoutPlayAndUndoSurvivesLastRemoval`: на Android TV fixture с одной книгой с сохранённой главой, но без сохранённого списка глав; `RIGHT`, `CENTER` открывают меню, `CENTER` выбирает пункт, после удаления фокус на `homeContinueUndo`. После паузы дольше тайм-аута обычного Snackbar фокус и панель на месте; `UP` ведёт на `homeOpenCatalog`, обратно можно дойти до «Отменить»; `CENTER` возвращает книгу и фокус на её карточку. Добавить ветку с оставшимися книгами: `UP` ведёт на ближайшую карточку, а не в боковое меню.
- [x] Запустить `.\gradlew.bat :app:connectedDebugAndroidTest '-Pandroid.testInstrumentationRunnerArguments.class=com.fanok.audiobooks.fragment.HomeContinueTest'` отдельно на телефоне и ТВ (по одному подключённому устройству, платформенные тесты пропускают только неподходящую платформу). RED: нет кнопки/пункта/фокуса. *Сделано с отступлением: тесты экрана и два теста сервиса написаны вместе с кодом, RED до реализации не снимался.*
- [x] Добавить отдельную кнопку `continueMore` после ▶, использовать `ic_more_vert`, область нажатия не меньше 48dp, доступное имя «Действия для „%1$s“». На телефоне — `PopupMenu`; на ТВ — одноэлементный список в `PaletteDialogBuilder`, подключить `TvFocus.attach` и `TvFocus.focusList`. На ТВ фокусируются `continueCard`, видимая `continuePlay` и `continueMore`, не корневая строка; `RIGHT`/`LEFT` идут в этом порядке в пределах строки, пропуская скрытую `continuePlay`. Back закрывает меню без изменений и возвращает фокус на `⋮`.
- [x] Реализовать подписку на `ContinuePlaybackState` и адресную паузу в сервисе; при остановке опубликовать пустое состояние. В `HomeFragment` подписаться на время видимости и отписаться при уходе, отображать ⏸ только у совпадающего URL при `showsPause`; остальные строки — ▶. Нажатие ▶ отправляет существующий `ACTION_PLAY` с URL, ⏸ — адресный `ACTION_PAUSE`; описания кнопок содержат название книги и актуальное действие. Обновление иконки не должно терять фокус пульта или перезапускать книгу.
- [x] Добавить отмену через `Snackbar.LENGTH_LONG` на телефоне и закреплённую панель вне `NestedScrollView` на ТВ; не использовать snackbar как ТВ-цель фокуса. Сразу убрать строку, перечитать выборку с добором до лимита, не применять устаревшие результаты асинхронной загрузки. Подписаться на изменения пометок на видимом экране; внешнее снятие пометки обновляет список и закрывает устаревшую отмену. После обновления списка сфокусировать кнопку отмены или возвращённую карточку по URL, не по индексу. Для ТВ связать панель с ближайшей доступной карточкой, следующим видимым разделом или кнопкой каталога; очистить callbacks/ссылки на views и закрыть отмену при уходе с экрана. Вызвать `WatchNext.sync(context)` после `hide` и успешного `reveal`.
- [x] Повторить тесты `HomeContinueTest` на обеих платформах и `MediaPlayerServiceTest` на устройстве; вручную проверить OK на карточке, воспроизведение и паузу с пульта, Back из меню и строку с длинным названием. Закоммитить: `feat: add continue playback controls and removal`.

### Задача 4. Проверка Watch Next и сквозной регрессии

**Файлы:** создать `app/src/androidTest/java/com/fanok/audiobooks/util/WatchNextVisibilityTest.java`. `app/src/main/java/com/fanok/audiobooks/util/WatchNext.java` не менять, если существующая сериализация обеспечивает итоговый результат.

**Интерфейсы:** `WatchNext.sync(Context)` публикует текущую выборку `ContinueModel.load`; тесты читают только строки приложения и идентифицируют книгу по URL из `WatchNext.EXTRA_BOOK_URL` внутри `COLUMN_INTENT_URI`.

- [x] На Android TV API 26+ с доступным TV Provider написать `watchNextMatchesLastHideOrUndo`: создать тестовую книгу, дождаться публикации, скрыть и дождаться отсутствия строки; вызвать синхронизацию после быстрой серии «показать → скрыть → отменить → скрыть»; убедиться, что окончательное состояние — книги нет. После отмены последней операции дождаться строки с прежним прогрессом. Для детерминированной проверки дождаться завершения очереди `WatchNext` (допустим package-private барьер для теста), а не проверять промежуточный снимок. На телефоне/ниже API 26 тест пропускается с причиной, не считается подтверждением ТВ.
- [x] Запустить `.\gradlew.bat :app:connectedDebugAndroidTest '-Pandroid.testInstrumentationRunnerArguments.class=com.fanok.audiobooks.util.WatchNextVisibilityTest'`. Здесь допустим GREEN с первого запуска: это сквозной тест уже сделанных изменений. Если обнаружится гонка, зафиксировать RED и исправить только порядок публикации. Не очищать посторонние строки на пользовательском устройстве; запускать с тестовым профилем/эмулятором.
- [x] Запустить `.\gradlew.bat :app:testDebugUnitTest :app:assembleDebug` и фильтр инструментальных тестов задач 1–4 на подходящих устройствах. Ожидается `BUILD SUCCESSFUL` и отсутствие падений; отдельно описать пропуски и причину.
- [x] Проверить на ТВ с поддерживаемым лаунчером: скрыть пультом, перейти Home — карточки нет; отменить до ухода с экрана в отдельном проходе — карточка есть; запустить скрытую книгу из «Истории» — продолжается с прежнего места и возвращается в ряд. Открытие страницы без Play книгу не возвращает. Сохранить модель/версию Android TV и фактические результаты; если лаунчер не показывает Watch Next, отметить проверку лаунчера как заблокированную, не подменять её проверкой провайдера. *Заблокировано: основной лаунчер ТВ AI PONT (Android TV 11) — Projectivy, ряд Watch Next не показывает. Вручную на ТВ и планшете проверены экран, пульт, меню, отмена и возврат книги из «Истории» — без замечаний.*
- [x] Закоммитить: `test: verify hidden books stay consistent on Android TV`. Перед сдачей — независимая ревизия всей ветки и проверка `git diff --check master...HEAD`. *Ревизия ветки (`/code-review high`): 2 важных и 5 мелких замечаний, все исправлены отдельным коммитом; тесты повторены на ТВ и эмуляторе.*
