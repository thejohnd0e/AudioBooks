# Отметить книгу прослушанной вручную — план

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development (recommended) or superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Запрос владельца (06.12.2026):** отмечать книгу прослушанной вручную, например через меню ⋮ на странице книги. Пригодится, если книгу дослушали в другом приложении или бросили и не хотят видеть в «Продолжить».

**Goal:** пункт «Отметить как прослушанную» в меню ⋮ страницы книги и строки «Продолжить слушать». У прослушанной книги на его месте пункт «Отметить как непрослушанную». После отметки книга везде выглядит прослушанной: кольцо 100 % в списках, «прослушано · из …» на странице, уход из «Продолжить» и ряда Watch Next на ТВ.

**Tech Stack:** Java 8, SharedPreferences, legacy-таблица `audio` (`AudioDBModel`), `MediaPlayerService`, JUnit 4, instrumented-тесты на эмуляторе и ТВ.

## Решения владельца (06.12.2026)

1. **Как отмечается:** отдельного признака нет. Отметка переносит место в книге на конец последней главы. Прослушанность и сейчас считается по месту (до конца меньше минуты — `RemainingTime.DONE`, `ListeningProgress` 100 %), поэтому все экраны покажут её сами. Миграции базы нет.
2. **Снятие отметки** возвращает туда, где книга была до отметки. Если прежнего места нет (книга дослушана по-настоящему или отмечена на другом устройстве) — в начало.
3. **Статистика:** ручная отметка не считается в «Дослушано книг» (`finished_book`). Статистика — про реальное прослушивание.
4. **Пункт есть и в меню ⋮ строки «Продолжить слушать»**, рядом с «Убрать из списка».

## Как устроено сейчас (проверено 06.12.2026)

Место в книге хранится в **двух** местах, и отметка должна менять оба:
- **`Checkpoint`** в `StorageUtil` (SharedPreferences `STORAGE`, ключ `checkpoint:<url>`: индекс главы, позиция в мс, время `at`). По нему книга продолжается, по нему строится строка времени на странице (`DescriptionBookFragment.mCheckpoint`). Синхронизируется через облако (`sync/DeviceState`): из двух мест побеждает более позднее `at`.
- **Legacy-таблица `audio`** (`AudioDBModel`: название главы и секунды). Из неё берут процент списки (`ListeningProgress.of` в `BooksListAddapter`) и «Продолжить» (`ContinueModel.load`). `MediaPlayerService.checkpointNow`/`recordChapter` пишут её вслед за `Checkpoint`. `DeviceState` при переносе места с другого устройства тоже пишет её.
- **Загруженная в плеер книга:** сервис держит своё место и пишет его при паузе и остановке. Если сервис стоит на месте, которое сам записал, а запись изменилась, он считает её перенесённой извне и продолжает с неё (`movedByOther`). Если книга играет, писать место мимо сервиса нельзя: пауза перезапишет его.

## Global Constraints

- Минимальный API 24, Java 8. Ветка `feature/mark-listened` от `master`. Коммиты только с файлами своей задачи.
- **Точка «прослушано»:** последняя глава, позиция = её длина (`seconds * 1000`). Тогда `RemainingTime` даёт `DONE`, а `ListeningProgress` даёт 100 %. Если длина последней главы неизвестна (0), пункт не показывается: без длины конец не определить, а «гл. N из N» вместо «прослушано» сбивало бы с толку. Задача 1 проверяет, насколько это редкость.
- **`at` = сейчас** и при отметке, и при снятии. Тогда облако разнесёт изменение на другие устройства, а не вернёт старое место.
- **Прежнее место** хранится только на этом устройстве: SharedPreferences `listened_marks`, ключ — URL книги, значение — `Checkpoint.serialize()` плюс название главы для таблицы `audio`. Файл исключается из резервной копии и переноса (`backup_rules.xml`, `data_extraction_rules.xml`), как `continue_visibility.xml`. Запись удаляется при снятии отметки.
- `finished_book` и `ListenStore` не трогаются: в статистику попадает только реальное воспроизведение до конца.
- На ТВ пункты доступны с пульта: меню ⋮ страницы книги — уже в `TOOLBAR_ITEMS`, меню строки «Продолжить» — палитра из задачи про скрытие.

---

### Задача 1. `ListenedMark`: куда ставить и что запоминать (чистая логика)

**Файлы:** новый `app/src/main/java/com/fanok/audiobooks/model/ListenedMark.java`, тест `app/src/test/java/com/fanok/audiobooks/model/ListenedMarkTest.java`.

**Интерфейс (чистые методы):**
- `@Nullable static Checkpoint endOf(String url, List<AudioListPOJO> chapters)` — последняя глава на её длине; null, если список пуст или длина последней главы неизвестна.
- `static boolean isListened(List<AudioListPOJO> chapters, @Nullable Checkpoint at)` — то же правило, что у `RemainingTime` (`DONE`), чтобы меню и экран не расходились.
- `@NonNull static Checkpoint restoreTo(String url, @Nullable Checkpoint before)` — прежнее место с `at` = сейчас, или начало книги.

- [ ] Тесты:
  - `endOf`: главы 600/1200/900 → глава 2 (индекс), 900 000 мс; пустой список и последняя длина 0 → null;
  - `isListened` согласован с `RemainingTime.at(...).state == DONE`;
  - `restoreTo` берёт прежнее место с новым `at`, без прежнего — `(0, 0)`.
- [ ] RED → реализация → GREEN, затем весь `:app:testDebugUnitTest`.
- [ ] Замерить на живых данных эмулятора (история, 20–30 книг разных сайтов), у скольких книг неизвестна длина последней главы. Записать в план. Если таких много, вернуться к владельцу с вариантом «конец по главам без длины».
- [ ] Коммит: `feat: where a book marked listened stands, and where it returns`.

