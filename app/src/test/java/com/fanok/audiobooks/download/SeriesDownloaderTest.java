package com.fanok.audiobooks.download;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import com.fanok.audiobooks.net.RateLimitedException;
import com.fanok.audiobooks.pojo.SeriesPOJO;
import java.io.IOException;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import org.junit.Test;

public class SeriesDownloaderTest {

    private static final String OPEN = "https://knigavuhe.org/book/vtoraja/";

    private static SeriesPOJO entry(String url) {
        SeriesPOJO entry = new SeriesPOJO();
        entry.setName("Книга");
        if (!url.isEmpty()) {
            entry.setUrl(url);
        }
        return entry;
    }

    @Test
    public void theOpenBookTakesItsPlaceAndEveryBookIsThereOnce() {
        List<String> books = SeriesDownloader.books(OPEN, Arrays.asList(
                entry("https://knigavuhe.org/book/pervaja/"), entry(""), entry(OPEN),
                entry("https://knigavuhe.org/book/pervaja"), entry("https://example.com/book/chuzhaja/"),
                entry("https://knigavuhe.org/book/tretja/")));
        assertEquals(Arrays.asList("https://knigavuhe.org/book/pervaja/", OPEN, "https://knigavuhe.org/book/tretja/"),
                books);
    }

    @Test
    public void noSeriesNoBooks() {
        assertTrue(SeriesDownloader.books(OPEN, Collections.emptyList()).isEmpty());
    }

    /** Books that fail as told; the others queue a chapter, "held" none. */
    private static final class Site implements SeriesDownloader.Steps {
        final Map<String, Exception> failures = new HashMap<>();
        final List<String> asked = new ArrayList<>();
        int pauses;
        int done;
        int stopAfter = Integer.MAX_VALUE;

        @Override
        public int queue(String url) throws Exception {
            asked.add(url);
            if (failures.containsKey(url)) {
                throw failures.get(url);
            }
            return url.equals("held") ? 0 : 1;
        }

        @Override
        public boolean stopped() {
            return asked.size() >= stopAfter;
        }

        @Override
        public void done(int books) {
            done = books;
        }

        @Override
        public void pause() {
            pauses++;
        }
    }

    @Test
    public void everyBookIsQueuedWithAPauseBetween() throws Exception {
        Site site = new Site();
        SeriesDownloader.Result result = SeriesDownloader.queueAll(Arrays.asList("a", "held", "b"), site);
        assertEquals(2, result.queued);
        assertEquals(0, result.failed);
        assertNull(result.error);
        assertEquals(2, site.pauses);
        assertEquals(3, site.done);
    }

    @Test
    public void aFailedBookIsPassedOver() throws Exception {
        Site site = new Site();
        site.failures.put("b", new RuntimeException(new IOException("gone"))); // as a blocking call wraps it
        SeriesDownloader.Result result = SeriesDownloader.queueAll(Arrays.asList("a", "b", "c"), site);
        assertEquals(2, result.queued);
        assertEquals(1, result.failed);
        assertTrue(result.error instanceof IOException);
    }

    @Test
    public void aSiteThatLimitsRequestsIsLeftAlone() throws Exception {
        Site site = new Site();
        site.failures.put("b", new RuntimeException(new RateLimitedException("https://knigavuhe.org/", 0)));
        SeriesDownloader.Result result = SeriesDownloader.queueAll(Arrays.asList("a", "b", "c", "d"), site);
        assertEquals(Arrays.asList("a", "b"), site.asked);
        assertEquals(1, result.queued);
        assertEquals(3, result.failed);
    }

    @Test
    public void aSiteThatKeepsFailingIsLeftAlone() throws Exception {
        Site site = new Site();
        for (String url : Arrays.asList("a", "b", "c", "d")) {
            site.failures.put(url, new IOException("down"));
        }
        SeriesDownloader.Result result = SeriesDownloader.queueAll(Arrays.asList("a", "b", "c", "d", "e"), site);
        assertEquals(SeriesDownloader.FAILURES_IN_A_ROW, site.asked.size());
        assertEquals(5, result.failed);
    }

    @Test
    public void booksWithNothingToPlayDoNotStopTheRest() throws Exception {
        Site site = new Site();
        for (String url : Arrays.asList("a", "b", "c", "d")) {
            site.failures.put(url, new BookDownloader.Refusal(null));
        }
        SeriesDownloader.Result result = SeriesDownloader.queueAll(Arrays.asList("a", "b", "c", "d", "e"), site);
        assertEquals(1, result.queued);
        assertEquals(4, result.failed);
    }

    @Test
    public void stoppedByTheUser() throws Exception {
        Site site = new Site();
        site.stopAfter = 1;
        SeriesDownloader.Result result = SeriesDownloader.queueAll(Arrays.asList("a", "b", "c"), site);
        assertEquals(1, result.queued);
        assertEquals(0, result.failed);
    }

    /** What is left of a series survives the process: the same books, in order, with the count of those done. */
    @Test
    public void theRestOfASeriesIsKeptAndReadBack() {
        SeriesDownloader.Saved saved = new SeriesDownloader.Saved();
        saved.series = Arrays.asList("a", "b", "c", "d");
        saved.total = 3;
        saved.left = Arrays.asList("b", "c", "d");
        SeriesDownloader.Saved after = saved.after(1, saved.left.subList(1, 3));
        SeriesDownloader.Saved back = SeriesDownloader.Saved.decode(after.encode());
        assertEquals(Arrays.asList("a", "b", "c", "d"), back.series);
        assertEquals(3, back.total);
        assertEquals(1, back.done);
        assertEquals(Arrays.asList("c", "d"), back.left);
    }

    /** Nothing kept, or something that cannot be read: there is nothing to go on with. */
    @Test
    public void nothingOrBrokenIsNoSeries() {
        assertNull(SeriesDownloader.Saved.decode(null));
        assertNull(SeriesDownloader.Saved.decode(""));
        assertNull(SeriesDownloader.Saved.decode("{not json"));
        assertNull(SeriesDownloader.Saved.decode("{\"total\":2}"));
    }
}
