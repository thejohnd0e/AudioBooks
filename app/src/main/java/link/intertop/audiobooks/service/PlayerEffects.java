package link.intertop.audiobooks.service;

import android.content.Context;
import android.media.audiofx.Equalizer;
import android.media.audiofx.PresetReverb;
import android.util.Log;
import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.annotation.OptIn;
import androidx.media3.common.AuxEffectInfo;
import androidx.media3.common.util.UnstableApi;
import androidx.media3.exoplayer.ExoPlayer;
import link.intertop.audiobooks.android_equalizer.EqualizerModel;
import link.intertop.audiobooks.android_equalizer.Settings;
import link.intertop.audiobooks.pojo.StorageUtil;

/**
 * The equalizer and the 3D room of one player, as saved ({@link Settings}): the books' and the radio's have the same
 * ones. The balance, the bass, the night sound and the boost are the sink's ({@link BalanceAudioProcessor}).
 * While the equalizer's dialog is open the bands are the dialog's own, not played from here. Main thread only.
 */
@OptIn(markerClass = UnstableApi.class)
final class PlayerEffects {

    private static final String TAG = "PlayerEffects";

    private final StorageUtil storage;
    private final ExoPlayer player;
    private boolean dialogOpen;
    @Nullable
    private Equalizer equalizer;
    @Nullable
    private PresetReverb reverb;

    PlayerEffects(@NonNull Context context, @NonNull ExoPlayer player) {
        this.storage = new StorageUtil(context.getApplicationContext());
        this.player = player;
    }

    /** Effects belong to the audio session, which outlives chapter changes: attached once and on a new session. */
    void attach() {
        if (dialogOpen) {
            return;
        }
        storage.loadEqualizerSettings(); //also the sink's balance and night sound, which play with the equalizer off too
        if (Settings.isEqualizerEnabled) {
            start();
        } else {
            stop();
        }
    }

    /** The equalizer's dialog opened, or closed with its settings saved. */
    void onDialog(boolean open) {
        dialogOpen = open;
        if (open) {
            stop();
        } else {
            storage.loadEqualizerSettings();
            start();
        }
    }

    private void start() {
        stop();
        int session = player.getAudioSessionId();
        if (session <= 0) {
            return;
        }
        if (Settings.equalizerModel == null) {
            Settings.equalizerModel = new EqualizerModel();
            Settings.equalizerModel.setReverbPreset(PresetReverb.PRESET_NONE);
            Settings.equalizerModel.setBassStrength((short) 0);
        }
        try {
            equalizer = new Equalizer(0, session);
            equalizer.setEnabled(Settings.isEqualizerEnabled);
            //the same mapping as the dialog: the sound heard while editing is the one kept after closing it
            Settings.applyTo(equalizer);
        } catch (RuntimeException e) {
            Log.w(TAG, "No equalizer", e);
            stop();
        }
    }

    private void stop() {
        releaseEqualizer();
        applyReverb(); //the room follows the equalizer's switch
    }

    /**
     * The 3D room, played as an auxiliary send effect of the player: a PresetReverb on the session itself is an insert
     * effect and passes only the reverb's own wet sound, which on some devices is silence. The send keeps the dry
     * sound; no room chosen, or the equalizer off, takes the send away.
     */
    void applyReverb() {
        short preset = Settings.equalizerModel == null ? PresetReverb.PRESET_NONE
                : Settings.equalizerModel.getReverbPreset();
        if (Settings.isReverbOn(preset)) {
            try {
                if (reverb == null) {
                    reverb = new PresetReverb(0, 0);
                }
                reverb.setPreset(preset);
                reverb.setEnabled(true);
                player.setAuxEffectInfo(new AuxEffectInfo(reverb.getId(), 1f));
                return;
            } catch (RuntimeException e) {
                Log.w(TAG, "No reverb", e);
            }
        }
        player.clearAuxEffectInfo();
        releaseReverb();
    }

    /** Before the player's own release. */
    void release() {
        releaseEqualizer();
        releaseReverb();
    }

    private void releaseEqualizer() {
        if (equalizer != null) {
            equalizer.release();
            equalizer = null;
        }
    }

    private void releaseReverb() {
        if (reverb != null) {
            reverb.release();
            reverb = null;
        }
    }
}
