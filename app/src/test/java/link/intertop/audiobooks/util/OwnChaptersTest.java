package link.intertop.audiobooks.util;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertSame;
import static org.junit.Assert.assertTrue;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import link.intertop.audiobooks.pojo.AudioPOJO;
import link.intertop.audiobooks.room.BooksAudioEntity;
import link.intertop.audiobooks.service.Checkpoint;
import org.junit.Test;

public class OwnChaptersTest {
    private static final List<BooksAudioEntity> NEW = Collections.emptyList();

    /** {@code startsAndTitles}: milliseconds, title, … */
    private static Mp4Chapters inside(long seconds, Object... startsAndTitles) {
        List<Mp4Chapters.Chapter> list = new ArrayList<>();
        for (int i = 0; i < startsAndTitles.length; i += 2) {
            list.add(new Mp4Chapters.Chapter(((Number) startsAndTitles[i]).longValue(), (String) startsAndTitles[i + 1]));
        }
        return new Mp4Chapters(list, seconds * 1000);
    }

    private static String text(List<OwnChapters.Chapter> chapters) {
        StringBuilder text = new StringBuilder();
        for (OwnChapters.Chapter c : chapters) {
            text.append(c.url).append(' ').append(c.name).append(' ').append(c.start).append("..").append(c.end)
                    .append('=').append(c.seconds).append('\n');
        }
        return text.toString();
    }

    private static List<BooksAudioEntity> rows(List<OwnChapters.Chapter> chapters) {
        List<BooksAudioEntity> rows = new ArrayList<>();
        for (OwnChapters.Chapter c : chapters) {
            rows.add(row(c.url, c.name, c.start, c.end, c.seconds));
        }
        return rows;
    }

    private static BooksAudioEntity row(String url, String name, int start, int end, int seconds) {
        BooksAudioEntity row = new BooksAudioEntity();
        row.urlAudio = url;
        row.nameAudio = name;
        row.timeStart = start;
        row.timeEnd = end;
        row.time = seconds;
        return row;
    }

    private static List<OwnChapters.Chapter> one(Mp4Chapters inside) {
        return OwnChapters.of(Arrays.asList("a"), Arrays.asList("Книга"), Arrays.asList(inside), NEW);
    }

    @Test
    public void aFileBecomesItsChapters() {
        assertEquals("a Пролог 0..312=312\na Глава 1 312..900=588\na Глава 3 900..-1=300\n",
                text(one(inside(1200, 1500, "Пролог", 312_480, "Глава 1", 900_000, ""))));
    }

    @Test
    public void aFileWithoutAListIsOneChapter() {
        assertEquals("a Книга -1..-1=0\n", text(one(inside(1200))));
        assertEquals("a Книга -1..-1=0\n", text(one(inside(1200, 0, "Вся книга"))));
        assertEquals("a Книга -1..-1=0\n", text(one(null)));
        // every entry but one is past the end
        assertEquals("a Книга -1..-1=0\n", text(one(inside(1200, 0, "1", 1_200_000, "2", 9_000_000, "3"))));
    }

    @Test
    public void noChapterIsEmptyOrGoesBack() {
        assertEquals("a Глава 1 0..60=60\na Глава 2 60..-1=0\n", // of an unknown length
                text(one(inside(0, 0, "Заставка", 700, "Глава 1", 60_000, "Глава 2", 30_000, "?"))));
        assertEquals("a Глава 1 0..60=60\na Глава 2 60..-1=40\n", // the silence before the first has no name
                text(one(inside(100, 0, "", 5_000, "Глава 1", 60_000, "Глава 2"))));
    }

    @Test
    public void everyNameIsTheOnlyOne() {
        List<String> files = Arrays.asList("a", "b", "c");
        List<String> names = Arrays.asList("Том 1", "Том 2", "Послесловие");
        assertEquals("a Глава 1 · Том 1 0..60=60\na Глава 2 60..-1=40\n"
                        + "b Глава 1 · Том 2 0..60=60\nb Глава 1 · Том 2 (2) 60..70=10\nb Конец 70..-1=30\n"
                        + "c Послесловие -1..-1=0\n",
                text(OwnChapters.of(files, names, Arrays.asList(inside(100, 0, "Глава 1", 60_000, "Глава 2"),
                        inside(100, 0, "Глава 1", 60_000, "Глава 1", 70_000, "Конец"), inside(100)), NEW)));
    }