### Задача 2. Применение отметки: обе записи, плеер, прежнее место

**Файлы:** `model/ListenedMark.java` (методы с `Context`), `service/MediaPlayerService.java`, `res/xml/backup_rules.xml`, `res/xml/data_extraction_rules.xml`, instrumented-тест `androidTest/model/ListenedMarkTest.java` и дополнение `androidTest/service/MediaPlayerServiceTest.java`.

**Интерфейс:**
- `static void mark(Context, String url, List<AudioListPOJO> chapters)` и `static void unmark(Context, String url, List<AudioListPOJO> chapters)` — вызываются с главного потока, запись идёт в фоне.
- Книга **не загружена в плеер:** запомнить текущее место в `listened_marks` (при `mark`) → `storeCheckpoint(new place, playing=false, synchronous=true)` → `AudioDBModel.add(url, название главы)` и `setTime(url, секунды)`.
- Книга **загружена в плеер:** команда сервису `ACTION_SET_PLACE` (`EXTRA_BOOK_URL`, `EXTRA_CHAPTER`, `EXTRA_POSITION_MS`). Сервис ставит на паузу, если играет, запоминает своё текущее место для `listened_marks`, переходит на новое место (как `select` без воспроизведения), записывает `Checkpoint` и таблицу `audio`. Так пауза не перезапишет отметку. Если сервис уже держит другую книгу, команда игнорируется и запись идёт как для незагруженной.
- После записи: `WatchNext.sync` (книга уходит из ряда ТВ) и уведомление экранов. Достаточно, что меняются `checkpoint:<url>` в `STORAGE`; если экраны его не слушают — общий слушатель в `ListenedMark` по образцу `ContinueVisibility.addListener`.

- [ ] Instrumented-тест без плеера: `mark` → `loadCheckpoint` на конце, `AudioDBModel` даёт 100 % через `ListeningProgress.of`, `ContinueModel.load` книгу не возвращает, `listened_marks` хранит прежнее место. `unmark` → место прежнее с новым `at`, запись удалена, книга снова в «Продолжить».
- [ ] Instrumented-тест с плеером (`MediaPlayerServiceTest`, локальный сервер WAV, как в тестах скрытия): играющая книга → `ACTION_SET_PLACE` → сервис на паузе, сохранённое место — конец, а не место паузы; `ACTION_SET_PLACE` для другой книги не трогает текущую.
- [ ] `finished_book` после отметки пуст.
- [ ] `listened_marks.xml` в обоих файлах правил резервного копирования.
- [ ] Прогнать на эмуляторе и ТВ (`ANDROID_SERIAL`). Коммит: `feat: mark a book listened and back, in both stores and in the player`.

### Задача 3. Пункт в меню ⋮ страницы книги

**Файлы:** `res/menu/book_activity_options_menu.xml`, `activity/BookActivity.java` (`onPrepareOptionsMenu`/`onOptionsItemSelected`, `TOOLBAR_ITEMS`), `fragment/DescriptionBookFragment.java` (перечитать `mCheckpoint` и строку времени), `res/values/strings.xml`, instrumented-тест `androidTest/activity/BookMarkListenedTest.java`.

**Строки:** `book_mark_listened` «Отметить как прослушанную», `book_mark_unlistened` «Отметить как непрослушанную», `book_marked_listened` «Книга отмечена прослушанной», `book_marked_unlistened` «Отметка снята».

- [ ] Пункт виден, когда список глав загружен и `endOf` не null. Заголовок зависит от `isListened`.
- [ ] После выбора — короткое сообщение (Snackbar на телефоне; на ТВ без кнопки, обратный пункт есть в том же меню). На странице сразу меняются строка времени («прослушано · из …» или прежняя), кнопка («Продолжить» / «Слушать») и отметка текущей главы в списке глав.
- [ ] Тест: открыть книгу с известными длинами → ⋮ → «Отметить как прослушанную» → строка времени «прослушано», пункт сменился на обратный → выбрать его → прежняя строка. На ТВ — выбор пультом.
- [ ] Коммит: `feat: mark listened from the book page menu`.

### Задача 4. Пункт в меню ⋮ строки «Продолжить слушать»

**Файлы:** `fragment/HomeFragment.java` (меню `continueMore`: `PopupMenu` на телефоне, палитра на ТВ), `androidTest/fragment/HomeContinueTest.java`.

- [ ] Пункт «Отметить как прослушанную» рядом с «Убрать из списка». Список глав берётся из `AudioListDBModel` (как в `ContinueModel`). Если `endOf` null, пункта нет.
- [ ] После отметки строка уходит из списка (перезагрузка, как после скрытия), фокус на ТВ — как при скрытии (`aboveUndo`). Сообщение «Книга отмечена прослушанной» с «Отменить» — через ту же полосу/Snackbar, что у скрытия; «Отменить» вызывает `unmark`.
- [ ] Тест на телефоне и ТВ: отметить → строки нет → «Отменить» → строка вернулась на прежнее место списка.
- [ ] Коммит: `feat: mark listened from Continue listening`.

### Задача 5. Проверка и выпуск

- [ ] `:app:testDebugUnitTest`, `:app:lintDebug`, `:app:assembleDebug`, instrumented-тесты задач 2–4 на эмуляторе и ТВ.
- [ ] Ручная проверка владельцем (телефон, планшет, ТВ): отметить на странице книги и в «Продолжить»; снять отметку → прежнее место; отметить играющую книгу → пауза, место — конец; кольцо 100 % в истории и избранном; статистика не изменилась; на втором устройстве после синхронизации книга тоже прослушана.
- [ ] `/code-review`, слияние в `master`, `whats_new.txt` и релиз — по команде владельца.
