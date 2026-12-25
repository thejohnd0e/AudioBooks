package link.intertop.audiobooks.android_equalizer;

import android.graphics.Color;

/**
 * Holder of the constants the service, the dialog and {@link AnalogController} share. The fragment UI that once
 * lived here was never instantiated and is gone; {@link DialogEqualizerFragment} is the equalizer screen.
 */
public final class EqualizerFragment {

    /** The equalizer's window opened or closed, or its switch, {@link Settings#isEqualizerEnabled}, turned. */
    public static final String Broadcast_EqualizerWindow = "equalizer_window";
    static int themeColor = Color.parseColor("#B24242");

    private EqualizerFragment() {
    }
}
