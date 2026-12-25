package link.intertop.audiobooks.model;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import java.util.Arrays;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import org.junit.Test;

public class ShelvesTest {

    private static final String A = "https://example.com/a", B = "https://example.com/b";

    @Test
    public void names_areComparedAsPeopleTypeThem() {
        assertTrue(Shelves.sameName("Фантастика", "  фантастика "));
        assertTrue(Shelves.sameName("Для  ребёнка", "для ребенка"));
        assertFalse(Shelves.sameName("Стихи", "Стих"));
        assertEquals("", Shelves.cleanName(" \n "));
        assertEquals(Shelves.MAX_NAME, Shelves.cleanName(String.join("", Collections.nCopies(60, "я"))).length());
    }

    @Test
    public void shelves_inTheOrderTheyWereMade_badEntriesLeftOut() {
        Map<String, String> entries = new HashMap<>();
        entries.put("s:2", "20|Классика");
        entries.put("s:1", "10|С | чертой");
        entries.put("s:3", "x|Без даты");
        entries.put("s:4", "30| ");
        entries.put("b:1|" + A, "5");
        List<Shelves.Shelf> shelves = Shelves.shelves(entries);
        assertEquals(2, shelves.size());
        assertEquals("С | чертой", shelves.get(0).name);
        assertEquals("Классика", shelves.get(1).name);
    }

    @Test
    public void bookOf_isNullForAShelf() {
        assertEquals(A + "?x=1|2", Shelves.bookOf("b:1|" + A + "?x=1|2"));
        assertNull(Shelves.bookOf("s:1"));
    }

    /** Made on two devices, «Стихи» is one shelf with the books of both, the one made first. */
    @Test
    public void normalized_joinsShelvesOfOneName() {
        Map<String, String> entries = new HashMap<>();
        entries.put("s:late", "20|стихи");
        entries.put("s:first", "10|Стихи");
        entries.put("b:late|" + A, "21");
        entries.put("b:first|" + A, "11");
        entries.put("b:late|" + B, "22");
        Map<String, String> expected = new HashMap<>();
        expected.put("s:first", "10|Стихи");
        expected.put("b:first|" + A, "11");
        expected.put("b:first|" + B, "22");
        assertEquals(expected, Shelves.normalized(entries, null));
        assertEquals(expected, Shelves.normalized(expected, Arrays.asList(A, B)));
    }

    @Test
    public void normalized_dropsBooksOfNoShelfAndNoFavorites() {
        Map<String, String> entries = new HashMap<>();
        entries.put("s:1", "10|Стихи");
        entries.put("b:1|" + A, "1");
        entries.put("b:1|" + B, "1");
        entries.put("b:gone|" + A, "1");
        Map<String, String> out = Shelves.normalized(entries, Collections.singletonList(A));
        assertEquals(2, out.size());
        assertTrue(out.containsKey("s:1") && out.containsKey("b:1|" + A));
    }
}
