package link.intertop.audiobooks.util;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

import link.intertop.audiobooks.search.Topic;
import link.intertop.audiobooks.policy.HideRules;
import link.intertop.audiobooks.R;
import link.intertop.audiobooks.pojo.BookPOJO;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import org.junit.Test;

public class RelatedRowsTest {

    private static BookPOJO book(String url, int relation) {
        BookPOJO book = new BookPOJO();
        book.setUrl(url);
        book.setName(url);
        return book.setRelation(relation);
    }

    @Test
    public void rowsInOrderSimilarFirst() {
        List<RelatedRows.Row> rows = RelatedRows.of(Arrays.asList(book("a1", RelatedRows.AUTHOR),
                book("r1", RelatedRows.READER), book("s1", RelatedRows.SIMILAR), book("a2", RelatedRows.AUTHOR),
                book("s2", RelatedRows.SIMILAR)));
        assertEquals(3, rows.size());
        assertEquals(RelatedRows.SIMILAR, rows.get(0).kind);
        assertEquals("s1", rows.get(0).books.get(0).getUrl());
        assertEquals("s2", rows.get(0).books.get(1).getUrl());
        assertEquals(RelatedRows.AUTHOR, rows.get(1).kind);
        assertEquals(2, rows.get(1).books.size());
        assertEquals(RelatedRows.READER, rows.get(2).kind);
    }

    @Test
    public void untaggedSiteIsOneSimilarRow() {
        BookPOJO plain = new BookPOJO();
        plain.setUrl("x");
        plain.setName("x");
        List<RelatedRows.Row> rows = RelatedRows.of(Arrays.asList(plain, book("y", 42)));
        assertEquals(1, rows.size());
        assertEquals(RelatedRows.SIMILAR, rows.get(0).kind);
        assertEquals(2, rows.get(0).books.size());
    }

    @Test
    public void aBookInTwoBlocksOnce() {
        List<RelatedRows.Row> rows = RelatedRows.of(Arrays.asList(book("same", RelatedRows.AUTHOR),
                book("same", RelatedRows.SIMILAR)));
        assertEquals(1, rows.size());
        assertEquals(RelatedRows.SIMILAR, rows.get(0).kind);
    }

    @Test
    public void nothing() {
        assertTrue(RelatedRows.of(new ArrayList<>()).isEmpty());
    }

    @Test
    public void titles() {
        assertEquals(R.string.other_recomended_books, RelatedRows.title(RelatedRows.SIMILAR));
        assertEquals(R.string.related_author, RelatedRows.title(RelatedRows.AUTHOR));
        assertEquals(R.string.related_reader, RelatedRows.title(RelatedRows.READER));
        assertEquals(R.string.related_series, RelatedRows.title(RelatedRows.SERIES));
    }

    /** The similar books and the reader's follow «Не показывать»; the page's own author and series stay whole. */
    @Test
    public void hiddenBooksAreNotAdvised() {
        List<BookPOJO> books = new ArrayList<>();
        for (int kind : new int[] {RelatedRows.SIMILAR, RelatedRows.AUTHOR, RelatedRows.READER, RelatedRows.SERIES}) {
            BookPOJO book = book("https://x/" + kind, kind);
            book.setGenre("Попаданцы");
            books.add(book);
        }
        books.add(book("https://x/plain", RelatedRows.SIMILAR));
        List<String> none = new ArrayList<>();
        HideRules rules = new HideRules(java.util.EnumSet.of(Topic.POPADANCY), none, none, none, none, none, none, none,
                author -> false);
        List<String> urls = new ArrayList<>();
        for (BookPOJO book : RelatedRows.visible(books, rules)) {
            urls.add(book.getUrl());
        }
        assertEquals(Arrays.asList("https://x/1", "https://x/3", "https://x/plain"), urls);
        assertEquals(books, RelatedRows.visible(books, HideRules.NONE));
    }

    /** A voice not to be heard is not advised even for the author's books; the series stays whole. */
    @Test
    public void aHiddenReaderIsNotAdvised() {
        List<BookPOJO> books = new ArrayList<>();
        for (int kind : new int[] {RelatedRows.SIMILAR, RelatedRows.AUTHOR, RelatedRows.SERIES}) {
            BookPOJO book = book("https://x/" + kind, kind);
            book.setArtist("Игорь Кириллов");
            books.add(book);
        }
        List<String> none = new ArrayList<>();
        HideRules rules = new HideRules(java.util.EnumSet.noneOf(Topic.class), none, Arrays.asList("Игорь Кириллов"), none,
                none, none, none, none, author -> false);
        List<BookPOJO> visible = RelatedRows.visible(books, rules);
        assertEquals(1, visible.size());
        assertEquals("https://x/3", visible.get(0).getUrl());
    }
}
