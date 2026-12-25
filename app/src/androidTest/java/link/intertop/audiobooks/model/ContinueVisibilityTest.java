package link.intertop.audiobooks.model;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotEquals;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import android.content.Context;
import androidx.test.ext.junit.runners.AndroidJUnit4;
import androidx.test.platform.app.InstrumentationRegistry;
import link.intertop.audiobooks.pojo.BookPOJO;
import link.intertop.audiobooks.pojo.TimeStartPOJO;
import link.intertop.audiobooks.room.AppDatabase;
import link.intertop.audiobooks.room.HistoryEntity;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import org.junit.After;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;

/**
 * A book hidden from «Продолжить слушать» is skipped before the limit and comes back with its place; an old hide token
 * cannot undo a newer hide; the media browser still sees every started book.
 */
@RunWith(AndroidJUnit4.class)
public class ContinueVisibilityTest {

    private static final String A = "https://example.com/continue-visibility-test/a";
    private static final String B = "https://example.com/continue-visibility-test/b";
    /** Far in the future, so the test books are the newest in the history of a device with real books. */
    private static final long LATER = System.currentTimeMillis() + 10L * 365 * 24 * 3600 * 1000;

    private Context context;
    private BooksDBModel books;
    private AudioDBModel position;

    private static BookPOJO book(String url, String name) {
        BookPOJO book = new BookPOJO();
        book.setUrl(url);
        book.setName(name);
        return book;
    }

    private static TimeStartPOJO place(String url, String chapter, int seconds) {
        TimeStartPOJO place = new TimeStartPOJO();
        place.setUrl(url);
        place.setName(chapter);
        place.setTime(seconds);
        return place;
    }

    private static List<String> urls(List<ContinueListening.Item> items) {
        List<String> urls = new ArrayList<>();
        for (ContinueListening.Item item : items) {
            urls.add(item.book.getUrl());
        }
        return urls;
    }

    @Before
    public void setUp() {
        context = InstrumentationRegistry.getInstrumentation().getTargetContext();
        books = new BooksDBModel(context);
        position = new AudioDBModel(context);
        clean();
        books.addHistory(book(B, "Книга Б"), LATER);
        books.addHistory(book(A, "Книга А"), LATER + 1000);
        position.add(place(A, "Глава 3", 125));
        position.add(place(B, "Глава 1", 40));
    }

    @After
    public void tearDown() {
        clean();
        position.closeDB();
        books.closeDB();
    }

    private void clean() {
        reveal(A);
        reveal(B);
        books.removeHistory(book(A, "x"));
        books.removeHistory(book(B, "x"));
        context.getSharedPreferences(ListenedMarks.FILE, Context.MODE_PRIVATE).edit().remove(A).remove(B).commit();
    }

    /** Takes off whatever mark the book has, by its current token. */
    private void reveal(String url) {
        String token = ContinueVisibility.hiddenToken(context, url);
        if (token != null) {
            ContinueVisibility.reveal(context, url, token);
        }
    }

    @Test
    public void hiddenBookIsSkippedBeforeLimitAndCanBeRestored() {
        assertEquals(Collections.singletonList(A), urls(ContinueModel.load(context, 1)));

        String token = ContinueVisibility.hide(context, A);
        assertNotNull(token);
        assertEquals(Collections.singletonList(B), urls(ContinueModel.load(context, 1)));
        assertEquals(Collections.singletonList(A), urls(ContinueModel.loadForMediaBrowser(context, 1)));

        assertTrue(ContinueVisibility.reveal(context, A, token));
        assertEquals(Collections.singletonList(A), urls(ContinueModel.load(context, 1)));
        assertEquals("Глава 3", position.getName(A));
        assertEquals(125, position.getTime(A));
        boolean inHistory = false;
        for (HistoryEntity row : AppDatabase.getDatabase(context).historyDao().getAll()) {
            inHistory |= A.equals(row.toPojo().getUrl());
        }
        assertTrue("the history lost the book", inHistory);
    }

    @Test
    public void oldTokenCannotRevealNewHide() {
        String first = ContinueVisibility.hide(context, A);
        String second = ContinueVisibility.hide(context, A);
        assertNotEquals(first, second);

        assertFalse(ContinueVisibility.reveal(context, A, first));
        assertFalse(ContinueVisibility.reveal(context, A, null));
        assertEquals(second, ContinueVisibility.hiddenToken(context, A));

        Context other = InstrumentationRegistry.getInstrumentation().getTargetContext().getApplicationContext();
        assertEquals(second, ContinueVisibility.hiddenToken(other, A));
        assertTrue(ContinueVisibility.reveal(other, A, second));
        assertNull(ContinueVisibility.hiddenToken(context, A));
    }

    @Test
    public void aMarkedBookIsSkippedBeforeTheLimitEvenInTheMediaBrowser() {
        ListenedMarks.mark(context, A);
        assertEquals(Collections.singletonList(B), urls(ContinueModel.load(context, 1)));
        assertEquals("listened, not hidden: Auto leaves it out too", Collections.singletonList(B),
                urls(ContinueModel.loadForMediaBrowser(context, 1)));

        ListenedMarks.unmark(context, A);
        assertEquals(Collections.singletonList(A), urls(ContinueModel.load(context, 1)));
        assertEquals("the place is kept", 125, position.getTime(A));
    }

    @Test
    public void aMarkedBookIsInTheHistorysListenedOnly() {
        ListenedMarks.mark(context, A);
        FavoriteModel model = new FavoriteModel(context);
        assertTrue(urlsOf(model.getHistory(HistoryFilter.STATUS_FINISHED, 0).blockingFirst()).contains(A));
        assertFalse(urlsOf(model.getHistory(HistoryFilter.STATUS_LISTENING, 0).blockingFirst()).contains(A));
        assertFalse(urlsOf(model.getHistory(HistoryFilter.STATUS_NOT_STARTED, 0).blockingFirst()).contains(A));
    }

    private static List<String> urlsOf(List<BookPOJO> books) {
        List<String> urls = new ArrayList<>();
        for (BookPOJO book : books) {
            urls.add(book.getUrl());
        }
        return urls;
    }
}
