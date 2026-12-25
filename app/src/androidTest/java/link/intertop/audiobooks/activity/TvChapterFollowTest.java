package link.intertop.audiobooks.activity;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;
import static org.junit.Assume.assumeTrue;

import android.content.Context;
import android.content.Intent;
import android.os.SystemClock;
import android.view.KeyEvent;
import androidx.recyclerview.widget.LinearLayoutManager;
import androidx.recyclerview.widget.RecyclerView;
import androidx.test.core.app.ActivityScenario;
import androidx.test.core.app.ApplicationProvider;
import androidx.test.ext.junit.runners.AndroidJUnit4;
import androidx.test.platform.app.InstrumentationRegistry;
import link.intertop.audiobooks.R;
import link.intertop.audiobooks.adapter.AudioAdapter;
import link.intertop.audiobooks.pojo.AudioPOJO;
import link.intertop.audiobooks.pojo.BookPOJO;
import link.intertop.audiobooks.util.Tv;
import com.google.gson.GsonBuilder;
import java.util.ArrayList;
import org.junit.After;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;

/** The TV player's chapter list keeps up with the playing chapter, also with the remote's focus left in the list. */
@RunWith(AndroidJUnit4.class)
public class TvChapterFollowTest {

    private ActivityScenario<BookActivity> mScenario;

    @Before
    public void openPlayer() {
        Context context = ApplicationProvider.getApplicationContext();
        assumeTrue(Tv.is(context));
        BookPOJO book = new BookPOJO();
        book.setUrl("https://example.com/tv-follow-test/book");
        book.setName("Книга глав");
        mScenario = ActivityScenario.launch(new Intent(context, BookActivity.class)
                .putExtra("arg_book", new GsonBuilder().serializeNulls().create().toJson(book)));
        mScenario.onActivity(activity -> {
            ArrayList<AudioPOJO> chapters = new ArrayList<>();
            for (int i = 0; i < 60; i++) {
                AudioPOJO chapter = new AudioPOJO();
                chapter.setName("Глава " + i);
                chapter.setUrl("https://example.com/tv-follow-test/" + i + ".mp3");
                chapter.setTime(60);
                chapters.add(chapter);
            }
            ((AudioAdapter) list(activity).getAdapter()).setData(chapters, chapters.size());
            activity.setSelected(5, "Глава 5");
            activity.showTvPlayer(true);
        });
        settle();
    }

    @After
    public void close() {
        if (mScenario != null) {
            mScenario.close();
        }
    }

    @Test
    public void theOpenedPlayerShowsThePlayingChapter() {
        assertFirst(5);
    }

    @Test
    public void theNextChapterIsShownWithTheFocusOnPlay() {
        mScenario.onActivity(activity -> activity.setSelected(30, "Глава 30"));
        settle();
        assertFirst(30);
        mScenario.onActivity(activity -> assertTrue(activity.findViewById(R.id.playBottom).isFocused()));
    }

    @Test
    public void theNextChapterIsShownAndFocusedWithTheFocusLeftInTheList() {
        focusList();
        mScenario.onActivity(activity -> activity.setSelected(30, "Глава 30"));
        settle();
        assertFirst(30);
        assertFocused(30);
    }

    @Test
    public void aRemoteMovingThroughTheListHoldsItAndTheListCatchesUpLater() {
        focusList();
        mScenario.onActivity(activity -> {
            // to the screen itself: the made-up book's load error is a dialog over it, which would take a sent key
            activity.dispatchKeyEvent(new KeyEvent(KeyEvent.ACTION_DOWN, KeyEvent.KEYCODE_DPAD_DOWN));
            activity.dispatchKeyEvent(new KeyEvent(KeyEvent.ACTION_UP, KeyEvent.KEYCODE_DPAD_DOWN));
            activity.setSelected(30, "Глава 30");
        });
        settle();
        mScenario.onActivity(activity -> assertTrue(first(activity) < 10));
        SystemClock.sleep(16_000);
        assertFirst(30);
        assertFocused(30);
    }

    @Test
    public void playShowsThePlayingChapterOfAListLeftElsewhere() {
        mScenario.onActivity(activity -> {
            activity.setImageDrawable(R.drawable.ic_play);
            list(activity).scrollToPosition(50);
        });
        settle();
        mScenario.onActivity(activity -> {
            assertTrue(first(activity) > 30);
            activity.setImageDrawable(R.drawable.ic_pause);
        });
        settle();
        assertFirst(5);
    }

    private void focusList() {
        mScenario.onActivity(activity ->
                assertTrue(list(activity).findViewHolderForAdapterPosition(5).itemView.requestFocus()));
        settle();
    }

    private void assertFirst(int chapter) {
        mScenario.onActivity(activity -> assertEquals(chapter, first(activity)));
    }

    private void assertFocused(int chapter) {
        mScenario.onActivity(activity -> assertTrue(
                list(activity).findViewHolderForAdapterPosition(chapter).itemView.isFocused()));
    }

    private static int first(BookActivity activity) {
        return ((LinearLayoutManager) list(activity).getLayoutManager()).findFirstVisibleItemPosition();
    }

    private static RecyclerView list(BookActivity activity) {
        return activity.findViewById(R.id.list);
    }

    private static void settle() {
        InstrumentationRegistry.getInstrumentation().waitForIdleSync();
        SystemClock.sleep(800);
    }
}
