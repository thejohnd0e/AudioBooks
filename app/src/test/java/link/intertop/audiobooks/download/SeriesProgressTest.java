package link.intertop.audiobooks.download;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import java.util.Arrays;
import java.util.Collections;
import org.junit.Test;

public class SeriesProgressTest {

    private static final DownloadStatus.Live LIVE = new DownloadStatus.Live(false, false, 1_000, 0);

    private static DownloadStatus book(int state, long bytes, long length, int done, int selected, int total) {
        return DownloadStatus.compute(Collections.singletonList(
                new DownloadStatus.Part("a", state, bytes, length, DownloadStatus.UNKNOWN, 0, null)),
                done, selected, total, LIVE);
    }

    private static DownloadStatus held() {
        return DownloadStatus.compute(Collections.emptyList(), 10, 10, 10, LIVE);
    }

    private static DownloadStatus none() {
        return DownloadStatus.compute(Collections.emptyList(), 0, 0, 0, LIVE);
    }

    @Test
    public void oneHeldOneHalfWayOneWaitingOneUnread() {
        SeriesProgress p = SeriesProgress.of(Arrays.asList(held(),
                book(DownloadStatus.STATE_DOWNLOADING, 0, 0, 5, 10, 10),
                book(DownloadStatus.STATE_QUEUED, 0, 0, 0, 10, 10), none()));
        assertEquals(4, p.books);
        assertEquals(1, p.booksDone);
        assertEquals(37, p.percent);
        assertEquals(DownloadStatus.DOWNLOADING, p.state);
        assertTrue(p.isRunning());
    }

    @Test
    public void aBookOfOneStreamMovesByBytes() {
        SeriesProgress p = SeriesProgress.of(Arrays.asList(
                book(DownloadStatus.STATE_DOWNLOADING, 50, 100, 0, 10, 10), none()));
        assertEquals(25, p.percent);
    }

    @Test
    public void everyBookHeld() {
        SeriesProgress p = SeriesProgress.of(Arrays.asList(held(), held()));
        assertEquals(DownloadStatus.COMPLETE, p.state);
        assertEquals(100, p.percent);
        assertFalse(p.isRunning());
    }

    @Test
    public void afterAFailureTheSeriesMayBeStartedAgain() {
        SeriesProgress p = SeriesProgress.of(Arrays.asList(held(),
                book(DownloadStatus.STATE_FAILED, 0, 0, 0, 10, 10)));
        assertEquals(DownloadStatus.FAILED, p.state);
        assertFalse(p.isRunning());
    }

    @Test
    public void nothingDownloaded() {
        SeriesProgress p = SeriesProgress.of(Arrays.asList(none(), none()));
        assertEquals(DownloadStatus.NONE, p.state);
        assertEquals(0, p.percent);
        assertFalse(p.isRunning());
    }
}
