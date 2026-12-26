package link.intertop.audiobooks.search;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertSame;
import static org.junit.Assert.assertTrue;

import link.intertop.audiobooks.BookFragmentException;
import link.intertop.audiobooks.BookRemovedException;
import link.intertop.audiobooks.net.RateLimitedException;
import link.intertop.audiobooks.pojo.BookPOJO;
import link.intertop.audiobooks.search.BookAvailability.Result;

import org.junit.After;
import org.junit.Before;
import org.junit.Test;

import java.io.IOException;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;

import io.reactivex.disposables.Disposable;

public class PlayableCheckTest {

    private final Map<String, Result> known = new ConcurrentHashMap<>();
    private final List<String> asked = Collections.synchronizedList(new ArrayList<>());
    private final ExecutorService pool = Executors.newFixedThreadPool(4);
    private final PlayableCheck.Memory memory = new PlayableCheck.Memory() {
        @Override
        public Result known(String url) {
            return known.get(url);
        }

        @Override
        public void learn(String url, Result result) {
            if (result.state != BookAvailability.State.UNKNOWN) {
                known.put(url, result);
            }
        }
    };

    @Before
    public void setUp() {
        PlayableCheck.resume();
    }

    @After
    public void tearDown() {
        pool.shutdownNow();
        PlayableCheck.resume();
    }

    private static ProviderPage<BookPOJO> page(Provider p, String... names) {
        List<BookPOJO> books = new ArrayList<>();
        for (String name : names) {
            BookPOJO b = new BookPOJO();
            b.setName(name);
            b.setUrl(url(p, name));
            books.add(b);
        }
        return ProviderPage.of(books, true);
    }

    private static String url(Provider p, String name) {
        return p.server + "/" + name + ".html";
    }

    private static List<String> names(ProviderPage<BookPOJO> page) {
        List<String> out = new ArrayList<>();
        for (BookPOJO b : page.items) {
            out.add(b.getName());
        }
        return out;
    }

    private ProviderPage<BookPOJO> keep(Provider p, ProviderPage<BookPOJO> page, int most, long waitMs,
            PlayableCheck.Loader loader) throws IOException {
        return PlayableCheck.keep(p, page, book -> true, most, memory, url -> {
            asked.add(url);
            return loader.chapters(url);
        }, pool, waitMs);
    }

    @Test
    public void whatDoesNotPlayIsLeftOutAndTheSiteGoesOn() throws IOException {
        ProviderPage<BookPOJO> kept = keep(Provider.BIBLUS, page(Provider.BIBLUS, "whole", "trial", "removed", "odd"), 99,
                5_000, url -> {
            if (url.contains("trial")) {
                throw new BookFragmentException(url);
            }
            if (url.contains("removed")) {
                throw new BookRemovedException(url);
            }
            if (url.contains("odd")) {
                throw new IllegalStateException("a page this app cannot read");
            }
            return 5;
        });
        assertEquals("what could not be read stays", Arrays.asList("whole", "odd"), names(kept));
        assertTrue(kept.hasMore);
        asked.clear();
        keep(Provider.BIBLUS, page(Provider.BIBLUS, "whole", "trial"), 99, 5_000, url -> 1);
        assertEquals("known ones are not asked again", Collections.emptyList(), asked);
    }

    @Test
    public void aPageWithNothingToPlayIsNotTheEnd() throws IOException {
        ProviderPage<BookPOJO> kept = keep(Provider.KNIGOBLUD, page(Provider.KNIGOBLUD, "a", "b"), 99, 5_000, url -> {
            throw new BookRemovedException(url);
        });
        assertEquals(0, kept.items.size());
        assertEquals(ProviderPage.Status.OK, kept.status);
        assertTrue(kept.hasMore);
    }

    @Test
    public void aSiteThatMarksItsBooksIsNotAsked() throws IOException {
        ProviderPage<BookPOJO> page = page(Provider.IZIBUK, "a", "b");
        assertSame(page, keep(Provider.IZIBUK, page, 99, 5_000, url -> 1));
        assertEquals(Collections.emptyList(), asked);
    }

    @Test
    public void aSiteThatRefusesIsLeftAlone() throws IOException {
        ProviderPage<BookPOJO> page = page(Provider.OTRUB, "a", "b", "c", "d", "e", "f", "g", "h", "i", "j", "k", "l");
        assertEquals("all are shown", 12, keep(Provider.OTRUB, page, 99, 5_000, url -> {
            throw new RateLimitedException(url, 60);
        }).items.size());
        assertTrue("no more than were on their way", asked.size() <= PlayableCheck.PER_SITE);
        asked.clear();
        keep(Provider.OTRUB, page, 99, 5_000, url -> 1);
        assertEquals(Collections.emptyList(), asked);
        keep(Provider.BIBLUS, page(Provider.BIBLUS, "x"), 99, 5_000, url -> 1);
        assertEquals("another site is asked", 1, asked.size());
    }

    @Test
    public void onlySoManyOnACountedNetworkTheFirstOnes() throws IOException {
        keep(Provider.BIBLUS, page(Provider.BIBLUS, "a", "b", "c"), 1, 5_000, url -> 1);
        assertEquals(Collections.singletonList(url(Provider.BIBLUS, "a")), asked);
    }

    @Test
    public void aSlowAnswerDoesNotHoldTheListAndIsToldLater() throws Exception {
        CountDownLatch answer = new CountDownLatch(1);
        CountDownLatch told = new CountDownLatch(1);
        Disposable late = PlayableCheck.late().subscribe(more -> told.countDown());
        ProviderPage<BookPOJO> page = page(Provider.BIBLUS, "slow");
        ProviderPage<BookPOJO> kept = keep(Provider.BIBLUS, page, 99, 50, url -> {
            answer.await();
            throw new BookFragmentException(url);
        });
        assertEquals("shown for now", 1, kept.items.size());
        answer.countDown();
        assertTrue(told.await(5, TimeUnit.SECONDS));
        assertEquals(0, keep(Provider.BIBLUS, page, 99, 50, url -> 1).items.size());
        late.dispose();
    }
}
