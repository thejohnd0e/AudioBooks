package link.intertop.audiobooks.policy;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNull;

import org.junit.Test;

public class BookBoostTest {

    @Test
    public void serialize_noBoostHasNoEntryAndTheRestIsClamped() {
        assertNull(BookBoost.serialize(0));
        assertNull(BookBoost.serialize(-10));
        assertEquals("150", BookBoost.serialize(150));
        assertEquals("700", BookBoost.serialize(900));
    }

    @Test
    public void parse_readsWhatSerializeWritesAndNothingElse() {
        assertEquals(150, BookBoost.parse(BookBoost.serialize(150)));
        assertEquals(0, BookBoost.parse(null));
        assertEquals(0, BookBoost.parse(""));
        assertEquals(0, BookBoost.parse("loud"));
        assertEquals(0, BookBoost.parse("-5"));
        assertEquals(0, BookBoost.parse("701"));
    }
}
