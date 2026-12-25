package link.intertop.audiobooks.util;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assume.assumeTrue;

import android.content.Context;
import android.content.Intent;
import android.database.Cursor;
import android.media.tv.TvContract;
import android.os.Build;
import android.os.SystemClock;
import androidx.test.ext.junit.runners.AndroidJUnit4;
import androidx.test.platform.app.InstrumentationRegistry;
import link.intertop.audiobooks.model.AudioDBModel;
import link.intertop.audiobooks.model.AudioListDBModel;
import link.intertop.audiobooks.model.BooksDBModel;
import link.intertop.audiobooks.model.ContinueVisibility;
import link.intertop.audiobooks.pojo.AudioListPOJO;
import link.intertop.audiobooks.pojo.BookPOJO;
import link.intertop.audiobooks.pojo.TimeStartPOJO;
import java.net.URISyntaxException;
import org.junit.After;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;

/**
 * The «Продолжить» row of the Android TV home screen ends as the last hide or undo left the book, however quickly they
 * came one after another; a book that comes back keeps its progress. Reads only this app's rows (the provider scopes
 * them to the package) and knows the book by the URL in the row's intent. Skipped off a TV and below API 26.
 */
@RunWith(AndroidJUnit4.class)
public class WatchNextVisibilityTest {

    /** Far in the future, so the test book is the newest in a history that has real books. */
    private static final long LATER = System.currentTimeMillis() + 10L * 365 * 24 * 3600 * 1000;
    private static final String CHAPTER = "Глава 1";

    private Context context;
    private String url;

    @Before
    public void setUp() {
        context = InstrumentationRegistry.getInstrumentation().getTargetContext();
        assumeTrue("Watch Next needs API 26", Build.VERSION.SDK_INT >= Build.VERSION_CODES.O);
        assumeTrue("Watch Next is a TV's", Tv.is(context));
        Cursor probe = context.getContentResolver().query(TvContract.WatchNextPrograms.CONTENT_URI,
                new String[]{TvContract.WatchNextPrograms._ID}, null, null, null);
        assumeTrue("no TV provider on this device", probe != null);
        probe.close();

        url = "https://test.invalid/watch-next/" + SystemClock.elapsedRealtimeNanos();
        BookPOJO book = new BookPOJO();
        book.setUrl(url);
        book.setName("Книга для Watch Next");
        BooksDBModel history = new BooksDBModel(context);
        history.addHistory(book, LATER);
        history.closeDB();
        AudioDBModel places = new AudioDBModel(context);
        TimeStartPOJO place = new TimeStartPOJO();
        place.setUrl(url);
        place.setName(CHAPTER);
        place.setTime(30); //of 120 s: 25 %
        places.add(place);
        places.closeDB();
        AudioListPOJO row = new AudioListPOJO();
        row.setBookUrl(url);
        row.setBookName("Книга для Watch Next");
        row.setAudioName(CHAPTER);
        row.setAudioUrl("https://test.invalid/watch-next/1.mp3");
        row.setTime(120);
        AudioListDBModel chapters = new AudioListDBModel(context);
        chapters.add(row);
        chapters.closeDB();
    }

    @After
    public void tearDown() throws Exception {
        if (url == null) {
            return;
        }
        ContinueVisibility.reveal(context, url, ContinueVisibility.hiddenToken(context, url));
        BookPOJO book = new BookPOJO();
        book.setUrl(url);
        BooksDBModel history = new BooksDBModel(context);
        history.removeHistory(book);
        history.closeDB();
        AudioListDBModel chapters = new AudioListDBModel(context);
        chapters.remove(url);
        chapters.closeDB();
        AudioDBModel places = new AudioDBModel(context);
        places.remove(url);
        places.closeDB();
        //the row as the app's state is without the test book
        WatchNext.sync(context);
        WatchNext.awaitQueued();
    }

    @Test
    public void watchNextMatchesLastHideOrUndo() throws Exception {
        WatchNext.sync(context);
        WatchNext.awaitQueued();
        Long progress = rowProgress();
        assertNotNull("the book is not in the row", progress);

        String first = ContinueVisibility.hide(context, url);
        WatchNext.sync(context);
        WatchNext.awaitQueued();
        assertNull("a hidden book stayed in the row", rowProgress());

        //show → hide → undo → hide, each with its sync, as fast as the screen could send them
        ContinueVisibility.reveal(context, url, first);
        WatchNext.sync(context);
        String second = ContinueVisibility.hide(context, url);
        WatchNext.sync(context);
        ContinueVisibility.reveal(context, url, second);
        WatchNext.sync(context);
        String last = ContinueVisibility.hide(context, url);
        WatchNext.sync(context);
        WatchNext.awaitQueued();
        assertNull("the row does not end as the last hide left it", rowProgress());

        //the undo of that last hide brings the book back with its progress
        ContinueVisibility.reveal(context, url, last);
        WatchNext.sync(context);
        WatchNext.awaitQueued();
        assertEquals(progress, rowProgress());
    }

    /** The progress of the test book's row, null without a row. */
    private Long rowProgress() throws URISyntaxException {
        try (Cursor cursor = context.getContentResolver().query(TvContract.WatchNextPrograms.CONTENT_URI,
                new String[]{TvContract.WatchNextPrograms.COLUMN_INTENT_URI,
                        TvContract.WatchNextPrograms.COLUMN_LAST_PLAYBACK_POSITION_MILLIS}, null, null, null)) {
            assertNotNull(cursor);
            while (cursor.moveToNext()) {
                String intent = cursor.getString(0);
                if (intent != null
                        && url.equals(Intent.parseUri(intent, Intent.URI_INTENT_SCHEME)
                        .getStringExtra(WatchNext.EXTRA_BOOK_URL))) {
                    return cursor.isNull(1) ? -1L : cursor.getLong(1);
                }
            }
            return null;
        }
    }
}
