package link.intertop.audiobooks.policy;

import android.content.Context;
import android.content.SharedPreferences;
import android.os.Handler;
import android.os.Looper;
import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.preference.PreferenceManager;
import link.intertop.audiobooks.App;
import link.intertop.audiobooks.Url;
import link.intertop.audiobooks.model.AudioDBModel;
import link.intertop.audiobooks.pojo.StorageUtil;
import link.intertop.audiobooks.pojo.TimeStartPOJO;
import link.intertop.audiobooks.service.Checkpoint;
import link.intertop.audiobooks.service.PlaybackSettings;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.concurrent.CopyOnWriteArraySet;

/**
 * The speed and the pitch of each book: narrators differ, so a book keeps what was set in it, and a new book starts at
 * the recording's own, 1× and no pitch shift. A book at both defaults has no entry.
 *
 * <p>With the setting {@link #PREF_ONE} one speed serves every book: it is read and set here instead of the book's
 * own, which stays as it was for the day the setting is off again. The pitch is always the book's.
 *
 * <p>Keyed by the book's {@link Url#canonical} URL, the value "speed|pitch" (pitch in semitones). Synced and backed up
 * as these entries ({@link #entries}, {@link #applySynced}, {@link #restore}).
 */
public final class BookSound {

    /** Told on the main thread when the sound of the book {@code key} (its canonical URL), its boost too, changed. */
    public interface Listener {
        void onBookSound(@NonNull String key);
    }

    private static final String FILE = "book_sound";
    /** The one speed and pitch of every book that came before: moved once onto the books begun then. */
    private static final String KEY_MOVED = "book_sound_moved";
    private static final String OLD_SPEED = "speed", OLD_PITCH = "pitch";

    /** The settings «Одна скорость для всех книг» and that speed, in hundredths; synced like the other settings. */
    public static final String PREF_ONE = "one_speed", PREF_ONE_VALUE = "one_speed_value";
    /** The setting «Шаг скорости и тона»: one press of minus or plus, in hundredths of 1× and in tenths of a semitone. */
    public static final String PREF_STEP = "sound_step";
    /** Told to the listeners in place of a book when the one speed changed: every book is at it. */
    private static final String EVERY = "*";
    /** Held here: the preferences keep their listeners weakly. */
    private static SharedPreferences.OnSharedPreferenceChangeListener settingsListener;

    private static final Object LOCK = new Object();
    private static final Set<Listener> LISTENERS = new CopyOnWriteArraySet<>();
    /** Told when the user changed a book's sound on this device, not when a sync brought one. */
    @Nullable
    private static volatile Runnable userListener;

    private BookSound() {
    }

    // ---------------------------------------------------------------- reading

    /** The speed the book at {@code bookUrl} plays at: the one of all books, or its own. */
    public static float speed(@Nullable String bookUrl) {
        return isOne() ? speedOf(settings().getInt(PREF_ONE_VALUE, 100)) : ownSpeed(bookUrl);
    }

    /** Whether one speed serves every book. */
    public static boolean isOne() {
        return settings().getBoolean(PREF_ONE, false);
    }

    /** The setting {@link #PREF_STEP}: 1, 2 or 5; the finest unless another was chosen. */
    public static int step() {
        return stepOf(settings().getString(PREF_STEP, null));
    }

    static int stepOf(@Nullable String value) {
        return "5".equals(value) ? 5 : "2".equals(value) ? 2 : 1;
    }

    /** The speed kept for the book at {@code bookUrl} itself; 1 for a book never set, or none. */
    public static float ownSpeed(@Nullable String bookUrl) {
        float[] sound = parse(raw(bookUrl));
        return sound == null ? 1f : sound[0];
    }

    /** The pitch of the book at {@code bookUrl}, in semitones; 0 for a book never set, or none. */
    public static float pitch(@Nullable String bookUrl) {
        float[] sound = parse(raw(bookUrl));
        return sound == null ? 0f : sound[1];
    }

    /** Whether {@code key} (of {@link Listener}) is the book at {@code bookUrl}. */
    public static boolean isOf(@NonNull String key, @Nullable String bookUrl) {
        return bookUrl != null && !bookUrl.isEmpty() && (EVERY.equals(key) || key.equals(Url.canonical(bookUrl)));
    }

    public static void listen(@NonNull Listener listener) {
        LISTENERS.add(listener);
    }

    public static void unlisten(@NonNull Listener listener) {
        LISTENERS.remove(listener);
    }

    /** The one follower of the user's own changes (the sync, which sends them). */
    public static void setUserListener(@Nullable Runnable listener) {
        userListener = listener;
    }

