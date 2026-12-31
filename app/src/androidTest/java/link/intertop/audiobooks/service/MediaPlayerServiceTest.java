package link.intertop.audiobooks.service;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertSame;
import static org.junit.Assert.assertTrue;
import static org.junit.Assert.fail;

import android.Manifest;
import android.app.Notification;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.os.Build;
import android.os.IBinder;
import android.os.SystemClock;
import android.service.notification.StatusBarNotification;
import android.support.v4.media.session.PlaybackStateCompat;
import android.view.KeyEvent;
import androidx.media3.common.Player;
import androidx.media3.datasource.okhttp.OkHttpDataSource;
import androidx.media3.exoplayer.ExoPlayer;
import androidx.preference.PreferenceManager;
import androidx.test.ext.junit.runners.AndroidJUnit4;
import androidx.test.platform.app.InstrumentationRegistry;
import androidx.test.rule.GrantPermissionRule;
import androidx.test.rule.ServiceTestRule;
import link.intertop.audiobooks.Consts;
import link.intertop.audiobooks.R;
import link.intertop.audiobooks.activity.BookActivity;
import link.intertop.audiobooks.model.AudioDBModel;
import link.intertop.audiobooks.model.AudioListDBModel;
import link.intertop.audiobooks.policy.BookSkip;
import link.intertop.audiobooks.policy.BookSound;
import link.intertop.audiobooks.model.ContinueVisibility;
import link.intertop.audiobooks.model.ListenedMarks;
import link.intertop.audiobooks.pojo.AudioListPOJO;
import link.intertop.audiobooks.pojo.AudioPOJO;
import link.intertop.audiobooks.pojo.BookPOJO;
import link.intertop.audiobooks.pojo.StorageUtil;
import link.intertop.audiobooks.presenter.BookPresenter;
import link.intertop.audiobooks.presenter.SleepTimerPresenter;
import java.io.File;
import java.net.InetAddress;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.Callable;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicReference;
import okhttp3.OkHttpClient;
import okhttp3.mockwebserver.Dispatcher;
import okhttp3.mockwebserver.MockResponse;
import okhttp3.mockwebserver.MockWebServer;
import okhttp3.mockwebserver.RecordedRequest;
import okhttp3.mockwebserver.SocketPolicy;
import okhttp3.tls.HandshakeCertificates;
import okhttp3.tls.HeldCertificate;
import okio.Buffer;
import okio.BufferedSource;
import okio.Okio;
import org.junit.After;
import org.junit.Before;
import org.junit.Rule;
import org.junit.Test;
import org.junit.rules.RuleChain;
import org.junit.rules.TestRule;
import org.junit.runner.RunWith;

/**
 * Drives the real service through its start command, its notification actions and its command methods, against
 * a loopback HTTPS server serving generated WAV chapters (the app forbids cleartext, so the test hands the service
 * an upstream that trusts the server's own certificate).
 */
@RunWith(AndroidJUnit4.class)
public class MediaPlayerServiceTest {

    private static final String REWIND_PREF = "rewind_back";
    private static final String SEEK_PLAYS_PREF = "seekToPausePref";

    @Rule
    public final ServiceTestRule serviceRule = ServiceTestRule.withTimeout(5, TimeUnit.SECONDS);

    @Rule
    public final TestRule notifications = Build.VERSION.SDK_INT >= 33
            ? GrantPermissionRule.grant(Manifest.permission.POST_NOTIFICATIONS) : RuleChain.emptyRuleChain();

    private Context context;
    private MockWebServer server;
    private final Map<String, byte[]> files = new ConcurrentHashMap<>();
    private final List<String> books = new ArrayList<>();
    /** Every response has this status while it is not 0. */
    private volatile int failWith;
    private volatile long headersDelayMs;
    private volatile boolean neverAnswer;
    private String savedLast;
    private final Map<String, Boolean> savedSettings = new ConcurrentHashMap<>();

    @Before
    public void setUp() throws Exception {
        context = InstrumentationRegistry.getInstrumentation().getTargetContext();
        assertFalse("a player service from another test is still running", awaitStopped());
        savedLast = storagePrefs().getString(Checkpoint.KEY_LAST, null);
        //positions are asserted exactly: no rewind after a pause; the app's seeks resume (the default)
        SharedPreferences settings = PreferenceManager.getDefaultSharedPreferences(context);
        for (String key : new String[]{REWIND_PREF, SEEK_PLAYS_PREF}) {
            if (settings.contains(key)) {
                savedSettings.put(key, settings.getBoolean(key, false));
            }
        }
        settings.edit().putBoolean(REWIND_PREF, false).putBoolean(SEEK_PLAYS_PREF, true).commit();

        String localhost = InetAddress.getByName("localhost").getCanonicalHostName();
        HeldCertificate certificate = new HeldCertificate.Builder().addSubjectAlternativeName(localhost).build();
        HandshakeCertificates serverCertificates = new HandshakeCertificates.Builder()
                .heldCertificate(certificate).build();
        HandshakeCertificates clientCertificates = new HandshakeCertificates.Builder()
                .addTrustedCertificate(certificate.certificate()).build();
        server = new MockWebServer();
        server.useHttps(serverCertificates.sslSocketFactory(), false);
        server.setDispatcher(new Dispatcher() {
            @Override
            public MockResponse dispatch(RecordedRequest request) {
                return respond(request);
            }
        });
        server.start();
        OkHttpClient client = new OkHttpClient.Builder()
                .sslSocketFactory(clientCertificates.sslSocketFactory(), clientCertificates.trustManager())
                .build();
        MediaPlayerService.setUpstreamFactoryForTest(new OkHttpDataSource.Factory(client));
    }

    @After
    public void tearDown() throws Exception {
        neverAnswer = false;
        failWith = 0;
        serviceRule.unbindService();
        context.stopService(new Intent(context, MediaPlayerService.class));
        boolean stillRunning = awaitStopped();
        MediaPlayerService.setUpstreamFactoryForTest(null);
        server.shutdown();
        SharedPreferences.Editor editor = storagePrefs().edit();
        for (String book : books) {
            editor.remove(Checkpoint.key(book));
        }
        if (savedLast != null) {
            editor.putString(Checkpoint.KEY_LAST, savedLast);
        } else {
            editor.remove(Checkpoint.KEY_LAST);
        }
        editor.commit();
        SharedPreferences.Editor settings = PreferenceManager.getDefaultSharedPreferences(context).edit();
        for (String key : new String[]{REWIND_PREF, SEEK_PLAYS_PREF}) {
            Boolean saved = savedSettings.get(key);
            if (saved != null) {
                settings.putBoolean(key, saved);
            } else {
                settings.remove(key);
            }
        }
        settings.commit();
        AudioDBModel legacy = new AudioDBModel(context);
        AudioListDBModel rows = new AudioListDBModel(context);
        for (String book : books) {
            legacy.remove(book);
            rows.remove(book);
            ContinueVisibility.reveal(context, book, ContinueVisibility.hiddenToken(context, book));
            context.getSharedPreferences("listened_marks", Context.MODE_PRIVATE).edit().remove(book).commit();
            BookSound.set(book, 1f, 0f);
            BookSkip.set(book, 0, 0, false);
        }
        assertFalse("the service did not stop", stillRunning);
    }

    @Test
    public void listeningTimeIsStoredWhilePlayingAndNothingForThePause() throws Exception {
        long before = totalListenedMs();
        MediaPlayerService service = startAndBind(book("listen-time", 20), true);
        await("playing", 8_000, () -> player(service).isPlaying());
        Thread.sleep(3_000);
        sendAction(MediaPlayerService.ACTION_PAUSE); // a pause stores what is waiting
        await("paused", 3_000, () -> !player(service).getPlayWhenReady() && !service.isWantPlaying());
        Thread.sleep(1_000);
        long listened = totalListenedMs() - before;
        assertTrue("about 3 s of playing were stored, got " + listened + " ms", listened >= 2_000 && listened <= 6_000);

        Thread.sleep(3_000); // paused: nothing more
        assertEquals(listened, totalListenedMs() - before);
    }

    private long totalListenedMs() {
        return link.intertop.audiobooks.room.AppDatabase.getDatabase(context).listenDayDao().total();
    }

    @Test
    public void duplicatePauseStaysPaused() throws Exception {
        MediaPlayerService service = startAndBind(book("pause-twice", 20), true);
        await("playing", 8_000, () -> player(service).isPlaying());

        sendAction(MediaPlayerService.ACTION_PAUSE);
        sendAction(MediaPlayerService.ACTION_PAUSE);
        await("paused", 3_000, () -> !player(service).getPlayWhenReady() && !service.isWantPlaying());
        Thread.sleep(1_000);

        assertTrue(describe(service), onMain(() -> !player(service).getPlayWhenReady()
                && !player(service).isPlaying() && !service.isWantPlaying()));
        assertEquals(PlaybackStateCompat.STATE_PAUSED,
                (int) onMain(() -> service.getSessionPlaybackState().getState()));
    }

