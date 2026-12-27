package link.intertop.audiobooks.search;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertSame;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import link.intertop.audiobooks.download.BookDownloads;
import link.intertop.audiobooks.model.BookPlace;
import link.intertop.audiobooks.pojo.BookPOJO;
import link.intertop.audiobooks.search.BookAvailability.Result;
import link.intertop.audiobooks.search.SearchGrouper.Narration;
import link.intertop.audiobooks.search.SearchGrouper.Offer;
import org.junit.Test;

public class NarrationChoiceTest {

    private static final BookPlace STARTED = new BookPlace(true, 40, BookDownloads.NONE);
    private static final BookPlace HELD = new BookPlace(false, 0, BookDownloads.WHOLE);
    private static final BookPlace LISTENED = new BookPlace(true, 100, BookDownloads.NONE);

    private final Map<String, Result> results = new HashMap<>();
    private final Map<String, BookPlace> places = new HashMap<>();
    private final NarrationChoice choice = new NarrationChoice(results, places);
    private final Offer akniga = offer(Provider.AKNIGA, "Булдаков Олег");
    private final Offer izibuk = offer(Provider.IZIBUK, "Булдаков Олег");
    private final Offer biblus = offer(Provider.BIBLUS, "Булдаков Олег");
    private final List<Offer> sites = Arrays.asList(akniga, izibuk, biblus);

    private static Offer offer(Provider source, String reader) {
        BookPOJO b = new BookPOJO();
        b.setName("Кинжалы");
        b.setAutor("Эйкман Роберт");
        b.setArtist(reader);
        b.setUrl(source.server + "/" + reader.hashCode());
        return new Offer(b, source, source.ordinal(), 0);
    }

    @Test
    public void theFirstSiteOpensItUntilItProvesGoneOrSilent() {
        assertSame(akniga, choice.of(sites));
        results.put(akniga.url(), Result.CHECKING);
        assertSame(akniga, choice.of(sites));
        results.put(akniga.url(), Result.UNKNOWN);
        assertSame("a silent site would only show an error", izibuk, choice.of(sites));
        results.put(izibuk.url(), Result.REMOVED);
        assertSame(biblus, choice.of(sites));
        results.put(biblus.url(), Result.UNKNOWN);
        assertSame("all silent: the first of them", akniga, choice.of(sites));
    }

    @Test
    public void theSiteWhereItWasStartedKeepsThePlace() {
        places.put(biblus.url(), STARTED);
        places.put(izibuk.url(), HELD);
        assertSame(biblus, choice.of(sites));
        results.put(biblus.url(), Result.UNKNOWN);
        assertSame("a silent site still holds the place", biblus, choice.of(sites));
        places.put(akniga.url(), new BookPlace(true, 70, BookDownloads.NONE));
        assertSame("started twice: where more is behind", akniga, choice.of(sites));
        places.put(akniga.url(), LISTENED);
        assertSame("the one in progress before the finished one", biblus, choice.of(sites));
    }

    @Test
    public void aBookStartedJustNowIsStartedToo() {
        places.put(izibuk.url(), new BookPlace(true, 0, BookDownloads.NONE));
        assertSame(izibuk, choice.of(sites));
        places.put(izibuk.url(), new BookPlace(true, -1, BookDownloads.NONE));
        assertSame("its chapters are not known yet", izibuk, choice.of(sites));
    }

    @Test
    public void aDownloadedBookPlaysThoughItsSiteLostIt() {
        places.put(izibuk.url(), HELD);
        results.put(izibuk.url(), Result.REMOVED);
        assertSame(izibuk, choice.of(sites));
        assertEquals(3, choice.playable(sites).size());
        places.put(izibuk.url(), new BookPlace(false, 0, BookDownloads.PART));
        assertSame(akniga, choice.of(sites));
        assertEquals(Arrays.asList(akniga, biblus), choice.playable(sites));
    }

    @Test
    public void aPlaceOnARemovedPageDoesNotHoldTheRecording() {
        places.put(akniga.url(), STARTED);
        results.put(akniga.url(), Result.REMOVED);
        assertSame(izibuk, choice.of(sites));
        for (Offer o : sites) {
            results.put(o.url(), Result.REMOVED);
        }
        assertNull(choice.of(sites));
    }

    @Test
    public void theStartedRecordingStandsFirstAndTheGoneOneLeaves() {
        Offer other = offer(Provider.IZIBUK, "Платонов Антон");
        Offer third = offer(Provider.BIBLUS, "Абрамов Александр");
        List<Narration> all = new ArrayList<>();
        for (Offer o : Arrays.asList(akniga, other, third)) {
            all.add(new Narration(TextNorm.words(o.card.readers), "", Arrays.asList(o)));
        }
        assertEquals(all, choice.order(all));
        places.put(third.url(), STARTED);
        assertEquals(Arrays.asList(all.get(2), all.get(0), all.get(1)), choice.order(all));
        results.put(akniga.url(), Result.REMOVED);
        assertEquals(Arrays.asList(all.get(2), all.get(1)), choice.order(all));
    }
}
