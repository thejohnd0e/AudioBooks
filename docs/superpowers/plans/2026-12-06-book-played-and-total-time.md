# Прослушано и общее время на странице книги — план

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development (recommended) or superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Запрос владельца (06.12.2026):** на странице книги сейчас видно только «осталось 50 мин.»; хочется видеть ещё общее время книги и сколько уже прослушано.

**Goal:** у начатой книги под строкой «осталось …» и полосой прогресса показывать «прослушано X из Y», где Y — длина всей книги, X — сколько из неё позади. Остальные состояния строки времени не меняются.

**Architecture:** вся арифметика уже есть в чистом классе `util/RemainingTime`: `starts[i]` — секунды до главы `i`, `total()` — длина книги по главам. Добавить в `RemainingTime.Line` поле `played` — секунды книги позади без учёта скорости. Это `behindMs / 1000` из `at(...)`: там позиция уже ограничена длиной главы, а глава за концом списка — началом последней. `DescriptionBookFragment.showTime()` выводит новую строку только в состоянии `LEFT`. Новых зависимостей и запросов к сети нет.

**Tech Stack:** Java, JUnit 4 (JVM), XML-разметки страницы книги для телефона, альбомной ориентации и ТВ.

## Как выглядит

```
🕒 осталось 50 мин.
━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━──────  при 1,1×
   прослушано 5 ч. 10 мин. из 6 ч.
```

- **«Прослушано» и «из»** — время самой книги (при 1×): тогда X и Y из одной шкалы, и полоса прогресса им соответствует. **«Осталось»** — как сейчас, реальное время при текущей скорости, с пометкой «при 1,1×».
- **Y считается по сумме глав,** даже если сайт прислал свою длительность (`mSiteTime`). Иначе X может оказаться больше Y. Длительность сайта остаётся там, где показывается сейчас: у не начатой книги и у прослушанной («из …»).

## Global Constraints

- Состояния `TOTAL` (не начата), `DONE` (прослушана) и `CHAPTER` (длина главы неизвестна, показывается «гл. N из M») выглядят как сейчас. Новая строка появляется только у `LEFT`.
- Строки текста: `book_desc_time_played` = «прослушано %1$s из %2$s» в `values/strings_book_description.xml`. Время через существующий `RemainingTime.format`. Если позади меньше минуты — «прослушано меньше минуты из %1$s» (`book_desc_time_played_short`), а не «0 мин.».
- Строка обновляется вместе с остальной строкой времени: не чаще, чем меняется показанный текст (ключ `mTimeShown`). Лишних перерисовок раз в секунду быть не должно.
- Экран, «Продолжить», виджеты и статистика используют `RemainingTime` (`left`, `format`). Их поведение не меняется.
- Минимальный API 24. Коммиты только с файлами своей задачи, работа в отдельной ветке, не прямо в `master`.

## Решения владельца (06.12.2026)

1. **Где показывать:** отдельной строкой под полосой, как на схеме выше.
2. **Прослушанная книга** остаётся как сейчас: «прослушано · из 6 ч.». Новая строка только у начатой книги (`LEFT`).

---

### Задача 1. `played` в `RemainingTime.Line`

**Файлы:** `app/src/main/java/com/fanok/audiobooks/util/RemainingTime.java`, `app/src/test/java/com/fanok/audiobooks/util/RemainingTimeTest.java`.

**Интерфейс:** `public final long played` в `RemainingTime.Line` — секунды книги позади (при 1×). Для `TOTAL` — 0. Для `DONE` и `LEFT` — `behindMs / 1000` (не больше `total()`). Для `CHAPTER` — 0 (длины неизвестны, считать нечего). `left`, `permille`, `chapter` и `chapters` не меняются.

