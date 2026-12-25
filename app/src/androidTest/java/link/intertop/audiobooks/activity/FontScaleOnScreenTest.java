package link.intertop.audiobooks.activity;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

import android.content.Context;
import android.content.SharedPreferences;
import android.util.TypedValue;
import androidx.preference.PreferenceManager;
import androidx.test.core.app.ActivityScenario;
import androidx.test.core.app.ApplicationProvider;
import androidx.test.ext.junit.runners.AndroidJUnit4;
import link.intertop.audiobooks.AppThemes;
import link.intertop.audiobooks.FontScale;
import link.intertop.audiobooks.R;
import org.junit.After;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;

/** «Размер шрифта» reaches a real screen: AppCompat's own configuration once replaced it, and the setting did nothing. */
@RunWith(AndroidJUnit4.class)
public class FontScaleOnScreenTest {

    private final Context mContext = ApplicationProvider.getApplicationContext();
    private final SharedPreferences mPreferences = PreferenceManager.getDefaultSharedPreferences(mContext);
    private int mBefore;

    @Before
    public void keep() {
        mBefore = mPreferences.getInt(FontScale.PREF, FontScale.DEFAULT);
    }

    @After
    public void giveBack() {
        mPreferences.edit().putInt(FontScale.PREF, mBefore).commit();
    }

    @Test
    public void aScreensTextFollowsTheSetting() {
        float[] plain = on(FontScale.DEFAULT);
        float[] large = on(145);
        float[] small = on(80);
        assertEquals(plain[0] * 1.45f, large[0], .01f);
        assertEquals(plain[0] * .8f, small[0], .01f);
        // not in proportion: Android 14 and later enlarge a larger text less
        assertTrue(large[1] > plain[1] * 1.2f);
        assertTrue(small[1] < plain[1] * .9f);
    }

    /** The font scale of a screen at {@code percent} and its 16sp in pixels; its palette is still in place. */
    private float[] on(int percent) {
        mPreferences.edit().putInt(FontScale.PREF, percent).commit();
        float[] seen = new float[2];
        try (ActivityScenario<SleepTimerActivity> scenario = ActivityScenario.launch(SleepTimerActivity.class)) {
            scenario.onActivity(activity -> {
                seen[0] = activity.getResources().getConfiguration().fontScale;
                seen[1] = TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_SP, 16,
                        activity.getResources().getDisplayMetrics());
                TypedValue accent = new TypedValue();
                activity.getTheme().resolveAttribute(androidx.appcompat.R.attr.colorAccent, accent, true);
                assertEquals(color(AppThemes.paletteStyle(mContext)), accent.data);
            });
        }
        return seen;
    }

    /** The accent of a palette overlay by itself. */
    private int color(int style) {
        android.content.res.Resources.Theme theme = mContext.getResources().newTheme();
        theme.applyStyle(style, true);
        TypedValue value = new TypedValue();
        theme.resolveAttribute(androidx.appcompat.R.attr.colorAccent, value, true);
        return value.data;
    }
}
