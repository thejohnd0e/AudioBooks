package link.intertop.audiobooks.source;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;
import static org.junit.Assert.fail;

import link.intertop.audiobooks.BookPageFixtures;
import link.intertop.audiobooks.pojo.AudioPOJO;
import link.intertop.audiobooks.pojo.BookPOJO;
import link.intertop.audiobooks.pojo.DescriptionPOJO;
import link.intertop.audiobooks.pojo.GenrePOJO;
import link.intertop.audiobooks.search.Genre;
import link.intertop.audiobooks.search.ProviderPage;
import link.intertop.audiobooks.search.SearchUrls;

import org.jsoup.Jsoup;
import org.jsoup.nodes.Document;
import org.junit.Test;

import java.io.IOException;
import java.util.ArrayList;
import java.util.List;

/** staroeradio.ru pages saved on 2026-12-22 (src/test/resources/fixtures/staroeradio). */
public class StaroeRadioTest {

    private static final StaroeRadio RADIO = new StaroeRadio();
    private static final String PART = "https://staroeradio.ru/audio/26072";

    private static Document page(String name) throws IOException {
        return BookPageFixtures.load("staroeradio/" + name, StaroeRadio.SERVER + "/");
    }

    private static StaroeRadioEntry entry(String line) {
        return new StaroeRadioEntry(7, line);
    }

    @Test
    public void aPlayInParts() {
        StaroeRadioEntry e = entry("Крелин Ю. - Будни доктора Мишкина - (исп.: О.Табаков, Т.Пельтцер, С.Мизери, "
                + "Е.Королёва, и др.), (часть 2-я из 2-х), (Зап.: 1977г.)");
        assertEquals("Крелин Ю.", e.author);
        assertEquals("Будни доктора Мишкина", e.title);
        assertEquals("О.Табаков, Т.Пельтцер, С.Мизери и др.", e.readers());
        assertEquals("1977", e.year);
        assertEquals("Часть 2", e.partName());
        assertEquals(StaroeRadioEntry.Kind.PLAY, e.kind);
        assertTrue(e.isBook());
    }

    @Test
    public void otherLines() {
        StaroeRadioEntry old = entry("Аверченко А - О детях (чит. Р.Плятт зап. 1965)");
        assertEquals("Аверченко А", old.author);
        assertEquals("О детях", old.title);
        assertEquals("Р.Плятт", old.cast);
        assertEquals("1965", old.year);

        StaroeRadioEntry poet = entry("Турбина Н. - Черновик - (стихи), (читает автор), (Зап.: 1985г.)");
        assertEquals("Турбина Н.", poet.readers());
        assertEquals(StaroeRadioEntry.Kind.POEMS, poet.kind);

        StaroeRadioEntry doyle = entry("Артур Конан Дойл - Медные буки - (детектив), (Исп.: А.Ливанов, А.Быков)");
        assertEquals("Артур Конан Дойл", doyle.author);
        assertEquals(StaroeRadioEntry.Kind.DETECTIVE, doyle.kind);

        StaroeRadioEntry two = entry("Стругацкий А., Стругацкий Б. - Пикник на обочине - (фантастика), (исп.: Г.Тараторкин)");
        assertEquals("Стругацкий А., Стругацкий Б.", two.author);

        assertEquals("a bracket of the title stays", "Осень (Октябрь уж наступил...)",
                entry("Пушкин А. - Осень (Октябрь уж наступил...) - (стихи), (исп.: Игорь Кваша)").title);
        StaroeRadioEntry proverb = entry("Поспешишь - людей насмешишь - (сказка), (исп.: Н.Литвинов)");
        assertEquals("", proverb.author);
        assertEquals("Поспешишь - людей насмешишь", proverb.title);
        assertEquals("", entry("В аптеке - (юмор), (исп.: ??)").readers());
    }

    @Test
    public void songsAndTalksAreNoBooks() {
        assertFalse(entry("Вернись в Саратов - (песня), (исп.: Николай Рыкунин)").isBook());
        assertFalse(entry("Вокруг смеха - (юмор), (вед.: Александр Иванов), (Зап.: 1983г.)").isBook());
        assertFalse(entry("Брамс И. - Лирический концерт - (исп.: Ф.Шаляпин)").isBook());
        assertTrue("a musical tale is one", entry("Сац Н. - Приключения - (муз. сказка), (исп.: Ю.Карпов)").isBook());
        assertTrue(entry("Горький М. - Как сложили песню - (исп.: Клара Лучко)").isBook());
    }

    @Test
    public void aLetterIsCutIntoPages() throws IOException {
        Document letter = page("letter.html");
        List<BookPOJO> all = StaroeRadio.parseListing(letter, StaroeRadio.INDEX);
        assertTrue("" + all.size(), all.size() > 20);
        for (BookPOJO book : all) {
            assertTrue(book.getUrl(), book.getUrl().matches("https://staroeradio\\.ru/audio/\\d+"));
            assertFalse(book.getName().isEmpty());
        }
        ProviderPage<BookPOJO> first = RADIO.listing(page("search-detective.html"),
                "https://staroeradio.ru/search?q=x", 1);
        assertEquals(StaroeRadio.PAGE, first.items.size());
        assertTrue(first.hasMore);
        ProviderPage<BookPOJO> second = RADIO.listing(page("search-detective.html"),
                "https://staroeradio.ru/search?q=x&page=2", 2);
        assertFalse(second.items.get(0).getUrl().equals(first.items.get(0).getUrl()));
        assertTrue(RADIO.listing(letter, StaroeRadio.INDEX, 99).items.isEmpty());
        assertFalse(RADIO.listing(letter, StaroeRadio.INDEX, 99).hasMore);
    }

