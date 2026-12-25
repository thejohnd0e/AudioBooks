package link.intertop.audiobooks.model;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import android.content.Context;
import android.content.SharedPreferences;
import android.os.Handler;
import android.os.Looper;
import androidx.test.ext.junit.runners.AndroidJUnit4;
import androidx.test.platform.app.InstrumentationRegistry;
import java.util.HashMap;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicReference;
import org.junit.After;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;

/** Marks put and taken off by hand, kept with their times so that a cloud sync keeps the later change. */
@RunWith(AndroidJUnit4.class)
public class ListenedMarksTest {

    private static final String A = "https://example.com/listened-marks-test/a";
    private static final String B = "https://example.com/listened-marks-test/b";

    private Context context;

    private void clear() {
        context.getSharedPreferences(ListenedMarks.FILE, Context.MODE_PRIVATE).edit().remove(A).remove(B).commit();
    }

    @Before
    public void setUp() {
        context = InstrumentationRegistry.getInstrumentation().getTargetContext();
        clear();
    }

    @After
    public void tearDown() {
        clear();
    }

    @Test
    public void markAndUnmark() {
        assertFalse(ListenedMarks.isMarked(context, A));
        ListenedMarks.mark(context, A);
        assertTrue(ListenedMarks.isMarked(context, A));
        assertFalse(ListenedMarks.isMarked(context, B));
        assertTrue(ListenedMarks.unmark(context, A));
        assertFalse(ListenedMarks.isMarked(context, A));
        assertFalse("nothing to take off", ListenedMarks.unmark(context, A));
    }

    @Test
    public void anUnmarkIsKeptWithItsTime() {
        long before = System.currentTimeMillis();
        ListenedMarks.mark(context, A);
        ListenedMarks.unmark(context, A);
        Long value = ListenedMarks.entries(context).get(A);
        assertTrue("kept as taken off, with when: " + value, value != null && value <= -before);
    }

    @Test
    public void unmarkingAnUnmarkedBookWritesNothing() {
        ListenedMarks.unmark(context, B);
        assertFalse(ListenedMarks.entries(context).containsKey(B));
    }

    @Test
    public void markedIsASnapshotOfTheMarkedOnly() {
        ListenedMarks.mark(context, A);
        ListenedMarks.mark(context, B);
        ListenedMarks.unmark(context, B);
        Set<String> marked = ListenedMarks.marked(context);
        assertTrue(marked.contains(A));
        assertFalse(marked.contains(B));
        ListenedMarks.unmark(context, A);
        assertTrue("a snapshot, not the live marks", marked.contains(A));
    }

    /**
     * A restore makes the marks those of the backup, stamped now where they change: the backup's old times would lose
     * to the cloud's newer ones at the next sync and quietly undo the restore.
     */
    @Test
    public void restoreMakesTheMarksThoseOfTheBackupStampedNow() {
        ListenedMarks.mark(context, A);
        long before = System.currentTimeMillis();
        Map<String, Long> backup = new HashMap<>();
        backup.put(B, 5L); // marked long ago
        ListenedMarks.restore(context, backup);
        assertFalse("a mark the backup lacks is taken off", ListenedMarks.isMarked(context, A));
        assertTrue(ListenedMarks.value(context, A) <= -before);
        assertTrue(ListenedMarks.isMarked(context, B));
        assertTrue("stamped now, not with the backup's time", ListenedMarks.value(context, B) >= before);

        long kept = ListenedMarks.value(context, B);
        ListenedMarks.restore(context, backup);
        assertEquals("no change, no new time", kept, ListenedMarks.value(context, B));
    }

    /** A synced state is taken where the book's value is still the one the sync read; one changed since stays. */
    @Test
    public void applySyncedTakesOnlyWhatDidNotChangeMeanwhile() {
        ListenedMarks.mark(context, A);
        long read = ListenedMarks.value(context, A);
        Map<String, Long> mine = new HashMap<>(), merged = new HashMap<>();
        mine.put(A, read);
        merged.put(A, -(read - 10)); // taken off elsewhere, by a clock behind this one
        merged.put(B, 7L);
        ListenedMarks.applySynced(context, mine, merged);
        assertFalse(ListenedMarks.isMarked(context, A));
        assertTrue(ListenedMarks.isMarked(context, B));

        ListenedMarks.unmark(context, B); // changed here while the sync ran
        Map<String, Long> seen = new HashMap<>(), stale = new HashMap<>();
        seen.put(B, 7L);
        stale.put(B, 9L);
        ListenedMarks.applySynced(context, seen, stale);
        assertFalse("the change made here meanwhile stays", ListenedMarks.isMarked(context, B));
    }

    @Test
    public void aListenerHearsTheChangedBook() throws Exception {
        CountDownLatch heard = new CountDownLatch(1);
        AtomicReference<String> url = new AtomicReference<>();
        SharedPreferences.OnSharedPreferenceChangeListener listener = (prefs, key) -> {
            if (A.equals(key)) {
                url.set(key);
                heard.countDown();
            }
        };
        new Handler(Looper.getMainLooper()).post(() -> ListenedMarks.addListener(context, listener));
        InstrumentationRegistry.getInstrumentation().waitForIdleSync();
        try {
            ListenedMarks.mark(context, A);
            assertTrue(heard.await(5, TimeUnit.SECONDS));
            assertEquals(A, url.get());
        } finally {
            ListenedMarks.removeListener(context, listener);
        }
    }
}
