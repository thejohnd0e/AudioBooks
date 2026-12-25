package link.intertop.audiobooks.source;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotEquals;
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

/** azbyka.ru/audio pages saved on 2026-12-22 (src/test/resources/fixtures/azbyka). */
public class AzbykaTest {

    private static final Azbyka AZBYKA = new Azbyka();
    private static final String LEWIS = Azbyka.BOOKS + "/klajv-stejplz-lyuis";
    private static final String BOOK = "https://azbyka.ru/audio/pisma-balamuta-lyuis-klajv-stejplz.html";

    private static Document page(String name, String url) throws IOException {
        return BookPageFixtures.load("azbyka/" + name, url);
    }

    @Test
    public void booksOfTheIndex() throws IOException {
        ProviderPage<BookPOJO> page = Azbyka.parseListing(page("listing-p1.html", Azbyka.BOOKS), Azbyka.BOOKS);
        assertEquals(20, page.items.size());
        assertTrue(page.hasMore);
        BookPOJO collection = page.items.get(0);
        assertEquals("Рассказы к Светлой Пасхе Христовой", collection.getName());
        assertEquals("https://azbyka.ru/audio/rasskazy-k-svetloj-pashe-hristovoj.html", collection.getUrl());
        assertEquals("https://azbyka.ru/audio/wp-content/uploads/2026/09/kupola-uspenskogo-sobora.jpg",
                collection.getPhoto());
        assertEquals("a collection is no author", "", String.valueOf(collection.getAutor()).replace("null", ""));
        assertEquals("Православные аудиокниги", collection.getGenre());
        assertEquals("Пасхальные рассказы русских и зарубежных писателей.", collection.getDesc());
        BookPOJO book = page.items.get(1);
        assertEquals("Рогалёва Ирина", book.getAutor());
        assertEquals(Azbyka.BOOKS + "/rogalyova-irina", book.getUrlAutor());
    }

    @Test
    public void theLastPageEndsAndAnAuthorsPageNamesHim() throws IOException {
        String last = AZBYKA.pageUrl(Azbyka.INDEX, 26);
        assertEquals("https://azbyka.ru/audio/1/knigi", AZBYKA.pageUrl(Azbyka.INDEX, 1));
        assertNotEquals("a genre link must not be the index", Azbyka.INDEX, Azbyka.BOOKS);
        assertEquals("https://azbyka.ru/audio/1/knigi/page/26", last);
        ProviderPage<BookPOJO> page = Azbyka.parseListing(page("listing-last.html", last), last);
        assertFalse(page.items.isEmpty());
        assertFalse(page.hasMore);

        ProviderPage<BookPOJO> lewis = Azbyka.parseListing(page("author.html", LEWIS), LEWIS);
        assertEquals(5, lewis.items.size());
        assertFalse(lewis.hasMore);
        for (BookPOJO book : lewis.items) {
            assertEquals("its cards leave the category out", "Льюис Клайв Стейплз", book.getAutor());
            assertEquals(LEWIS, book.getUrlAutor());
        }
    }

    @Test
    public void search() throws IOException {
        String url = AZBYKA.searchUrl(SearchUrls.Category.BOOKS, "льюис", 1);
        assertEquals("https://azbyka.ru/audio/?s=%D0%BB%D1%8C%D1%8E%D0%B8%D1%81", url);
        assertEquals("https://azbyka.ru/audio/page/2?s=a+b", AZBYKA.searchUrl(SearchUrls.Category.BOOKS, "a b", 2));
        assertNull(AZBYKA.searchUrl(SearchUrls.Category.AUTHORS, "льюис", 1));
        ProviderPage<BookPOJO> found = AZBYKA.searchResults(page("search.html", url), 1);
        assertEquals("Просто христианство", found.items.get(0).getName());
        assertEquals("Льюис Клайв Стейплз", found.items.get(0).getAutor());
        assertFalse(found.hasMore);
        assertEquals(ProviderPage.Status.EMPTY, AZBYKA.searchResults(page("search-nothing.html", url), 1).status);
    }

    @Test
    public void genresAreTheMenuWithoutPeople() throws IOException {
        List<String> names = new ArrayList<>();
        for (GenrePOJO genre : Azbyka.parseGenres(page("genres.html", Azbyka.GENRES))) {
            assertTrue(genre.getUrl(), genre.getUrl().startsWith("https://azbyka.ru/audio/1/"));
            names.add(genre.getName());
        }
        assertTrue(names.toString(), names.contains("Православные аудиокниги"));
        assertTrue(names.toString(), names.contains("Сказки"));
        assertFalse(names.toString(), names.contains("Рингтоны"));
        assertEquals(names, new ArrayList<>(new java.util.LinkedHashSet<>(names)));
        assertTrue(Genre.allOf("Священное Писание").contains(Genre.RELIGION));
    }

