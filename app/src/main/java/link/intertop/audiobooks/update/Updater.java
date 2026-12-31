package link.intertop.audiobooks.update;

import android.Manifest;
import android.app.Activity;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.content.ActivityNotFoundException;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.pm.PackageInfo;
import android.content.pm.PackageManager;
import android.content.pm.Signature;
import android.net.Uri;
import android.os.Build;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import android.util.Log;
import android.widget.Toast;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.core.app.NotificationCompat;
import androidx.core.app.NotificationManagerCompat;
import androidx.core.content.ContextCompat;
import androidx.core.content.FileProvider;
import androidx.core.content.pm.PackageInfoCompat;
import androidx.preference.PreferenceManager;

import link.intertop.audiobooks.App;
import link.intertop.audiobooks.BuildConfig;
import link.intertop.audiobooks.R;
import link.intertop.audiobooks.activity.MainActivity;
import link.intertop.audiobooks.net.AppProxy;
import link.intertop.audiobooks.update.UpdateSources.Release;

import java.io.File;
import java.io.FileInputStream;
import java.io.FileNotFoundException;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.math.BigInteger;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.Arrays;
import java.util.List;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.TimeUnit;
import java.util.function.Consumer;

import okhttp3.Call;
import okhttp3.MediaType;
import okhttp3.OkHttpClient;
import okhttp3.Request;
import okhttp3.Response;
import okhttp3.ResponseBody;

/**
 * "Автообновление": finds a newer version of the app on GitHub, downloads it and offers to install it. A check runs
 * {@link #START_DELAY_S} after the app's first screen, then every {@link UpdateSchedule#PERIOD_MS} while the process lives (time
 * asleep counts): at the next tick, or as soon as the app comes to the front again. A failed one is repeated sooner
 * ({@link UpdateSchedule#waitAfter}). "О программе" runs one by hand. The main screen puts the offer to the user; with another
 * screen up, or none, a notification does, once per version. GitHub is asked through the settings' routes ({@link AppProxy#updateRoutes},
 * each once): the first that answers decides whether there is a newer version; its APK, or failing that the next
 * route's, is downloaded, checked (hash, package, version code, signature) and offered. All work runs on one
 * background thread, one check at a time.
 */
public final class Updater {

    public static final String PREF = "auto_update";
    /** «Получать бета-версии»: the newest version of all, betas too, instead of the newest release. Off by default. */
    public static final String PREF_BETA = "pref_beta_updates";
    private static final String PREF_SNOOZE_VERSION = "update_snooze_version";
    private static final String PREF_SNOOZE_AT = "update_snooze_at";
    private static final long START_DELAY_S = 15;
    private static final long TICK_S = 15 * 60;
    /** Back in the app: the network of a phone just woken gets this long to come up. */
    private static final long RETURN_DELAY_S = 3;
    private static final String PREF_NOTIFIED_VERSION = "update_notified_version";
    private static final String CHANNEL_ID = "app_update";
    private static final int NOTIFICATION_ID = 103;
    /** An offer the user has answered comes back by itself after this long. */
    private static final long SNOOZE_MS = TimeUnit.DAYS.toMillis(1);
    private static final long MAX_APK_BYTES = 100L << 20;
    private static final String DIR = "update";
    private static final String TAG = "Updater";

    public enum Result { LATEST, READY, FAILED }

    /** What to put to the user: a checked APK to install. */
    public static final class Offer {
        @NonNull public final Release release;
        @Nullable public final File apk;
        /** The hash the file must have; null when the release names none. */
        @Nullable final String sha;

        Offer(@NonNull Release release, @Nullable File apk, @Nullable String sha) {
            this.release = release;
            this.apk = apk;
            this.sha = sha;
        }
    }

    private static final ScheduledExecutorService WORKER = Executors.newSingleThreadScheduledExecutor(r -> {
        Thread thread = new Thread(r, "updater");
        thread.setDaemon(true);
        return thread;
    });
    private static final Handler MAIN = new Handler(Looper.getMainLooper());
    private static boolean started; // main thread
    private static long startedAt; // main thread, elapsedRealtime
    private static Runnable listener; // main thread
    /** {@link SystemClock#elapsedRealtime} when the next automatic check is due; the first one is at once. */
    private static long nextCheck; // worker thread
    /** Failed checks in a row. */
    private static int failures; // worker thread
    private static volatile Offer offer;
    /** The version whose offer was closed without an answer; in memory only, so the next start offers it again. */
    private static String closedVersion; // main thread
    private static long closedAt; // main thread, elapsedRealtime

