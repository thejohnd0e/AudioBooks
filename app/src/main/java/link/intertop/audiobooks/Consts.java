package link.intertop.audiobooks;


import static android.content.Context.ACTIVITY_SERVICE;
import static link.intertop.audiobooks.presenter.BookPresenter.Broadcast_PAUSE;
import static link.intertop.audiobooks.presenter.BookPresenter.Broadcast_PLAY;
import static link.intertop.audiobooks.presenter.BookPresenter.Broadcast_PLAY_NEXT;
import static link.intertop.audiobooks.presenter.BookPresenter.Broadcast_PLAY_PREVIOUS;
import static link.intertop.audiobooks.presenter.BookPresenter.Broadcast_RESUME;
import static link.intertop.audiobooks.presenter.BookPresenter.Broadcast_SEEK_NEXT_30;
import static link.intertop.audiobooks.presenter.BookPresenter.Broadcast_SEEK_PREVIOUS_10;

import android.app.Activity;
import android.app.ActivityManager;
import android.content.Context;
import android.content.Intent;
import android.content.res.Resources;
import android.graphics.drawable.Drawable;
import android.util.Log;
import android.util.TypedValue;
import android.view.KeyEvent;
import android.view.MenuItem;
import android.widget.EditText;
import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.core.graphics.drawable.DrawableCompat;
import link.intertop.audiobooks.search.Provider;
import java.util.Objects;
import java.util.regex.Pattern;
import javax.net.ssl.SSLSocketFactory;

public class Consts {
    private static final String TAG = "Consts";
    public static final Pattern REGEXP_URL = Pattern.compile(
            "^(https?://.+\\..+)|((content|file)://.+)$");

    public static final Pattern REGEXP_URL_PHOTO = Pattern.compile(
            "^(https?://.+\\.((jpg)|(png)|(jpeg)|(webp))(\\?.*)?)|((content|file)://.+)$", Pattern.CASE_INSENSITIVE);

    public static final Pattern REGEXP_URL_MP3 = Pattern.compile(
            "^https?://.+\\.mp3.*$", Pattern.CASE_INSENSITIVE);

    public static final Pattern REGEXP_EMAIL = Pattern.compile(
            "^[A-Z0-9._%+-]+@[A-Z0-9.-]+\\.[A-Z]{2,6}$", Pattern.CASE_INSENSITIVE);

    /**
     * The desktop Chrome the app claims to be, with the headers it sends (net/BrowserHeaders): a User-Agent is only a
     * browser's when the whole fingerprint agrees, an anti-bot wall refuses a "Chrome" that omits the rest of it.
     * Bump the version together with the client hints, which are derived from it.
     */
    public static final String USER_AGENT
            = "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/158.0.0.0 Safari/537.36";

    public static final int MODEL_BOOKS = 0;

    public static final int MODEL_GENRE = 1;

    public static final int MODEL_AUTOR = 2;

    public static final int MODEL_ARTIST = 3;

    public static final int TABLE_FAVORITE = 1;

    public static final int TABLE_HISTORY = 2;

    public static final int TABLE_SAVED = 3;

    public static final String ARG_MODEL = "ARG_MODEL";

    public static final String DBName = "audioBooksDB";

    public static final double COLLAPS_BUTTON_VISIBLE = 0.7;
    public static final double COLLAPS_BUTTON_VISIBLE_STEP = (1 - Consts.COLLAPS_BUTTON_VISIBLE);


    public static final int FRAGMENT_AUDIOBOOK = 0;

    public static final int FRAGMENT_GENRE = 1;

    public static final int FRAGMENT_AUTOR = 2;

    public static final int FRAGMENT_ARTIST = 3;

    public static final int FRAGMENT_FAVORITE = 4;

    public static final int FRAGMENT_HISTORY = 5;

    public static final int LAST_BOOK = 6;

    public static final int FRAGMENT_SETTINGS = 7;

    public static final int FRAGMENT_SAVED = 8;
    /** "Продолжить": the books to continue; the app's start screen unless another is chosen. */
    public static final int FRAGMENT_HOME = 9;

    public static final int FRAGMENT_TOP = 10;

    public static final int IMPORT_SITE_KNIGA_V_UHE = 0;

    public static final int IMPORT_SITE_ABOOK = 1;

    public static final int SOURCE_KNIGA_V_UHE = 0;

    public static final int SOURCE_IZI_BUK = 1;

    public static final int SOURCE_AUDIO_BOOK_MP3 = 2;

    public static final int SOURCE_ABOOK = 3;

    public static final int SOURCE_BAZA_KNIG = 4;

    public static final int SOURCE_KNIGOBLUD = 5;

    public static final int SOURCE_AUDIOBOO= 6;

    public static final int SOURCE_OTRUB = 7;

    public static final int SOURCE_POLEKNIG = 8;

    private static int SOURCE;

    private static String bazaKnigCookies = "";


    public static int getSOURCE() {
        return SOURCE;
    }



    public static String getBazaKnigCookies() {
        return bazaKnigCookies;
    }
//plus_version | android.test.purchased