    // ---------------------------------------------------------------- setting

    /** Follows the one speed's settings, changed here, on the settings screen or by a sync. Once, at process start. */
    public static void followSettings() {
        settingsListener = (preferences, key) -> {
            if (PREF_ONE.equals(key) || PREF_ONE_VALUE.equals(key)) {
                tell(EVERY);
            }
        };
        settings().registerOnSharedPreferenceChangeListener(settingsListener);
    }

    /** Sets the speed of the book at {@code bookUrl}, or of all of them ({@link #isOne}); its pitch stays. */
    public static void setSpeed(@Nullable String bookUrl, float speed) {
        if (isOne()) {
            setOne(speed);
        } else {
            set(bookUrl, speed, pitch(bookUrl));
        }
    }

    /** Sets the one speed of all books, whether or not it is in use yet. */
    public static void setOne(float speed) {
        int value = hundredths(speed);
        if (settings().getInt(PREF_ONE_VALUE, 0) == value) {
            return;
        }
        settings().edit().putInt(PREF_ONE_VALUE, value).apply();
        Runnable listener = userListener;
        if (listener != null) {
            listener.run();
        }
    }

    /** Sets the pitch of the book at {@code bookUrl}, in semitones; its speed stays. */
    public static void setPitch(@Nullable String bookUrl, float pitch) {
        set(bookUrl, ownSpeed(bookUrl), pitch);
    }

    /** Sets both; the defaults (1×, 0) take the book's entry away. */
    public static void set(@Nullable String bookUrl, float speed, float pitch) {
        if (bookUrl == null || bookUrl.isEmpty()) {
            return;
        }
        String key = Url.canonical(bookUrl);
        String value = serialize(speed, pitch);
        synchronized (LOCK) {
            if (Objects.equals(prefs().getString(key, null), value)) {
                return;
            }
            store(prefs().edit(), key, value).apply();
        }
        tell(key);
        Runnable listener = userListener;
        if (listener != null) {
            listener.run();
        }
    }

    // ---------------------------------------------------------------- the cloud and the backup

    /** Every book's entry: book → "speed|pitch". */
    @NonNull
    public static Map<String, String> entries() {
        Map<String, String> out = new HashMap<>();
        for (Map.Entry<String, ?> e : prefs().getAll().entrySet()) {
            if (e.getValue() instanceof String && parse((String) e.getValue()) != null) {
                out.put(e.getKey(), (String) e.getValue());
            }
        }
        return out;
    }

    /**
     * Takes a synced state: what {@code merged} changed against {@code mine}, the {@link #entries} the sync read,
     * unless the book's sound changed here since. An entry this version cannot read is left out.
     */
    public static void applySynced(@NonNull Map<String, String> mine, @NonNull Map<String, String> merged) {
        Set<String> keys = new HashSet<>(mine.keySet());
        keys.addAll(merged.keySet());
        for (String key : keys) {
            String was = mine.get(key);
            String to = merged.get(key);
            if (Objects.equals(was, to) || to != null && parse(to) == null) {
                continue;
            }
            synchronized (LOCK) {
                if (!Objects.equals(prefs().getString(key, null), was)) {
                    continue; // changed here meanwhile: the next sync takes it up
                }
                SharedPreferences.Editor edit = prefs().edit();
                if (to == null) {
                    edit.remove(key);
                } else {
                    float[] sound = parse(to);
                    store(edit, key, serialize(sound[0], sound[1]));
                }
                edit.apply();
            }
            tell(key);
        }
    }

    /** Adds the entries of a backup being restored to this device's, over its own for the same books. */
    public static void restore(@NonNull Map<String, String> backup) {
        Map<String, String> mine = entries();
        Map<String, String> merged = new HashMap<>(mine);
        merged.putAll(backup);
        applySynced(mine, merged);
    }

    /**
     * Once, on the first start of a version with a sound per book: the one speed and pitch every book had until then
     * go to the books begun by then (a place kept, a chapter reached), so none of them sounds otherwise. Books begun
     * later start at the defaults.
     */
    public static void moveOldSound(@NonNull Context context) {
        SharedPreferences storage = context.getSharedPreferences(StorageUtil.STORAGE, Context.MODE_PRIVATE);
        if (storage.getBoolean(KEY_MOVED, false)) {
            return;
        }
        float speed = storage.getFloat(OLD_SPEED, 1f);
        float pitch = storage.getFloat(OLD_PITCH, 0f);
        String value = serialize(speed, pitch);
        if (value != null) {
            Set<String> begun = begunBooks(context, storage);
            synchronized (LOCK) {
                SharedPreferences.Editor edit = prefs().edit();
                for (String key : begun) {
                    if (!prefs().contains(key)) {
                        edit.putString(key, value);
                    }
                }
                edit.apply();
            }
        }
        storage.edit().putBoolean(KEY_MOVED, true).remove(OLD_SPEED).remove(OLD_PITCH).apply();
    }