    @Test
    public void pauseWhileBufferingClearsIntentAndNothingPlaysAfterTheResponse() throws Exception {
        headersDelayMs = 3_000;
        MediaPlayerService service = startAndBind(book("pause-buffering", 20), true);
        await("buffering on a held response", 5_000, () -> server.getRequestCount() >= 1
                && player(service).getPlaybackState() == Player.STATE_BUFFERING
                && player(service).getPlayWhenReady());

        sendAction(MediaPlayerService.ACTION_PAUSE);
        await("intent cleared while buffering", 2_000,
                () -> !player(service).getPlayWhenReady() && !service.isWantPlaying());
        await("response delivered", 8_000, () -> player(service).getPlaybackState() == Player.STATE_READY);
        Thread.sleep(700);

        assertFalse(describe(service), onMain(() -> player(service).isPlaying()
                || player(service).getPlayWhenReady() || service.isWantPlaying()));
    }

    /**
     * A refused chapter (404 fails the load at once) is retried once, then the player gives up honestly: the intent
     * goes, the error is published, the notification offers Play, and Play recovers with a full budget.
     */
    @Test
    public void givingUpDropsTheIntentAndPlayRecovers() throws Exception {
        failWith = 404;
        MediaPlayerService service = startAndBind(book("errors", 20), true);
        //the first load, the one retry after its delay, its error
        await("gave up: the error is published", PlaybackErrorPolicy.OTHER_RETRY_MS + 10_000,
                () -> service.getSessionPlaybackState().getState() == PlaybackStateCompat.STATE_ERROR
                        && !service.isWantPlaying());
        assertFalse(describe(service), onMain(() -> player(service).getPlayWhenReady()));
        assertTrue("first attempt and one retry", server.getRequestCount() >= 2);
        await("the notification offers Play", 3_000, () -> {
            Notification notification = activeNotification();
            if (notification == null || notification.actions == null) {
                return false;
            }
            for (Notification.Action action : notification.actions) {
                if (context.getString(R.string.play).contentEquals(action.title)) {
                    return true;
                }
            }
            return false;
        });

        onMain(() -> {
            failWith = 0;
            service.play();
            return null;
        });
        await("playing after Play", 8_000, () -> player(service).isPlaying() && service.isWantPlaying());
    }

    /**
     * The server fails (503) for longer than Media3's default retry budget, then recovers: the player waits in
     * BUFFERING without an error and resumes by itself, without a Play.
     */
    @Test
    public void aServerThatRecoversWithinThePatientWindowResumesWithoutPlay() throws Exception {
        failWith = 503;
        MediaPlayerService service = startAndBind(book("patient", 20), true);
        //Media3 retries a load after min((errors - 1) s, 5 s): the sixth request comes about 10 s in, well past
        //the default minimum of three retries after which the error used to reach the player
        await("past the default retry budget", 25_000, () -> server.getRequestCount() >= 6);
        assertTrue(describe(service), onMain(() -> player(service).getPlayerError() == null
                && player(service).getPlaybackState() == Player.STATE_BUFFERING
                && player(service).getPlayWhenReady() && service.isWantPlaying()));
        assertEquals(PlaybackStateCompat.STATE_BUFFERING,
                (int) onMain(() -> service.getSessionPlaybackState().getState()));

        failWith = 0;
        //the next attempt is at most 5 s away
        await("playing without Play", 12_000, () -> player(service).isPlaying());
        assertTrue(describe(service), onMain(service::isWantPlaying));
    }

    @Test
    public void pauseDuringAPendingRetryKeepsItPausedWhenTheServerRecovers() throws Exception {
        //a 404 fails the load at once; its one retry waits OTHER_RETRY_MS
        failWith = 404;
        MediaPlayerService service = startAndBind(book("retry-pause", 20), true);
        await("first error, retry pending", 15_000, () -> player(service).getPlayerError() != null
                && service.getSessionPlaybackState().getState() == PlaybackStateCompat.STATE_BUFFERING);

        sendAction(MediaPlayerService.ACTION_PAUSE);
        await("paused", 1_500, () -> !service.isWantPlaying());
        int requests = server.getRequestCount();
        failWith = 0;
        //past the retry's delay
        Thread.sleep(PlaybackErrorPolicy.OTHER_RETRY_MS + 3_000);

        assertFalse(describe(service), onMain(() -> player(service).isPlaying()
                || player(service).getPlayWhenReady() || service.isWantPlaying()));
        assertEquals("no retry after the pause", requests, server.getRequestCount());
    }

    @Test
    public void stopServiceWhilePlayingPersistsTheCheckpoint() throws Exception {
        MediaPlayerService.Request request = book("stop", 20);
        MediaPlayerService service = startAndBind(request, true);
        await("playing past a second", 8_000,
                () -> player(service).isPlaying() && player(service).getCurrentPosition() >= 1_000);

        serviceRule.unbindService();
        context.stopService(new Intent(context, MediaPlayerService.class));
        assertFalse("service destroyed", awaitStopped());

        Checkpoint checkpoint = new StorageUtil(context).loadCheckpoint(request.bookUrl);
        assertNotNull(checkpoint);
        assertEquals(0, checkpoint.chapterIndex);
        assertTrue("position " + checkpoint.positionMs, checkpoint.positionMs >= 1_000);
    }

    @Test
    public void stopServiceWhileBufferingPersistsTheCheckpoint() throws Exception {
        headersDelayMs = 4_000;
        MediaPlayerService.Request request = book("stop-buffering", 20);
        MediaPlayerService service = start(request, 5_000, true);
        await("buffering on a held response", 5_000, () -> server.getRequestCount() >= 1
                && player(service).getPlaybackState() == Player.STATE_BUFFERING);

        serviceRule.unbindService();
        context.stopService(new Intent(context, MediaPlayerService.class));
        assertFalse("service destroyed", awaitStopped());

        Checkpoint checkpoint = new StorageUtil(context).loadCheckpoint(request.bookUrl);
        assertNotNull(checkpoint);
        assertEquals(0, checkpoint.chapterIndex);
        assertTrue("position " + checkpoint.positionMs,
                checkpoint.positionMs >= 4_500 && checkpoint.positionMs <= 5_500);
    }

    /** The stop command (notification, dismiss) writes the position to disk before the book is let go. */
    @Test
    public void stopActionWritesTheCheckpointToDisk() throws Exception {
        MediaPlayerService.Request request = book("stop-action", 20);
        MediaPlayerService service = startAndBind(request, true);
        await("playing past a second", 8_000,
                () -> player(service).isPlaying() && player(service).getCurrentPosition() >= 1_000);

        serviceRule.unbindService();
        sendAction(MediaPlayerService.ACTION_STOP);
        assertFalse("service destroyed", awaitStopped());

        File file = new File(context.getApplicationInfo().dataDir, "shared_prefs/STORAGE.xml");
        String xml;
        try (BufferedSource source = Okio.buffer(Okio.source(file))) {
            xml = source.readUtf8();
        }
        assertTrue(xml.contains("\"" + Checkpoint.key(request.bookUrl) + "\""));
        Checkpoint checkpoint = new StorageUtil(context).loadCheckpoint(request.bookUrl);
        assertNotNull(checkpoint);
        assertTrue("position " + checkpoint.positionMs, checkpoint.positionMs >= 1_000);
    }

    @Test
    public void coldStartPausedAgainstASilentServerIsForegroundAtOnce() throws Exception {
        neverAnswer = true;
        MediaPlayerService.start(context, book("cold", 20));
        await("foreground notification", 5_000, this::hasForegroundNotification);

        MediaPlayerService service = bind();
        Thread.sleep(1_500);
        assertTrue(MediaPlayerService.isRunning());
        assertTrue(describe(service), onMain(() -> !service.isWantPlaying()
                && !player(service).getPlayWhenReady()));
        assertTrue(hasForegroundNotification());
    }

    /** A pause that arrives while the book is still being read from the database wins over the Play before it. */
    @Test
    public void pauseDuringAColdRestoreWins() throws Exception {
        MediaPlayerService.Request known = knownBook("cold-pause", 20);
        MediaPlayerService service = bind();

        //one main-thread turn: the database read cannot land in between
        onMain(() -> {
            service.play();
            service.pause();
            return null;
        });
        await("book restored and ready", 8_000, () -> known.bookUrl.equals(MediaPlayerService.currentBookUrl())
                && player(service).getPlaybackState() == Player.STATE_READY);
        Thread.sleep(700);

        assertFalse(describe(service), onMain(() -> player(service).isPlaying()
                || player(service).getPlayWhenReady() || service.isWantPlaying()));
    }

