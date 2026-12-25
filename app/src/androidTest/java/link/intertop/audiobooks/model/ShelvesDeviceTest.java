package link.intertop.audiobooks.model;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import android.content.Context;
import androidx.test.core.app.ApplicationProvider;
import androidx.test.ext.junit.runners.AndroidJUnit4;
import link.intertop.audiobooks.pojo.BookPOJO;
import java.util.Collections;
import java.util.HashMap;
import java.util.Map;
import org.junit.After;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;

/** The stored shelves: the user's changes, a book leaving the favourites, a synced state, a backup. */
@RunWith(AndroidJUnit4.class)
public class ShelvesDeviceTest {

    private static final String URL = "https://example.com/shelves-test/book";
    private static final String NAME = "Тестовая полка";

    private Map<String, String> before;
    private BooksDBModel books;
    private BookPOJO book;

    @Before
    public void setUp() {
        Context context = ApplicationProvider.getApplicationContext();
        before = Shelves.entries();
        books = new BooksDBModel(context);
        book = new BookPOJO();
        book.setUrl(URL);
        book.setName("Книга на полке");
        books.addFavorite(book);
    }

    @After
    public void tearDown() {
        books.removeFavorite(book);
        Shelves.applySynced(Shelves.entries(), before);
    }

    @Test
    public void aBookLeavesItsShelvesWithTheFavorites_theShelfStays() {
        String id = Shelves.create(NAME);
        assertEquals("one shelf of a name", id, Shelves.create("тестовая  ПОЛКА"));
        Shelves.set(id, Collections.singletonList(URL), true);
        assertTrue(Shelves.has(id, URL));
        books.addFavorite(book); // refreshed, not removed
        assertTrue(Shelves.has(id, URL));
        books.removeFavorite(book);
        assertFalse(Shelves.has(id, URL));
        assertNotNull(Shelves.get(id));
        Shelves.delete(id);
        assertNull(Shelves.get(id));
    }

    @Test
    public void aDeletedShelfLeavesTheBookInTheFavorites() {
        String id = Shelves.create(NAME);
        Shelves.set(id, Collections.singletonList(URL), true);
        Shelves.delete(id);
        assertFalse(Shelves.has(id, URL));
        assertTrue(books.inFavorite(URL));
    }

    @Test
    public void aSyncedStateIsTaken_aChangeMadeMeanwhileStays() {
        String id = Shelves.create(NAME);
        Map<String, String> mine = Shelves.entries();
        Map<String, String> merged = new HashMap<>(mine);
        merged.put("s:" + id, "1|С другого устройства");
        merged.put("b:" + id + "|" + URL, "2");
        Shelves.rename(id, "Переименована тут");
        assertTrue(Shelves.applySynced(mine, merged));
        assertEquals("Переименована тут", Shelves.get(id).name);
        assertTrue(Shelves.has(id, URL));
        assertFalse("nothing more to take", Shelves.applySynced(merged, merged));
    }

    @Test
    public void aBackupBringsTheShelvesBack() {
        String id = Shelves.create(NAME);
        Shelves.set(id, Collections.singletonList(URL), true);
        Map<String, String> backup = Shelves.entries();
        Shelves.delete(id);
        Shelves.restore(backup);
        assertEquals(NAME, Shelves.get(id).name);
        assertTrue(Shelves.has(id, URL));
    }
}
