package link.intertop.audiobooks.activity;

import android.content.Context;
import android.graphics.Color;
import android.graphics.drawable.ColorDrawable;
import android.os.Bundle;
import androidx.appcompat.app.AppCompatActivity;
import link.intertop.audiobooks.AppThemes;
import link.intertop.audiobooks.FontScale;
import link.intertop.audiobooks.PaletteBinder;
import link.intertop.audiobooks.R;
import link.intertop.audiobooks.fragment.SleepTimerDialogFragment;

/** The sleep timer's window for its notification, over whatever is on the screen: clear itself, it closes with it. */
public class SleepTimerActivity extends AppCompatActivity {

    /** The screen at the chosen font scale (FontScale). */
    @Override
    protected void attachBaseContext(Context newBase) {
        super.attachBaseContext(FontScale.wrap(newBase));
    }

    /** From the player service. Extras: "time" (remaining ms), "endAt" (epoch ms, 0 for end-of-chapter),
     * "paused" (boolean), "mode" ({@code SleepTimerPresenter.MODE_*}). */
    public static final String bradcast_UpdateTimer = "updateTimer";

    /** From the player service: the timer fired or was cancelled. */
    public static final String bradcast_FinishTimer = "finishTimer";

    /** To the player service: reply with {@link #bradcast_UpdateTimer}. */
    public static final String Broadcast_UPDATE_TIMER_START = "updateTimerStart";

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        AppThemes.apply(this, R.style.AppTheme_SwipeOnClose, R.style.LightAppTheme_SwipeOnClose,
                R.style.AppThemeBlack_SwipeOnClose);
        super.onCreate(savedInstanceState);
        PaletteBinder.bind(this); // the window's dialogs in the palette
        getWindow().setBackgroundDrawable(new ColorDrawable(Color.TRANSPARENT));
        getWindow().setStatusBarColor(Color.TRANSPARENT);
        getWindow().setNavigationBarColor(Color.TRANSPARENT);
        if (savedInstanceState == null) {
            SleepTimerDialogFragment.newInstance(false).show(getSupportFragmentManager(), SleepTimerDialogFragment.TAG);
        }
    }
}