    @Test
    public void theNewestOfTwoBookRequestsWins() throws Exception {
        MediaPlayerService.Request first = knownBook("newest-first", 20);
        MediaPlayerService.Request second = knownBook("newest-second", 20);
        MediaPlayerService service = bind();

        onMain(() -> {
            service.playFromMediaId(first.bookUrl);
            service.playFromMediaId(second.bookUrl);
            return null;
        });
        await("the second book playing", 10_000,
                () -> second.bookUrl.equals(MediaPlayerService.currentBookUrl()) && player(service).isPlaying());
        Thread.sleep(700);

        assertEquals(second.bookUrl, MediaPlayerService.currentBookUrl());
    }

    /** ▶ of «Продолжить» with no player yet: the player waits for the sync with that Play, then plays it. */
    @Test
    public void aRowsPlayThatWaitsForTheSyncStartsAColdPlayer() throws Exception {
        MediaPlayerService.Request known = knownBook("cold-held", 20);
        java.util.concurrent.atomic.AtomicReference<Runnable> held =
                new java.util.concurrent.atomic.AtomicReference<>();
        MediaPlayerService.setPlayGate((url, resume) -> {
            held.set(resume);
            return true;
        });
        try {
            sendPlay(known.bookUrl);
            await("the Play waits", 5_000, () -> held.get() != null);
            Thread.sleep(1_000);
            assertTrue("the player closed and forgot the Play", MediaPlayerService.isRunning());
            held.get().run();
            MediaPlayerService service = bind();
            await("the book playing", 10_000, () -> known.bookUrl.equals(MediaPlayerService.currentBookUrl())
                    && player(service).isPlaying());
        } finally {
            MediaPlayerService.setPlayGate(null);
        }
    }

    /** A Pause while that Play still waits: nothing starts later, and the empty player does not stay. */
    @Test
    public void aPauseDropsTheWaitingPlayAndTheEmptyPlayer() throws Exception {
        MediaPlayerService.Request known = knownBook("cold-held-paused", 20);
        java.util.concurrent.atomic.AtomicReference<Runnable> held =
                new java.util.concurrent.atomic.AtomicReference<>();
        MediaPlayerService.setPlayGate((url, resume) -> {
            held.set(resume);
            return true;
        });
        try {
            sendPlay(known.bookUrl);
            await("the Play waits", 5_000, () -> held.get() != null);
            Thread.sleep(300);
            sendPause(known.bookUrl);
            assertFalse("the empty player stayed", awaitStopped());
            held.get().run();
            Thread.sleep(700);
            assertFalse("a dropped Play started", MediaPlayerService.isRunning());
        } finally {
            MediaPlayerService.setPlayGate(null);
        }
    }

    /** No saved, favorite or history entry, only chapter rows: the notification opens the book screen itself. */
    @Test
    public void aBookKnownByItsChapterRowsOpensItsScreenFromTheNotification() throws Exception {
        MediaPlayerService.Request known = knownBook("rows-only", 20);
        MediaPlayerService service = bind();

        onMain(() -> {
            service.play();
            return null;
        });
        await("book restored", 8_000, () -> known.bookUrl.equals(MediaPlayerService.currentBookUrl()));
        await("the notification opens the book screen", 5_000, () -> {
            Notification notification = activeNotification();
            PendingIntent bookScreen = PendingIntent.getActivity(context, 0,
                    new Intent(context, BookActivity.class),
                    PendingIntent.FLAG_NO_CREATE | PendingIntent.FLAG_IMMUTABLE);
            return notification != null && notification.contentIntent != null
                    && notification.contentIntent.equals(bookScreen);
        });
    }

    @Test
    public void previousOnFirstChapterRestartsItThenNaturalEndContinuesToTheNextChapter() throws Exception {
        MediaPlayerService service = startAndBind(book("chapters", 3, 3), true);
        await("chapter 0 playing past a second", 8_000, () -> service.getChapterIndex() == 0
                && player(service).isPlaying() && player(service).getCurrentPosition() >= 1_000);

        long restart = onMain(() -> {
            service.previous();
            return player(service).getCurrentPosition();
        });
        assertTrue("restarted at " + restart, restart < 500);
        await("chapter 1 playing", 10_000, () -> service.getChapterIndex() == 1 && player(service).isPlaying());
    }

    /** Seeks that come while the chapter's source is resolved move where it starts; previous on chapter 0 to 0. */
    @Test
    public void seeksWhileTheSourceResolvesMoveWhereTheChapterStarts() throws Exception {
        MediaPlayerService service = startAndBind(book("resolving", 20), false);
        await("ready and paused", 8_000, () -> player(service).getPlaybackState() == Player.STATE_READY);

        //one main-thread turn each: the source resolution cannot land in between
        onMain(() -> {
            service.select(0, true);
            service.seekTo(8_000);
            return null;
        });
        await("playing", 8_000, () -> player(service).isPlaying());
        long started = onMain(() -> player(service).getCurrentPosition());
        assertTrue("started at " + started, started >= 8_000);

        onMain(() -> {
            service.select(0, true);
            service.seekTo(8_000);
            service.previous();
            return null;
        });
        await("playing again", 8_000, () -> player(service).isPlaying());
        long restarted = onMain(() -> player(service).getCurrentPosition());
        assertTrue("restarted at " + restarted, restarted < 4_000);
    }

    @Test
    public void aChapterThatCannotLoadNeverPlaysThePreviousOneUnderItsName() throws Exception {
        MediaPlayerService.Request request = book("bad-clip", 20, 20);
        AudioPOJO bad = request.chapters.get(1);
        bad.setTimeStart(5);
        bad.setTimeFinish(2);
        MediaPlayerService service = startAndBind(request, true);
        await("chapter 0 playing past a second", 8_000, () -> service.getChapterIndex() == 0
                && player(service).isPlaying() && player(service).getCurrentPosition() >= 1_000);

        onMain(() -> {
            service.next();
            return null;
        });
        await("the chapter's error is published", 3_000, () -> service.getChapterIndex() == 1
                && service.getSessionPlaybackState().getState() == PlaybackStateCompat.STATE_ERROR);
        onMain(() -> {
            service.play();
            return null;
        });
        Thread.sleep(1_000);

        assertTrue(describe(service), onMain(() -> !player(service).isPlaying()
                && player(service).getMediaItemCount() == 0 && service.getChapterIndex() == 1
                && service.getSessionPlaybackState().getState() == PlaybackStateCompat.STATE_ERROR));
        Checkpoint checkpoint = new StorageUtil(context).loadCheckpoint(request.bookUrl);
        assertNotNull(checkpoint);
        assertEquals(1, checkpoint.chapterIndex);
        assertEquals(0, checkpoint.positionMs);
    }

    @Test
    public void speedChangeWhilePausedStaysPaused() throws Exception {
        MediaPlayerService.Request request = book("speed", 20);
        MediaPlayerService service = startAndBind(request, false);
        await("ready and paused", 8_000, () -> player(service).getPlaybackState() == Player.STATE_READY);

        BookSound.setSpeed(request.bookUrl, 1.5f);
        context.sendBroadcast(new Intent(BookPresenter.Broadcast_SET_SPEED).setPackage(context.getPackageName()));
        await("speed applied", 3_000, () -> player(service).getPlaybackParameters().speed == 1.5f);
        Thread.sleep(500);

        assertFalse(describe(service), onMain(() -> player(service).isPlaying()
                || player(service).getPlayWhenReady() || service.isWantPlaying()));
    }

    /** Every book its own speed and pitch: a book never set plays at 1×, a set one as set, whichever played before. */
    @Test
    public void everyBookPlaysAtItsOwnSpeedAndPitch() throws Exception {
        MediaPlayerService.Request set = book("own-sound", 20);
        BookSound.set(set.bookUrl, 1.4f, -1f);
        MediaPlayerService service = startAndBind(set, false);
        await("the set book at its sound", 8_000, () -> player(service).getPlaybackParameters().speed == 1.4f
                && player(service).getPlaybackParameters().pitch == PlaybackSettings.pitchFactor(-1f));

        MediaPlayerService.Request fresh = book("new-sound", 20);
        send(fresh, false);
        await("a new book at 1x", 8_000, () -> player(service).getPlaybackParameters().speed == 1f
                && player(service).getPlaybackParameters().pitch == 1f);
        assertEquals(1.4f, BookSound.speed(set.bookUrl), 0f);
    }