    private Updater() {
    }

    /**
     * The app came to the front (main thread). The first time starts the periodic checks, a later one runs a check that
     * is due: the ticks stand still while the device sleeps or the app is frozen in the background. One that failed is
     * due whatever its wait: a tick that comes the moment the app is unfrozen finds no network yet.
     */
    public static void onAppShown(@NonNull Context context) {
        Context app = context.getApplicationContext();
        long now = SystemClock.elapsedRealtime();
        if (!started) {
            started = true;
            startedAt = now;
            WORKER.scheduleWithFixedDelay(() -> checkIfDue(app), START_DELAY_S, TICK_S, TimeUnit.SECONDS);
        } else if (now - startedAt > TimeUnit.SECONDS.toMillis(START_DELAY_S)) { // the first check comes by itself
            WORKER.schedule(() -> {
                if (failures > 0) {
                    nextCheck = 0;
                }
                checkIfDue(app);
            }, RETURN_DELAY_S, TimeUnit.SECONDS);
        }
    }

    /** The automatic check, while the setting is on; on the worker thread. */
    private static void checkIfDue(@NonNull Context app) {
        if (SystemClock.elapsedRealtime() >= nextCheck && prefs(app).getBoolean(PREF, true)) {
            attempt(app);
        }
    }

    /** One check, and when the next automatic one is due; on the worker thread. */
    private static Result attempt(@NonNull Context app) {
        Result result = run(app);
        failures = result == Result.FAILED ? failures + 1 : 0;
        long wait = UpdateSchedule.waitAfter(failures);
        nextCheck = SystemClock.elapsedRealtime() + wait;
        if (failures > 0) {
            WORKER.schedule(() -> checkIfDue(app), wait, TimeUnit.MILLISECONDS); // sooner than a tick may come
        }
        return result;
    }

    /** A check now, whatever the setting; its offer is shown even if the user put it off. {@code done} on main. */
    public static void check(@NonNull Context context, @Nullable Consumer<Result> done) {
        Context app = context.getApplicationContext();
        WORKER.execute(() -> {
            prefs(app).edit().remove(PREF_SNOOZE_VERSION).remove(PREF_SNOOZE_AT).apply();
            MAIN.post(() -> closedVersion = null); // before the offer, which is posted too
            Result result = attempt(app);
            if (done != null) {
                MAIN.post(() -> done.accept(result));
            }
        });
    }

    /** Called (on main) when there may be a new offer; null stops the calls. */
    public static void setListener(@Nullable Runnable onOffer) {
        listener = onOffer;
    }

    /** The offer to put to the user now (main thread): null when there is none or the user put this version off lately. */
    @Nullable
    public static Offer pending(@NonNull Context context) {
        Offer current = offer;
        if (current == null) {
            return null;
        }
        SharedPreferences prefs = prefs(context);
        long since = System.currentTimeMillis() - prefs.getLong(PREF_SNOOZE_AT, 0);
        boolean snoozed = current.release.version.equals(prefs.getString(PREF_SNOOZE_VERSION, null))
                && since >= 0 && since < SNOOZE_MS;
        boolean closed = current.release.version.equals(closedVersion)
                && SystemClock.elapsedRealtime() - closedAt < SNOOZE_MS;
        return snoozed || closed ? null : current;
    }

    /** {@code shown} was closed without an answer (Back): not offered again until the app's next start, or for a day. */
    public static void close(@NonNull Context context, @NonNull Offer shown) {
        NotificationManagerCompat.from(context).cancel(NOTIFICATION_ID);
        closedVersion = shown.release.version;
        closedAt = SystemClock.elapsedRealtime();
    }

    /** The user answered {@code shown}: not offered by itself again for a day. */
    public static void snooze(@NonNull Context context, @NonNull Offer shown) {
        NotificationManagerCompat.from(context).cancel(NOTIFICATION_ID); // answered here
        prefs(context).edit().putString(PREF_SNOOZE_VERSION, shown.release.version)
                .putLong(PREF_SNOOZE_AT, System.currentTimeMillis()).apply();
    }