    public static void setBazaKnigCookies(final String bazaKnigCookies) {
        Consts.bazaKnigCookies = bazaKnigCookies;
    }

    /** Selects the source whose {@link Provider#prefValue} is {@code value} (the {@code sorce_books} preference). */
    public static void setSOURCE(@NonNull String value) {
        for (Provider provider : Provider.values()) {
            if (value.equals(provider.prefValue)) {
                Consts.SOURCE = provider.sourceId;
            }
        }
    }


    public static int getAttributeColor(Context context, int attributeId) {
        TypedValue typedValue = new TypedValue();
        context.getTheme().resolveAttribute(attributeId, typedValue, true);
        int colorRes = typedValue.resourceId;
        int color = -1;
        try {
            color = context.getColor(colorRes);
        } catch (Resources.NotFoundException e) {
            Log.w(TAG, "Not found color resource by id: " + colorRes);
        }
        return color;
    }

    public static void setColorPrimeriTextInIconItemMenu(MenuItem item, @NonNull Context context) {
        Drawable drawable = item.getIcon();
        drawable = DrawableCompat.wrap(Objects.requireNonNull(drawable));
        DrawableCompat.setTint(drawable,
                Consts.getAttributeColor(context, R.attr.colorItemMenu));
        item.setIcon(drawable);
    }

    public static int indexOfByNumber(@NonNull String str, char c, int index) {
        int count = 0;
        for (int i = 0; i < str.length(); i++) {
            if (str.charAt(i) == c) {
                count++;
                if (count == index) return i;
            }
        }
        return -1;
    }

    /**
     * The player command broadcast of a media key, or null: PLAY plays, PAUSE pauses, PLAY_PAUSE toggles, FAST_FORWARD
     * and REWIND seek by the seek step, NEXT (and 3) and PREVIOUS change the chapter
     * ({@link #handleUserInput(Context, int)} makes the keys NEXT and PREVIOUS seek when the setting says so).
     */
    @Nullable
    public static String mediaKeyBroadcast(int keycode) {
        switch (keycode) {
            case KeyEvent.KEYCODE_MEDIA_PLAY:
                return Broadcast_RESUME;
            case KeyEvent.KEYCODE_MEDIA_PAUSE:
                return Broadcast_PAUSE;
            case KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE:
                return Broadcast_PLAY;
            case KeyEvent.KEYCODE_MEDIA_FAST_FORWARD:
                return Broadcast_SEEK_NEXT_30;
            case KeyEvent.KEYCODE_MEDIA_REWIND:
                return Broadcast_SEEK_PREVIOUS_10;
            case KeyEvent.KEYCODE_3:
            case KeyEvent.KEYCODE_MEDIA_NEXT:
                return Broadcast_PLAY_NEXT;
            case KeyEvent.KEYCODE_MEDIA_PREVIOUS:
                return Broadcast_PLAY_PREVIOUS;
            default:
                return null;
        }
    }

    /** Sends a media key to the player; @return true when it is one ({@link #mediaKeyBroadcast}). */
    public static boolean handleUserInput(@NonNull Context context, int keycode) {
        Log.d(TAG, "Keycode " + keycode);
        String action = mediaKeyBroadcast(keycode);
        if (action == null) {
            return false;
        }
        if (link.intertop.audiobooks.service.RadioService.mediaKey(keycode)) {
            return true; // the radio is on, or paused: the key is its
        }
        Intent command = new Intent(action);
        long step = keycode == KeyEvent.KEYCODE_MEDIA_NEXT || keycode == KeyEvent.KEYCODE_MEDIA_PREVIOUS
                ? link.intertop.audiobooks.service.SeekStep.keysMillis(context) : 0;
        if (step > 0) { // the setting: these keys seek
            command = new Intent(keycode == KeyEvent.KEYCODE_MEDIA_NEXT
                    ? Broadcast_SEEK_NEXT_30 : Broadcast_SEEK_PREVIOUS_10).putExtra("ms", step);
        }
        context.sendBroadcast(command.setPackage(context.getPackageName()));
        return true;
    }

    /**
     * A key of {@code activity}: a media key press goes to the player once and is consumed. Left unconsumed, the
     * system hands the same key to the media session as well and the command runs twice (a TV remote: two chapters
     * per press). A held key repeats nothing, media keys are not shortcuts while the user types (UI-16), and
     * without the player's service the key is left to the system.
     */
    public static boolean handleUserInput(@NonNull Activity activity, @NonNull KeyEvent event) {
        if (event.getAction() != KeyEvent.ACTION_DOWN || activity.getCurrentFocus() instanceof EditText) {
            return false;
        }
        if (mediaKeyBroadcast(event.getKeyCode()) == null
                || !isServiceRunning(activity, link.intertop.audiobooks.service.MediaPlayerService.class)) {
            return false; // no player of ours to take it: the key goes on to whoever plays
        }
        return event.getRepeatCount() > 0 || handleUserInput(activity.getApplicationContext(), event.getKeyCode());
    }

