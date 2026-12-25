package link.intertop.audiobooks.model;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

import link.intertop.audiobooks.pojo.TimeStartPOJO;
import link.intertop.audiobooks.service.Checkpoint;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import org.junit.Test;

/** Where the player resumes the books of a restored backup. */
public class BackupPlacesTest {

    private static final String A = "https://akniga.org/a", B = "https://akniga.org/b";

    private static TimeStartPOJO row(String url, String chapter, int seconds) {
        TimeStartPOJO row = new TimeStartPOJO();
        row.setUrl(url);
        row.setName(chapter);
        row.setTime(seconds);
        return row;
    }

    @Test
    public void aBackupWithTitlesOnlyGivesTheChapterOfThatTitle() {
        List<Checkpoint> places = BackupPlaces.places(null, Arrays.asList(row(A, "03", 754), row(B, "gone", 9)),
                url -> url.equals(A) ? Arrays.asList("01", "02", "03", "04") : Collections.singletonList("01"));
        assertEquals(Collections.singletonList(new Checkpoint(A, 2, 754_000)), places);
        assertEquals("a later place of another device wins", 0, places.get(0).at);
    }

    @Test
    public void theExactPlaceGoesBeforeTheTitle() {
        Map<String, String> exact = Collections.singletonMap(A, new Checkpoint(A, 1, 1_234, 99).serialize());
        List<Checkpoint> places = BackupPlaces.places(exact, Collections.singletonList(row(A, "01", 7)),
                url -> Arrays.asList("01", "02"));
        assertEquals(Collections.singletonList(new Checkpoint(A, 1, 1_234)), places);
        assertEquals(99, places.get(0).at);
    }

    @Test
    public void aBackupWithoutPlacesGivesNone() {
        assertTrue(BackupPlaces.places(null, null, url -> Collections.emptyList()).isEmpty());
        assertTrue(BackupPlaces.places(null, Collections.singletonList(row(A, "01", 7)),
                url -> Collections.emptyList()).isEmpty());
    }
}
