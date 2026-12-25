package link.intertop.audiobooks.download;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertSame;
import static org.junit.Assert.assertTrue;

import java.util.Arrays;
import java.util.List;
import link.intertop.audiobooks.pojo.BookPOJO;
import link.intertop.audiobooks.pojo.SeriesPOJO;
import org.junit.Test;

public class SeriesShelfTest {

    private static final String FIRST = "https://akniga.org/rouling-kamen";
    private static final String SECOND = "https://akniga.org/rouling-komnata";

    @Test
    public void everyBookOfTheSeriesGetsACardAndTheOpenOneKeepsItsOwn() {
        BookPOJO open = open(SECOND, "Гарри Поттер (2)");
        List<BookPOJO> cards = SeriesShelf.cards(open, Arrays.asList(entry("Философский камень", FIRST),
                entry("Тайная комната", ""), entry("Философский камень", FIRST),
                entry("Чужая", "https://example.com/book/")));

        assertEquals(2, cards.size());
        BookPOJO first = cards.get(0);
        assertEquals("Философский камень", first.getName());
        assertEquals(FIRST, first.getUrl());
        assertEquals("https://akniga.org/1.jpg", first.getPhoto());
        assertEquals("Гарри Поттер", first.getSeries()); // not the second book's place in it
        assertTrue(SeriesShelf.isBare(first));
        assertSame(open, cards.get(1));
        assertFalse(SeriesShelf.isBare(open));
    }

    @Test
    public void aPageFillsTheCardInAndKeepsWhatOnlyTheListTold() {
        BookPOJO card = SeriesShelf.cards(open(SECOND, "Гарри Поттер (2)"),
                Arrays.asList(entry("Философский камень", FIRST), entry("Тайная комната", ""))).get(0);
        BookPOJO page = new BookPOJO();
        page.setUrl(FIRST + "?from=list");
        page.setName("Гарри Поттер и философский камень");
        page.setAutor("Роулинг Джоан");
        BookPOJO full = SeriesShelf.merge(card, page);

        assertEquals(FIRST, full.getUrl()); // the shelf knows it by this address
        assertEquals("Роулинг Джоан", full.getAutor());
        assertEquals("https://akniga.org/1.jpg", full.getPhoto());
        assertEquals("Гарри Поттер", full.getSeries());
        assertFalse(SeriesShelf.isBare(full));
        assertFalse(SeriesShelf.isBare(null));
    }

    @Test
    public void theNameOfASeriesIsWithoutTheBooksPlace() {
        assertEquals("Гарри Поттер", SeriesShelf.nameOf("Гарри Поттер (1)"));
        assertEquals("Ведьмак", SeriesShelf.nameOf("Ведьмак #3"));
        assertEquals("Плоский мир", SeriesShelf.nameOf("Плоский мир (№ 12,5) "));
        assertEquals("Метро 2033", SeriesShelf.nameOf("Метро 2033"));
        assertEquals("Этногенез (Маруся)", SeriesShelf.nameOf("Этногенез (Маруся)"));
        assertNull(SeriesShelf.nameOf(" "));
        assertNull(SeriesShelf.nameOf(null));
    }

    private static BookPOJO open(String url, String series) {
        BookPOJO book = new BookPOJO();
        book.setUrl(url);
        book.setName("Тайная комната");
        book.setAutor("Роулинг Джоан");
        book.setSeries(series);
        return book;
    }

    private static SeriesPOJO entry(String name, String url) {
        SeriesPOJO entry = new SeriesPOJO();
        entry.setName(name);
        entry.setPhoto("https://akniga.org/1.jpg");
        if (!url.isEmpty()) {
            entry.setUrl(url);
        }
        return entry;
    }
}
