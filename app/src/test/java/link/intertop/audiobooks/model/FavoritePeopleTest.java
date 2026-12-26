package link.intertop.audiobooks.model;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotEquals;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import link.intertop.audiobooks.room.FavoritePersonEntity;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import org.junit.Test;

public class FavoritePeopleTest {

    /** A series is one name in order: case, ё and punctuation aside; its numbers tell two series apart. */
    @Test
    public void aSeriesKeyKeepsItsWordsInOrderAndItsNumbers() {
        assertEquals(FavoritePeople.key(FavoritePeople.SERIES, "Тёмная Башня"),
                FavoritePeople.key(FavoritePeople.SERIES, "  тёмная башня. "));
        assertEquals(FavoritePeople.key(FavoritePeople.SERIES, "Тёмная башня"),
                FavoritePeople.key(FavoritePeople.SERIES, "Темная башня"));
        assertNotEquals(FavoritePeople.key(FavoritePeople.SERIES, "Метро 2033"),
                FavoritePeople.key(FavoritePeople.SERIES, "Метро 2035"));
        assertNull(FavoritePeople.key(FavoritePeople.SERIES, " — "));
        assertEquals("the book's place some sites add is not the series' name",
                FavoritePeople.key(FavoritePeople.SERIES, "Автостопом по Галактике (1)"),
                FavoritePeople.key(FavoritePeople.SERIES, "Автостопом по Галактике (2)"));
        assertEquals(FavoritePeople.key(FavoritePeople.SERIES, "Метро 2033"),
                FavoritePeople.key(FavoritePeople.SERIES, "Метро 2033 (3)"));
        assertEquals("people keep their own key", FavoritePeople.key("Стивен Кинг"),
                FavoritePeople.key(FavoritePeople.AUTHOR, "Кинг Стивен"));
    }

    @Test
    public void keyIgnoresWordOrderCaseAndYo() {
        assertNotNull(FavoritePeople.key("Стивен Кинг"));
        assertEquals(FavoritePeople.key("Стивен Кинг"), FavoritePeople.key("Кинг Стивен"));
        assertEquals(FavoritePeople.key("Стивен Кинг"), FavoritePeople.key("  КИНГ,  стивен "));
        assertEquals(FavoritePeople.key("Пётр Алёшин"), FavoritePeople.key("Петр Алешин"));
    }

    @Test
    public void keyKeepsInitialsAndWholeNames() {
        assertNotEquals(FavoritePeople.key("А. Толстой"), FavoritePeople.key("Л. Толстой"));
        assertNotEquals(FavoritePeople.key("Толстой"), FavoritePeople.key("А. Толстой"));
        assertNotEquals(FavoritePeople.key("Булгаков"), FavoritePeople.key("Михаил Булгаков"));
        assertNotEquals(FavoritePeople.key("Котов"), FavoritePeople.key("Котова"));
        assertEquals(FavoritePeople.key("Л.Н. Толстой"), FavoritePeople.key("Толстой Л. Н."));
    }

    @Test
    public void keyDropsPatronymicAndKeepsHyphenatedSurname() {
        assertEquals(FavoritePeople.key("Иван Иванов"), FavoritePeople.key("Иванов Иван Иванович"));
        assertEquals(FavoritePeople.key("Василий Немирович-Данченко"),
                FavoritePeople.key("Немирович-Данченко Василий Иванович"));
        assertNotEquals(FavoritePeople.key("Салтыков-Щедрин"), FavoritePeople.key("Салтыков"));
    }

    @Test
    public void keyIsNullWithoutLetters() {
        assertNull(FavoritePeople.key(null));
        assertNull(FavoritePeople.key(""));
        assertNull(FavoritePeople.key("   "));
        assertNull(FavoritePeople.key(" , — "));
    }

