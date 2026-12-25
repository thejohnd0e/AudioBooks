package link.intertop.audiobooks.model;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import link.intertop.audiobooks.pojo.BookPOJO;
import link.intertop.audiobooks.search.Provider;
import java.util.Arrays;
import java.util.List;
import org.junit.Test;

public class CoverSearchTest {

    private static BookPOJO book(String name, String author, String reader, String photo) {
        BookPOJO book = new BookPOJO();
        book.setName(name);
        if (author != null) {
            book.setAutor(author);
        }
        book.setArtist(reader);
        book.setPhoto(photo);
        return book;
    }

    @Test
    public void anyRecordingOfTheBookGivesItsCoverOnce() {
        BookPOJO ours = book("Солярис", "Станислав Лем", "Пётр Каледин", null);
        List<CoverSearch.Found> found = CoverSearch.covers(Provider.AKNIGA, Arrays.asList(
                book("Солярис", "Лем Станислав", "Другой Чтец", "https://x.org/1.jpg"),
                book("Солярис (аудиоспектакль)", "Лем Станислав", "Третий", "https://x.org/2.jpg"),
                book("Солярис", "Лем Станислав", "Ещё один", "https://x.org/1.jpg"),
                book("Солярис 2", "Лем Станислав", "Чтец", "https://x.org/3.jpg"),
                book("Солярис", "Иван Иванов", "Чтец", "https://x.org/4.jpg"),
                book("Солярис", "Лем Станислав", "Чтец", null),
                book("Солярис", "Лем Станислав", "Чтец", "https://audioboo.org/uploads/5.jpg")), ours);
        assertEquals(2, found.size());
        assertEquals("https://x.org/1.jpg", found.get(0).url);
        assertEquals("https://x.org/2.jpg", found.get(1).url);
        assertEquals(Provider.AKNIGA, found.get(0).site);
    }

    @Test
    public void aSitesPictureForNoCoverIsNoCover() {
        BookPOJO ours = book("Солярис", "Лем", "", null);
        List<CoverSearch.Found> found = CoverSearch.covers(Provider.IZIBUK, Arrays.asList(
                book("Солярис", "Лем", "", "https://izib.uk/images/poster.png"),
                book("Солярис", "Лем", "", "https://otrub.in/images/poster.png?2"),
                book("Солярис", "Лем", "", "https://cdn.audiobook-mp3.com/no-cover2.jpg"),
                book("Солярис", "Лем", "", "https://x.org/templates/images/no-img.png"),
                book("Солярис", "Лем", "", "https://x.org/uploads/2021-05/1618674995_maxresdefault-7.jpg")), ours);
        assertEquals(1, found.size());
        assertEquals("https://x.org/uploads/2021-05/1618674995_maxresdefault-7.jpg", found.get(0).url);
    }

    @Test
    public void anUnknownAuthorIsNoObstacleAndTheAuthorBeforeTheTitleIsNoPartOfIt() {
        assertTrue(CoverSearch.sameWork(book("Солярис", null, "", null), book("Солярис", "Лем", "", null)));
        assertTrue(CoverSearch.sameWork(book("Лем Станислав - Солярис", "Лем Станислав", "", null),
                book("Солярис", "Станислав Лем", "", null)));
        assertFalse("no title, no book", CoverSearch.sameWork(book("", "Лем", "", null), book("", "Лем", "", null)));
    }
}
