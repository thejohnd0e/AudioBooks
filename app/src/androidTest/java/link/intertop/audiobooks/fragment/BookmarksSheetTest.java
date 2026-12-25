package link.intertop.audiobooks.fragment;

import static androidx.test.espresso.Espresso.onView;
import static androidx.test.espresso.action.ViewActions.click;
import static androidx.test.espresso.matcher.ViewMatchers.withId;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

import android.content.Context;
import android.content.Intent;
import android.os.SystemClock;
import android.widget.TextView;
import androidx.preference.PreferenceManager;
import androidx.recyclerview.widget.RecyclerView;
import androidx.test.core.app.ActivityScenario;
import androidx.test.core.app.ApplicationProvider;
import androidx.test.ext.junit.runners.AndroidJUnit4;
import androidx.test.platform.app.InstrumentationRegistry;
import link.intertop.audiobooks.R;
import link.intertop.audiobooks.activity.BookActivity;
import link.intertop.audiobooks.model.Bookmarks;
import link.intertop.audiobooks.pojo.BookPOJO;
import link.intertop.audiobooks.room.AppDatabase;
import link.intertop.audiobooks.room.BookmarkDao;
import com.google.gson.GsonBuilder;
import org.junit.After;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;

/** The marks' list opens with the last made first; the button puts it in book order, and the choice is kept. */
@RunWith(AndroidJUnit4.class)
public class BookmarksSheetTest {

    private static final String URL = "https://example.com/bookmarks-sheet-test/book";
    private static final String PREF = "bookmarks_book_order";
    private static final long DAY = 86_400_000L;

    private final Context context = ApplicationProvider.getApplicationContext();

    private BookmarkDao dao() {
        return AppDatabase.getDatabase(context).bookmarkDao();
    }

    @Before
    public void setUp() {
        tearDown();
        long now = System.currentTimeMillis();
        dao().insert(Bookmarks.create(URL, 0, "Фрагмент 05", 27_000, null, now - DAY));
        dao().insert(Bookmarks.create(URL, 1, "Фрагмент 06", 163_000, "Заметка", now - 5 * DAY));
        dao().insert(Bookmarks.create(URL, 2, "Фрагмент 07", 14_000, null, now));
    }

    @After
    public void tearDown() {
        dao().deleteByBook(URL);
        PreferenceManager.getDefaultSharedPreferences(context).edit().remove(PREF).commit();
    }

    @Test
    public void newestFirstThenBookOrderAndTheChoiceIsKept() {
        BookPOJO book = new BookPOJO();
        book.setUrl(URL);
        book.setName("Книга закладок");
        Intent intent = new Intent(context, BookActivity.class)
                .putExtra("arg_book", new GsonBuilder().serializeNulls().create().toJson(book));
        try (ActivityScenario<BookActivity> scenario = ActivityScenario.launch(intent)) {
            open(scenario);
            assertRows(scenario, "Фрагмент 07", "Фрагмент 05", "Фрагмент 06");
            scenario.onActivity(activity -> {
                String meta = ((TextView) row(activity, 0).findViewById(R.id.bookmarkMeta)).getText().toString();
                assertTrue(meta, meta.startsWith("Место в главе 0:14 · создана\u00A0"));
            });
            SystemClock.sleep(holdMs());
            onView(withId(R.id.bookmarksSort)).perform(click());
            assertRows(scenario, "Фрагмент 05", "Фрагмент 06", "Фрагмент 07");
            SystemClock.sleep(holdMs());
            scenario.onActivity(activity -> sheet(activity).dismissNow());
            open(scenario);
            assertRows(scenario, "Фрагмент 05", "Фрагмент 06", "Фрагмент 07");
        }
    }

    /** {@code -e hold 5000} keeps each state on the screen, for a look or a screenshot. */
    private static long holdMs() {
        return Long.parseLong(InstrumentationRegistry.getArguments().getString("hold", "0"));
    }

    private static void open(ActivityScenario<BookActivity> scenario) {
        scenario.onActivity(activity -> {
            activity.showBookmarks();
            activity.getSupportFragmentManager().executePendingTransactions();
        });
        InstrumentationRegistry.getInstrumentation().waitForIdleSync();
    }

    private static BookmarksSheet sheet(BookActivity activity) {
        return (BookmarksSheet) activity.getSupportFragmentManager().findFragmentByTag(BookmarksSheet.TAG);
    }

    private static android.view.View row(BookActivity activity, int position) {
        RecyclerView list = sheet(activity).requireView().findViewById(R.id.bookmarksList);
        return list.findViewHolderForAdapterPosition(position).itemView;
    }

    private static void assertRows(ActivityScenario<BookActivity> scenario, String... chapters) {
        InstrumentationRegistry.getInstrumentation().waitForIdleSync();
        scenario.onActivity(activity -> {
            for (int i = 0; i < chapters.length; i++) {
                assertEquals(chapters[i],
                        ((TextView) row(activity, i).findViewById(R.id.bookmarkChapter)).getText().toString());
            }
        });
    }
}