    @Test
    public void splitKeepsSpellingAndOrder() {
        assertEquals(Arrays.asList("Иванов", "Петров"), FavoritePeople.split("Иванов, Петров и др."));
        assertEquals(Arrays.asList("Иванов И.И.", "Петров", "Сидоров", "Кузнецов", "Смирнов"),
                FavoritePeople.split(" Иванов И.И. / Петров & Сидоров; Кузнецов и Смирнов "));
        assertEquals(Arrays.asList("Ёлкин Пётр", "Немирович-Данченко"),
                FavoritePeople.split("Ёлкин Пётр,Немирович-Данченко"));
        assertEquals(Collections.singletonList("Стивен Кинг"), FavoritePeople.split("Стивен Кинг"));
    }

    @Test
    public void splitDropsEmptiesAndRepeats() {
        assertTrue(FavoritePeople.split(null).isEmpty());
        assertTrue(FavoritePeople.split("").isEmpty());
        assertTrue(FavoritePeople.split("  ").isEmpty());
        assertEquals(Arrays.asList("Иванов", "Петров"), FavoritePeople.split("Иванов,, ; Петров, —"));
        assertEquals(Collections.singletonList("Стивен Кинг"), FavoritePeople.split("Стивен Кинг, Кинг Стивен"));
    }

    private static FavoritePersonEntity row(int id, String name, String key, String urls, long addedAt) {
        FavoritePersonEntity e = new FavoritePersonEntity();
        e.id = id;
        e.kind = FavoritePeople.AUTHOR;
        e.name = name;
        e.personKey = key;
        e.urls = urls;
        e.addedAt = addedAt;
        return e;
    }

    @Test
    public void rekeyHealsStaleKeysAndMergesOnePersonsRowsIntoTheOldest() {
        String king = FavoritePeople.key("Стивен Кинг");
        List<FavoritePersonEntity> rows = Arrays.asList( // newest first, as getAll
                row(4, "Кинг Стивен", "[кинг, стивен, эдвин]|[]", "https://izib.uk/author123", 400),
                row(3, "Петров", FavoritePeople.key("Петров"), "", 300),
                row(2, "Иван Сидоров", "[иван, иванович, сидоров]|[]", "", 200),
                row(1, "Стивен Кинг", king, "https://akniga.org/author/king/\nhttps://izib.uk/other", 100));
        List<Integer> replaced = new ArrayList<>();
        List<FavoritePersonEntity> healed = FavoritePeople.rekey(rows, replaced);
        assertEquals(Arrays.asList(1, 4, 2), replaced);
        assertEquals(2, healed.size());

        FavoritePersonEntity merged = healed.get(0);
        assertEquals(1, merged.id);
        assertEquals("Стивен Кинг", merged.name);
        assertEquals(king, merged.personKey);
        assertEquals(100, merged.addedAt);
        assertEquals("the oldest's page wins per site", "https://akniga.org/author/king/\nhttps://izib.uk/other",
                merged.urls);

        FavoritePersonEntity rekeyed = healed.get(1);
        assertEquals(2, rekeyed.id);
        assertEquals(FavoritePeople.key("Иван Сидоров"), rekeyed.personKey);
        assertEquals(200, rekeyed.addedAt);

        FavoritePersonEntity second = row(7, "Ведьмак (2)", "ведьмак 2", "https://yakniga.org/b/2", 700);
        FavoritePersonEntity first = row(6, "Ведьмак (1)", "ведьмак 1", "https://izib.uk/art1", 600);
        second.kind = first.kind = FavoritePeople.SERIES;
        List<Integer> places = new ArrayList<>();
        List<FavoritePersonEntity> one = FavoritePeople.rekey(Arrays.asList(second, first), places);
        assertEquals(Arrays.asList(6, 7), places);
        assertEquals(1, one.size());
        assertEquals("a series followed from its first and its second book is one", "Ведьмак", one.get(0).name);
        assertEquals("ведьмак", one.get(0).personKey);

        List<Integer> none = new ArrayList<>();
        assertTrue("rows of today's keys stay", FavoritePeople.rekey(Collections.singletonList(
                row(3, "Петров", FavoritePeople.key("Петров"), "", 300)), none).isEmpty());
        assertTrue(none.isEmpty());
    }
}