- [x] Тест `playedSumsWholeChaptersAndThePositionInTheCurrentOne`: главы 600/1200/900 с, глава 2 (индекс 1), позиция 300 000 мс → `played == 900`, `total() == 2700`.
- [x] Тест `playedDoesNotDependOnSpeed`: та же точка при скорости 1,0 и 1,5 даёт одинаковый `played` и разный `left`.
- [x] Тест `playedPastTheEndOfAShorterListIsTheLastChapterStart`: глава за концом списка (как `Checkpoint.clampTo`) → `played == starts[n - 1]`.
- [x] Тест `playedIsZeroWhereNothingIsKnown`: `TOTAL` (не начата, меньше `START_MS` в первой главе) и `CHAPTER` (одна длина 0) дают `played == 0`.
- [x] Запустить `.\gradlew.bat :app:testDebugUnitTest --tests 'com.fanok.audiobooks.util.RemainingTimeTest'`. Ожидаем RED: поля нет.
- [x] Добавить поле и вычисление в `at(...)`, не меняя порядок и смысл существующих полей. Повторить команду — GREEN, затем весь `:app:testDebugUnitTest`.
- [x] Закоммитить: `feat: expose the played part of a book in its time line`.

### Задача 2. Строка «прослушано X из Y» на странице книги

**Файлы:**
- `app/src/main/java/com/fanok/audiobooks/fragment/DescriptionBookFragment.java` (`showTime`, привязка и обнуление view).
- `app/src/main/res/layout/fragment_book_description.xml`, `app/src/main/res/layout-land/fragment_book_description.xml`, `app/src/main/res/layout-television/fragment_book_description.xml`.
- `app/src/main/res/values/strings_book_description.xml`.

**Интерфейс:** новый `TextView` `@+id/timePlayed` сразу под `timeProgressRow`, с тем же отступом слева (`@dimen/book_time_bar_inset`), цвет `?attr/subTextColor`, размер `@dimen/subTextSize`, одна строка, по умолчанию `gone`.

- [x] Разметка: добавить `timePlayed` во все три варианта страницы. На ТВ это текст, не цель фокуса.
- [x] `showTime()`: в состоянии `LEFT`, если `total() > 0`, показать `book_desc_time_played` (или `_short` при `played < 60`) с `format(played)` и `format(total())`. Иначе `gone`. Добавить текст в ключ `mTimeShown`, чтобы строка обновлялась только при изменении. Обнулить ссылку в `onDestroyView` рядом с `mTimeNote`.
- [x] Доступность: строка читается как есть; полоса по-прежнему `importantForAccessibility="no"`.
- [x] Собрать `:app:assembleDebug`, прогнать `:app:testDebugUnitTest` и `:app:lintDebug`. Новых предупреждений в изменённых файлах быть не должно.
- [ ] Проверить вручную на телефоне, планшете в альбомной ориентации и ТВ:
  - не начатая книга — как раньше;
  - начатая при 1× и при 1,1× — «осталось» меняется со скоростью, «прослушано из» нет;
  - во время воспроизведения строка обновляется примерно раз в минуту;
  - меньше минуты позади;
  - книга без длительностей глав — «гл. N из M», новой строки нет;
  - прослушанная книга — как раньше;
  - длинные значения («прослушано 12 ч. 59 мин. из 14 ч. 3 мин.») не обрезаются на телефоне в портрете.
- [ ] Ручная проверка владельцем. Сделано 06.12.2026 на эмуляторе (телефон, портрет, release-сборка поверх рабочей): «осталось 9 ч. 35 мин.» / «прослушано 2 мин. из 9 ч. 37 мин.»; «прослушано меньше минуты из 9 ч. 37 мин.» в одну строку не помещалось — строка теперь переносится (до 2 строк) во всех трёх раскладках. Тесты: `RemainingTimeTest` сначала не компилировался (поля нет), 1561 JVM-тест, lint без новых замечаний в изменённых строках. Сборка поставлена и на ТВ, там не смотрели.
- [x] Закоммитить: `feat: show played and total time on the book page`.