    public static boolean isServiceRunning(@NonNull Context context, Class<?> serviceClass) {
        ActivityManager manager = (ActivityManager) context.getSystemService(ACTIVITY_SERVICE);
        if (manager != null) {
            for (ActivityManager.RunningServiceInfo serviceInfo : manager.getRunningServices(
                    Integer.MAX_VALUE)) {
                if (serviceClass.getName().equals(serviceInfo.service.getClassName())) {
                    return true;
                }
            }
        }
        return false;
    }

    /**
     * Platform TLS: system trust store plus the network_security_config anchors, with default
     * hostname verification. Never replace it with a trust-all factory.
     */
    public static SSLSocketFactory socketFactory() {
        return (SSLSocketFactory) SSLSocketFactory.getDefault();
    }

    /** A word edge before and after, for any script: no letter or digit next to it. */
    private static final String NOT_AFTER_WORD = "(?<![\\p{L}\\p{N}])";
    private static final String NOT_BEFORE_WORD = "(?![\\p{L}\\p{N}])";

    private static final Pattern HMS = Pattern.compile("^\\d+:\\d{2}:\\d{2}$");
    private static final Pattern MS = Pattern.compile("^\\d+:\\d{2}$");
    private static final Pattern HOURS = Pattern.compile(
            "(?i)" + NOT_AFTER_WORD + "(\\d+)\\s*(?:часов|часа|час|ч)" + NOT_BEFORE_WORD + "\\.?");
    private static final Pattern MINUTES = Pattern.compile(
            "(?i)" + NOT_AFTER_WORD + "(\\d+)\\s*(?:минуты|минуту|минута|минут|мин)" + NOT_BEFORE_WORD + "\\.?");
    private static final Pattern SECONDS = Pattern.compile(
            "(?i)" + NOT_AFTER_WORD + "(\\d+)\\s*(?:секунды|секунду|секунда|секунд|сек)" + NOT_BEFORE_WORD + "\\.?");
    private static final Pattern BARE_HOURS = Pattern.compile("(\\d+)\\s*ч(?!\\.)");
    private static final Pattern BARE_MINUTES = Pattern.compile("(\\d+)\\s*мин(?!\\.)");
    private static final Pattern SPACES = Pattern.compile("\\s+");

    /**
     * The book's length as the lists show it ("5 ч. 4 мин."). Called for every book a list binds or a sync reads, so
     * its patterns are compiled once: compiling them on each call cost a slow TV tens of milliseconds a book.
     */
    public static String formatTimeDisplay(String timeStr) {
        if (timeStr == null || timeStr.trim().isEmpty()) return "";
        timeStr = timeStr.trim();

        if (HMS.matcher(timeStr).matches()) {
            String[] parts = timeStr.split(":");
            try {
                int h = Integer.parseInt(parts[0]);
                int m = Integer.parseInt(parts[1]);
                if (h == 0 && m == 0) return "0 ч. 0 мин.";
                if (h > 0 && m > 0) return h + " ч. " + m + " мин.";
                if (h > 0) return h + " ч.";
                return m + " мин.";
            } catch (Exception ignored) {}
        } else if (MS.matcher(timeStr).matches()) {
            String[] parts = timeStr.split(":");
            try {
                int m = Integer.parseInt(parts[0]);
                return m + " мин.";
            } catch (Exception ignored) {}
        }

        String result = timeStr;
        //word edges spelled out: \b is ASCII-only on Java 19+ (JVM tests), it would cut "минуты" after "мин"
        result = HOURS.matcher(result).replaceAll("$1 ч.");
        result = MINUTES.matcher(result).replaceAll("$1 мин.");
        result = SECONDS.matcher(result).replaceAll("");

        result = result.replace("часов", "ч.")
                       .replace("часа", "ч.")
                       .replace("час", "ч.")
                       .replace("минуты", "мин.")
                       .replace("минуту", "мин.")
                       .replace("минута", "мин.")
                       .replace("минут", "мин.");

        result = BARE_HOURS.matcher(result).replaceAll("$1 ч.");
        result = BARE_MINUTES.matcher(result).replaceAll("$1 мин.");

        result = SPACES.matcher(result).replaceAll(" ").trim();
        return result;
    }
    /**
     * True only when the device has no active network at all (airplane mode, nothing connected): then a failed load
     * of online content is not an error to report. A network without internet still counts as a network.
     */
    public static boolean isOffline(android.content.Context context) {
        if (context == null) return false;
        try {
            android.net.ConnectivityManager cm = (android.net.ConnectivityManager) context.getSystemService(android.content.Context.CONNECTIVITY_SERVICE);
            return cm != null && cm.getActiveNetwork() == null;
        } catch (Exception ignored) {
            return false;
        }
    }

    /**
     * False only when the device has no active network at all ({@link #isOffline}); any network (VPN, ethernet, one
     * without internet) counts, and an unknown state counts as online.
     */
    public static boolean isNetworkAvailable(android.content.Context context) {
        return !isOffline(context);
    }
}
