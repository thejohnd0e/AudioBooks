package link.intertop.audiobooks.reviews;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import link.intertop.audiobooks.net.FakePrefs;
import java.util.Arrays;
import java.util.Collections;
import org.junit.Test;

public class ReviewSettingsTest {

    @Test
    public void defaultsEnableAllWithLitresFirst() {
        FakePrefs prefs = new FakePrefs();
        assertTrue(ReviewSettings.isAnyEnabled(prefs));
        assertEquals(ReviewSource.LITRES, ReviewSettings.priority(prefs));
        assertEquals(
                Arrays.asList(ReviewSource.LITRES, ReviewSource.FANTLAB, ReviewSource.LIVELIB),
                ReviewSettings.orderedEnabled(prefs));
    }

    @Test
    public void priorityMovesSelectedSourceFirst() {
        FakePrefs prefs = new FakePrefs();
        prefs.edit().putString(ReviewSettings.KEY_PRIORITY, "fantlab").apply();
        assertEquals(
                Arrays.asList(ReviewSource.FANTLAB, ReviewSource.LITRES, ReviewSource.LIVELIB),
                ReviewSettings.orderedEnabled(prefs));
    }

    @Test
    public void disabledSourcesAreExcludedEvenIfPriority() {
        FakePrefs prefs = new FakePrefs();
        prefs.edit()
                .putString(ReviewSettings.KEY_PRIORITY, "fantlab")
                .putBoolean(ReviewSettings.KEY_FANTLAB, false)
                .putBoolean(ReviewSettings.KEY_LITRES, false)
                .apply();
        assertEquals(Collections.singletonList(ReviewSource.LIVELIB), ReviewSettings.orderedEnabled(prefs));
        assertTrue(ReviewSettings.isAnyEnabled(prefs));

        prefs.edit().putBoolean(ReviewSettings.KEY_LIVELIB, false).apply();
        assertFalse(ReviewSettings.isAnyEnabled(prefs));
        assertTrue(ReviewSettings.orderedEnabled(prefs).isEmpty());
    }
}
