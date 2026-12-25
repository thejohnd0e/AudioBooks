package link.intertop.audiobooks.policy;

import android.content.Context;
import android.content.SharedPreferences;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.net.Uri;
import android.os.Handler;
import android.os.Looper;
import android.util.Log;
import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import link.intertop.audiobooks.App;
import link.intertop.audiobooks.Url;
import link.intertop.audiobooks.pojo.BookPOJO;
import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.concurrent.CopyOnWriteArraySet;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import okhttp3.Request;
import okhttp3.Response;
import okio.BufferedSource;

/**
 * The cover the user chose for a book instead of its site's. It is only ever put in place of the site's where a cover
 * is shown ({@link #of}): the book itself, saved and synced, keeps its own, so taking the choice back shows it again.
 *
 * <p>A choice is keyed by the book's {@link Url#canonical} URL and holds the picture's URL ("" for one of the device's
 * own pictures) and the name of its file in {@code filesDir/custom_covers}, "" until it is downloaded. The file's name
 * is new for every choice, so no image cache shows the previous one. Only choices with a URL go to the cloud
 * ({@link #entries}); every device downloads the picture itself and shows the site's cover until it has it.
 */
public final class CustomCover {

    /** Told on the main thread when the cover of the book {@code key} (its canonical URL) was chosen or taken back. */
    public interface Listener {
        void onCustomCover(@NonNull String key);
    }

    private static final String TAG = "CustomCover";
    private static final String FILE = "custom_covers";
    /** Larger pictures are scaled down: the full-screen view and the car mode need no more. */
    static final int MAX_SIDE = 1024;
    private static final int MAX_BYTES = 15 << 20;

    private static final Object LOCK = new Object();
    private static final Set<Listener> LISTENERS = new CopyOnWriteArraySet<>();
    /** Told when the user chose a cover or took it back on this device, not when a sync brought one. */
    @Nullable
    private static volatile Runnable userListener;
    private static final ExecutorService WORKER = Executors.newSingleThreadExecutor();

    private CustomCover() {
    }

    /** One choice: the picture's URL, "" for the device's own picture, and its file's name, "" for none yet. */
    static final class Choice {
        final String url;
        final String file;

        Choice(@NonNull String url, @NonNull String file) {
            this.url = url;
            this.file = file;
        }

        /** "file|url": a file name never holds a '|'. */
        @NonNull
        String serialize() {
            return file + '|' + url;
        }

        @Nullable
        static Choice parse(@Nullable String value) {
            int at = value == null ? -1 : value.indexOf('|');
            return at < 0 ? null : new Choice(value.substring(at + 1), value.substring(0, at));
        }
    }

    // ---------------------------------------------------------------- showing

    /** What to show as the cover of {@code book}: the chosen picture's {@code file://} URI, else the book's own. */
    @Nullable
    public static String of(@Nullable BookPOJO book) {
        return book == null ? null : of(book.getUrl(), book.getPhoto());
    }

    /** {@link #of(BookPOJO)} for the book at {@code bookUrl}, whose own cover is {@code photo}. */
    @Nullable
    public static String of(@Nullable String bookUrl, @Nullable String photo) {
        Choice choice = choice(bookUrl);
        File file = choice == null ? null : file(choice);
        return file == null ? photo : Uri.fromFile(file).toString();
    }

    /**
     * As {@link #of(String, String)} for another app (the player's session, the TV's home screen), which cannot read
     * this app's files: the chosen picture's URL; null for one of the device's own pictures.
     */
    @Nullable
    public static String shared(@Nullable String bookUrl, @Nullable String photo) {
        Choice choice = choice(bookUrl);
        return choice == null || file(choice) == null ? photo : choice.url.isEmpty() ? null : choice.url;
    }

    /** Whether the user chose a cover for the book. */
    public static boolean isSet(@Nullable String bookUrl) {
        return choice(bookUrl) != null;
    }

    /** Whether {@code key} (of {@link Listener}) is the book at {@code bookUrl}. */
    public static boolean isOf(@NonNull String key, @Nullable String bookUrl) {
        return bookUrl != null && key.equals(Url.canonical(bookUrl));
    }

    public static void listen(@NonNull Listener listener) {
        LISTENERS.add(listener);
    }

    public static void unlisten(@NonNull Listener listener) {
        LISTENERS.remove(listener);
    }

    /** The one follower of the user's own choices (the sync, which sends them); called on the choosing thread. */
    public static void setUserListener(@Nullable Runnable listener) {
        userListener = listener;
    }

    private static void userChose() {
        Runnable listener = userListener;
        if (listener != null) {
            listener.run();
        }
    }

    // ---------------------------------------------------------------- choosing; worker thread only

    /** Downloads the picture at {@code url} and makes it the book's cover. Blocks. */
    public static void choose(@NonNull Context context, @NonNull String bookUrl, @NonNull String url)
            throws IOException {
        put(Url.canonical(bookUrl), url, save(context, download(url)), null);
        userChose();
    }

