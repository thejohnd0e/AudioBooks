package link.intertop.audiobooks.model;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.TimeZone;
import org.junit.Test;

public class ListenedExportTest {

    private static final TimeZone UTC = TimeZone.getTimeZone("UTC");
    // 2026-06-15 12:00:00 UTC
    private static final long DATE_MS = 1781524800000L;

    @Test
    public void formatFromKeyAndFileName() {
        assertEquals(ListenedExport.Format.CSV, ListenedExport.Format.fromKey("csv"));
        assertEquals(ListenedExport.Format.MARKDOWN, ListenedExport.Format.fromKey("MD"));
        assertEquals(ListenedExport.Format.TXT, ListenedExport.Format.fromKey("txt"));
        assertEquals(ListenedExport.Format.CSV, ListenedExport.Format.fromKey(null));
        assertEquals(ListenedExport.Format.CSV, ListenedExport.Format.fromKey("unknown"));

        assertEquals("Прослушанные книги.csv",
                ListenedExport.Format.CSV.fileName(ListenedExport.Scope.FINISHED));
        assertEquals("История книг.md",
                ListenedExport.Format.MARKDOWN.fileName(ListenedExport.Scope.ALL_HISTORY));
        assertEquals("История книг.txt",
                ListenedExport.Format.TXT.fileName(ListenedExport.Scope.ALL_HISTORY));
    }

    @Test
    public void toCsvIncludesBomHeaderAndEscaping() {
        List<ListenedExport.Entry> entries = Arrays.asList(
                new ListenedExport.Entry(
                        "https://example.com/b1",
                        "Книга, \"Первая\"\nЧасть 1",
                        "Иван Иванов",
                        "Пётр Петров",
                        "Цикл, 1",
                        "12:34",
                        DATE_MS,
                        true,
                        null,
                        null),
                new ListenedExport.Entry(
                        "https://example.com/b2",
                        "Вторая книга",
                        null,
                        null,
                        null,
                        null,
                        0L,
                        false,
                        null,
                        null));

        String csv = ListenedExport.format(
                ListenedExport.Format.CSV, entries, ListenedExport.Scope.ALL_HISTORY, UTC);

        assertTrue(csv.startsWith("\uFEFF"));
        String body = csv.substring(1);
        String expected = "Дата,Название,Автор,Серия,Чтец,Длительность,Статус,Ссылка,Заметка\r\n"
                + "2026-06-15,\"Книга, \"\"Первая\"\"\nЧасть 1\",Иван Иванов,\"Цикл, 1\",Пётр Петров,12:34,Прослушана,https://example.com/b1,\r\n"
                + ",Вторая книга,,,,,В процессе,https://example.com/b2,\r\n";
        assertEquals(expected, body);
    }

    @Test
    public void toMarkdownFormatsTableLinksAndEscapesSpecialChars() {
        List<ListenedExport.Entry> entries = Collections.singletonList(
                new ListenedExport.Entry(
                        "https://example.com/book (1)",
                        "Тайна [А] | Б",
                        "Автор | 1",
                        "Чтец",
                        "Серия",
                        "05:10",
                        DATE_MS,
                        true,
                        null,
                        null));

        String md = ListenedExport.format(
                ListenedExport.Format.MARKDOWN, entries, ListenedExport.Scope.FINISHED, UTC);

        assertTrue(md.startsWith("# Прослушанные книги\n\n"));
        assertTrue(md.contains("| 2026-06-15 | [Тайна \\[А\\] \\| Б](https://example.com/book%20(1%29) | Автор \\| 1 | Серия | Чтец | 05:10 | Прослушана |"));
    }

    @Test
    public void toMarkdownEmptyList() {
        String md = ListenedExport.format(
                ListenedExport.Format.MARKDOWN, Collections.emptyList(), ListenedExport.Scope.ALL_HISTORY, UTC);
        assertEquals("# История книг\n\n*Список пока пуст.*\n", md);
    }

    @Test
    public void toTxtOmitsBlankFieldsAndHandlesEmpty() {
        List<ListenedExport.Entry> entries = Arrays.asList(
                new ListenedExport.Entry(
                        "https://example.com/1",
                        "Первая",
                        "Автор",
                        "Чтец",
                        "Цикл",
                        "10:00",
                        DATE_MS,
                        true,
                        null,
                        null),
                new ListenedExport.Entry(
                        "https://example.com/2",
                        "Без метаданных",
                        null,
                        null,
                        null,
                        null,
                        0L,
                        false,
                        null,
                        null));

        String txt = ListenedExport.format(
                ListenedExport.Format.TXT, entries, ListenedExport.Scope.ALL_HISTORY, UTC);

        String expected = "История книг\n\n"
                + "1. [2026-06-15] Первая — Автор (Цикл) | Чтец: Чтец | 10:00 | Прослушана\n"
                + "   https://example.com/1\n"
                + "2. Без метаданных | В процессе\n"
                + "   https://example.com/2\n";
        assertEquals(expected, txt);

        String empty = ListenedExport.format(
                ListenedExport.Format.TXT, Collections.emptyList(), ListenedExport.Scope.FINISHED, UTC);
        assertEquals("Прослушанные книги\n\nСписок пока пуст.\n", empty);
        assertFalse(empty.contains("1."));
    }

    private static ListenedExport.Entry entry(String url, long dateMs, boolean finished, String note) {
        return new ListenedExport.Entry(url, "Книга", "Автор", null, null, null, dateMs, finished, null, note);
    }

    @Test
    public void notesGoIntoEveryFormat() {
        List<ListenedExport.Entry> entries = Arrays.asList(
                entry("https://example.com/1", DATE_MS, true, "Понравилась,\nчитает отлично | да"),
                entry("https://example.com/2", 0L, false, null));

        assertTrue(ListenedExport.format(ListenedExport.Format.CSV, entries, ListenedExport.Scope.FINISHED, UTC)
                .contains("https://example.com/1,\"Понравилась,\nчитает отлично | да\"\r\n"));
        String md = ListenedExport.format(ListenedExport.Format.MARKDOWN, entries, ListenedExport.Scope.FINISHED, UTC);
        assertTrue(md.contains("| Статус | Заметка |\n|---|---|---|---|---|---|---|---|\n"));
        assertTrue(md.contains("| Прослушана | Понравилась, читает отлично \\| да |\n"));
        assertTrue(md.contains("| В процессе |  |\n"));
        String txt = ListenedExport.format(ListenedExport.Format.TXT, entries, ListenedExport.Scope.FINISHED, UTC);
        assertTrue(txt.contains("   https://example.com/1\n   Заметка: Понравилась,\n   читает отлично | да\n2. "));
        assertTrue(txt.endsWith("   https://example.com/2\n"));
    }

    @Test
    public void theDiaryAddsUnfinishedBooksWithANote() {
        List<ListenedExport.Entry> diary = ListenedExport.withNoted(
                Arrays.asList(entry("f1", 30, true, null), entry("f2", 10, true, "Хорошая")),
                Arrays.asList(entry("f1", 30, true, null), entry("h1", 20, false, "Бросил"),
                        entry("h2", 15, false, null), entry("f2", 10, true, "Хорошая")));
        StringBuilder urls = new StringBuilder();
        for (ListenedExport.Entry e : diary) {
            urls.append(e.urlBook).append(' ');
        }
        assertEquals("f1 h1 f2 ", urls.toString());
    }
}
