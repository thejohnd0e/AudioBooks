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
import link.intertop.audiobooks.PaletteBinder;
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
public class BookmarksDialogFragmentTest {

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
                assertTrue(meta, meta.matches("Место в главе 0:14( · |\n)создана .+"));
            });
            SystemClock.sleep(holdMs());
            onView(withId(R.id.bookmarksSort)).perform(click());
            assertRows(scenario, "Фрагмент 05", "Фрагмент 06", "Фрагмент 07");
            SystemClock.sleep(holdMs());
            scenario.onActivity(activity -> window(activity).dismissNow());
            open(scenario);
            assertRows(scenario, "Фрагмент 05", "Фрагмент 06", "Фрагмент 07");
        }
    }

    /** A removed mark keeps its row, which offers it back; the others keep their places. */
    @Test
    public void aRemovedMarkIsOfferedBackInItsRow() {
        BookPOJO book = new BookPOJO();
        book.setUrl(URL);
        book.setName("Книга закладок");
        Intent intent = new Intent(context, BookActivity.class)
                .putExtra("arg_book", new GsonBuilder().serializeNulls().create().toJson(book));
        try (ActivityScenario<BookActivity> scenario = ActivityScenario.launch(intent)) {
            open(scenario);
            assertRows(scenario, "Фрагмент 07", "Фрагмент 05", "Фрагмент 06");
            press(scenario, 1, R.id.bookmarkDelete);
            assertMarks(2);
            assertRows(scenario, "Фрагмент 07", "Фрагмент 05", "Фрагмент 06");
            onView(withId(R.id.bookmarksSort)).perform(click());
            assertRows(scenario, "Фрагмент 05", "Фрагмент 06", "Фрагмент 07");
            SystemClock.sleep(holdMs());
            press(scenario, 0, R.id.bookmarkEdit); // «Отменить»
            assertMarks(3);
            press(scenario, 2, R.id.bookmarkDelete);
            assertMarks(2);
            scenario.onActivity(activity -> window(activity).dismissNow());
            open(scenario);
            assertRows(scenario, "Фрагмент 05", "Фрагмент 06");
        }
    }

    /** A list longer than the screen scrolls inside the window, and the rows that come are in the palette's colour. */
    @Test
    public void aLongListScrollsInsideTheWindow() {
        long now = System.currentTimeMillis();
        for (int i = 3; i < 40; i++) {
            dao().insert(Bookmarks.create(URL, i, "Глава " + (i + 1), 60_000L * i, i % 5 == 0 ? "Вернуться сюда" : null,
                    now - i * DAY));
        }
        BookPOJO book = new BookPOJO();
        book.setUrl(URL);
        book.setName("Книга закладок");
        Intent intent = new Intent(context, BookActivity.class)
                .putExtra("arg_book", new GsonBuilder().serializeNulls().create().toJson(book));
        try (ActivityScenario<BookActivity> scenario = ActivityScenario.launch(intent)) {
            open(scenario);
            SystemClock.sleep(holdMs());
            scenario.onActivity(activity -> {
                RecyclerView list = window(activity).requireDialog().findViewById(R.id.bookmarksList);
                assertTrue("the window is taller than the screen",
                        window(activity).requireDialog().getWindow().getDecorView().getHeight()
                                <= activity.getWindow().getDecorView().getHeight());
                assertTrue("nothing to scroll", list.canScrollVertically(1));
                list.scrollToPosition(39);
            });
            InstrumentationRegistry.getInstrumentation().waitForIdleSync();
            scenario.onActivity(activity -> {
                android.view.View last = row(activity, 39);
                RecyclerView list = window(activity).requireDialog().findViewById(R.id.bookmarksList);
                assertTrue("the last row is cut off", last.getBottom() <= list.getHeight());
                assertEquals(PaletteBinder.accent(activity),
                        ((TextView) last.findViewById(R.id.bookmarkEdit)).getCurrentTextColor());
            });
            SystemClock.sleep(holdMs());
        }
    }

    private static void press(ActivityScenario<BookActivity> scenario, int position, int button) {
        scenario.onActivity(activity -> row(activity, position).findViewById(button).performClick());
        InstrumentationRegistry.getInstrumentation().waitForIdleSync();
    }

    /** The database is written off the main thread. */
    private void assertMarks(int count) {
        for (int i = 0; i < 50 && dao().count(URL) != count; i++) {
            SystemClock.sleep(50);
        }
        assertEquals(count, dao().count(URL));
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

    private static BookmarksDialogFragment window(BookActivity activity) {
        return (BookmarksDialogFragment) activity.getSupportFragmentManager().findFragmentByTag(BookmarksDialogFragment.TAG);
    }

    private static android.view.View row(BookActivity activity, int position) {
        RecyclerView list = window(activity).requireDialog().findViewById(R.id.bookmarksList);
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
