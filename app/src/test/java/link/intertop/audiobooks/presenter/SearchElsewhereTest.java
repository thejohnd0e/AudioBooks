package link.intertop.audiobooks.presenter;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

import link.intertop.audiobooks.pojo.BookPOJO;
import link.intertop.audiobooks.search.Provider;
import link.intertop.audiobooks.search.SearchGrouper.Narration;
import link.intertop.audiobooks.search.SearchGrouper.Offer;
import link.intertop.audiobooks.search.SearchRequest;
import link.intertop.audiobooks.search.SearchUi;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import org.junit.Test;

/** The book its own site removed, found among the cards of the others (SearchbalePresenter.searchElsewhere). */
public class SearchElsewhereTest {

    private static BookPOJO book(String url, String name, String author, String reader) {
        BookPOJO b = new BookPOJO();
        b.setUrl(url);
        b.setName(name);
        b.setAutor(author);
        b.setArtist(reader);
        return b;
    }

    private static List<Narration> find(BookPOJO wanted, Offer... offers) {
        SearchUi.Input in = new SearchUi.Input();
        in.searched = true;
        in.request = SearchRequest.anywhere(SearchbalePresenter.titleToFind(wanted));
        in.offers = new ArrayList<>(Arrays.asList(offers));
        return SearchbalePresenter.elsewhere(SearchUi.reduce(in).rows, wanted);
    }

    private static Offer offer(Provider p, BookPOJO book) {
        return new Offer(book, p, p.ordinal(), 0);
    }

    @Test public void theTitleWithoutAuthorAndBrackets() {
        assertEquals("Чужой", SearchbalePresenter.titleToFind(
                book("u", "Алан Дин Фостер - Чужой (спектакль)", "Алан Дин Фостер", null)));
        assertEquals("Чужой", SearchbalePresenter.titleToFind(book("u", "Чужой [2020]", null, null)));
        assertEquals("Пушкин", SearchbalePresenter.titleToFind(book("u", "Пушкин", "Пушкин", null)));
        assertEquals("(1984)", SearchbalePresenter.titleToFind(book("u", "(1984)", "Оруэлл", null)));
    }

    @Test public void theSameReadersRecordingComesFirst() {
        BookPOJO wanted = book("own", "Мастер и Маргарита", "Михаил Булгаков", "Николай Козий");
        List<Narration> found = find(wanted,
                offer(Provider.AKNIGA, book("a", "Мастер и Маргарита", "Булгаков Михаил", "Клюквин Александр")),
                offer(Provider.KNIGOBLUD, book("b", "Мастер и Маргарита", "Михаил Булгаков", "Клюквин Александр")),
                offer(Provider.IZIBUK, book("c", "Мастер и Маргарита", "Михаил Булгаков", "Козий Николай")));
        assertEquals(2, found.size());
        assertEquals("c", found.get(0).best.url());
    }

    @Test public void anotherAuthorsBookOfTheNameIsNotIt() {
        BookPOJO wanted = book("own", "Чужой", "Алан Дин Фостер", null);
        assertTrue(find(wanted, offer(Provider.AKNIGA, book("a", "Чужой", "Иван Петров", null))).isEmpty());
    }

    @Test public void theRemovedCardAloneIsNothingFound() {
        BookPOJO wanted = book("own", "Чужой", "Алан Дин Фостер", null);
        assertTrue(find(wanted, offer(Provider.AKNIGA, wanted)).isEmpty());
    }
}