    /** Makes a copy of the device's own picture {@code picture} the book's cover. Blocks. */
    public static void choose(@NonNull Context context, @NonNull String bookUrl, @NonNull Uri picture)
            throws IOException {
        byte[] data;
        try (InputStream in = context.getContentResolver().openInputStream(picture)) {
            if (in == null) {
                throw new IOException("No picture at " + picture);
            }
            ByteArrayOutputStream out = new ByteArrayOutputStream();
            byte[] buffer = new byte[16384];
            for (int n; (n = in.read(buffer)) != -1; ) {
                out.write(buffer, 0, n);
                if (out.size() > 4 * MAX_BYTES) {
                    throw new IOException("The picture is too large");
                }
            }
            data = out.toByteArray();
        } catch (SecurityException e) {
            throw new IOException(e);
        }
        put(Url.canonical(bookUrl), "", save(context, data), null);
        userChose();
    }

    /** Takes the choice back: the book shows its own cover again. */
    public static void reset(@NonNull String bookUrl) {
        String key = Url.canonical(bookUrl);
        synchronized (LOCK) {
            Choice was = Choice.parse(prefs().getString(key, null));
            prefs().edit().remove(key).apply();
            delete(was);
        }
        tell(key);
        userChose();
    }

    /**
     * Stores the choice, its file written; with {@code expected} only while the stored one is still that URL, not
     * downloaded (a download for a synced choice that was changed meanwhile is dropped).
     */
    private static void put(String key, String url, String file, @Nullable String expected) {
        synchronized (LOCK) {
            Choice was = Choice.parse(prefs().getString(key, null));
            if (expected != null && (was == null || !was.url.equals(expected) || !was.file.isEmpty())) {
                delete(new Choice(url, file));
                return;
            }
            prefs().edit().putString(key, new Choice(url, file).serialize()).apply();
            delete(was);
        }
        tell(key);
    }

    // ---------------------------------------------------------------- the cloud and the backup

    /** Every choice that another device can make too: book → the picture's URL. */
    @NonNull
    public static Map<String, String> entries() {
        Map<String, String> out = new HashMap<>();
        for (Map.Entry<String, ?> e : prefs().getAll().entrySet()) {
            Choice choice = e.getValue() instanceof String ? Choice.parse((String) e.getValue()) : null;
            if (choice != null && !choice.url.isEmpty()) {
                out.put(e.getKey(), choice.url);
            }
        }
        return out;
    }

    /**
     * Takes a synced state: what {@code merged} changed against {@code mine}, the {@link #entries} the sync read,
     * unless the book's choice changed here since. The pictures are downloaded in the background.
     */
    public static void applySynced(@NonNull Map<String, String> mine, @NonNull Map<String, String> merged) {
        Set<String> keys = new HashSet<>(mine.keySet());
        keys.addAll(merged.keySet());
        for (String key : keys) {
            String was = mine.get(key);
            String to = merged.get(key);
            if (Objects.equals(was, to) || to != null && !isWeb(to)) {
                continue;
            }
            synchronized (LOCK) {
                Choice now = Choice.parse(prefs().getString(key, null));
                // the device's own picture is in no snapshot: "was" is null for it, and it gives way to a newer choice
                if (!Objects.equals(now == null || now.url.isEmpty() ? null : now.url, was)) {
                    continue;
                }
                if (to == null) {
                    prefs().edit().remove(key).apply();
                } else {
                    prefs().edit().putString(key, new Choice(to, "").serialize()).apply();
                }
                delete(now);
            }
            tell(key);
        }
        downloadMissing();
    }

    /** Adds the choices of a backup being restored to this device's, over its own for the same books. */
    public static void restore(@NonNull Map<String, String> backup) {
        Map<String, String> mine = entries();
        Map<String, String> merged = new HashMap<>(mine);
        merged.putAll(backup);
        applySynced(mine, merged);
    }

    /** Downloads in the background the chosen pictures this device has no file of (synced, restored). */
    public static void downloadMissing() {
        WORKER.execute(() -> {
            for (Map.Entry<String, ?> e : prefs().getAll().entrySet()) {
                Choice choice = e.getValue() instanceof String ? Choice.parse((String) e.getValue()) : null;
                if (choice == null || choice.url.isEmpty() || file(choice) != null) {
                    continue;
                }
                try {
                    String file = save(App.getInstance(), download(choice.url));
                    if (!choice.file.isEmpty()) { // the file is gone: the choice waits for its picture again
                        synchronized (LOCK) {
                            if (choice.serialize().equals(prefs().getString(e.getKey(), null))) {
                                prefs().edit().putString(e.getKey(), new Choice(choice.url, "").serialize()).apply();
                            }
                        }
                    }
                    put(e.getKey(), choice.url, file, choice.url);
                } catch (IOException | RuntimeException ex) {
                    Log.w(TAG, "not downloaded, the site's cover stays: " + choice.url, ex); // next start, next sync
                }
            }
        });
    }

