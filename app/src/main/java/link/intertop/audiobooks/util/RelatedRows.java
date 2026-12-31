package link.intertop.audiobooks.util;

import android.content.Context;
import androidx.annotation.NonNull;
import androidx.annotation.StringRes;
import androidx.preference.PreferenceManager;
import link.intertop.audiobooks.R;
import link.intertop.audiobooks.policy.HideRules;
import link.intertop.audiobooks.pojo.BookPOJO;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/**
 * The books a book's page recommends, in rows by where they came from: the similar ones, the author's other books,
 * the reader's other books, the series. A site that does not say gives similar books, one row. A book listed in two
 * blocks stays in the first row it appears in.
 */
public final class RelatedRows {

    /** Whether a book's page recommends anything; on when not set. */
    public static final String PREF = "related_books";

    public static final int SIMILAR = 0;
    public static final int AUTHOR = 1;
    public static final int READER = 2;
    public static final int SERIES = 3;

    /** The order of the rows on the page. */
    private static final int[] ORDER = {SIMILAR, AUTHOR, READER, SERIES};

    /** One row: its kind and its books, in the site's order. */
    public static final class Row {
        public final int kind;
        @NonNull
        public final ArrayList<BookPOJO> books;

        Row(int kind, @NonNull ArrayList<BookPOJO> books) {
            this.kind = kind;
            this.books = books;
        }
    }

    private RelatedRows() {
    }

    public static boolean shown(@NonNull Context context) {
        return PreferenceManager.getDefaultSharedPreferences(context).getBoolean(PREF, true);
    }

    /** The non-empty rows of {@code books} in {@link #ORDER}; an unknown kind counts as similar. */
    @NonNull
    public static List<Row> of(@NonNull List<BookPOJO> books) {
        if (books.isEmpty()) {
            return Collections.emptyList();
        }
        List<Row> rows = new ArrayList<>();
        Set<String> seen = new HashSet<>();
        for (int kind : ORDER) {
            ArrayList<BookPOJO> row = new ArrayList<>();
            for (BookPOJO book : books) {
                if (kindOf(book) == kind && seen.add(book.getUrl())) {
                    row.add(book);
                }
            }
            if (!row.isEmpty()) {
                rows.add(new Row(kind, row));
            }
        }
        return rows;
    }

    /**
     * Without the similar books and the reader's that the listener does not want to see. The book's own author and
     * series are what the page is about: they stay, but for the author's books hidden by name or in a voice not to be heard.
     */
    @NonNull
    public static List<BookPOJO> visible(@NonNull List<BookPOJO> books, @NonNull HideRules rules) {
        List<BookPOJO> visible = new ArrayList<>();
        for (BookPOJO book : books) {
            int kind = kindOf(book);
            if (kind == SERIES || (kind == AUTHOR ? !rules.hidesByName(book) : rules.reason(book) == null)) {
                visible.add(book);
            }
        }
        return visible;
    }

    private static int kindOf(@NonNull BookPOJO book) {
        int kind = book.getRelation();
        return kind == AUTHOR || kind == READER || kind == SERIES ? kind : SIMILAR;
    }

    /** The heading of a row of {@code kind}. */
    @StringRes
    public static int title(int kind) {
        switch (kind) {
            case AUTHOR:
                return R.string.related_author;
            case READER:
                return R.string.related_reader;
            case SERIES:
                return R.string.related_series;
            default:
                return R.string.other_recomended_books;
        }
    }
}