    /**
     * Hands the APK to the system installer, from the user's tap (a visible activity may start it). In a task of its
     * own: its screens in the app's task are all that is left there once the update has stopped the app, and its
     * «Открыть» then took the app for running already and opened nothing (Android 14).
     */
    public static void install(@NonNull Activity activity, @NonNull Offer ready) {
        if (ready.apk == null || !ready.apk.isFile()) {
            Toast.makeText(activity, R.string.update_install_failed, Toast.LENGTH_SHORT).show();
            return;
        }
        Uri uri = FileProvider.getUriForFile(activity, activity.getPackageName() + ".update", ready.apk);
        Intent intent = new Intent(Intent.ACTION_VIEW)
                .setDataAndType(uri, "application/vnd.android.package-archive")
                .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION | Intent.FLAG_ACTIVITY_NEW_TASK);
        try {
            activity.startActivity(intent);
        } catch (ActivityNotFoundException | SecurityException e) {
            Log.w(TAG, "No installer", e);
            Toast.makeText(activity, R.string.update_install_failed, Toast.LENGTH_SHORT).show();
        }
    }

    /** One check, on the worker thread; never throws. */
    private static Result run(@NonNull Context app) {
        try {
            OkHttpClient base = App.getOkHttpClient();
            if (base == null) {
                return Result.FAILED;
            }
            cleanUp(new File(app.getCacheDir(), DIR));
            boolean beta = prefs(app).getBoolean(PREF_BETA, false);
            List<OkHttpClient> routes = AppProxy.updateRoutes(base);
            for (int i = 0; i < routes.size(); i++) {
                OkHttpClient route = routes.get(i);
                Release release;
                try {
                    release = latest(route, beta);
                } catch (IOException | RuntimeException e) {
                    Log.i(TAG, "GitHub #" + i + " does not answer: " + e);
                    continue;
                }
                if (UpdateSources.compare(release.version, BuildConfig.VERSION_NAME) <= 0) {
                    Log.i(TAG, "GitHub #" + i + ": " + release.version + " is not newer");
                    offer = null;
                    NotificationManagerCompat.from(app).cancel(NOTIFICATION_ID);
                    return Result.LATEST;
                }
                try {
                    File apk = download(app, route, release, release.sha256);
                    publish(app, new Offer(release, apk, release.sha256));
                    return Result.READY;
                } catch (IOException | RuntimeException e) {
                    Log.w(TAG, "GitHub #" + i + " download failed: " + e);
                }
            }
            return Result.FAILED;
        } catch (RuntimeException e) {
            Log.e(TAG, "Check failed", e);
            return Result.FAILED;
        }
    }

    private static void publish(@NonNull Context app, @NonNull Offer next) {
        offer = next;
        MAIN.post(() -> {
            if (listener != null) {
                listener.run();
            } else if (pending(app) != null) {
                notifyOnce(app, next.release.version);
            }
        });
    }

    /** "Доступна версия …" while the main screen, the one that asks, is not up; a tap brings it. */
    private static void notifyOnce(@NonNull Context app, @NonNull String version) {
        NotificationManagerCompat manager = NotificationManagerCompat.from(app);
        if (version.equals(prefs(app).getString(PREF_NOTIFIED_VERSION, null)) || !manager.areNotificationsEnabled()
                || Build.VERSION.SDK_INT >= 33 && ContextCompat.checkSelfPermission(app,
                Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED) {
            return;
        }
        if (Build.VERSION.SDK_INT >= 26) {
            // silent: a book may be playing
            app.getSystemService(NotificationManager.class).createNotificationChannel(new NotificationChannel(
                    CHANNEL_ID, app.getString(R.string.update_channel), NotificationManager.IMPORTANCE_LOW));
        }
        // no launcher intent: MainActivity closes a repeated one at once. The screens over it go, playback stays
        Intent open = new Intent(app, MainActivity.class)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TOP | Intent.FLAG_ACTIVITY_SINGLE_TOP);
        manager.notify(NOTIFICATION_ID, new NotificationCompat.Builder(app, CHANNEL_ID)
                .setSmallIcon(R.drawable.ic_notification_update)
                .setPriority(NotificationCompat.PRIORITY_LOW)
                .setContentTitle(app.getString(R.string.update_notification, version))
                .setContentText(app.getString(R.string.update_notification_text))
                .setAutoCancel(true)
                .setContentIntent(PendingIntent.getActivity(app, NOTIFICATION_ID, open, PendingIntent.FLAG_IMMUTABLE))
                .build());
        prefs(app).edit().putString(PREF_NOTIFIED_VERSION, version).apply();
    }

    /** The newest version GitHub publishes. */
    @NonNull
    private static Release latest(@NonNull OkHttpClient client, boolean beta) throws IOException {
        if (beta) {
            // pre-releases are not "latest" for GitHub: its feed lists them all, and a bare tag too, whose files are
            // still being built or never came: then the version before it is the newest one to offer
            for (String tag : UpdateSources.newestTags(text(client, UpdateSources.GITHUB_FEED))) {
                try {
                    return release(client, tag);
                } catch (FileNotFoundException e) {
                    Log.i(TAG, tag + " has no files: " + e.getMessage());
                }
            }
            throw new IOException("no release in the feed");
        }
        try (Response response = execute(client.newBuilder().followRedirects(false).build(),
                UpdateSources.GITHUB_LATEST)) {
            return release(client, UpdateSources.githubTag(response.header("Location")));
        }
    }

    /** The release {@code tag} names; {@link FileNotFoundException} when it has no files. */
    @NonNull
    private static Release release(@NonNull OkHttpClient client, @Nullable String tag) throws IOException {
        String version = tag == null ? null : UpdateSources.versionOf(tag);
        if (version == null) {
            throw new IOException("no release tag");
        }
        Release release = UpdateSources.githubRelease(tag, version,
                text(client, UpdateSources.GITHUB_DOWNLOAD + tag + "/SHA256SUMS.txt"));
        if (release == null) {
            throw new IOException("no APK in SHA256SUMS.txt of " + tag);
        }
        return release;
    }

    /** {@code release}'s APK in the cache, downloaded unless a checked copy is there. */
    @NonNull
    private static File download(@NonNull Context app, @NonNull OkHttpClient client, @NonNull Release release,
            @Nullable String sha) throws IOException {
        File dir = new File(app.getCacheDir(), DIR);
        File apk = new File(dir, "ABooks++-" + release.version + ".apk");
        if (apk.isFile()) {
            try {
                verify(app, apk, sha, digest(new FileInputStream(apk), null));
                return apk;
            } catch (IOException e) {
                Log.i(TAG, "Cached " + apk.getName() + " dropped: " + e.getMessage());
                apk.delete();
            }
        }
        if (!dir.isDirectory() && !dir.mkdirs()) {
            throw new IOException("no folder " + dir);
        }
        File part = new File(dir, apk.getName() + ".part");
        String hash;
        Call call = client.newCall(request(release.apkUrl));
        call.timeout().timeout(10, TimeUnit.MINUTES);
        try (Response response = call.execute()) {
            ResponseBody body = response.body();
            if (!response.isSuccessful() || !isZip(response)) {
                throw new IOException("HTTP " + response.code() + ", not an APK: " + release.apkUrl);
            }
            hash = digest(body.byteStream(), part);
        }
        try {
            verify(app, part, sha, hash);
        } catch (IOException e) {
            part.delete();
            throw e;
        }
        if (!part.renameTo(apk)) {
            throw new IOException("cannot rename " + part);
        }
        Log.i(TAG, apk.getName() + " ready");
        return apk;
    }

    /**
     * Throws unless {@code apk} is a newer version of this app signed as it is (the installer would refuse anything
     * else) and, when {@code sha} is known, has that SHA-256.
     */
    @SuppressWarnings("deprecation")
    private static void verify(@NonNull Context app, @NonNull File apk, @Nullable String sha, @NonNull String hash)
            throws IOException {
        if (sha != null && !sha.equals(hash)) {
            throw new IOException("SHA-256 " + hash + " instead of " + sha);
        }
        PackageManager pm = app.getPackageManager();
        // Android 9 and 10 read an archive's certificates for GET_SIGNATURES only (signingInfo stays null)
        int flags = Build.VERSION.SDK_INT >= 30 ? PackageManager.GET_SIGNING_CERTIFICATES : PackageManager.GET_SIGNATURES;
        PackageInfo archive = pm.getPackageArchiveInfo(apk.getPath(), flags);
        PackageInfo installed;
        try {
            installed = pm.getPackageInfo(app.getPackageName(), flags);
        } catch (PackageManager.NameNotFoundException e) {
            throw new IOException(e);
        }
        if (archive == null || !app.getPackageName().equals(archive.packageName)) {
            throw new IOException("not this app's package");
        }
        if (PackageInfoCompat.getLongVersionCode(archive) <= PackageInfoCompat.getLongVersionCode(installed)) {
            throw new IOException("version code " + PackageInfoCompat.getLongVersionCode(archive) + " is not newer");
        }
        Signature[] theirs = signers(archive);
        if (theirs == null || theirs.length == 0 || !Arrays.equals(theirs, signers(installed))) {
            throw new IOException("signed with another key");
        }
    }

    @Nullable
    @SuppressWarnings("deprecation")
    private static Signature[] signers(@NonNull PackageInfo info) {
        if (Build.VERSION.SDK_INT >= 30) {
            return info.signingInfo == null ? null : info.signingInfo.getApkContentsSigners();
        }
        return info.signatures;
    }

    /** The SHA-256 of {@code in} (closed), copied to {@code to} when given, at most {@link #MAX_APK_BYTES}. */
    @NonNull
    private static String digest(@NonNull InputStream in, @Nullable File to) throws IOException {
        MessageDigest sha;
        try {
            sha = MessageDigest.getInstance("SHA-256");
        } catch (NoSuchAlgorithmException e) {
            throw new IOException(e);
        }
        try (InputStream input = in; OutputStream out = to == null ? null : new FileOutputStream(to)) {
            byte[] buffer = new byte[64 * 1024];
            long total = 0;
            for (int n; (n = input.read(buffer)) != -1; ) {
                total += n;
                if (total > MAX_APK_BYTES) {
                    throw new IOException("larger than " + MAX_APK_BYTES + " bytes");
                }
                sha.update(buffer, 0, n);
                if (out != null) {
                    out.write(buffer, 0, n);
                }
            }
        }
        return String.format("%064x", new BigInteger(1, sha.digest()));
    }

    /** An APK is a ZIP: it starts with "PK\3\4". */
    private static boolean isZip(@NonNull Response response) throws IOException {
        byte[] head = response.peekBody(4).bytes();
        return head.length == 4 && head[0] == 'P' && head[1] == 'K' && head[2] == 3 && head[3] == 4;
    }

    @NonNull
    private static String text(@NonNull OkHttpClient client, @NonNull String url) throws IOException {
        try (Response response = execute(client, url)) {
            if (!response.isSuccessful()) {
                throw new IOException("HTTP " + response.code() + " " + url);
            }
            ResponseBody body = response.body();
            MediaType type = body.contentType();
            return new String(body.bytes(), type == null ? StandardCharsets.UTF_8 : type.charset(StandardCharsets.UTF_8));
        }
    }

    /** A metadata request: it fails after 30 s, so a place that does not answer costs no more. */
    @NonNull
    private static Response execute(@NonNull OkHttpClient client, @NonNull String url) throws IOException {
        Call call = client.newCall(request(url));
        call.timeout().timeout(30, TimeUnit.SECONDS);
        Response response = call.execute();
        if (response.code() >= 400) {
            response.close();
            String message = "HTTP " + response.code() + " " + url;
            throw response.code() == 404 ? new FileNotFoundException(message) : new IOException(message);
        }
        return response;
    }

    @NonNull
    private static Request request(@NonNull String url) {
        return new Request.Builder().url(url).build();
    }

    /** Leaves only APKs newer than this app: half downloads and installed versions go. */
    private static void cleanUp(@NonNull File dir) {
        File[] files = dir.listFiles();
        if (files == null) {
            return;
        }
        int prefix = "ABooks++-".length();
        for (File file : files) {
            String name = file.getName();
            boolean newer = name.startsWith("ABooks++-") && name.endsWith(".apk")
                    && UpdateSources.compare(name.substring(prefix, name.length() - 4), BuildConfig.VERSION_NAME) > 0;
            if (!newer && !file.delete()) {
                Log.w(TAG, "Cannot delete " + file);
            }
        }
    }

    private static SharedPreferences prefs(@NonNull Context context) {
        return PreferenceManager.getDefaultSharedPreferences(context);
    }
}
