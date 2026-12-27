package link.intertop.audiobooks.fragment;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertTrue;

import android.app.Dialog;
import android.content.Context;
import android.content.Intent;
import android.graphics.Rect;
import android.os.SystemClock;
import android.view.View;
import androidx.fragment.app.DialogFragment;
import androidx.fragment.app.FragmentActivity;
import androidx.lifecycle.Lifecycle;
import androidx.test.core.app.ActivityScenario;
import androidx.test.core.app.ApplicationProvider;
import androidx.test.ext.junit.runners.AndroidJUnit4;
import com.google.android.material.bottomsheet.BottomSheetBehavior;
import com.google.gson.GsonBuilder;
import link.intertop.audiobooks.R;
import link.intertop.audiobooks.activity.BookActivity;
import link.intertop.audiobooks.activity.SleepTimerActivity;
import link.intertop.audiobooks.pojo.BookPOJO;
import org.junit.Test;
import org.junit.runner.RunWith;

/** The sleep timer's window: over the player's button with the start in sight, and by itself from the notification. */
@RunWith(AndroidJUnit4.class)
public class SleepTimerDialogFragmentTest {

    private final Context context = ApplicationProvider.getApplicationContext();

    @Test
    public void fromThePlayerItStandsOverTheButtonAndComesBackAfterATurn() {
        BookPOJO book = new BookPOJO();
        book.setUrl("https://example.com/sleep-timer-test/book");
        book.setName("Книга таймера");
        Intent intent = new Intent(context, BookActivity.class)
                .putExtra("arg_book", new GsonBuilder().serializeNulls().create().toJson(book));
        try (ActivityScenario<BookActivity> scenario = ActivityScenario.launch(intent)) {
            expand(scenario);
            scenario.onActivity(activity -> activity.findViewById(R.id.player_action_timer).performClick());
            SystemClock.sleep(1000);
            scenario.onActivity(activity -> assertOver(activity));
            scenario.recreate();
            expand(scenario);
            scenario.onActivity(activity -> assertOver(activity));
        }
    }

    private static void expand(ActivityScenario<BookActivity> scenario) {
        scenario.onActivity(activity -> BottomSheetBehavior.from(activity.findViewById(R.id.player))
                .setState(BottomSheetBehavior.STATE_EXPANDED));
        SystemClock.sleep(1500);
    }

    private static void assertOver(BookActivity activity) {
        float density = activity.getResources().getDisplayMetrics().density;
        Rect button = onScreen(activity.findViewById(R.id.player_action_timer));
        Dialog window = window(activity);
        Rect card = onScreen((View) window.findViewById(R.id.timerScroll).getParent());
        Rect start = onScreen(window.findViewById(R.id.start));
        assertTrue(card + " over " + button, card.bottom <= button.top && button.top - card.bottom <= 8 * density);
        assertTrue(card + " beside " + button, card.left <= button.centerX() && card.right >= button.centerX());
        assertTrue("the start is out of sight: " + start + " in " + card,
                start.bottom <= card.bottom && start.top >= card.top && start.height() >= 40 * density);
    }

    @Test
    public void theWarningIsFoldedUnderOneRow() {
        try (ActivityScenario<SleepTimerActivity> scenario = ActivityScenario.launch(SleepTimerActivity.class)) {
            SystemClock.sleep(800);
            scenario.onActivity(activity -> {
                Dialog window = window(activity);
                assertEquals(View.GONE, window.findViewById(R.id.signalBox).getVisibility());
                window.findViewById(R.id.signalRow).performClick();
                assertEquals(View.VISIBLE, window.findViewById(R.id.signalBox).getVisibility());
            });
            scenario.recreate();
            scenario.onActivity(activity -> assertEquals("folded by a turn of the screen", View.VISIBLE,
                    window(activity).findViewById(R.id.signalBox).getVisibility()));
        }
    }

    @Test
    public void theNotificationsScreenGoesWithItsWindow() {
        try (ActivityScenario<SleepTimerActivity> scenario = ActivityScenario.launch(SleepTimerActivity.class)) {
            SystemClock.sleep(800);
            scenario.onActivity(activity -> window(activity).findViewById(R.id.timerClose).performClick());
            SystemClock.sleep(1500);
            assertEquals(Lifecycle.State.DESTROYED, scenario.getState());
        }
    }

    private static Dialog window(FragmentActivity activity) {
        DialogFragment window = (DialogFragment) activity.getSupportFragmentManager()
                .findFragmentByTag(SleepTimerDialogFragment.TAG);
        assertNotNull("no window", window);
        return window.requireDialog();
    }

    private static Rect onScreen(View view) {
        int[] at = new int[2];
        view.getLocationOnScreen(at);
        return new Rect(at[0], at[1], at[0] + view.getWidth(), at[1] + view.getHeight());
    }
}
