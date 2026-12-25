package link.intertop.audiobooks.model;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import link.intertop.audiobooks.pojo.BookPOJO;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import org.junit.Test;

public class SavedFilterTest {

    private final BookPOJO site = book("https://knigavuhe.org/book/b/");
    private final BookPOJO own = book("https://abooks.org/imported/0a1b2c3d/Книга/Основной");
    private final List<BookPOJO> both = Arrays.asList(own, site);

    private static BookPOJO book(String url) {
        BookPOJO book = new BookPOJO();
        book.setUrl(url);
        return book;
    }

    @Test
    public void downloadsAndOwnFilesAreToldApart() {
        assertEquals(both, SavedFilter.only(both, SavedFilter.ALL));
        assertEquals(Collections.singletonList(site), SavedFilter.only(both, SavedFilter.DOWNLOADED));
        assertEquals(Collections.singletonList(own), SavedFilter.only(both, SavedFilter.OWN));
    }

    @Test
    public void ownFilesAreNoticed() {
        assertTrue(SavedFilter.hasOwn(both));
        assertFalse(SavedFilter.hasOwn(Collections.singletonList(site)));
    }
}