    @Test
    public void genresAndAuthorsAreNarrowedSearches() throws IOException {
        List<GenrePOJO> genres = RADIO.genres(null, StaroeRadio.GENRES, 1).items;
        assertEquals("Сказки", genres.get(0).getName());
        String detectives = genres.get(1).getUrl();
        List<BookPOJO> books = StaroeRadio.parseListing(page("search-detective.html"), detectives);
        assertTrue("" + books.size(), books.size() > 100);
        for (BookPOJO book : books) {
            assertEquals("Детективы", book.getGenre());
            assertEquals(detectives, book.getUrlGenre());
        }
        for (GenrePOJO genre : genres) {
            assertTrue(genre.getName(), Genre.of(genre.getName()) != null);
        }

        BookPOJO play = StaroeRadio.parseListing(page("search-parts.html"), "").get(0);
        assertEquals("Крелин Ю.", play.getAutor());
        assertEquals(1, StaroeRadio.parseListing(page("search-parts.html"), play.getUrlAutor()).size());
        String other = play.getUrlAutor().replaceFirst("q=[^&]*", "q=" + SearchUrls.enc("Чехов А"));
        assertTrue(StaroeRadio.parseListing(page("search-parts.html"), other).isEmpty());

        List<GenrePOJO> authors = StaroeRadio.parseAuthors(page("letter.html"));
        assertFalse(authors.isEmpty());
        assertTrue(authors.get(0).getName(), authors.get(0).getName().startsWith("Щ"));
    }

    @Test
    public void pages() {
        assertEquals(StaroeRadio.INDEX, RADIO.pageUrl(StaroeRadio.INDEX, 1));
        assertEquals(StaroeRadio.INDEX + "?page=3", RADIO.pageUrl(StaroeRadio.INDEX + "?page=2", 3));
        assertEquals("page 2 of the authors is Б", "https://staroeradio.ru/collection/%D0%91",
                RADIO.pageUrl(StaroeRadio.AUTHORS, 2));
        assertEquals("https://staroeradio.ru/search?q=a+b&page=2",
                RADIO.searchUrl(SearchUrls.Category.BOOKS, "a b", 2));
        assertNull(RADIO.searchUrl(SearchUrls.Category.AUTHORS, "a", 1));
        assertTrue(RADIO.opensAsListing(StaroeRadio.INDEX));
        assertFalse(RADIO.opensAsListing(PART));
    }

    @Test
    public void partsAreOneBookInOrder() throws IOException {
        List<BookPOJO> found = StaroeRadio.parseListing(page("search-parts.html"), "");
        assertEquals(1, found.size());
        assertEquals("the first part, though the site lists the second one first", PART, found.get(0).getUrl());

        ArrayList<AudioPOJO> tracks = StaroeRadio.parseTracks(page("book-part.html"), PART, page("search-parts.html"));
        assertEquals(2, tracks.size());
        assertEquals("Часть 1", tracks.get(0).getName());
        assertEquals("https://staroeradio.ru/ap/get_mp3_radio_128.php?id=26072", tracks.get(0).getUrl());
        assertEquals("https://staroeradio.ru/ap/get_mp3_radio_128.php?id=39968", tracks.get(1).getUrl());
        assertEquals("the others not found: the part itself plays", 1,
                StaroeRadio.parseTracks(page("book-part.html"), PART, Jsoup.parse("")).size());
    }

    @Test
    public void bookPage() throws IOException {
        Document doc = page("book.html");
        DescriptionPOJO d = StaroeRadio.parseDescription(doc);
        assertEquals("Горец", d.getTitle());
        assertEquals("Абдуллаев Н.", d.getAutor());
        assertEquals("Ж.Герасимова, Н.Караченцев, Е.Писарев и др.", d.getArtist());
        assertEquals("Радиоспектакли", d.getGenre());
        assertEquals("https://staroeradio.ru/ap/staroeradio/images/pics/047619.jpg", d.getPoster());
        assertTrue(d.getDescription(), d.getDescription().startsWith("Радиопостановка по одноимённой пьесе"));
        assertTrue(d.getDescription(), d.getDescription().endsWith("Запись: 1993"));
        ArrayList<AudioPOJO> tracks = StaroeRadio.parseTracks(doc, "https://staroeradio.ru/audio/42414", null);
        assertEquals(1, tracks.size());
        assertEquals("Горец", tracks.get(0).getName());
        try {
            StaroeRadio.parseTracks(Jsoup.parse("<h1>404</h1>"), PART, null);
            fail("no player");
        } catch (IllegalStateException expected) {
            // never an empty list
        }
    }
}
