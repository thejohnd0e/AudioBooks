package link.intertop.audiobooks.policy;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNull;

import java.util.HashMap;
import java.util.Map;
import org.junit.Test;

public class HiddenBooksMergeTest {

    private final Map<String, String> base = new HashMap<>();
    private final Map<String, String> mine = new HashMap<>();
    private final Map<String, String> theirs = new HashMap<>();

    /** The list {@code key} after a merge that, value by value, took the cloud's. */
    private String merged(String key) {
        Map<String, String> out = new HashMap<>(theirs);
        HiddenBooks.merge(base, mine, theirs, out);
        return out.get(key);
    }

    private void lists(String key, String b, String m, String t) {
        base.put(key, b);
        mine.put(key, m);
        theirs.put(key, t);
    }

    @Test
    public void twoDevicesEachAddAnAuthor() {
        lists(HiddenBooks.AUTHORS, "Иван Петров", "Иван Петров\nАнна Белова", "Иван Петров\nОлег Серов");
        assertEquals("Иван Петров\nОлег Серов\nАнна Белова", merged(HiddenBooks.AUTHORS));
    }

    @Test
    public void whatOneTookOutIsGoneAndWhatTheOtherAddedStays() {
        lists(HiddenBooks.SERIES, "Дозоры\nМетро", "Метро", "Дозоры\nМетро\nСталкер");
        assertEquals("Метро\nСталкер", merged(HiddenBooks.SERIES));
        lists(HiddenBooks.SERIES, "Дозоры\nМетро", "Дозоры\nМетро\nСталкер", "");
        assertEquals("Сталкер", merged(HiddenBooks.SERIES));
    }

    @Test
    public void theFirstSyncJoinsTheLists() {
        mine.put(HiddenBooks.WORDS, "маг\nтёмный");
        theirs.put(HiddenBooks.WORDS, "вампир\nТёмный");
        assertEquals("one word once, as the cloud writes it", "вампир\nТёмный\nмаг", merged(HiddenBooks.WORDS));
        mine.put(HiddenBooks.AUTHORS, "Лем Станислав");
        theirs.put(HiddenBooks.AUTHORS, "Станислав Лем\nАнна Белова");
        assertEquals("Станислав Лем\nАнна Белова", merged(HiddenBooks.AUTHORS));
    }

    @Test
    public void genresAreAListToo() {
        lists(HiddenBooks.TOPICS, "FANTASY", "FANTASY,HORROR", "FANTASY,OF_A_LATER_VERSION");
        assertEquals("FANTASY,OF_A_LATER_VERSION,HORROR", merged(HiddenBooks.TOPICS));
    }

    @Test
    public void aSideThatChangedNothingLeavesTheOthersListAsItIs() {
        lists(HiddenBooks.AUTHORS, "А Б", "А Б", "В Г");
        assertEquals("В Г", merged(HiddenBooks.AUTHORS));
        assertNull(merged(HiddenBooks.READERS));
    }

    /** Hidden on the phone and always shown on the tablet at the same time: as the cloud has it, never in both lists. */
    @Test
    public void anAuthorIsNotInTwoOppositeLists() {
        lists(HiddenBooks.AUTHORS, "", "Иван Петров\nАнна Белова", "Олег Серов");
        lists(HiddenBooks.KEPT_AUTHORS, "", "Лев Зимин", "Петров Иван");
        assertEquals("Олег Серов\nАнна Белова", merged(HiddenBooks.AUTHORS));
        assertEquals("Петров Иван\nЛев Зимин", merged(HiddenBooks.KEPT_AUTHORS));
    }
}