    @Test
    public void authorsAndFathers() throws IOException {
        List<String> authors = names(Azbyka.parseAuthors(page("genres.html", Azbyka.GENRES), Azbyka.BOOKS));
        assertTrue("the home page does not open the branch", authors.isEmpty());
        authors = names(Azbyka.parseAuthors(page("listing-p1.html", Azbyka.BOOKS), Azbyka.BOOKS));
        assertEquals("108 entries less the two collections", 106, authors.size());
        assertTrue(authors.contains("Льюис Клайв Стейплз"));
        assertFalse(authors.contains("Прочие авторы"));
        List<String> fathers = names(Azbyka.parseAuthors(page("fathers.html", Azbyka.FATHERS), Azbyka.FATHERS));
        assertTrue(fathers.toString(), fathers.contains("Феофан Затворник, свт."));
        assertFalse(fathers.toString(), fathers.contains("Сборники"));
    }

    private static List<String> names(List<GenrePOJO> people) {
        List<String> names = new ArrayList<>();
        for (GenrePOJO person : people) {
            names.add(person.getName());
        }
        return names;
    }

    @Test
    public void bookPage() throws IOException {
        Document doc = page("book.html", BOOK);
        DescriptionPOJO d = Azbyka.parseDescription(doc);
        assertEquals("Письма Баламута", d.getTitle());
        assertEquals("Льюис Клайв Стейплз", d.getAutor());
        assertEquals(LEWIS, d.getAutorUrl());
        assertEquals("Андрей Кабилов", d.getArtist());
        assertEquals("Православные аудиокниги", d.getGenre());
        assertTrue(d.getTime(), d.getTime().startsWith("4"));
        assertTrue(d.getPoster(), d.getPoster().startsWith("https://azbyka.ru/audio/wp-content/uploads/"));
        assertTrue(d.getDescription(), d.getDescription().startsWith("Жанр этого произведения"));
        assertTrue(d.getDescription(), d.getDescription().endsWith("гениальными прозрениями."));

        ArrayList<AudioPOJO> tracks = Azbyka.parseTracks(doc, BOOK);
        assertEquals("https://media.azbyka.ru/audio/knigi/Klajv_Stejplz_Ljuis/pisma-balamuta/00_vstuplenie.mp3",
                tracks.get(0).getUrl());
        assertEquals("1. Вступление", tracks.get(0).getName());
        assertEquals(105, tracks.get(0).getTime());
        int total = 0;
        for (AudioPOJO track : tracks) {
            total += track.getTime();
        }
        assertEquals("the chapters add up to the book's 4:02:28", 4 * 3600 + 2 * 60 + 28, total, 60);
    }

    @Test
    public void factsAreNotTheDescription() {
        Document doc = Jsoup.parse("<article class='article article-single'><h1>Т</h1><div class='article-single-content'>"
                + "<p>О книге <strong>важное</strong> слово.</p><p><strong>Автор:</strong> И. Иванов<br>"
                + "<strong>Читают</strong>: А. Б, В. Г.<br><strong>Издатель:</strong> Д</p></div></article>", BOOK);
        DescriptionPOJO d = Azbyka.parseDescription(doc);
        assertEquals("И. Иванов", d.getAutor());
        assertEquals("А. Б, В. Г", d.getArtist());
        assertEquals("О книге важное слово.", d.getDescription());
        try {
            Azbyka.parseTracks(doc, BOOK);
            fail("no player");
        } catch (IllegalStateException expected) {
            // never an empty list
        }
    }

    @Test
    public void aPageOfFactsAloneHasTheSitesSummary() {
        Document doc = Jsoup.parse("<head><meta name='description' content='Пасхальные рассказы.'></head>"
                + "<div class='article-single-content'><p><strong>Читают:</strong> А. Б</p></div>", BOOK);
        assertEquals("Пасхальные рассказы.", Azbyka.parseDescription(doc).getDescription());
    }

    @Test
    public void theAuthorLeavesTheTitle() {
        String rose = "Роуз Серафим, иеромонах";
        assertEquals("Знамения времени", Azbyka.withoutAuthor("Знамения времени — иеромонах Серафим (Роуз)", rose));
        assertEquals("Жизнь. Том 1", Azbyka.withoutAuthor("Серафим Роуз, иеромонах. Жизнь. Том 1", rose));
        assertEquals("Серафим. Слово", Azbyka.withoutAuthor("Серафим. Слово", rose));
        assertEquals("Слово — о Слове", Azbyka.withoutAuthor("Слово — о Слове", ""));
    }

    @Test
    public void lengthsAndLinks() {
        assertEquals(3759, Azbyka.seconds("1:02:39"));
        assertEquals(0, Azbyka.seconds("--:--"));
        assertTrue(AZBYKA.opensAsListing(LEWIS));
        assertFalse(AZBYKA.opensAsListing(BOOK));
    }
}
