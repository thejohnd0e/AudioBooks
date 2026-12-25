package link.intertop.audiobooks.search;

import static org.junit.Assert.assertEquals;

import link.intertop.audiobooks.model.FavoritePeople;
import link.intertop.audiobooks.pojo.BookPOJO;
import link.intertop.audiobooks.pojo.SeriesPOJO;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import org.junit.Test;

public class ReleaseCheckSeriesTest {

    private static SeriesPOJO item(String name, String url) {
        SeriesPOJO s = new SeriesPOJO();
        s.setName(name);
        if (!url.isEmpty()) {
            s.setUrl(url);
        }
        s.setPhoto("https://site/cover.jpg");
        return s;
    }

    /** The books of a series page; the page's own row without a link, and a row without a name, are no books. */
    @Test
    public void aSeriesPageGivesItsLinkedBooks() {
        List<BookPOJO> books = ReleaseCheck.seriesBooks(Arrays.asList(
                item("Книга 1", "https://knigavuhe.org/book/one/"),
                item("Книга 2", ""),
                item(" ", "https://knigavuhe.org/book/three/"),
                item(" Книга 4 ", "https://knigavuhe.org/book/four/")));
        assertEquals(2, books.size());
        assertEquals("Книга 1", books.get(0).getName());
        assertEquals("https://knigavuhe.org/book/four/", books.get(1).getUrl());
        assertEquals("Книга 4", books.get(1).getName());
        assertEquals("https://site/cover.jpg", books.get(1).getPhoto());
    }

    /** The first looks at people no longer favourite are forgotten; a person's key may hold a "|" itself. */
    @Test
    public void theFirstLookAtSomeoneNoLongerFavouriteIsForgotten() {
        FavoritePeople.Person king = new FavoritePeople.Person(FavoritePeople.AUTHOR, "Стивен Кинг",
                Collections.<String>emptyList(), 0);
        FavoritePeople.Person alleys = new FavoritePeople.Person(FavoritePeople.SERIES, "Тёмные аллеи",
                Collections.<String>emptyList(), 0);
        String kingThere = NewReleasesMarker.of(FavoritePeople.AUTHOR, king.key, "knigavuhe");
        String alleysThere = NewReleasesMarker.of(FavoritePeople.SERIES, alleys.key, "knigavuhe");
        String kingAsSeries = NewReleasesMarker.of(FavoritePeople.SERIES, king.key, "knigavuhe");
        String gone = NewReleasesMarker.of(FavoritePeople.READER, "чтец|", "knigavuhe");
        java.util.Set<String> still = ReleaseCheck.stillLooked(new java.util.HashSet<>(
                Arrays.asList(kingThere, alleysThere, kingAsSeries, gone)), Arrays.asList(king, alleys));
        assertEquals(new java.util.HashSet<>(Arrays.asList(kingThere, alleysThere)), still);
    }

    private static final class NewReleasesMarker {
        static String of(int kind, String key, String site) {
            return link.intertop.audiobooks.model.NewReleases.marker(kind, key, site);
        }
    }

    /** A followed series is looked at on the site of the book page it keeps, as a person's listing is. */
    @Test
    public void aSeriesIsPlannedOnItsBookPagesSite() {
        FavoritePeople.Person series = new FavoritePeople.Person(FavoritePeople.SERIES, "Тёмные аллеи",
                Collections.singletonList("https://knigavuhe.org/book/one/"), 0);
        Map<Provider, List<ReleaseCheck.Job>> jobs = ReleaseCheck.plan(Collections.singletonList(series),
                Arrays.asList(Provider.values()));
        assertEquals(1, jobs.size());
        ReleaseCheck.Job job = jobs.values().iterator().next().get(0);
        assertEquals(FavoritePeople.SERIES, job.kind);
        assertEquals("тёмные аллеи".replace('ё', 'е'), job.key);
        assertEquals("https://knigavuhe.org/book/one/", job.url);
    }
}
