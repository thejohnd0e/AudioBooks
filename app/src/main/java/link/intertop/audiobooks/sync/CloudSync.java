package link.intertop.audiobooks.sync;

import android.app.Activity;
import android.app.Application;
import android.content.Context;
import android.content.SharedPreferences;
import android.net.ConnectivityManager;
import android.net.Network;
import android.net.NetworkCapabilities;
import android.net.NetworkRequest;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import android.text.format.DateUtils;
import android.util.Log;
import android.widget.Toast;
import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.preference.PreferenceManager;
import link.intertop.audiobooks.R;
import link.intertop.audiobooks.model.ListenStore;
import link.intertop.audiobooks.service.MediaPlayerService;
import java.net.Proxy;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.concurrent.Callable;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.ScheduledFuture;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.function.Consumer;
import okhttp3.CookieJar;
import okhttp3.OkHttpClient;

/**
 * Backup and sync of the library, the history, the listening positions and the settings through a file in the
 * user's cloud (docs/cloud-sync.md). The module's facade; the app knows only {@link #install} and the settings
 * screen ({@link SyncSettingsFragment}). It decides when to sync (the app comes to the foreground or goes to the
 * background, the player saved a place, the user asks), runs one {@link SyncRun} at a time on its own thread and
 * keeps the connection: which of the {@link #SERVICES}, which account, how the last sync went.
 */
public final class CloudSync {

    /** Every preference of the sync starts so; none is synced, and the default file stays out of backups. */
    static final String PREF_PREFIX = "sync_";
    /** The connected cloud's {@link CloudService#id}; "" when none. */
    private static final String PREF_SERVICE = PREF_PREFIX + "service";
    /** The cloud the user last chose to sign in to: a sign-in of another one that ends later is stale. */
    private static final String PREF_CHOSEN = PREF_PREFIX + "chosen";
    /** The account: the name the status shows, the secret the cloud's API needs. */
    private static final String PREF_ACCOUNT = PREF_PREFIX + "account", PREF_TOKEN = PREF_PREFIX + "token";
    /** When the last sync succeeded (epoch ms); why the last one failed ("" after a success). */
    private static final String PREF_AT = PREF_PREFIX + "at", PREF_ERROR = PREF_PREFIX + "error";

    /** The clouds this build can sync with, in the order offered. */
    static final List<CloudService> SERVICES = Collections.unmodifiableList(Arrays.<CloudService>asList(
            new GoogleDrive.Service()));

    private static final String TAG = "CloudSync";

    /** Automatic syncs start at least this long apart; a manual one at once. */
    private static final long GAP_MS = 5_000;
    /**
     * After the player saved a place: at once when it pauses (the user may go on on another device), now and then
     * while it plays.
     */
    private static final long PAUSED_MS = 0, PLAYING_MS = 5 * 60_000;
    /** A Play waits at most this long for the sync that brings the place reached on another device. */
    private static final long PLAY_WAIT_MS = 8_000;
    /** A wait longer than this is told on the screen, so that Play does not look ignored. */
    private static final long PLAY_WAIT_NOTICE_MS = 700;
    /** A sync that went through this recently needs no other one before a Play. */
    private static final long FRESH_MS = 10_000;
    /** A sync that found no working network this recently: a Play does not wait for another one to fail. */
    private static final long FAILED_MS = 60_000;

    private static final ScheduledExecutorService WORKER = Executors.newSingleThreadScheduledExecutor(r -> {
        Thread t = new Thread(r, "cloud-sync");
        t.setDaemon(true);
        return t;
    });

    private static final Handler MAIN = new Handler(Looper.getMainLooper());

