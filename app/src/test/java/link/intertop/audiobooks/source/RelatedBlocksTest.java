package link.intertop.audiobooks.source;

import static link.intertop.audiobooks.util.RelatedRows.AUTHOR;
import static link.intertop.audiobooks.util.RelatedRows.READER;
import static link.intertop.audiobooks.util.RelatedRows.SERIES;
import static link.intertop.audiobooks.util.RelatedRows.SIMILAR;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotNull;

import link.intertop.audiobooks.pojo.BookPOJO;
import java.io.IOException;
import java.io.InputStream;
import java.util.List;
import org.jsoup.Jsoup;
import org.jsoup.nodes.Document;
import org.junit.Test;

/**
 * Which block of a book's page each recommended book came from, on the saved pages of the sites that have more than
 * one block (the author's books, the genre's, the series). Counted as "similar/author/reader/series".
 */
public class RelatedBlocksTest {

    private static Document page(String path, String url) throws IOException {
        try (InputStream in = RelatedBlocksTest.class.getResourceAsStream("/fixtures/" + path)) {
            assertNotNull("missing fixture " + path, in);
            return Jsoup.parse(in, "UTF-8", url);
        }
    }

    /** "similar/author/reader/series" of {@code books}. */
    private static String counts(List<BookPOJO> books) {
        int[] n = new int[4];
        for (BookPOJO book : books) {
            n[book.getRelation()]++;
        }
        return n[SIMILAR] + "/" + n[AUTHOR] + "/" + n[READER] + "/" + n[SERIES];
    }

    @Test
    public void akniga() throws IOException {
        List<BookPOJO> books = Akniga.parseRecommendations(page("akniga/book.html", "https://akniga.org/book"));
        assertEquals(AUTHOR, books.get(0).getRelation());
        assertEquals(SIMILAR, books.get(books.size() - 1).getRelation());
        assertEquals("genre's only", "0", counts(Akniga.parseRecommendations(
                page("akniga/book-description.html", "https://akniga.org/book"))).split("/")[1]);
    }

    @Test
    public void aknigi24() throws IOException {
        List<BookPOJO> books = Aknigi24.parseRecommendations(page("aknigi24/book.html", Aknigi24.SERVER + "/book"));
        assertEquals(AUTHOR, books.get(0).getRelation());
        assertEquals(SIMILAR, books.get(books.size() - 1).getRelation());
    }

    @Test
    public void audioknigaOne() throws IOException {
        List<BookPOJO> books = AudioknigaOne.parseRecommendations(
                page("audiokniga-one/book.html", "https://audiokniga.one/book"));
        assertEquals(AUTHOR, books.get(0).getRelation());
        assertEquals(SIMILAR, books.get(books.size() - 1).getRelation());
    }

    @Test
    public void audioknigiPro() throws IOException {
        String url = "https://audioknigi.pro/audioknigi/22614-koleso-vremeni-11-nogh-snovideniy-robert-dghordan.html";
        List<BookPOJO> books = AudioknigiPro.parseRecommendations(page("audioknigi-pro/book.html", url), url);
        assertEquals("the genre's and the mix are similar", "12/6/0/0", counts(books));
        assertEquals(AUTHOR, books.get(0).getRelation());
    }

    @Test
    public void golosknig() throws IOException {
        String s = "https://golosknig.com";
        assertEquals("the genre's block", "8/0/0/0",
                counts(Golosknig.parseRecommendations(page("golosknig/book.html", s + "/book"))));
        List<BookPOJO> series = Golosknig.parseRecommendations(page("golosknig/book-series.html", s + "/book"));
        assertEquals(AUTHOR, series.get(0).getRelation());
    }

    @Test
    public void uknig() throws IOException {
        assertEquals("the author's block", "0/6/0/0", counts(Uknig.parseRecommendations(
                page("uknig/book-series.html", "https://uknig.com/books/1"))));
        assertEquals("the genre's block", "6/0/0/0", counts(Uknig.parseRecommendations(
                page("uknig/book.html", "https://uknig.com/books/1"))));
        assertEquals(READER, Uknig.relation("reader"));
        assertEquals(SERIES, Uknig.relation("series"));
        assertEquals(SIMILAR, Uknig.relation("genre"));
    }

    @Test
    public void audioboo() throws IOException {
        List<BookPOJO> books = Audioboo.parseRecommendations(
                page("audioboo/book-description.html", "https://audioboo.org/book.html"));
        assertEquals("Книги из цикла", SERIES, books.get(0).getRelation());
    }
}
