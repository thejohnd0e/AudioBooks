package link.intertop.audiobooks.util;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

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
}
