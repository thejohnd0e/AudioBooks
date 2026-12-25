package link.intertop.audiobooks.update;

import static androidx.test.espresso.Espresso.onView;
import static androidx.test.espresso.Espresso.pressBack;
import static androidx.test.espresso.action.ViewActions.click;
import static androidx.test.espresso.assertion.ViewAssertions.doesNotExist;
import static androidx.test.espresso.assertion.ViewAssertions.matches;
import static androidx.test.espresso.matcher.RootMatchers.isDialog;
import static androidx.test.espresso.matcher.ViewMatchers.isDisplayed;
import static androidx.test.espresso.matcher.ViewMatchers.withText;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;

import android.Manifest;
import android.app.Instrumentation;
import android.content.Context;
import android.content.SharedPreferences;
import android.os.Build;
import android.os.SystemClock;
import android.util.DisplayMetrics;
import android.view.InputDevice;
import android.view.MotionEvent;
import androidx.preference.PreferenceManager;
import androidx.test.core.app.ActivityScenario;
import androidx.test.ext.junit.runners.AndroidJUnit4;
import androidx.test.platform.app.InstrumentationRegistry;
import androidx.test.rule.GrantPermissionRule;
import link.intertop.audiobooks.BuildConfig;
import link.intertop.audiobooks.R;
import link.intertop.audiobooks.activity.MainActivity;
import link.intertop.audiobooks.pojo.StorageUtil;
import link.intertop.audiobooks.search.Sources;
import java.lang.reflect.Field;
import org.junit.After;
import org.junit.Before;
import org.junit.Rule;
import org.junit.Test;
import org.junit.rules.RuleChain;
import org.junit.rules.TestRule;
import org.junit.runner.RunWith;

/** What closes the offer of a new version on the main screen, and for how long. */
@RunWith(AndroidJUnit4.class)
public class UpdateOfferTest {

    private static final String SNOOZED = "update_snooze_version";

    @Rule
    public final TestRule notifications = Build.VERSION.SDK_INT >= 33
            ? GrantPermissionRule.grant(Manifest.permission.POST_NOTIFICATIONS) : RuleChain.emptyRuleChain();

    private final Instrumentation instrumentation = InstrumentationRegistry.getInstrumentation();
    private Context context;
    private SharedPreferences prefs;
    private boolean autoUpdate;
    private ActivityScenario<MainActivity> scenario;

    @Before
    public void setUp() throws Exception {
        context = instrumentation.getTargetContext();
        prefs = PreferenceManager.getDefaultSharedPreferences(context);
        autoUpdate = prefs.getBoolean(Updater.PREF, true);
        //no other dialog over the screen, and no real check that takes the offer away
        context.getSharedPreferences("FIRST", Context.MODE_PRIVATE).edit()
                .putBoolean("first", true).putBoolean("notification_asked", true).commit();
        SharedPreferences.Editor edit = prefs.edit().putBoolean(Updater.PREF, false).remove(SNOOZED)
                .putInt("whats_new_seen_build", BuildConfig.VERSION_CODE);
        if (!prefs.contains(Sources.PREF_RANKED_AT)) {
            edit.putLong(Sources.PREF_RANKED_AT, 0);
        }
        edit.commit();
        new StorageUtil(context).storeBattaryOptimizeDisenbled(true);
        set("closedVersion", null);
        set("offer", new Updater.Offer(new UpdateSources.Release("99.0", "https://example.com/a.apk", null), null, null));
        scenario = ActivityScenario.launch(MainActivity.class);
        assertOffered();
    }

    @After
    public void tearDown() throws Exception {
        if (scenario != null) {
            scenario.close();
        }
        set("offer", null);
        set("closedVersion", null);
        prefs.edit().putBoolean(Updater.PREF, autoUpdate).remove(SNOOZED).commit();
    }

    @Test
    public void aTapPastTheDialogLeavesItOpen() {
        DisplayMetrics screen = context.getResources().getDisplayMetrics();
        tap(screen.widthPixels * 0.07f, screen.heightPixels * 0.08f); // the menu button under the dialog
        SystemClock.sleep(1_000);
        assertOffered();
        assertNull(prefs.getString(SNOOZED, null));
    }

    @Test
    public void backPutsItOffUntilTheNextStart() throws Exception {
        pressBack();
        assertGone();
        assertNull("not for a day", prefs.getString(SNOOZED, null));
        assertNull(Updater.pending(context));
        scenario.recreate();
        assertGone();

        set("closedVersion", null); // what a new process starts with
        assertNotNull(Updater.pending(context));
        scenario.recreate();
        assertOffered();
    }

    @Test
    public void laterPutsItOffForADay() throws Exception {
        onView(withText(R.string.update_later)).inRoot(isDialog()).perform(click());
        assertGone();
        assertEquals("99.0", prefs.getString(SNOOZED, null));
        set("closedVersion", null);
        assertNull("a new process does not offer it either", Updater.pending(context));
    }

    private static void assertOffered() {
        onView(withText(R.string.update_title)).inRoot(isDialog()).check(matches(isDisplayed()));
    }

    private static void assertGone() {
        onView(withText(R.string.update_title)).check(doesNotExist());
    }

    /** A real touch: Espresso's own goes to a view, not past its window. */
    private void tap(float x, float y) {
        long now = SystemClock.uptimeMillis();
        for (int action : new int[] {MotionEvent.ACTION_DOWN, MotionEvent.ACTION_UP}) {
            MotionEvent event = MotionEvent.obtain(now, SystemClock.uptimeMillis(), action, x, y, 0);
            event.setSource(InputDevice.SOURCE_TOUCHSCREEN);
            instrumentation.getUiAutomation().injectInputEvent(event, true);
            event.recycle();
        }
    }

    private static void set(String name, Object value) throws Exception {
        Field field = Updater.class.getDeclaredField(name);
        field.setAccessible(true);
        field.set(null, value);
    }
}
