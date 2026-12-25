package link.intertop.audiobooks.service;

import android.os.Looper;
import androidx.annotation.MainThread;
import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import java.util.Objects;
import java.util.concurrent.CopyOnWriteArrayList;

/**
 * What the player's own button shows, for the rows of «Продолжить слушать»: which book the player holds (or is
 * reading from the database to play) and whether its button shows Pause. One immutable sample; every reader of the
 * screen gets the same one, on the main thread. Without a running service it is {@link #EMPTY}: reading it never
 * starts the service.
 */
public final class ContinuePlaybackState {

    /** Nothing loaded: every row offers Play. */
    public static final ContinuePlaybackState EMPTY = new ContinuePlaybackState(null, false);

    /** Told on the main thread with each new sample. */
    public interface Listener {
        void onContinuePlayback(@NonNull ContinuePlaybackState state);
    }

    private static final CopyOnWriteArrayList<Listener> LISTENERS = new CopyOnWriteArrayList<>();
    private static volatile ContinuePlaybackState current = EMPTY;

    /** The book the player holds or is restoring, null for none. */
    @Nullable
    public final String bookUrl;
    /** The player's button shows Pause: the user wants it to play and no other app silences it. */
    public final boolean showsPause;

    ContinuePlaybackState(@Nullable String bookUrl, boolean showsPause) {
        this.bookUrl = bookUrl;
        this.showsPause = bookUrl != null && showsPause;
    }

    /** Whether the row of {@code url} should offer Pause. */
    public boolean showsPauseFor(@Nullable String url) {
        return showsPause && url != null && url.equals(bookUrl);
    }

    @NonNull
    public static ContinuePlaybackState current() {
        return current;
    }

    /** Adds the listener and tells it the current sample at once. */
    @MainThread
    public static void addListener(@NonNull Listener listener) {
        if (!LISTENERS.contains(listener)) {
            LISTENERS.add(listener);
        }
        listener.onContinuePlayback(current);
    }

    @MainThread
    public static void removeListener(@NonNull Listener listener) {
        LISTENERS.remove(listener);
    }

    /** The service publishes a sample (main thread); listeners hear only a change. */
    @MainThread
    static void publish(@NonNull ContinuePlaybackState state) {
        if (Looper.myLooper() != Looper.getMainLooper()) {
            throw new IllegalStateException("publish off the main thread");
        }
        if (state.equals(current)) {
            return;
        }
        current = state;
        for (Listener listener : LISTENERS) {
            listener.onContinuePlayback(state);
        }
    }

    @Override
    public boolean equals(Object other) {
        if (this == other) {
            return true;
        }
        if (!(other instanceof ContinuePlaybackState)) {
            return false;
        }
        ContinuePlaybackState that = (ContinuePlaybackState) other;
        return showsPause == that.showsPause && Objects.equals(bookUrl, that.bookUrl);
    }

    @Override
    public int hashCode() {
        return Objects.hash(bookUrl, showsPause);
    }

    @NonNull
    @Override
    public String toString() {
        return "ContinuePlaybackState{" + bookUrl + ", pause=" + showsPause + "}";
    }
}
