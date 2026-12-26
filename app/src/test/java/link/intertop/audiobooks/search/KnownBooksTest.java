package link.intertop.audiobooks.search;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.DataInputStream;
import java.io.DataOutputStream;
import java.io.IOException;

public class KnownBooksTest {

    private static final int DAY = 20_000;
    private final KnownBooks books = new KnownBooks();

    @Test
    public void eachIsBelievedForItsDays() {
        assertTrue(books.put("https://a/1", 12, DAY));
        assertTrue(books.put("https://a/2", KnownBooks.REMOVED, DAY));
        assertFalse("nothing new", books.put("https://a/1", 12, DAY));
        assertEquals(Integer.valueOf(12), books.get("https://a/1", DAY + KnownBooks.AVAILABLE_DAYS - 1));
        assertNull(books.get("https://a/1", DAY + KnownBooks.AVAILABLE_DAYS));
        assertEquals(Integer.valueOf(KnownBooks.REMOVED), books.get("https://a/2", DAY + KnownBooks.REMOVED_DAYS - 1));
        assertNull(books.get("https://a/2", DAY + KnownBooks.REMOVED_DAYS));
        assertNull("the clock went back", books.get("https://a/1", DAY - 1));
        assertNull(books.get("https://a/3", DAY));
    }

    @Test
    public void itSurvivesARestartWithoutWhatIsStale() throws IOException {
        books.put("https://a/1", 12, DAY);
        books.put("https://a/2", KnownBooks.REMOVED, DAY);
        ByteArrayOutputStream bytes = new ByteArrayOutputStream();
        books.write(new DataOutputStream(bytes), DAY);
        KnownBooks again = new KnownBooks();
        again.read(new DataInputStream(new ByteArrayInputStream(bytes.toByteArray())), DAY + 10);
        assertNull(again.get("https://a/1", DAY + 10));
        assertEquals(Integer.valueOf(KnownBooks.REMOVED), again.get("https://a/2", DAY + 10));
    }

    @Test
    public void theLongestUnaskedGoFirst() {
        books.put("https://a/first", 1, DAY);
        books.put("https://a/second", 1, DAY);
        books.get("https://a/first", DAY);
        for (int i = 0; i < KnownBooks.MAX - 1; i++) {
            books.put("https://a/" + i, 1, DAY);
        }
        assertEquals(Integer.valueOf(1), books.get("https://a/first", DAY));
        assertNull(books.get("https://a/second", DAY));
    }
}