    /** The canonical URLs of the books begun on this device: a place kept, a chapter reached. */
    @NonNull
    static Set<String> begunBooks(@NonNull Context context, @NonNull SharedPreferences storage) {
        Set<String> urls = new HashSet<>();
        String prefix = Checkpoint.key("");
        for (Map.Entry<String, ?> e : storage.getAll().entrySet()) {
            Checkpoint c = e.getKey().startsWith(prefix) && e.getValue() instanceof String
                    ? Checkpoint.parse((String) e.getValue()) : null;
            if (c != null) {
                urls.add(c.bookUrl);
            }
        }
        try {
            for (TimeStartPOJO audio : new AudioDBModel(context).getAll()) {
                urls.add(audio.getUrl());
            }
        } catch (RuntimeException ignored) {
            // the chapter rows unreadable: the checkpoints alone
        }
        Set<String> begun = new HashSet<>();
        for (String url : urls) {
            if (url != null && !url.isEmpty()) {
                begun.add(Url.canonical(url));
            }
        }
        return begun;
    }

    // ---------------------------------------------------------------- the one speed

    /** {@code speed} as the setting holds it. */
    static int hundredths(float speed) {
        return Math.round(PlaybackSettings.clampSpeed(speed) * 100);
    }

    /** The speed of the setting's {@code hundredths}, within the player's range. */
    static float speedOf(int hundredths) {
        return PlaybackSettings.clampSpeed(hundredths / 100f);
    }

    /** Whether {@code text} is a value of {@link #PREF_ONE_VALUE} this version takes. */
    public static boolean isOneValue(@NonNull String text) {
        try {
            int value = Integer.parseInt(text);
            return value == hundredths(speedOf(value));
        } catch (NumberFormatException e) {
            return false;
        }
    }

    // ---------------------------------------------------------------- the entry

    /** "speed|pitch" within the player's range; null for the defaults, which have no entry. */
    @Nullable
    static String serialize(float speed, float pitch) {
        speed = Math.round(PlaybackSettings.clampSpeed(speed) * 100) / 100f;
        pitch = Math.round(PlaybackSettings.clampPitch(pitch) * 10) / 10f;
        if (speed == 1f && pitch == 0f) {
            return null;
        }
        return String.format(Locale.ROOT, "%s|%s", trim(speed), trim(pitch));
    }

    private static String trim(float value) {
        return value == (int) value ? String.valueOf((int) value) : String.valueOf(value);
    }

    /** {speed, pitch}; null for none or one of another form. */
    @Nullable
    static float[] parse(@Nullable String value) {
        int at = value == null ? -1 : value.indexOf('|');
        if (at < 0) {
            return null;
        }
        try {
            float speed = Float.parseFloat(value.substring(0, at));
            float pitch = Float.parseFloat(value.substring(at + 1));
            if (!(speed > 0 && speed <= PlaybackSettings.MAX_SPEED + 0.001f)
                    || !(Math.abs(pitch) <= PlaybackSettings.MAX_PITCH + 0.001f)) {
                return null;
            }
            return new float[] {PlaybackSettings.clampSpeed(speed), PlaybackSettings.clampPitch(pitch)};
        } catch (NumberFormatException e) {
            return null;
        }
    }

    private static SharedPreferences.Editor store(SharedPreferences.Editor edit, String key, @Nullable String value) {
        return value == null ? edit.remove(key) : edit.putString(key, value);
    }

    @Nullable
    private static String raw(@Nullable String bookUrl) {
        return bookUrl == null || bookUrl.isEmpty() ? null : prefs().getString(Url.canonical(bookUrl), null);
    }

    private static SharedPreferences settings() {
        return PreferenceManager.getDefaultSharedPreferences(App.getInstance());
    }

    private static SharedPreferences prefs() {
        return App.getInstance().getSharedPreferences(FILE, Context.MODE_PRIVATE);
    }

    static void tell(String key) {
        new Handler(Looper.getMainLooper()).post(() -> {
            for (Listener listener : LISTENERS) {
                listener.onBookSound(key);
            }
        });
    }
}