    /** The pitch slider is moved to and fro while playing, as the dialog does it: the book plays on. */
    @Test
    public void pitchMovedToAndFroWhilePlayingPlaysOn() throws Exception {
        MediaPlayerService.Request request = book("pitch", 120);
        {
            MediaPlayerService service = startAndBind(request, true);
            await("playing", 8_000, () -> player(service).isPlaying()
                    && player(service).getCurrentPosition() > 1_000);
            for (int turn = 0; turn < 8; turn++) {
                for (int step = -12; step <= 12; step++) {
                    sendPitch(request.bookUrl, (turn % 2 == 0 ? step : -step) / 2f);
                    Thread.sleep(60);
                }
                float last = -(turn + 1) / 2f;
                sendPitch(request.bookUrl, last);
                await("pitch applied", 3_000, () ->
                        player(service).getPlaybackParameters().pitch == PlaybackSettings.pitchFactor(last));
                Thread.sleep(700); //what was decoded before the change has played
                long from = onMain(() -> player(service).getCurrentPosition());
                await("plays on, turn " + turn, 5_000,
                        () -> player(service).getCurrentPosition() > from + 1_500);
            }
        }
    }

    private void sendPitch(String bookUrl, float semitones) {
        BookSound.set(bookUrl, 1.1f, semitones);
        context.sendBroadcast(new Intent(BookPresenter.Broadcast_SET_SPEED).setPackage(context.getPackageName()));
    }

    /** The activities' hardware keys: PAUSE while paused stays paused, PLAY while playing keeps playing. */
    @Test
    public void hardwarePlayAndPauseKeysNeverToggle() throws Exception {
        MediaPlayerService service = startAndBind(book("keys", 20), false);
        await("ready and paused", 8_000, () -> player(service).getPlaybackState() == Player.STATE_READY);

        Consts.handleUserInput(context, KeyEvent.KEYCODE_MEDIA_PAUSE);
        Thread.sleep(700);
        assertFalse(describe(service), onMain(() -> player(service).isPlaying()
                || player(service).getPlayWhenReady() || service.isWantPlaying()));

        Consts.handleUserInput(context, KeyEvent.KEYCODE_MEDIA_PLAY);
        await("playing", 3_000, () -> player(service).isPlaying());
        Consts.handleUserInput(context, KeyEvent.KEYCODE_MEDIA_PLAY);
        Thread.sleep(700);
        assertTrue(describe(service), onMain(() -> player(service).isPlaying() && service.isWantPlaying()));

        Consts.handleUserInput(context, KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE);
        await("toggled to paused", 3_000, () -> !player(service).getPlayWhenReady() && !service.isWantPlaying());
    }

    /** Binder and session seeks never change the intent; the app's seek bar resumes while the preference is on. */
    @Test
    public void onlyTheAppsSeekAdaptersResumeAfterSeeking() throws Exception {
        MediaPlayerService service = startAndBind(book("seek", 20), false);
        await("ready and paused", 8_000, () -> player(service).getPlaybackState() == Player.STATE_READY);

        onMain(() -> {
            service.seekTo(5_000);
            return null;
        });
        Thread.sleep(500);
        assertFalse(describe(service), onMain(() -> player(service).isPlaying()
                || player(service).getPlayWhenReady() || service.isWantPlaying()));

        context.sendBroadcast(new Intent(BookPresenter.Broadcast_SEEK_TO)
                .putExtra("postion", 8_000).setPackage(context.getPackageName()));
        await("playing after the app's seek", 3_000,
                () -> player(service).isPlaying() && service.isWantPlaying());
        assertTrue(onMain(() -> player(service).getCurrentPosition() >= 8_000));
    }

    /** Spec §8: an end-of-chapter timer armed on one chapter ends the chapter chosen after it. */
    @Test
    public void endOfChapterTimerFollowsTheCurrentChapter() throws Exception {
        MediaPlayerService service = startAndBind(book("end-of-chapter", 20, 3, 3), true);
        await("chapter 0 playing", 8_000, () -> service.getChapterIndex() == 0 && player(service).isPlaying());

        context.sendBroadcast(new Intent(SleepTimerPresenter.Broadcast_SleepTimer).putExtra("start", true)
                .putExtra("endOfChapter", true).setPackage(context.getPackageName()));
        Thread.sleep(500);
        onMain(() -> {
            service.next();
            return null;
        });
        await("chapter 1 playing", 8_000, () -> service.getChapterIndex() == 1 && player(service).isPlaying());
        await("chapter 1 ended into a paused chapter 2", 10_000, () -> service.getChapterIndex() == 2
                && player(service).getPlaybackState() == Player.STATE_READY);
        Thread.sleep(500);

        assertFalse(describe(service), onMain(() -> player(service).isPlaying()
                || player(service).getPlayWhenReady() || service.isWantPlaying()));
    }

    /** «Пропуск заставок»: every way into a chapter's beginning, but not into the first; a place chosen is kept. */
    @Test
    public void aChapterStartsPastItsJingle() throws Exception {
        MediaPlayerService.Request request = book("jingle", 90, 90, 90, 20);
        BookSkip.set(request.bookUrl, 6, 0, false);
        MediaPlayerService service = startAndBind(request, true);
        await("chapter 0 playing", 8_000, () -> service.getChapterIndex() == 0 && player(service).isPlaying());
        assertTrue("the first chapter is whole", onMain(() -> player(service).getCurrentPosition() < 4_000));

        onMain(() -> {
            service.next();
            return null;
        });
        await("chapter 1 playing", 8_000, () -> service.getChapterIndex() == 1 && player(service).isPlaying());
        long next = onMain(() -> player(service).getCurrentPosition());
        assertTrue("next started at " + next, next >= 6_000 && next < 10_000);

        onMain(() -> {
            service.seekTo(0);
            return null;
        });
        Thread.sleep(1_000);
        long back = onMain(() -> player(service).getCurrentPosition());
        assertTrue("the jingle can be listened to, at " + back, back < 4_000);

        onMain(() -> {
            service.seekTo(89_000);
            return null;
        });
        await("chapter 2 playing", 10_000, () -> service.getChapterIndex() == 2 && player(service).isPlaying());
        long auto = onMain(() -> player(service).getCurrentPosition());
        assertTrue("went on at " + auto, auto >= 6_000 && auto < 10_000);

        onMain(() -> {
            service.next();
            return null;
        });
        await("chapter 3 playing", 8_000, () -> service.getChapterIndex() == 3 && player(service).isPlaying());
        long whole = onMain(() -> player(service).getCurrentPosition());
        assertTrue("a short chapter is whole, started at " + whole, whole < 4_000);
    }

    /** A chapter shorter than what is skipped is over before it begins: it plays all the same. */
    @Test
    public void aChapterShorterThanItsJinglePlays() throws Exception {
        MediaPlayerService.Request request = book("tiny", 90, 5, 90);
        BookSkip.set(request.bookUrl, 30, 0, false);
        MediaPlayerService service = startAndBind(request, true);
        await("chapter 0 playing", 8_000, () -> service.getChapterIndex() == 0 && player(service).isPlaying());
        onMain(() -> {
            service.next();
            return null;
        });
        await("chapter 1 playing", 8_000, () -> service.getChapterIndex() == 1 && player(service).isPlaying()
                && player(service).getCurrentPosition() < 4_000);
        await("then chapter 2 past its jingle", 12_000, () -> service.getChapterIndex() == 2
                && player(service).isPlaying() && player(service).getCurrentPosition() >= 30_000);
    }

    @Test
    public void aChapterEndsAtItsJingleUnlessAPlaceInItIsChosen() throws Exception {
        MediaPlayerService.Request request = book("outro", 90, 90);
        BookSkip.set(request.bookUrl, 0, 10, false);
        MediaPlayerService service = startAndBind(request, true);
        await("chapter 0 playing", 8_000, () -> service.getChapterIndex() == 0 && player(service).isPlaying());

        onMain(() -> {
            service.seekTo(83_000);
            return null;
        });
        Thread.sleep(2_500);
        assertEquals("a place chosen in the jingle plays", 0, (int) onMain(service::getChapterIndex));
        assertTrue(onMain(() -> player(service).getCurrentPosition()) >= 84_000);

        onMain(() -> {
            service.seekTo(77_500);
            return null;
        });
        AtomicReference<Long> last = new AtomicReference<>(0L);
        await("chapter 1 playing", 8_000, () -> {
            if (service.getChapterIndex() == 0) {
                last.set(player(service).getCurrentPosition());
            }
            return service.getChapterIndex() == 1 && player(service).isPlaying();
        });
        assertTrue("ended at " + last.get(), last.get() >= 79_000 && last.get() <= 80_300);

        onMain(() -> {
            service.seekTo(78_500);
            return null;
        });
        Thread.sleep(3_000);
        assertTrue("the last chapter is whole", onMain(() -> player(service).getCurrentPosition()) >= 80_500);
    }

