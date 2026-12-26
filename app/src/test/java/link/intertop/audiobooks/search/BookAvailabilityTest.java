package link.intertop.audiobooks.search;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import link.intertop.audiobooks.BookRemovedException;
import link.intertop.audiobooks.pojo.BookPOJO;
import link.intertop.audiobooks.search.BookAvailability.Checked;
import link.intertop.audiobooks.search.BookAvailability.Result;
import link.intertop.audiobooks.search.BookAvailability.State;
import link.intertop.audiobooks.search.BookAvailability.Summary;
import link.intertop.audiobooks.search.SearchGrouper.Offer;
import io.reactivex.schedulers.Schedulers;
import io.reactivex.schedulers.TestScheduler;
import io.reactivex.subscribers.TestSubscriber;
import java.io.IOException;
import java.util.Arrays;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import org.junit.Test;

public class BookAvailabilityTest {

    private static Offer offer(Provider source, String url) {
        BookPOJO b = new BookPOJO();
        b.setName("Книга");
        b.setUrl(url);
        return new Offer(b, source, source.ordinal(), 0);
    }

    @Test public void onlyTheNoticeMakesABookRemoved() {
        assertEquals(State.REMOVED, BookAvailability.failed(new BookRemovedException("u")).state);
        assertEquals(State.UNKNOWN, BookAvailability.failed(new IllegalStateException("changed")).state);
        assertEquals(State.UNKNOWN, BookAvailability.failed(new IOException("no answer")).state);
        assertEquals(State.UNKNOWN, BookAvailability.failed(null).state);
    }

    @Test public void eachCardGetsItsOwnOutcome() {
        List<Checked> got = BookAvailability.check(Arrays.asList(offer(Provider.AKNIGA, "a"),
                offer(Provider.KNIGAVUHE, "b"), offer(Provider.IZIBUK, "c")), url -> {
            if (url.equals("b")) {
                throw new BookRemovedException(url);
            }
            if (url.equals("c")) {
                throw new IOException("reset");
            }
            return 33;
        }, Schedulers.trampoline(), Schedulers.computation()).toList().blockingGet();
        Map<String, Result> by = new HashMap<>();
        for (Checked c : got) {
            by.put(c.url, c.result);
        }
        assertEquals(3, by.size());
        assertEquals(State.AVAILABLE, by.get("a").state);
        assertEquals(33, by.get("a").chapters);
        assertEquals(State.REMOVED, by.get("b").state);
        assertEquals(State.UNKNOWN, by.get("c").state);
    }

    @Test public void neverMoreSitesAtOnceThanTheLimitAndOneCardOfASite() {
        AtomicInteger now = new AtomicInteger();
        AtomicInteger most = new AtomicInteger();
        AtomicInteger site = new AtomicInteger();
        AtomicInteger mostOfSite = new AtomicInteger();
        List<Offer> offers = new java.util.ArrayList<>();
        int i = 0;
        for (Provider p : Provider.values()) {
            if (i++ < 10) {
                offers.add(offer(p, "u" + i));
            }
        }
        offers.add(offer(offers.get(0).source, "same1"));
        offers.add(offer(offers.get(0).source, "same2"));
        BookAvailability.check(offers, url -> {
            most.accumulateAndGet(now.incrementAndGet(), Math::max);
            boolean same = url.startsWith("same") || url.equals("u1");
            if (same) {
                mostOfSite.accumulateAndGet(site.incrementAndGet(), Math::max);
            }
            Thread.sleep(30);
            if (same) {
                site.decrementAndGet();
            }
            now.decrementAndGet();
            return 1;
        }, Schedulers.io(), Schedulers.computation()).toList().blockingGet();
        assertTrue("at once: " + most.get(), most.get() <= BookAvailability.PARALLEL);
        assertEquals(1, mostOfSite.get());
    }

    @Test public void aSilentSiteIsUnknownInTime() {
        TestScheduler clock = new TestScheduler();
        TestSubscriber<Checked> sub = BookAvailability.check(Arrays.asList(offer(Provider.AKNIGA, "a")), url -> {
            Thread.sleep(60_000);
            return 1;
        }, Schedulers.io(), clock).test();
        clock.advanceTimeBy(10, TimeUnit.MINUTES);
        sub.awaitDone(5, TimeUnit.SECONDS).assertValueCount(1);
        assertEquals(State.UNKNOWN, sub.values().get(0).result.state);
    }

    @Test public void aSiteSilentTwiceIsNotAskedForTheRest() {
        AtomicInteger asked = new AtomicInteger();
        List<Offer> offers = new java.util.ArrayList<>();
        for (int i = 0; i < 6; i++) {
            offers.add(offer(Provider.AKNIGA, "a" + i));
        }
        offers.add(offer(Provider.IZIBUK, "b"));
        List<Checked> got = BookAvailability.check(offers, url -> {
            if (url.equals("b")) {
                return 5;
            }
            asked.incrementAndGet();
            throw new java.net.SocketTimeoutException();
        }, Schedulers.io(), Schedulers.computation()).toList().blockingGet();
        assertEquals(7, got.size());
        assertEquals(2, asked.get());
        for (Checked c : got) {
            assertEquals(c.url.equals("b") ? State.AVAILABLE : State.UNKNOWN, c.result.state);
        }
    }

    @Test public void aPagesOwnErrorSaysNothingOfTheSite() {
        assertEquals(0, BookAvailability.silence(new org.jsoup.HttpStatusException("gone", 404, "u")));
        assertEquals(0, BookAvailability.silence(new IllegalStateException("no player")));
        assertEquals(1, BookAvailability.silence(new java.io.UncheckedIOException(new IOException("reset"))));
    }

    @Test public void aMirrorIsASiteOfItsOwn() {
        Map<String, Result> results = new HashMap<>();
        results.put("a", BookAvailability.loaded(3));
        results.put("b", Result.REMOVED);
        Summary s = Summary.of(Arrays.asList(offer(Provider.IZIBUK, "a"), offer(Provider.KNIGOBLUD, "b")), results);
        assertEquals(2, s.sites);
        assertEquals(1, s.available);
        assertEquals(1, s.removed);
    }

    @Test public void theSummaryCountsSites() {
        List<Offer> offers = Arrays.asList(offer(Provider.AKNIGA, "a"), offer(Provider.AKNIGA, "a2"),
                offer(Provider.KNIGAVUHE, "b"), offer(Provider.IZIBUK, "c"));
        Map<String, Result> results = new HashMap<>();
        results.put("a", Result.REMOVED);
        results.put("a2", BookAvailability.loaded(3));
        results.put("b", Result.REMOVED);
        results.put("c", Result.CHECKING);
        Summary s = Summary.of(offers, results);
        assertEquals(3, s.sites);
        assertEquals(1, s.available); // a card of the site that plays outweighs its removed one
        assertEquals(1, s.removed);
        assertEquals(1, s.checking);
        assertEquals(0, s.unknown);
    }

    @Test public void aBookClosedToTheCountryIsAsGoodAsRemovedWhileItLasts() {
        Result r = BookAvailability.failed(new link.intertop.audiobooks.BookRestrictedException("u"));
        assertEquals(State.REMOVED, r.state);
        assertTrue("told apart, so that it is not written down as removed", r != Result.REMOVED);
        assertEquals(Result.REMOVED, BookAvailability.failed(new link.intertop.audiobooks.BookFragmentException("u")));
    }
}
