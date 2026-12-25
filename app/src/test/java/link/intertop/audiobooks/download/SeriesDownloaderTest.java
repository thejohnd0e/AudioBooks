package link.intertop.audiobooks.download;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import link.intertop.audiobooks.net.RateLimitedException;
import link.intertop.audiobooks.pojo.SeriesPOJO;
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

    /** A shelf has books of many sites: the one that fails is left alone, the others are not. */
    @Test
    public void theOtherSitesOfAShelfGoOn() throws Exception {
        Site site = new Site();
        List<String> urls = Arrays.asList("https://limits.org/1", "https://down.org/1", "https://works.org/1",
                "https://limits.org/2", "https://down.org/2", "https://down.org/3", "https://down.org/4",
                "https://works.org/2");
        site.failures.put(urls.get(0), new RateLimitedException("https://limits.org/1", 0));
        for (String url : urls) {
            if (url.startsWith("https://down.org/")) {
                site.failures.put(url, new IOException("down"));
            }
        }
        SeriesDownloader.Result result = SeriesDownloader.queueAll(urls, site);
        assertEquals(Arrays.asList(urls.get(0), urls.get(1), urls.get(2), urls.get(4), urls.get(5), urls.get(7)),
                site.asked);
        assertEquals(2, result.queued);
        assertEquals(6, result.failed);
        assertEquals(5, site.pauses); // none for a book that is not asked for
        assertEquals(8, site.done);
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
        saved.shelf = "a1b2";
        SeriesDownloader.Saved after = saved.after(1, saved.left.subList(1, 3));
        assertEquals("a1b2", SeriesDownloader.Saved.decode(after.encode()).shelf);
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