    /** Moved while the chapter's beginning plays, the start is heard at once; moved later, the place stays. */
    @Test
    public void aStartMovedInTheDialogIsHeardAtOnce() throws Exception {
        MediaPlayerService.Request request = book("try", 90, 90);
        MediaPlayerService service = startAndBind(request, true);
        await("chapter 0 playing", 8_000, () -> service.getChapterIndex() == 0 && player(service).isPlaying());
        BookSkip.set(request.bookUrl, 12, 0, true);
        Thread.sleep(1_500);
        assertTrue("not in the first chapter", onMain(() -> player(service).getCurrentPosition()) < 10_000);

        onMain(() -> {
            service.next();
            service.seekTo(0);
            return null;
        });
        await("chapter 1 playing", 8_000, () -> service.getChapterIndex() == 1 && player(service).isPlaying());
        BookSkip.set(request.bookUrl, 20, 0, true);
        await("at the new start", 4_000, () -> player(service).getCurrentPosition() >= 20_000
                && player(service).getCurrentPosition() < 24_000 && player(service).isPlaying());
        onMain(() -> {
            service.seekTo(70_000);
            return null;
        });
        BookSkip.set(request.bookUrl, 5, 0, true);
        Thread.sleep(1_500);
        assertTrue("past the first minute", onMain(() -> player(service).getCurrentPosition()) >= 70_000);
    }

    /** The timer's own notification: counts down while playing, stands on a pause, takes more time, goes with it. */
    @Test
    public void theSleepTimerHasANotificationOfItsOwn() throws Exception {
        MediaPlayerService service = startAndBind(book("timer-notice", 60), true);
        await("playing", 8_000, () -> player(service).isPlaying());
        context.sendBroadcast(new Intent(SleepTimerPresenter.Broadcast_SleepTimer).putExtra("start", true)
                .putExtra("time", 20 * 60_000L).setPackage(context.getPackageName()));
        await("the countdown", 3_000, () -> timerNoticeLeft() > 19 * 60_000L && timerNoticeLeft() <= 20 * 60_000L);

        sendAction(MediaPlayerService.ACTION_TIMER_EXTEND);
        await("ten minutes more", 3_000, () -> timerNoticeLeft() > 29 * 60_000L);

        sendAction(MediaPlayerService.ACTION_PAUSE);
        await("no countdown on a pause", 3_000, () -> timerNoticeLeft() == 0);
        sendAction(MediaPlayerService.ACTION_PLAY);
        await("counting again", 5_000, () -> timerNoticeLeft() > 29 * 60_000L);

        sendAction(MediaPlayerService.ACTION_TIMER_OFF);
        await("gone with the timer", 3_000, () -> timerNoticeLeft() < 0);
        assertFalse(SleepTimerPresenter.isTimerStarted());
        assertTrue(describe(service), onMain(() -> player(service).isPlaying()));
    }

    /** The time the timer's notification counts down from now; 0 when it stands, -1 without one. */
    private long timerNoticeLeft() {
        for (android.service.notification.StatusBarNotification shown
                : context.getSystemService(android.app.NotificationManager.class).getActiveNotifications()) {
            if (shown.getId() == 105) {
                android.app.Notification n = shown.getNotification();
                return n.extras.getBoolean(android.app.Notification.EXTRA_SHOW_CHRONOMETER)
                        ? n.when - System.currentTimeMillis() : 0;
            }
        }
        return -1;
    }

    @Test
    public void pauseInEndedStaysPaused() throws Exception {
        MediaPlayerService service = startAndBind(book("ended", 2), true);
        await("ended", 10_000, () -> player(service).getPlaybackState() == Player.STATE_ENDED);

        sendAction(MediaPlayerService.ACTION_PAUSE);
        Thread.sleep(700);

        assertTrue(describe(service), onMain(() -> player(service).getPlaybackState() == Player.STATE_ENDED
                && !player(service).getPlayWhenReady() && !service.isWantPlaying()));
        assertEquals(PlaybackStateCompat.STATE_PAUSED,
                (int) onMain(() -> service.getSessionPlaybackState().getState()));
    }

    /** The presenter binds and unbinds with the screen: doing it while buffering must not touch playback. */
    @Test
    public void rebindingWhileBufferingKeepsPlaying() throws Exception {
        headersDelayMs = 3_000;
        MediaPlayerService service = startAndBind(book("rotate", 20), true);
        await("buffering on a held response", 5_000, () -> server.getRequestCount() >= 1
                && player(service).getPlaybackState() == Player.STATE_BUFFERING);

        serviceRule.unbindService();
        MediaPlayerService again = bind();
        assertSame(service, again);
        await("playing after the held response", 8_000, () -> player(again).isPlaying());
        assertTrue(onMain(again::isWantPlaying));
    }

    @Test
    public void foregroundNotificationStaysAcrossAChapterChange() throws Exception {
        MediaPlayerService service = startAndBind(book("foreground", 20, 20), true);
        await("chapter 0 playing", 8_000, () -> service.getChapterIndex() == 0 && player(service).isPlaying());
        assertTrue(hasForegroundNotification());

        onMain(() -> {
            service.next();
            return null;
        });
        assertTrue("foreground while the next chapter loads", hasForegroundNotification());
        await("chapter 1 playing", 8_000, () -> service.getChapterIndex() == 1 && player(service).isPlaying());
        assertTrue(hasForegroundNotification());
    }

    // -----------------------------------------------------------------------------------------------------

    // Sleep timer fade-out (spec 2026-11-12): the timer fires into a volume glide to silence, then the old stop.

    @Test
    public void timerFiresIntoAFadeThenStops() throws Exception {
        MediaPlayerService service = startAndBind(book("fade", 20), true);
        await("playing", 8_000, () -> player(service).isPlaying());
        onMain(() -> {
            service.setSleepFadeOutMsForTest(1_000);
            return null;
        });
        float before = onMain(() -> player(service).getVolume());

        context.sendBroadcast(new Intent(SleepTimerPresenter.Broadcast_SleepTimer)
                .putExtra("start", true).putExtra("time", 2_000L).setPackage(context.getPackageName()));

        await("volume gliding down", 4_000, () -> player(service).getVolume() < before);
        assertTrue(describe(service), onMain(() -> player(service).isPlaying())); //the fade, not a stop
        await("stopped after the fade", 6_000, () -> MediaPlayerService.currentBookUrl() == null);
    }

    @Test
    public void pauseDuringFadeRestoresVolumeAndPausesNow() throws Exception {
        MediaPlayerService service = startAndBind(book("fade-pause", 20), true);
        await("playing", 8_000, () -> player(service).isPlaying());
        onMain(() -> {
            service.setSleepFadeOutMsForTest(4_000);
            return null;
        });
        float before = onMain(() -> player(service).getVolume());
        context.sendBroadcast(new Intent(SleepTimerPresenter.Broadcast_SleepTimer)
                .putExtra("start", true).putExtra("time", 2_000L).setPackage(context.getPackageName()));
        await("fade underway", 4_000, () -> player(service).getVolume() < before);

        sendAction(MediaPlayerService.ACTION_PAUSE);
        await("paused at once", 1_000, () -> !player(service).isPlaying() && !service.isWantPlaying());
        assertEquals(before, onMain(() -> player(service).getVolume()), 0.01f);
        Thread.sleep(4_500); //no stale fade tick pauses or changes anything afterwards
        assertTrue(describe(service), onMain(() -> !service.isWantPlaying()));
        assertEquals(before, onMain(() -> player(service).getVolume()), 0.01f);
    }

    @Test
    public void cancelBroadcastDuringFadeRestoresVolume() throws Exception {
        MediaPlayerService service = startAndBind(book("fade-cancel", 20), true);
        await("playing", 8_000, () -> player(service).isPlaying());
        onMain(() -> {
            service.setSleepFadeOutMsForTest(4_000);
            return null;
        });
        float before = onMain(() -> player(service).getVolume());
        context.sendBroadcast(new Intent(SleepTimerPresenter.Broadcast_SleepTimer)
                .putExtra("start", true).putExtra("time", 2_000L).setPackage(context.getPackageName()));
        await("fade underway", 4_000, () -> player(service).getVolume() < before);

        context.sendBroadcast(new Intent(SleepTimerPresenter.Broadcast_SleepTimer)
                .putExtra("start", false).setPackage(context.getPackageName()));
        await("volume restored", 2_000, () -> player(service).getVolume() >= before - 0.01f);
        assertTrue(describe(service), onMain(() -> player(service).isPlaying() && service.isWantPlaying()));
        Thread.sleep(2_500); //the fade's callbacks are gone: nothing stops the book later
        assertTrue(describe(service), onMain(() -> player(service).isPlaying()));
    }