    /** The planned sync, its number and when it is due (elapsedRealtime); guarded by the class. */
    private static ScheduledFuture<?> pending;
    private static int planned;
    private static long dueAt;
    /** When the last sync started (elapsedRealtime); guarded by the class. */
    private static long lastRun = -GAP_MS;
    /** When the last sync went through (elapsedRealtime), or 0. */
    private static volatile long lastDone;
    /** When the last sync failed for want of a working network (elapsedRealtime); 0 after one went through. */
    private static volatile long lastFailed;
    /**
     * The last sync failed for want of a working network (what was done here, a place listened to in the metro, is
     * not in the cloud yet): the next network that works runs it again. Also set while a sync runs, which may fail so.
     */
    private static volatile boolean retryOnNetwork;
    private static volatile boolean running;

    private static OkHttpClient http;

    private CloudSync() {
    }

    /** Starts following the app: call once, at process start. */
    public static void install(@NonNull Application app) {
        app.registerActivityLifecycleCallbacks(new Foreground());
        MediaPlayerService.setCheckpointListener((checkpoint, playing) ->
                request(app, playing ? PLAYING_MS : PAUSED_MS));
        MediaPlayerService.setPlayGate((bookUrl, resume) -> beforePlay(app, resume));
        // the app may stay open long after: another device opened meanwhile would not see the cover
        link.intertop.audiobooks.policy.CustomCover.setUserListener(() -> request(app, 0));
        // a slider moved step by step: its last step goes in one sync
        link.intertop.audiobooks.policy.BookSound.setUserListener(() -> request(app, 10_000));
        link.intertop.audiobooks.policy.BookSkip.setUserListener(() -> request(app, 10_000));
        link.intertop.audiobooks.model.Shelves.setUserListener(() -> request(app, 10_000)); // books put one by one
        link.intertop.audiobooks.model.AiQuestions.setUserListener(() -> request(app, 10_000)); // moved place by place
        link.intertop.audiobooks.model.BookNotes.setUserListener(() -> { // written once, then saved
            request(app, 0);
            DriveListExport.onFinishedChanged(app);
        });
        ListenStore.setFinishedListener(() -> DriveListExport.onFinishedChanged(app));
        ConnectivityManager network = app.getSystemService(ConnectivityManager.class);
        if (network != null) {
            try {
                // a builder's request is NOT_VPN already: a VPN can stay "validated" with nothing under it
                network.registerNetworkCallback(new NetworkRequest.Builder()
                        .addCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)
                        .addCapability(NetworkCapabilities.NET_CAPABILITY_VALIDATED).build(), new NetworkReturn(app));
            } catch (RuntimeException e) { // too many callbacks of the app: syncs still run on their other occasions
                Log.w(TAG, "Cannot follow the network", e);
            }
        }
    }

    /**
     * A network starts to work, after none did (a Wi-Fi, a mobile or a wired network that Android checked reaches the
     * internet; not a VPN): a sync that failed without one, or that is failing now, runs again, also with the app in
     * the background.
     */
    private static final class NetworkReturn extends ConnectivityManager.NetworkCallback {
        private final Context app;
        /** The networks that work now; guarded by this callback's thread. */
        private final java.util.Set<Network> working = new java.util.HashSet<>();

        NetworkReturn(Context app) {
            this.app = app;
        }

        @Override
        public void onAvailable(@NonNull Network network) {
            boolean none = working.isEmpty();
            working.add(network);
            if (none && (retryOnNetwork || running)) {
                Log.i(TAG, "the network works again: sync");
                request(app, 0);
            }
        }

        @Override
        public void onLost(@NonNull Network network) {
            working.remove(network);
        }
    }

    /**
     * Whether a network reaches the internet, as Android checked it: a Wi-Fi, a mobile or a wired one. Not a metro's
     * network without internet, nor a VPN, which can stay "validated" when nothing is under it.
     */
    private static boolean networkWorks(Context app) {
        ConnectivityManager network = app.getSystemService(ConnectivityManager.class);
        if (network == null) {
            return false;
        }
        for (Network n : network.getAllNetworks()) {
            NetworkCapabilities caps = network.getNetworkCapabilities(n);
            if (caps != null && !caps.hasTransport(NetworkCapabilities.TRANSPORT_VPN)
                    && caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)
                    && caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_VALIDATED)) {
                return true;
            }
        }
        return false;
    }

    /** Runs {@code task} on the sync module's single background worker. */
    static void execute(@NonNull Runnable task) {
        WORKER.execute(task);
    }

    // ---- when ----

    /** An automatic sync in {@code delayMs} (if a cloud is connected), unless one is already due by then. */
    static synchronized void request(@NonNull Context context, long delayMs) {
        if (connected(context) == null) {
            return;
        }
        long now = SystemClock.elapsedRealtime();
        long at = Math.max(now + delayMs, lastRun + GAP_MS);
        if (pending != null && dueAt <= at) {
            return;
        }
        if (pending != null) {
            pending.cancel(false);
        }
        Context app = context.getApplicationContext();
        int number = ++planned;
        dueAt = at;
        pending = WORKER.schedule(() -> run(app, number), at - now, TimeUnit.MILLISECONDS);
    }

    /** «Синхронизировать сейчас». */
    static void now(@NonNull Context context) {
        synchronized (CloudSync.class) {
            lastRun = -GAP_MS;
        }
        request(context, 0);
    }

    /**
     * The user's Play of a paused book: a sync first, so that a place reached on another device is taken up (the
     * player follows the stored place it moves), waited for at most {@link #PLAY_WAIT_MS}. False when there is none to
     * wait for: no cloud, no network, or one just went through.
     */
    private static boolean beforePlay(Context app, Runnable resume) {
        if (connected(app) == null || SystemClock.elapsedRealtime() - lastDone < FRESH_MS) {
            Log.i(TAG, "play: no wait (" + (connected(app) == null ? "not connected" : "synced just now") + ")");
            return false;
        }
        if (!networkWorks(app)) {
            Log.i(TAG, "play: no wait (no working network)");
            return false;
        }
        long failed = lastFailed;
        if (failed != 0 && SystemClock.elapsedRealtime() - failed < FAILED_MS) {
            Log.i(TAG, "play: no wait (the last sync found no working network)");
            return false;
        }
        AtomicBoolean once = new AtomicBoolean();
        Runnable go = () -> {
            if (once.compareAndSet(false, true)) {
                resume.run();
            }
        };
        MAIN.postDelayed(go, PLAY_WAIT_MS);
        Runnable notice = () -> {
            if (!once.get()) {
                Toast.makeText(app, R.string.sync_before_play, Toast.LENGTH_SHORT).show();
            }
        };
        MAIN.postDelayed(notice, PLAY_WAIT_NOTICE_MS);
        Log.i(TAG, "play: waits for a sync");
        WORKER.execute(() -> {
            try {
                run(app, -1); // unnumbered: a planned sync stays planned
            } finally {
                MAIN.removeCallbacks(go);
                MAIN.removeCallbacks(notice);
                go.run();
            }
        });
        return true;
    }

    private static void run(Context app, int number) {
        synchronized (CloudSync.class) {
            if (number == planned) { // a cancelled run that had already started must not forget the next one
                pending = null;
            }
            lastRun = SystemClock.elapsedRealtime();
        }
        SharedPreferences prefs = prefs(app);
        CloudService service = connected(app);
        if (service == null) {
            return;
        }
        long started = SystemClock.elapsedRealtime();
        Log.i(TAG, "sync #" + number);
        running = true;
        String error;
        try {
            error = sync(app, service, prefs);
        } finally {
            running = false;
        }
        Log.i(TAG, "sync #" + number + " done in " + (SystemClock.elapsedRealtime() - started) + " ms"
                + (error.isEmpty() ? "" : ": " + error));
        if (connected(app) == service) { // not disconnected meanwhile
            SharedPreferences.Editor edit = prefs.edit().putString(PREF_ERROR, error);
            if (error.isEmpty()) {
                edit.putLong(PREF_AT, System.currentTimeMillis());
                lastDone = SystemClock.elapsedRealtime();
            }
            edit.apply();
        }
    }

    /** "" once the sync went through, else why it did not, for the status. */
    private static String sync(Context app, CloudService service, SharedPreferences prefs) {
        ConnectivityManager network = app.getSystemService(ConnectivityManager.class);
        if (network == null || network.getActiveNetwork() == null) {
            failedForNetwork(true);
            return app.getString(R.string.sync_offline);
        }
        try {
            CloudAccount account = new CloudAccount(prefs.getString(PREF_ACCOUNT, null),
                    prefs.getString(PREF_TOKEN, null));
            SyncRun.run(app, service.open(app, account, http()));
            DriveListExport.flushIfDirty(app);
            lastFailed = 0;
            retryOnNetwork = false;
            return "";
        } catch (Cloud.AuthException e) {
            failedForNetwork(false); // a new network does not mend it: the user signs in again
            return app.getString(R.string.sync_sign_in_again);
        } catch (Snapshot.NewerException e) {
            failedForNetwork(false);
            return app.getString(R.string.sync_update_app);
        } catch (Exception e) {
            Log.w(TAG, "Sync failed", e);
            // a timeout or a refused connection, as a network without internet gives: tried again when one works
            failedForNetwork(true);
            return e.getMessage() != null ? e.getMessage() : e.getClass().getSimpleName();
        }
    }

    private static void failedForNetwork(boolean network) {
        retryOnNetwork = network;
        lastFailed = network ? SystemClock.elapsedRealtime() : 0;
    }

    /**
     * The app comes to the foreground (to learn what the other devices did since) or goes to the background (to
     * tell them what was done here, before the process may be gone); a recreated screen is neither.
     */
    private static final class Foreground implements Application.ActivityLifecycleCallbacks {
        private int started;
        private boolean recreating;

        @Override
        public void onActivityStarted(@NonNull Activity activity) {
            if (started++ == 0 && !recreating) {
                request(activity, 0);
                DriveListExport.flushIfDirty(activity);
            }
            recreating = false;
        }

        @Override
        public void onActivityStopped(@NonNull Activity activity) {
            recreating = activity.isChangingConfigurations();
            if (--started == 0 && !recreating) {
                request(activity, 0);
            }
        }

        @Override
        public void onActivityCreated(@NonNull Activity activity, @Nullable Bundle savedInstanceState) {
        }

        @Override
        public void onActivityResumed(@NonNull Activity activity) {
        }

        @Override
        public void onActivityPaused(@NonNull Activity activity) {
        }

        @Override
        public void onActivitySaveInstanceState(@NonNull Activity activity, @NonNull Bundle outState) {
        }

        @Override
        public void onActivityDestroyed(@NonNull Activity activity) {
        }
    }

    // ---- with what ----

    /** The connected cloud; null when none, or one this build no longer has. */
    @Nullable
    static CloudService connected(@NonNull Context context) {
        return find(prefs(context).getString(PREF_SERVICE, ""));
    }

    @Nullable
    static CloudService find(@NonNull String id) {
        for (CloudService service : SERVICES) {
            if (service.id().equals(id)) {
                return service;
            }
        }
        return null;
    }

    /**
     * The user chose {@code service} (null: none): a sign-in to another cloud that ends later is ignored. Kept after
     * connecting, so a later attempt to the same cloud still counts.
     */
    static void choose(@NonNull Context context, @Nullable CloudService service) {
        SharedPreferences.Editor edit = prefs(context).edit().putString(PREF_CHOSEN, service == null ? "" : service.id());
        if (connected(context) == null) {
            edit.remove(PREF_ERROR); // the last sign-in's failure: a new attempt tells its own
        }
        edit.apply();
    }

    /**
     * The end of {@code service}'s sign-in: its last step runs on the sync's thread and connects the account, unless
     * the user chose another cloud, or none, meanwhile.
     */
    @NonNull
    static Consumer<Callable<CloudAccount>> finisher(@NonNull Context context, @NonNull CloudService service) {
        Context app = context.getApplicationContext();
        return last -> WORKER.execute(() -> {
            try {
                CloudAccount account = last.call(); // null: the user closed the sign-in
                if (account != null && service.id().equals(prefs(app).getString(PREF_CHOSEN, null))) {
                    connect(app, service, account);
                }
            } catch (Exception e) {
                Log.w(TAG, "Sign-in failed", e);
                String reason = e.getMessage() != null ? e.getMessage() : e.getClass().getSimpleName();
                if (connected(app) == null) { // the screen shows it whole; a toast keeps two lines
                    prefs(app).edit().putString(PREF_ERROR, reason).apply();
                }
                MAIN.post(() -> Toast.makeText(app, app.getString(R.string.sync_sign_in_failed, reason),
                        Toast.LENGTH_LONG).show());
            }
        });
    }

    /** On the sync's thread: a new connection starts from a union, as the first sync of a device. */
    private static void connect(Context app, CloudService service, CloudAccount account) {
        SyncRun.forget(app);
        prefs(app).edit().putString(PREF_SERVICE, service.id()).putString(PREF_ACCOUNT, account.name)
                .putString(PREF_TOKEN, account.token).putString(PREF_ERROR, "").remove(PREF_AT).apply();
        now(app);
    }

    /** Stops syncing; the cloud file, and the cloud's grant on the user's other devices, stay. */
    static void disconnect(@NonNull Context context) {
        Context app = context.getApplicationContext();
        WORKER.execute(() -> {
            SyncRun.forget(app);
            // the choice is the screen's: the user may have chosen another cloud while this waited its turn
            prefs(app).edit().putString(PREF_SERVICE, "").remove(PREF_ACCOUNT).remove(PREF_TOKEN).remove(PREF_ERROR)
                    .remove(PREF_AT).apply();
        });
    }

    /** Whether the last sync succeeded: choosing the connected cloud again has nothing to mend then. */
    static boolean working(@NonNull Context context) {
        return prefs(context).getString(PREF_ERROR, "").isEmpty();
    }

    /**
     * The status line: with a cloud connected, the account and the last sync or why it failed; with none, why the
     * last sign-in failed, or null.
     */
    @Nullable
    static String status(@NonNull Context context) {
        SharedPreferences prefs = prefs(context);
        String error = prefs.getString(PREF_ERROR, "");
        if (connected(context) == null) {
            return error.isEmpty() ? null : context.getString(R.string.sync_sign_in_failed, error);
        }
        if (!error.isEmpty()) {
            return context.getString(R.string.sync_failed, error);
        }
        long at = prefs.getLong(PREF_AT, 0);
        String last = context.getString(R.string.sync_last, at == 0 ? context.getString(R.string.sync_never)
                : DateUtils.formatDateTime(context, at, DateUtils.FORMAT_SHOW_DATE | DateUtils.FORMAT_SHOW_TIME));
        String account = prefs.getString(PREF_ACCOUNT, null);
        return account == null || account.isEmpty() ? last : account + "\n" + last;
    }

    private static SharedPreferences prefs(Context context) {
        return PreferenceManager.getDefaultSharedPreferences(context);
    }

    /** Straight to the cloud: never through the app's proxies for the sites, which would see the tokens. */
    static synchronized OkHttpClient http() {
        if (http == null) {
            http = new OkHttpClient.Builder()
                    .proxy(Proxy.NO_PROXY)
                    .cookieJar(CookieJar.NO_COOKIES)
                    .connectTimeout(15, TimeUnit.SECONDS)
                    .readTimeout(30, TimeUnit.SECONDS)
                    .writeTimeout(30, TimeUnit.SECONDS)
                    .callTimeout(2, TimeUnit.MINUTES)
                    .build();
        }
        return http;
    }
}
