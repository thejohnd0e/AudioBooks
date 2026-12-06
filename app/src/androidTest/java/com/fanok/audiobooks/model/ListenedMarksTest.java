package com.fanok.audiobooks.model;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import android.content.Context;
import android.content.SharedPreferences;
import android.os.Handler;
import android.os.Looper;
import androidx.test.ext.junit.runners.AndroidJUnit4;
import androidx.test.platform.app.InstrumentationRegistry;
import java.util.Collections;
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

    @Test
    public void mergeKeepsTheLaterChangeOfEachBook() {
        ListenedMarks.mark(context, A);
        long mine = ListenedMarks.entries(context).get(A);
        Map<String, Long> theirs = new HashMap<>();
        theirs.put(A, -(mine - 1_000)); // taken off on the other device before it was marked here
        theirs.put(B, mine + 1_000); // marked on the other device only
        assertTrue(ListenedMarks.merge(context, theirs));
        assertTrue("the later mark stays", ListenedMarks.isMarked(context, A));
        assertTrue(ListenedMarks.isMarked(context, B));

        theirs.clear();
        theirs.put(A, -(mine + 2_000)); // then taken off there, later
        assertTrue(ListenedMarks.merge(context, theirs));
        assertFalse(ListenedMarks.isMarked(context, A));
        assertFalse("nothing later: nothing changes", ListenedMarks.merge(context, theirs));
    }

    @Test
    public void mergeIgnoresEmptyValues() {
        Map<String, Long> theirs = new HashMap<>();
        theirs.put(A, 0L);
        theirs.put("", 5L);
        assertFalse(ListenedMarks.merge(context, theirs));
        assertFalse(ListenedMarks.merge(context, Collections.<String, Long>emptyMap()));
        assertFalse(ListenedMarks.entries(context).containsKey(A));
    }

    @Test
    public void replaceAllMakesTheMarksThoseOfTheBackup() {
        ListenedMarks.mark(context, A);
        Map<String, Long> backup = new HashMap<>();
        backup.put(B, -5L);
        ListenedMarks.replaceAll(context, backup);
        assertFalse("a mark the backup lacks is gone", ListenedMarks.entries(context).containsKey(A));
        assertEquals(Long.valueOf(-5), ListenedMarks.entries(context).get(B));
        assertFalse(ListenedMarks.isMarked(context, B));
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