    /** A clock-mode timer fires while the book is paused: the immediate stop, no fade of a silent player. */
    @Test
    public void clockTimerFiresWhilePausedStopsWithoutAFade() throws Exception {
        MediaPlayerService service = startAndBind(book("fade-paused", 20), false);
        await("ready and paused", 8_000, () -> player(service).getPlaybackState() == Player.STATE_READY
                && !player(service).isPlaying());
        onMain(() -> {
            service.setSleepFadeOutMsForTest(5_000);
            return null;
        });
        context.sendBroadcast(new Intent(SleepTimerPresenter.Broadcast_SleepTimer).putExtra("start", true)
                .putExtra("at", System.currentTimeMillis() + 2_000L).setPackage(context.getPackageName()));
        await("stopped at once, no fade waited out", 5_000, () -> MediaPlayerService.currentBookUrl() == null);
    }

    /** With the warning on, the final fade continues from its level: no jump back to full volume at the fire. */
    @Test
    public void warnOnFadeContinuesFromTheWarningsLevel() throws Exception {
        MediaPlayerService service = startAndBind(book("fade-warn", 90), true);
        await("playing", 8_000, () -> player(service).isPlaying());
        onMain(() -> {
            service.setSleepFadeOutMsForTest(1_000);
            return null;
        });
        context.sendBroadcast(new Intent(SleepTimerPresenter.Broadcast_SleepTimer).putExtra("start", true)
                .putExtra("time", 32_000L).putExtra("warn", true).setPackage(context.getPackageName()));
        await("warning fade near its floor", 34_000, () -> player(service).getVolume() < 0.17f);

        //from here no burst is due: any rise above the warning's floor would be the fire's restore-jump
        float peak = 0;
        long end = SystemClock.elapsedRealtime() + 20_000;
        while (SystemClock.elapsedRealtime() < end) {
            if (MediaPlayerService.currentBookUrl() == null || service.getPlayer() == null) {
                break;
            }
            peak = Math.max(peak, onMain(() -> player(service).getVolume()));
            Thread.sleep(100);
        }
        assertTrue("volume jumped up at the fire: peak " + peak, peak <= 0.2f);
        await("stopped after the fade", 3_000, () -> MediaPlayerService.currentBookUrl() == null);
    }

    /** A new book started mid-fade plays at full volume; the old fade's end must not silence or stop it. */
    @Test
    public void newBookDuringFadePlaysAtFullVolumeAndSurvives() throws Exception {
        MediaPlayerService service = startAndBind(book("fade-swap", 20), true);
        await("playing", 8_000, () -> player(service).isPlaying());
        onMain(() -> {
            service.setSleepFadeOutMsForTest(4_000);
            return null;
        });
        float before = onMain(() -> player(service).getVolume());
        context.sendBroadcast(new Intent(SleepTimerPresenter.Broadcast_SleepTimer)
                .putExtra("start", true).putExtra("time", 2_000L).setPackage(context.getPackageName()));
        await("fade underway", 4_000, () -> player(service).getVolume() < before);

        MediaPlayerService.Request next = book("fade-swap-2", 20);
        MediaPlayerService.start(context, new MediaPlayerService.Request(next.book, next.bookUrl,
                next.chapters, null, 0, 0, true));

        await("the new book plays at full volume", 8_000,
                () -> MediaPlayerService.currentBookUrl() != null
                        && MediaPlayerService.currentBookUrl().equals(next.bookUrl)
                        && player(service).isPlaying()
                        && player(service).getVolume() >= before - 0.01f);
        Thread.sleep(4_500); //the old fade's end has passed: the new book still plays
        assertTrue(describe(service), onMain(() -> player(service).isPlaying() && service.isWantPlaying()));
        assertEquals(before, onMain(() -> player(service).getVolume()), 0.01f);
    }

    /**
     * A book hidden from «Продолжить слушать» comes back only when the user's own Play really starts its audio: not
     * when it is loaded paused, not while the audio is still held back; its place is kept.
     */
    @Test
    public void hiddenBookReturnsOnlyWhenExplicitPlaybackStarts() throws Exception {
        MediaPlayerService.Request request = book("reveal", 20);
        String token = ContinueVisibility.hide(context, request.bookUrl);
        headersDelayMs = 3_000;
        MediaPlayerService service = start(request, 5_000, false);
        await("the paused load asked for the audio", 5_000, () -> server.getRequestCount() >= 1);
        assertEquals(token, ContinueVisibility.hiddenToken(context, request.bookUrl));

        onMain(() -> {
            service.play();
            return null;
        });
        Thread.sleep(500);
        assertFalse(describe(service), onMain(() -> player(service).isPlaying()));
        assertEquals("held audio revealed the book", token,
                ContinueVisibility.hiddenToken(context, request.bookUrl));

        await("playing", 10_000, () -> player(service).isPlaying());
        await("revealed", 3_000, () -> ContinueVisibility.hiddenToken(context, request.bookUrl) == null);
        long position = onMain(() -> player(service).getCurrentPosition());
        assertTrue("the place was lost: " + position, position >= 4_500);
    }

    /**
     * A book marked listened loses the mark only when the user's own Play really starts its audio: not when it is
     * loaded paused, not on a resume that is not the user's Play (a shake); its place is kept.
     */
    @Test
    public void listenedMarkComesOffOnlyWhenExplicitPlaybackStarts() throws Exception {
        MediaPlayerService.Request request = book("listened-mark", 20);
        ListenedMarks.mark(context, request.bookUrl);
        MediaPlayerService service = start(request, 5_000, false);
        await("loaded paused", 8_000, () -> player(service).getPlaybackState() == Player.STATE_READY);
        Thread.sleep(500);
        assertTrue("a paused load took the mark off", ListenedMarks.isMarked(context, request.bookUrl));

        java.lang.reflect.Method resume = MediaPlayerService.class.getDeclaredMethod("play", boolean.class);
        resume.setAccessible(true);
        onMain(() -> resume.invoke(service, false)); // a shake: not the user's Play
        await("playing", 10_000, () -> player(service).isPlaying());
        Thread.sleep(500);
        assertTrue("a shake took the mark off", ListenedMarks.isMarked(context, request.bookUrl));

        onMain(() -> {
            service.pause();
            return null;
        });
        await("paused", 3_000, () -> !player(service).isPlaying());
        onMain(() -> {
            service.play();
            return null;
        });
        await("playing again", 10_000, () -> player(service).isPlaying());
        await("unmarked", 3_000, () -> !ListenedMarks.isMarked(context, request.bookUrl));
        long position = onMain(() -> player(service).getCurrentPosition());
        assertTrue("the place was lost: " + position, position >= 4_500);
    }

    /**
     * The app's own starts are not the user's Play: «Слушать последнюю книгу» at launch (a cold start by URL) and the
     * book page's autoplay (a request the app makes) leave the listened mark on.
     */
    @Test
    public void autoStartsKeepTheListenedMark() throws Exception {
        MediaPlayerService.Request last = knownBook("listened-last", 20);
        ListenedMarks.mark(context, last.bookUrl);
        MediaPlayerService service = bind();
        context.startService(new Intent(context, MediaPlayerService.class).setAction(MediaPlayerService.ACTION_PLAY)
                .putExtra(MediaPlayerService.EXTRA_BOOK_URL, last.bookUrl)
                .putExtra(MediaPlayerService.EXTRA_AUTO_START, true));
        await("the last book playing", 10_000, () -> last.bookUrl.equals(MediaPlayerService.currentBookUrl())
                && player(service).isPlaying());
        Thread.sleep(500);
        assertTrue("«Слушать последнюю книгу» took the mark off", ListenedMarks.isMarked(context, last.bookUrl));

        MediaPlayerService.Request page = book("listened-autoplay", 20);
        ListenedMarks.mark(context, page.bookUrl);
        MediaPlayerService.start(context, new MediaPlayerService.Request(page.book, page.bookUrl, page.chapters, null,
                0, 0, true, true));
        await("the opened book playing", 10_000, () -> page.bookUrl.equals(MediaPlayerService.currentBookUrl())
                && player(service).isPlaying());
        Thread.sleep(500);
        assertTrue("the page's autoplay took the mark off", ListenedMarks.isMarked(context, page.bookUrl));
    }

    /** A mark put after the Play, while the audio is still on its way, is newer than the Play: it stays. */
    @Test
    public void aMarkPutWhileTheStartLoadsStays() throws Exception {
        MediaPlayerService.Request request = book("listened-late", 20);
        headersDelayMs = 3_000;
        MediaPlayerService service = start(request, 0, true);
        await("asked for the audio", 5_000, () -> server.getRequestCount() >= 1);
        ListenedMarks.mark(context, request.bookUrl);
        await("playing", 10_000, () -> player(service).isPlaying());
        Thread.sleep(500);
        assertTrue("the Play before the mark took it off", ListenedMarks.isMarked(context, request.bookUrl));
    }

