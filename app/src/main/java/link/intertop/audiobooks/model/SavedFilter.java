package link.intertop.audiobooks.model;

import android.content.Context;
import androidx.annotation.NonNull;
import androidx.preference.PreferenceManager;
import link.intertop.audiobooks.R;
import link.intertop.audiobooks.pojo.BookPOJO;
import link.intertop.audiobooks.util.DeletionPlanner;
import java.util.ArrayList;
import java.util.List;

/** Which books of Загруженные are shown (the switcher on its toolbar), remembered: all, the app's downloads, the user's. */
public final class SavedFilter {
    public static final int ALL = 0;
    public static final int DOWNLOADED = 1;
    /** The folders the user put into the download folder (util.FolderBooks). */
    public static final int OWN = 2;

    /** The menu's names, by value. */
    public static final int[] TITLES = {R.string.saved_all, R.string.saved_downloaded, R.string.saved_own};

    private static final String PREF = "saved_filter";

    private SavedFilter() {
    }

    public static int get(@NonNull Context context) {
        int kind = PreferenceManager.getDefaultSharedPreferences(context).getInt(PREF, ALL);
        return kind == DOWNLOADED || kind == OWN ? kind : ALL;
    }

    public static void set(@NonNull Context context, int kind) {
        PreferenceManager.getDefaultSharedPreferences(context).edit().putInt(PREF, kind).apply();
    }

    public static boolean hasOwn(@NonNull List<BookPOJO> books) {
        for (BookPOJO book : books) {
            if (DeletionPlanner.isImportedBook(book.getUrl())) {
                return true;
            }
        }
        return false;
    }

    /** The books of {@code kind}, in their order. */
    @NonNull
    public static ArrayList<BookPOJO> only(@NonNull List<BookPOJO> books, int kind) {
        ArrayList<BookPOJO> result = new ArrayList<>();
        for (BookPOJO book : books) {
            if (kind == ALL || DeletionPlanner.isImportedBook(book.getUrl()) == (kind == OWN)) {
                result.add(book);
            }
        }
        return result;
    }
}
