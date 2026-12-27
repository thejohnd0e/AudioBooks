package link.intertop.audiobooks.model;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNull;

import link.intertop.audiobooks.Url;
import link.intertop.audiobooks.pojo.BookPOJO;
import link.intertop.audiobooks.pojo.SeriesPOJO;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import org.junit.Test;

/** The place of a book in its series: read from a site's list, and what the books are sorted by. */
public class SeriesNumbersTest {

    @Test
    public void clean_isTheNumberAlone() {
        assertEquals("2", SeriesNumbers.clean(" 2. "));
        assertEquals("4", SeriesNumbers.clean("#4"));
        assertEquals("2.5", SeriesNumbers.clean("№2,5"));
        assertEquals("3", SeriesNumbers.clean("03"));
        assertEquals("1–3", SeriesNumbers.clean("1-3"));
        assertNull(SeriesNumbers.clean(""));
        assertNull(SeriesNumbers.clean(null));
        assertNull(SeriesNumbers.clean("Книга вторая"));
    }

    @Test
    public void inName_isThePlaceAfterTheSeries_notAPartOfItsName() {
        assertEquals("78", SeriesNumbers.inName("Глубина (78)"));
        assertEquals("3", SeriesNumbers.inName("Ведьмак #3"));
        assertNull(SeriesNumbers.inName("Метро 2033"));
        assertNull(SeriesNumbers.inName("Дозоры"));
        assertNull(SeriesNumbers.inName(null));
    }

    @Test
    public void read_takesEveryNumber_andTheEntryWithoutALinkForTheOpenBook() {
        Map<String, String> numbers = SeriesNumbers.read("https://knigavuhe.org/book/nochnojj-dozor/",
                Arrays.asList(entry("", "1."), entry("https://knigavuhe.org/book/dnevnojj-dozor/", "2."),
                        entry("https://knigavuhe.org/book/bez-nomera/", "")));
        assertEquals(2, numbers.size());
        assertEquals("1", numbers.get(Url.pageKey("https://knigavuhe.org/book/nochnojj-dozor")));
        assertEquals("2", numbers.get(Url.pageKey("http://www.knigavuhe.org/book/dnevnojj-dozor/")));
    }

    @Test
    public void read_doesNotGuessWhichOfSeveralUnlinkedIsTheOpenBook() {
        assertEquals(0, SeriesNumbers.read("https://knigavuhe.org/book/a/",
                Arrays.asList(entry("", "1."), entry("", "2."))).size());
    }

    @Test
    public void read_zeroForEveryBookIsNoNumber_oneZeroIsAPrequel() {
        assertEquals(0, SeriesNumbers.read("https://knigavuhe.org/book/a/",
                Arrays.asList(entry("https://knigavuhe.org/book/a/", "0"), entry("https://knigavuhe.org/book/b/", "0")))
                .size());
        assertEquals(2, SeriesNumbers.read("https://knigavuhe.org/book/a/",
                Arrays.asList(entry("https://knigavuhe.org/book/a/", "0"), entry("https://knigavuhe.org/book/b/", "1")))
                .size());
    }

    @Test
    public void order_goesByTheNumber_notByItsText() {
        Map<String, String> numbers = new HashMap<>();
        numbers.put("d10", "10");
        numbers.put("d2", "2");
        numbers.put("d1", "1–3");
        List<BookPOJO> books = new ArrayList<>(Arrays.asList(book("none", null), book("d?", "Дозоры"),
                book("d10", "Дозоры (10)"), book("a", "Академия"), book("d2", "дозоры"), book("d1", "Дозоры")));
        books.sort(SeriesNumbers.order(b -> numbers.get(b.getUrl())));
        StringBuilder order = new StringBuilder();
        for (BookPOJO book : books) {
            order.append(book.getUrl()).append(' ');
        }
        assertEquals("a d1 d2 d10 d? none ", order.toString());
    }

    @Test
    public void pageKey_isOneForAllTheLinksToAPage() {
        assertEquals(Url.pageKey("https://akniga.org/kniga"), Url.pageKey("http://www.akniga.org/kniga/"));
        assertEquals("not a link", Url.pageKey("not a link"));
    }

    private static SeriesPOJO entry(String url, String number) {
        SeriesPOJO entry = new SeriesPOJO();
        entry.setName("Книга");
        if (!url.isEmpty()) { // without one it stays empty
            entry.setUrl(url);
        }
        entry.setNumber(number);
        return entry;
    }

    private static BookPOJO book(String url, String series) {
        BookPOJO book = new BookPOJO();
        book.setUrl(url);
        book.setSeries(series);
        return book;
    }
}