    /**
     * A book only opened (its page prepares it paused) gets no recorded chapter, so «Продолжить» does not take it for
     * begun; the chapter is recorded once its audio really plays.
     */
    @Test
    public void aBookPreparedPausedRecordsNoChapterUntilItPlays() throws Exception {
        MediaPlayerService.Request opened = book("opened-not-played", 20);
        MediaPlayerService service = start(opened, 0, false);
        await("prepared", 8_000, () -> player(service).getPlaybackState() == Player.STATE_READY);
        Thread.sleep(1_000);
        AudioDBModel legacy = new AudioDBModel(context);
        String recorded = legacy.getName(opened.bookUrl);
        assertTrue("no chapter for a book never played, got " + recorded, recorded == null || recorded.isEmpty());

        sendAction(MediaPlayerService.ACTION_PLAY);
        await("playing", 8_000, () -> player(service).isPlaying());
        await("its chapter recorded", 5_000,
                () -> opened.chapters.get(0).getName().equals(legacy.getName(opened.bookUrl)));
    }

    /** Starting another book leaves this book's mark alone. */
    @Test
    public void anotherBooksStartKeepsTheListenedMark() throws Exception {
        MediaPlayerService.Request marked = book("listened-other-a", 20);
        MediaPlayerService.Request other = book("listened-other-b", 20);
        ListenedMarks.mark(context, marked.bookUrl);
        MediaPlayerService service = start(other, 0, true);
        await("the other book playing", 10_000, () -> player(service).isPlaying());
        Thread.sleep(500);
        assertTrue(ListenedMarks.isMarked(context, marked.bookUrl));
    }

    /** Auto-advance of a book hidden while it plays keeps it hidden; a hide newer than a delayed start wins. */
    @Test
    public void autoAdvanceAndStaleStartDoNotRevealHiddenBook() throws Exception {
        MediaPlayerService.Request playing = book("advance", 2, 20);
        MediaPlayerService service = startAndBind(playing, true);
        await("chapter 0 playing", 8_000, () -> service.getChapterIndex() == 0 && player(service).isPlaying());
        String token = ContinueVisibility.hide(context, playing.bookUrl);
        await("chapter 1 playing", 10_000, () -> service.getChapterIndex() == 1 && player(service).isPlaying());
        Thread.sleep(500);
        assertEquals(token, ContinueVisibility.hiddenToken(context, playing.bookUrl));

        MediaPlayerService.Request delayed = book("stale-start", 20);
        ContinueVisibility.hide(context, delayed.bookUrl);
        headersDelayMs = 3_000;
        int requests = server.getRequestCount();
        send(delayed, true);
        await("the delayed start asked for the audio", 5_000, () -> server.getRequestCount() > requests
                && delayed.bookUrl.equals(MediaPlayerService.currentBookUrl()));
        String newer = ContinueVisibility.hide(context, delayed.bookUrl);
        await("the delayed book playing", 10_000, () -> player(service).isPlaying());
        Thread.sleep(500);
        assertEquals("the older start took off the newer hide", newer,
                ContinueVisibility.hiddenToken(context, delayed.bookUrl));
    }

    /** A start replaced by another book's start reveals only that book; a start paused before its audio, none. */
    @Test
    public void cancelledStartDoesNotRevealWrongBook() throws Exception {
        MediaPlayerService.Request a = book("cancel-a", 20);
        MediaPlayerService.Request b = book("cancel-b", 20);
        String tokenA = ContinueVisibility.hide(context, a.bookUrl);
        String tokenB = ContinueVisibility.hide(context, b.bookUrl);
        headersDelayMs = 3_000;
        MediaPlayerService service = start(a, 0, true);
        await("A asked for the audio", 5_000, () -> server.getRequestCount() >= 1);
        headersDelayMs = 0;
        send(b, true);
        await("B playing", 10_000, () -> b.bookUrl.equals(MediaPlayerService.currentBookUrl())
                && player(service).isPlaying());
        await("B revealed", 3_000, () -> ContinueVisibility.hiddenToken(context, b.bookUrl) == null);
        assertEquals("A's start revealed it through B", tokenA, ContinueVisibility.hiddenToken(context, a.bookUrl));
        assertTrue(tokenB != null);

        MediaPlayerService.Request c = book("cancel-c", 20);
        String tokenC = ContinueVisibility.hide(context, c.bookUrl);
        headersDelayMs = 3_000;
        int requests = server.getRequestCount();
        send(c, true);
        await("C asked for the audio", 5_000, () -> server.getRequestCount() > requests
                && c.bookUrl.equals(MediaPlayerService.currentBookUrl()));
        sendAction(MediaPlayerService.ACTION_PAUSE);
        await("C paused", 3_000, () -> !service.isWantPlaying());
        await("C loaded paused", 8_000, () -> player(service).getPlaybackState() == Player.STATE_READY);
        Thread.sleep(700);
        assertFalse(describe(service), onMain(() -> player(service).isPlaying()));
        assertEquals("a cancelled start revealed C", tokenC, ContinueVisibility.hiddenToken(context, c.bookUrl));
    }

    /** A row's Pause names its book: another book playing by then goes on; the book being restored does not start. */
    @Test
    public void targetedPauseCannotPauseDifferentBook() throws Exception {
        MediaPlayerService.Request a = book("target-a", 20);
        MediaPlayerService.Request b = book("target-b", 20);
        MediaPlayerService service = startAndBind(a, true);
        await("A playing", 8_000, () -> player(service).isPlaying());
        send(b, true);
        await("B playing", 10_000, () -> b.bookUrl.equals(MediaPlayerService.currentBookUrl())
                && player(service).isPlaying());

        sendPause(a.bookUrl);
        Thread.sleep(1_000);
        assertTrue("a pause of A stopped B: " + describe(service),
                onMain(() -> player(service).isPlaying() && service.isWantPlaying()));
        sendPause(b.bookUrl);
        await("B paused by its own row", 3_000, () -> !service.isWantPlaying());

        MediaPlayerService.Request c = knownBook("target-c", 20);
        onMain(() -> {
            service.playFromMediaId(c.bookUrl);
            assertEquals(c.bookUrl, ContinuePlaybackState.current().bookUrl);
            service.pauseBook(c.bookUrl); //the same main-thread turn: the database read cannot land in between
            return null;
        });
        await("C restored", 8_000, () -> c.bookUrl.equals(MediaPlayerService.currentBookUrl())
                && player(service).getPlaybackState() == Player.STATE_READY);
        Thread.sleep(700);
        assertFalse(describe(service), onMain(() -> player(service).isPlaying() || service.isWantPlaying()));
    }

    /**
     * The sample the rows read follows the player's own button: loaded paused, playing, paused, another book,
     * another app's transient focus, stopped.
     */
    @Test
    public void continuePlaybackStateFollowsThePlayersButton() throws Exception {
        List<ContinuePlaybackState> seen = new java.util.concurrent.CopyOnWriteArrayList<>();
        ContinuePlaybackState.Listener listener = seen::add;
        onMain(() -> {
            ContinuePlaybackState.addListener(listener);
            return null;
        });
        android.media.AudioManager audio = context.getSystemService(android.media.AudioManager.class);
        android.media.AudioManager.OnAudioFocusChangeListener focus = change -> { };
        try {
            assertEquals("told at once", 1, seen.size());
            MediaPlayerService.Request a = book("state-a", 20);
            MediaPlayerService.Request b = book("state-b", 20);
            MediaPlayerService service = start(a, 0, false);
            awaitState("A paused", a.bookUrl, false);
            onMain(() -> {
                service.play();
                return null;
            });
            awaitState("A playing", a.bookUrl, true);
            await("A audible", 8_000, () -> player(service).isPlaying());
            sendAction(MediaPlayerService.ACTION_PAUSE);
            awaitState("A paused from the notification", a.bookUrl, false);
            send(b, true);
            awaitState("B playing", b.bookUrl, true);
            await("B audible", 10_000, () -> player(service).isPlaying());

            //another app's transient focus silences the player: its button offers Play, so do the rows
            assertEquals(android.media.AudioManager.AUDIOFOCUS_REQUEST_GRANTED, audio.requestAudioFocus(focus,
                    android.media.AudioManager.STREAM_MUSIC, android.media.AudioManager.AUDIOFOCUS_GAIN_TRANSIENT));
            awaitState("B silenced", b.bookUrl, false);
            audio.abandonAudioFocus(focus);
            awaitState("B back", b.bookUrl, true);

            sendAction(MediaPlayerService.ACTION_STOP);
            await("stopped: nothing to show", 5_000,
                    () -> ContinuePlaybackState.EMPTY.equals(ContinuePlaybackState.current()));
        } finally {
            audio.abandonAudioFocus(focus);
            onMain(() -> {
                ContinuePlaybackState.removeListener(listener);
                return null;
            });
        }
        assertEquals(ContinuePlaybackState.EMPTY, seen.get(seen.size() - 1));
    }