    // ---------------------------------------------------------------- files

    static boolean isWeb(@NonNull String url) {
        return url.startsWith("https://") || url.startsWith("http://");
    }

    @Nullable
    private static Choice choice(@Nullable String bookUrl) {
        return bookUrl == null || bookUrl.isEmpty() ? null
                : Choice.parse(prefs().getString(Url.canonical(bookUrl), null));
    }

    private static SharedPreferences prefs() {
        return App.getInstance().getSharedPreferences(FILE, Context.MODE_PRIVATE);
    }

    private static File dir(Context context) {
        return new File(context.getFilesDir(), FILE);
    }

    @Nullable
    private static File file(@NonNull Choice choice) {
        File file = choice.file.isEmpty() ? null : new File(dir(App.getInstance()), choice.file);
        return file != null && file.isFile() ? file : null;
    }

    private static void delete(@Nullable Choice choice) {
        File file = choice == null ? null : file(choice);
        if (file != null && !file.delete()) {
            Log.w(TAG, "not deleted: " + file);
        }
    }

    private static void tell(String key) {
        new Handler(Looper.getMainLooper()).post(() -> {
            for (Listener listener : LISTENERS) {
                listener.onCustomCover(key);
            }
        });
    }

    private static byte[] download(String url) throws IOException {
        if (!isWeb(url)) {
            throw new IOException("Not a web picture: " + url);
        }
        try (Response response = App.getOkHttpClient().newCall(new Request.Builder().url(url).build()).execute()) {
            BufferedSource body = response.body().source();
            if (!response.isSuccessful() || body.request(MAX_BYTES + 1L)) {
                throw new IOException("HTTP " + response.code() + " or too large: " + url);
            }
            return body.readByteArray();
        } catch (IllegalArgumentException e) {
            throw new IOException(e); // a malformed URL
        }
    }

    /** Writes the picture as a JPEG of at most {@link #MAX_SIDE}; its file's name. */
    private static String save(Context context, byte[] data) throws IOException {
        BitmapFactory.Options options = new BitmapFactory.Options();
        options.inJustDecodeBounds = true;
        BitmapFactory.decodeByteArray(data, 0, data.length, options);
        options.inSampleSize = sample(options.outWidth, options.outHeight);
        options.inJustDecodeBounds = false;
        Bitmap picture = BitmapFactory.decodeByteArray(data, 0, data.length, options);
        if (picture == null) {
            throw new IOException("Not a picture");
        }
        picture = upright(picture, data);
        float scale = (float) MAX_SIDE / Math.max(picture.getWidth(), picture.getHeight());
        if (scale < 1) {
            picture = Bitmap.createScaledBitmap(picture, Math.max(1, Math.round(picture.getWidth() * scale)),
                    Math.max(1, Math.round(picture.getHeight() * scale)), true);
        }
        File dir = dir(context);
        if (!dir.isDirectory() && !dir.mkdirs() && !dir.isDirectory()) {
            throw new IOException("No folder " + dir);
        }
        File file = File.createTempFile("cover", ".jpg", dir); // a new name for every choice
        boolean written = false;
        try (OutputStream out = new FileOutputStream(file)) {
            written = picture.compress(Bitmap.CompressFormat.JPEG, 88, out);
        } finally {
            if (!written) {
                file.delete();
            }
        }
        if (!written) {
            throw new IOException("Not written: " + file);
        }
        return file.getName();
    }

    /** The decoder's power of two that keeps the longer side at {@link #MAX_SIDE} or more. */
    static int sample(int width, int height) {
        int sample = 1;
        while (Math.max(width, height) / (sample * 2) >= MAX_SIDE) {
            sample *= 2;
        }
        return sample;
    }

    /** A photo of a paper cover, turned as its EXIF says. */
    private static Bitmap upright(Bitmap picture, byte[] data) {
        int degrees = 0;
        try {
            switch (new android.media.ExifInterface(new java.io.ByteArrayInputStream(data)).getAttributeInt(
                    android.media.ExifInterface.TAG_ORIENTATION, 0)) {
                case android.media.ExifInterface.ORIENTATION_ROTATE_90: degrees = 90; break;
                case android.media.ExifInterface.ORIENTATION_ROTATE_180: degrees = 180; break;
                case android.media.ExifInterface.ORIENTATION_ROTATE_270: degrees = 270; break;
                default: break;
            }
        } catch (IOException | RuntimeException e) {
            return picture; // no EXIF
        }
        if (degrees == 0) {
            return picture;
        }
        android.graphics.Matrix turn = new android.graphics.Matrix();
        turn.postRotate(degrees);
        return Bitmap.createBitmap(picture, 0, 0, picture.getWidth(), picture.getHeight(), turn, true);
    }
}
