package link.intertop.audiobooks.service;

import android.content.Context;
import android.content.Intent;
import android.media.audiofx.AudioEffect;
import androidx.annotation.NonNull;
import androidx.annotation.OptIn;
import androidx.media3.common.util.UnstableApi;
import androidx.media3.exoplayer.ExoPlayer;
import link.intertop.audiobooks.android_equalizer.Settings;
import link.intertop.audiobooks.pojo.StorageUtil;

/**
 * The sound settings of the equalizer's window ({@link Settings}) for one player, the books' or the radio's: loads them
 * for the sink, which plays all of them ({@link EndAwareRenderersFactory}), and leaves the player's sound to the user's
 * other equalizer app while the window's switch is off. The device's own effects are not used.
 */
@OptIn(markerClass = UnstableApi.class)
final class PlayerEffects {

    private final Context app;
    private final StorageUtil storage;
    private final ExoPlayer player;
    /** The session another equalizer was told it may take; 0 for none. */
    private int offered;

    PlayerEffects(@NonNull Context context, @NonNull ExoPlayer player) {
        this.app = context.getApplicationContext();
        this.storage = new StorageUtil(app);
        this.player = player;
    }

    /** Called for a new player, on a new audio session, and when the window opened, was switched or closed. */
    void attach() {
        if (!Settings.isEditing) { //else they are the open window's, not saved yet
            storage.loadEqualizerSettings();
        }
        offer(Settings.isEqualizerEnabled ? 0 : player.getAudioSessionId());
    }

    /**
     * With the switch off the sound is left as it is, for the user's own equalizer app to take: it learns of the
     * session from these broadcasts only. With it on, or with the player gone, the offer is taken back.
     */
    private void offer(int session) {
        int next = Math.max(0, session);
        if (next == offered) {
            return;
        }
        if (offered != 0) {
            tellEqualizers(AudioEffect.ACTION_CLOSE_AUDIO_EFFECT_CONTROL_SESSION, offered);
        }
        if (next != 0) {
            tellEqualizers(AudioEffect.ACTION_OPEN_AUDIO_EFFECT_CONTROL_SESSION, next);
        }
        offered = next;
    }

    private void tellEqualizers(String action, int session) {
        app.sendBroadcast(new Intent(action)
                .putExtra(AudioEffect.EXTRA_AUDIO_SESSION, session)
                .putExtra(AudioEffect.EXTRA_PACKAGE_NAME, app.getPackageName())
                .putExtra(AudioEffect.EXTRA_CONTENT_TYPE, AudioEffect.CONTENT_TYPE_MUSIC));
    }

    /** Before the player's own release. */
    void release() {
        offer(0);
    }
}