    private void awaitState(String what, String url, boolean pause) throws InterruptedException {
        await(what + " in " + ContinuePlaybackState.current(), 10_000, () -> {
            ContinuePlaybackState state = ContinuePlaybackState.current();
            return url.equals(state.bookUrl) && state.showsPause == pause;
        });
    }

    /** As a row of «Продолжить» does. */
    private void sendPlay(String bookUrl) {
        context.startForegroundService(new Intent(context, MediaPlayerService.class)
                .setAction(MediaPlayerService.ACTION_PLAY).putExtra(MediaPlayerService.EXTRA_BOOK_URL, bookUrl));
    }

    private void sendPause(String bookUrl) {
        context.startService(new Intent(context, MediaPlayerService.class).setAction(MediaPlayerService.ACTION_PAUSE)
                .putExtra(MediaPlayerService.EXTRA_BOOK_URL, bookUrl));
    }

    private MockResponse respond(RecordedRequest request) {
        if (neverAnswer) {
            return new MockResponse().setSocketPolicy(SocketPolicy.NO_RESPONSE);
        }
        if (failWith != 0) {
            return new MockResponse().setResponseCode(failWith);
        }
        byte[] wav = request.getRequestUrl() != null ? files.get(request.getRequestUrl().encodedPath()) : null;
        if (wav == null) {
            return new MockResponse().setResponseCode(404);
        }
        int start = 0;
        String range = request.getHeader("Range");
        if (range != null && range.startsWith("bytes=")) {
            String from = range.substring(6).split("-", 2)[0].trim();
            if (!from.isEmpty()) {
                start = (int) Math.min(Long.parseLong(from), wav.length);
            }
        }
        MockResponse response = new MockResponse()
                .setHeader("Content-Type", "audio/wav")
                .setHeader("Accept-Ranges", "bytes")
                .setBody(new Buffer().write(wav, start, wav.length - start));
        if (start > 0) {
            response.setResponseCode(206)
                    .setHeader("Content-Range", "bytes " + start + "-" + (wav.length - 1) + "/" + wav.length);
        }
        if (headersDelayMs > 0) {
            response.setHeadersDelay(headersDelayMs, TimeUnit.MILLISECONDS);
        }
        return response;
    }

    /** 8 kHz mono 16-bit PCM silence. */
    private static byte[] wav(int seconds) {
        int rate = 8_000;
        int dataLength = seconds * rate * 2;
        ByteBuffer buffer = ByteBuffer.allocate(44 + dataLength).order(ByteOrder.LITTLE_ENDIAN);
        buffer.put("RIFF".getBytes(StandardCharsets.US_ASCII)).putInt(36 + dataLength)
                .put("WAVE".getBytes(StandardCharsets.US_ASCII))
                .put("fmt ".getBytes(StandardCharsets.US_ASCII)).putInt(16)
                .putShort((short) 1).putShort((short) 1).putInt(rate).putInt(rate * 2)
                .putShort((short) 2).putShort((short) 16)
                .put("data".getBytes(StandardCharsets.US_ASCII)).putInt(dataLength);
        return buffer.array();
    }

    /** A paused-or-playing request for a book whose chapters last {@code seconds} each. */
    private MediaPlayerService.Request book(String name, int... seconds) {
        String bookUrl = "https://test.invalid/" + name + "/" + SystemClock.elapsedRealtimeNanos();
        books.add(bookUrl);
        ArrayList<AudioPOJO> chapters = new ArrayList<>();
        for (int i = 0; i < seconds.length; i++) {
            String path = "/" + name + "/" + i + ".wav";
            files.put(path, wav(seconds[i]));
            AudioPOJO audio = new AudioPOJO();
            audio.setName(name + " " + i);
            audio.setBookName(name);
            audio.setUrl(server.url(path).toString());
            chapters.add(audio);
        }
        BookPOJO book = new BookPOJO();
        book.setUrl(bookUrl);
        book.setName(name);
        return new MediaPlayerService.Request(book, bookUrl, chapters, null, 0, 0, false);
    }

    /**
     * A book the database knows only by its chapter rows (no saved, favorite or history entry), made the last
     * one played, so a cold Play restores it.
     */
    private MediaPlayerService.Request knownBook(String name, int... seconds) {
        MediaPlayerService.Request request = book(name, seconds);
        AudioListDBModel rows = new AudioListDBModel(context);
        for (AudioPOJO audio : request.chapters) {
            AudioListPOJO row = new AudioListPOJO();
            row.setBookUrl(request.bookUrl);
            row.setBookName(audio.getBookName());
            row.setAudioName(audio.getName());
            row.setAudioUrl(audio.getUrl());
            rows.add(row);
        }
        new StorageUtil(context).storeCheckpoint(new Checkpoint(request.bookUrl, 0, 0), false, true);
        return request;
    }

    private MediaPlayerService startAndBind(MediaPlayerService.Request paused, boolean play) throws Exception {
        return start(paused, 0, play);
    }

    private MediaPlayerService start(MediaPlayerService.Request paused, long positionMs, boolean play)
            throws Exception {
        MediaPlayerService.start(context, new MediaPlayerService.Request(paused.book, paused.bookUrl,
                paused.chapters, null, 0, positionMs, play));
        return bind();
    }

    /** Hands the running service another book without binding again (a second binding would outlive the test). */
    private void send(MediaPlayerService.Request paused, boolean play) {
        MediaPlayerService.start(context, new MediaPlayerService.Request(paused.book, paused.bookUrl,
                paused.chapters, null, 0, 0, play));
    }

    private MediaPlayerService bind() throws Exception {
        IBinder binder = serviceRule.bindService(new Intent(context, MediaPlayerService.class));
        return ((MediaPlayerService.LocalBinder) binder).getService();
    }

    private void sendAction(String action) {
        context.startService(new Intent(context, MediaPlayerService.class).setAction(action));
    }

    private Notification activeNotification() {
        NotificationManager manager = context.getSystemService(NotificationManager.class);
        for (StatusBarNotification notification : manager.getActiveNotifications()) {
            if (notification.getId() == MediaPlayerService.getNotificationId()) {
                return notification.getNotification();
            }
        }
        return null;
    }

    private boolean hasForegroundNotification() {
        Notification notification = activeNotification();
        return notification != null && (notification.flags & Notification.FLAG_FOREGROUND_SERVICE) != 0;
    }

    private SharedPreferences storagePrefs() {
        return context.getSharedPreferences("STORAGE", Context.MODE_PRIVATE);
    }

    /** @return true when the service is still running after 5 s; false once its teardown has completed */
    private static boolean awaitStopped() throws InterruptedException {
        long end = SystemClock.elapsedRealtime() + 5_000;
        while (MediaPlayerService.isRunning() && SystemClock.elapsedRealtime() < end) {
            Thread.sleep(50);
        }
        return MediaPlayerService.isRunning();
    }

    private static ExoPlayer player(MediaPlayerService service) {
        ExoPlayer player = service.getPlayer();
        assertNotNull("player released", player);
        return player;
    }

    private static <T> T onMain(Callable<T> callable) {
        AtomicReference<T> result = new AtomicReference<>();
        AtomicReference<Throwable> error = new AtomicReference<>();
        InstrumentationRegistry.getInstrumentation().runOnMainSync(() -> {
            try {
                result.set(callable.call());
            } catch (Throwable t) {
                error.set(t);
            }
        });
        if (error.get() != null) {
            throw new AssertionError(error.get());
        }
        return result.get();
    }

    private void await(String what, long timeoutMs, Callable<Boolean> condition) throws InterruptedException {
        long end = SystemClock.elapsedRealtime() + timeoutMs;
        while (SystemClock.elapsedRealtime() < end) {
            if (Boolean.TRUE.equals(onMain(condition))) {
                return;
            }
            Thread.sleep(50);
        }
        fail("timed out waiting for " + what + "; requests=" + server.getRequestCount());
    }

    private static String describe(MediaPlayerService service) {
        return onMain(() -> {
            ExoPlayer p = service.getPlayer();
            PlaybackStateCompat session = service.getSessionPlaybackState();
            return p == null ? "no player" : "state=" + p.getPlaybackState() + " playWhenReady="
                    + p.getPlayWhenReady() + " playing=" + p.isPlaying() + " error=" + p.getPlayerError()
                    + " chapter=" + service.getChapterIndex() + " intent=" + service.isWantPlaying()
                    + " session=" + (session == null ? null : session.getState());
        });
    }
}