    @Test
    public void readAgainNothingChanges() {
        Mp4Chapters list = inside(1200, 0, "Пролог", 312_480, "Глава 1");
        List<BooksAudioEntity> rows = rows(one(list));
        assertTrue(OwnChapters.sameParts(rows, one(list)));
        assertEquals(Arrays.asList("a"), OwnChapters.files(rows));
        // a file that could not be read this time keeps its chapters
        assertTrue(OwnChapters.sameParts(rows, OwnChapters.of(Arrays.asList("a"), Arrays.asList("Книга"),
                Collections.<Mp4Chapters>singletonList(null), rows)));
        assertFalse(OwnChapters.sameParts(rows, one(inside(1200))));
        // and one that is a single chapter the length the player learned
        assertEquals("a Книга -1..-1=77\n", text(OwnChapters.of(Arrays.asList("a"), Arrays.asList("Книга"),
                Arrays.asList(inside(0)), Arrays.asList(row("a", "Книга", -1, -1, 77)))));
    }

    private static void assertPlace(int index, long ms, OwnChapters.Place place) {
        assertEquals(index + " " + ms, place.index + " " + place.ms);
    }

    @Test
    public void aPlaceStaysAtItsSecondOfItsFile() {
        BooksAudioEntity first = row("a", "Том 1", -1, -1, 0);
        BooksAudioEntity second = row("b", "Том 2", -1, -1, 0);
        List<BooksAudioEntity> divided = Arrays.asList(row("a", "1", 0, 60, 60), row("a", "2", 60, -1, 40),
                row("b", "3", 0, 100, 100), row("b", "4", 100, 200, 100), row("b", "5", 200, -1, 0));
        assertPlace(0, 59_999, OwnChapters.move(first, 59_999, divided));
        assertPlace(1, 0, OwnChapters.move(first, 60_000, divided));
        assertPlace(1, 39_500, OwnChapters.move(first, 99_500, divided));
        assertPlace(3, 1_234, OwnChapters.move(second, 101_234, divided));
        // and back, when the file is another one now
        assertPlace(1, 101_234, OwnChapters.move(divided.get(3), 1_234, Arrays.asList(first, second)));
        assertNull(OwnChapters.move(row("gone", "", -1, -1, 0), 5, divided));
    }

    @Test
    public void aListReadBeforeTheFilesWereDividedIsNotThatOfTheRows() {
        List<BooksAudioEntity> rows = Arrays.asList(row("a", "1", 0, 60, 60), row("a", "2", 60, -1, 40),
                row("b", "3", -1, -1, 0));
        assertTrue(OwnChapters.isListOf(
                Arrays.asList(chapter("a", 0, 60), chapter("a", 60, -1), chapter("b", -1, -1)), rows));
        // a downloaded chapter is a file of its own
        assertTrue(OwnChapters.isListOf(
                Arrays.asList(chapter("a", 0, 60), chapter("/copy/2.m4a", -1, -1), chapter("b", -1, -1)), rows));
        assertFalse(OwnChapters.isListOf(Arrays.asList(chapter("a", -1, -1), chapter("b", -1, -1)), rows));
        assertFalse(OwnChapters.isListOf(
                Arrays.asList(chapter("a", -1, -1), chapter("a", 60, -1), chapter("b", -1, -1)), rows));
    }

    private static AudioPOJO chapter(String url, int start, int finish) {
        AudioPOJO chapter = new AudioPOJO();
        chapter.setUrl(url);
        chapter.setTimeStart(start);
        chapter.setTimeFinish(finish);
        return chapter;
    }

    @Test
    public void aPlaceKeptBeforeTheFileWasDividedIsFound() {
        List<AudioPOJO> list = Arrays.asList(chapter("a", 0, 60), chapter("a", 60, 100), chapter("a", 100, -1),
                chapter("b", -1, -1));
        Checkpoint at = OwnChapters.within(new Checkpoint("book", 0, 75_500, 9), list);
        assertEquals("1 15500 9", at.chapterIndex + " " + at.positionMs + " " + at.at);
        at = OwnChapters.within(new Checkpoint("book", 0, 5_000_000, 9), list);
        assertEquals("2 4900000", at.chapterIndex + " " + at.positionMs);
        for (Checkpoint in : Arrays.asList(new Checkpoint("book", 0, 60_400), new Checkpoint("book", 2, 9_999_999),
                new Checkpoint("book", 3, 9_999_999), new Checkpoint("book", 9, 1))) {
            assertSame(in, OwnChapters.within(in, list));
        }
    }
}
