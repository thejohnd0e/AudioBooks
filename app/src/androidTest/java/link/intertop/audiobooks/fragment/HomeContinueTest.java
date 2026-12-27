package link.intertop.audiobooks.fragment;

import static androidx.test.espresso.Espresso.onView;
import static androidx.test.espresso.action.ViewActions.click;
import static androidx.test.espresso.assertion.ViewAssertions.doesNotExist;
import static androidx.test.espresso.assertion.ViewAssertions.matches;
import static androidx.test.espresso.matcher.RootMatchers.isDialog;
import static androidx.test.espresso.matcher.RootMatchers.isPlatformPopup;
import static androidx.test.espresso.matcher.ViewMatchers.isDisplayed;
import static androidx.test.espresso.matcher.ViewMatchers.withId;
import static androidx.test.espresso.matcher.ViewMatchers.withText;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;
import static org.junit.Assert.fail;
import static org.junit.Assume.assumeFalse;
import static org.junit.Assume.assumeTrue;

import android.Manifest;
import android.app.Activity;
import android.content.Context;
import android.content.Intent;
import android.os.Build;
import android.os.SystemClock;
import android.view.KeyEvent;
import android.view.View;
import android.widget.TextView;
import androidx.lifecycle.Lifecycle;
import androidx.media3.datasource.okhttp.OkHttpDataSource;
import androidx.preference.PreferenceManager;
import androidx.recyclerview.widget.RecyclerView;
import androidx.test.core.app.ActivityScenario;
import androidx.test.ext.junit.runners.AndroidJUnit4;
import androidx.test.platform.app.InstrumentationRegistry;
import androidx.test.rule.GrantPermissionRule;
import link.intertop.audiobooks.Consts;
import link.intertop.audiobooks.R;
import link.intertop.audiobooks.activity.MainActivity;
import link.intertop.audiobooks.model.AudioDBModel;
import link.intertop.audiobooks.model.AudioListDBModel;
import link.intertop.audiobooks.model.BooksDBModel;
import link.intertop.audiobooks.model.ContinueVisibility;
import link.intertop.audiobooks.model.ListenedMarks;
import link.intertop.audiobooks.pojo.AudioListPOJO;
import link.intertop.audiobooks.pojo.BookPOJO;
import link.intertop.audiobooks.pojo.StorageUtil;
import link.intertop.audiobooks.pojo.TimeStartPOJO;
import link.intertop.audiobooks.search.Sources;
import link.intertop.audiobooks.service.MediaPlayerService;
import link.intertop.audiobooks.util.Tv;
import java.net.InetAddress;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.Callable;
import java.util.concurrent.atomic.AtomicReference;
import okhttp3.OkHttpClient;
import okhttp3.mockwebserver.Dispatcher;
import okhttp3.mockwebserver.MockResponse;
import okhttp3.mockwebserver.MockWebServer;
import okhttp3.mockwebserver.RecordedRequest;
import okhttp3.tls.HandshakeCertificates;
import okhttp3.tls.HeldCertificate;
import okio.Buffer;
import org.junit.After;
import org.junit.Before;
import org.junit.Rule;
import org.junit.Test;
import org.junit.rules.RuleChain;
import org.junit.rules.TestRule;
import org.junit.runner.RunWith;

/**
 * «Продолжить слушать» through the real screen: the row's ⋮ takes a book out with an undo, the list follows marks the
 * player takes off, the row's ▶/⏸ follows and drives the player, and on a TV the remote reaches all of it. The tests
 * of one platform are skipped on the other; run the class once on a phone and once on a TV.
 */
@RunWith(AndroidJUnit4.class)
public class HomeContinueTest {

    /** Far in the future, so the test books are the newest in a history that has real books. */
    private static final long LATER = System.currentTimeMillis() + 10L * 365 * 24 * 3600 * 1000;
    private static final String CHAPTER = "Глава 1";
    private static final int CHAPTER_SECONDS = 20;

    @Rule
    public final TestRule notifications = Build.VERSION.SDK_INT >= 33
            ? GrantPermissionRule.grant(Manifest.permission.POST_NOTIFICATIONS) : RuleChain.emptyRuleChain();

    private Context context;
    private final List<String> books = new ArrayList<>();
    private final java.util.Map<String, String> urls = new java.util.HashMap<>();
    private int seeded;
    private MockWebServer server;
    private ActivityScenario<MainActivity> scenario;

    @Before
    public void setUp() throws Exception {
        context = InstrumentationRegistry.getInstrumentation().getTargetContext();
        //no first-launch dialog over the screen
        context.getSharedPreferences("FIRST", Context.MODE_PRIVATE).edit()
                .putBoolean("first", true).putBoolean("notification_asked", true).commit();
        if (!PreferenceManager.getDefaultSharedPreferences(context).contains(Sources.PREF_RANKED_AT)) {
            PreferenceManager.getDefaultSharedPreferences(context).edit().putLong(Sources.PREF_RANKED_AT, 0).commit();
        }
        new StorageUtil(context).storeBattaryOptimizeDisenbled(true);
        MediaPlayerService.stopPlayback(context);
        awaitPlayerStopped();
    }

    @After
    public void tearDown() throws Exception {
        if (scenario != null) {
            scenario.close();
        }
        MediaPlayerService.stopPlayback(context);
        awaitPlayerStopped();
        MediaPlayerService.setUpstreamFactoryForTest(null);
        if (server != null) {
            server.shutdown();
        }
        BooksDBModel history = new BooksDBModel(context);
        AudioDBModel places = new AudioDBModel(context);
        AudioListDBModel chapters = new AudioListDBModel(context);
        for (String url : books) {
            ContinueVisibility.reveal(context, url, ContinueVisibility.hiddenToken(context, url));
            context.getSharedPreferences("listened_marks", Context.MODE_PRIVATE).edit().remove(url).commit();
            BookPOJO book = new BookPOJO();
            book.setUrl(url);
            history.removeHistory(book);
            chapters.remove(url);
            places.remove(url);
            context.getSharedPreferences(StorageUtil.STORAGE, Context.MODE_PRIVATE).edit()
                    .remove(link.intertop.audiobooks.service.Checkpoint.key(url)).commit();
        }
        history.closeDB();
        places.closeDB();
        chapters.closeDB();
    }

    // ---------------------------------------------------------------------------------------------------------
    // Both platforms

    /**
     * A book older versions recorded as begun when its page was only opened (its first chapter at second 0, the
     * player's place at its very start) leaves the list with the cleanup; a book with a real place stays. Loaded paused
     * again by its page it stays out; once it plays, it is back.
     */
    @Test
    public void aBookOnlyOpenedIsNotContinuedUntilItPlays() throws Exception {
        startServer();
        String opened = seed("Только открытая", true);
        String begun = seed("Начатая", true);
        // its chapters not stored on this device (opened elsewhere, synced): the player's place still tells
        String openedElsewhere = seed("Открытая на другом устройстве", false);
        context.getSharedPreferences(StorageUtil.STORAGE, Context.MODE_PRIVATE).edit()
                .putString(link.intertop.audiobooks.service.Checkpoint.key(openedElsewhere),
                        new link.intertop.audiobooks.service.Checkpoint(openedElsewhere, 0, 0, 1).serialize()).commit();
        AudioDBModel elsewhere = new AudioDBModel(context);
        elsewhere.setTime(openedElsewhere, 0);
        elsewhere.closeDB();
        AudioDBModel places = new AudioDBModel(context);
        places.setTime(opened, 0);
        places.closeDB();
        context.getSharedPreferences(StorageUtil.STORAGE, Context.MODE_PRIVATE).edit()
                .putString(link.intertop.audiobooks.service.Checkpoint.key(opened),
                        new link.intertop.audiobooks.service.Checkpoint(opened, 0, 0, 1).serialize()).commit();
        assertEquals("all offered before the cleanup", 3, continued().size());
        assertEquals(2, link.intertop.audiobooks.model.ContinueCleanup.run(context));
        assertEquals(java.util.Collections.singletonList(begun), continued());

        link.intertop.audiobooks.pojo.AudioPOJO chapter = new link.intertop.audiobooks.pojo.AudioPOJO();
        chapter.setName(CHAPTER);
        chapter.setUrl(server.url("/opened.wav").toString());
        BookPOJO book = new BookPOJO();
        book.setUrl(opened);
        book.setName("Только открытая");
        MediaPlayerService.start(context, new MediaPlayerService.Request(book, opened,
                java.util.Collections.singletonList(chapter), null, 0, 0, false));
        await("the page's book in the player, paused", 10_000,
                () -> opened.equals(MediaPlayerService.currentBookUrl()));
        Thread.sleep(1_000);
        assertEquals("loaded paused is not begun", java.util.Collections.singletonList(begun), continued());

        context.startService(new Intent(context, MediaPlayerService.class).setAction(MediaPlayerService.ACTION_PLAY));
        await("played, it is continued", 10_000, () -> continued().contains(opened));
    }

    /** The test's books «Продолжить» offers now, in its order. */
    private List<String> continued() {
        List<String> out = new ArrayList<>();
        for (link.intertop.audiobooks.model.ContinueListening.Item item
                : link.intertop.audiobooks.model.ContinueModel.load(context, 100)) {
            if (books.contains(item.book.getUrl())) {
                out.add(item.book.getUrl());
            }
        }
        return out;
    }

    @Test
    public void lastUndoRestoresOnlyLastHiddenBook() throws Exception {
        String a = seed("Книга А", true);
        String b = seed("Книга Б", true);
        launch();
        awaitRow("Книга А", true);
        awaitRow("Книга Б", true);

        removeViaMenu("Книга А");
        awaitRow("Книга А", false);
        removeViaMenu("Книга Б");
        awaitRow("Книга Б", false);
        pressUndo();
        awaitRow("Книга Б", true);
        Thread.sleep(500);
        assertFalse("the undo brought back the first book too", rowShown("Книга А"));

        reenter();
        awaitRow("Книга Б", true);
        assertUndoGone();
        assertFalse(rowShown("Книга А"));
        assertNotNull("A lost its hide", ContinueVisibility.hiddenToken(context, a));
        assertNull(ContinueVisibility.hiddenToken(context, b));
    }

    @Test
    public void openScreenRefreshesWhenPlayerRevealsBook() throws Exception {
        String a = seed("Книга А", true);
        seed("Книга Б", true);
        launch();
        awaitRow("Книга А", true);
        removeViaMenu("Книга А");
        awaitRow("Книга А", false);

        //as the player does when the book starts: by its token, from another thread
        assertTrue(ContinueVisibility.reveal(context, a, ContinueVisibility.hiddenToken(context, a)));
        awaitRow("Книга А", true);
        awaitOffMain("the stale undo closed", 5_000, this::undoGone);
    }

    @Test
    public void playPauseFollowsPlayerAndExternalCommands() throws Exception {
        startServer();
        seed("Книга А", true);
        seed("Книга Б", true);
        launch();
        awaitRow("Книга А", true);
        awaitRow("Книга Б", true);
        assertTrue("both offer Play without a player", offersPlay("Книга А") && offersPlay("Книга Б"));
        assertFalse("watching started the player", MediaPlayerService.isRunning());

        clickInRow("Книга А", R.id.continuePlay);
        await("A shows Pause", 10_000, () -> offersPause("Книга А") && offersPlay("Книга Б"));
        await("A plays", 10_000, MediaPlayerService::isPlay);

        //the notification's pause, which names no book
        context.startService(new Intent(context, MediaPlayerService.class)
                .setAction(MediaPlayerService.ACTION_PAUSE));
        await("A shows Play after the notification's pause", 5_000, () -> offersPlay("Книга А"));

        clickInRow("Книга Б", R.id.continuePlay);
        await("only B shows Pause", 10_000, () -> offersPause("Книга Б") && offersPlay("Книга А"));
        reenter();
        awaitRow("Книга Б", true);
        await("the same after coming back", 5_000, () -> offersPause("Книга Б") && offersPlay("Книга А"));

        String b = rowUrl("Книга Б");
        clickInRow("Книга Б", R.id.continuePlay);
        await("B paused from its row", 5_000, () -> !MediaPlayerService.isPlay() && offersPlay("Книга Б"));
        assertEquals(b, MediaPlayerService.currentBookUrl());
        clickInRow("Книга Б", R.id.continuePlay);
        await("B goes on", 10_000, () -> MediaPlayerService.isPlay() && offersPause("Книга Б")
                && b.equals(MediaPlayerService.currentBookUrl()));
    }

    /**
     * The row's ⋮ «Отметить как прослушанную»: the book leaves the list at once with «Книга отмечена прослушанной» and
     * an undo (on a TV the remote goes to it, as after a hide); the undo takes the mark off and the book comes back to
     * its place.
     */
    @Test
    public void markListenedViaMenuLeavesListAndUndoBringsItBack() throws Exception {
        String a = seed("Книга А", true);
        seed("Книга Б", true);
        launch();
        awaitRow("Книга А", true);
        awaitRow("Книга Б", true);
        int place = onMain(() -> list().getChildAdapterPosition(row("Книга А")));

        markViaMenu("Книга А");
        awaitRow("Книга А", false);
        assertTrue(ListenedMarks.isMarked(context, a));
        assertNull("marked, not hidden", ContinueVisibility.hiddenToken(context, a));
        if (Tv.is(context)) {
            await("the remote on «Отменить»", 5_000, () -> focusedId() == R.id.homeContinueUndo);
            assertEquals(context.getString(R.string.book_marked_listened),
                    onMain(() -> ((TextView) activity().findViewById(R.id.homeContinueUndoText)).getText().toString()));
        } else {
            onView(withId(com.google.android.material.R.id.snackbar_text))
                    .check(matches(withText(R.string.book_marked_listened)));
        }

        pressUndo();
        awaitRow("Книга А", true);
        assertFalse(ListenedMarks.isMarked(context, a));
        assertEquals("back to its place", place,
                (int) onMain(() -> list().getChildAdapterPosition(row("Книга А"))));
        awaitOffMain("the undo closed", 5_000, this::undoGone);
    }

    // ---------------------------------------------------------------------------------------------------------
    // Phone

    @Test
    public void phoneMenuHidesAndUndoRestoresBook() throws Exception {
        assumeFalse("a phone's popup menu and snackbar", Tv.is(context));
        seed("Книга А", true);
        launch();
        awaitRow("Книга А", true);

        clickInRow("Книга А", R.id.continueMore);
        onView(withText(R.string.continue_remove)).inRoot(isPlatformPopup()).perform(click());
        awaitRow("Книга А", false);
        onView(withId(com.google.android.material.R.id.snackbar_action)).perform(click());
        awaitRow("Книга А", true);
    }

    /** A book opened elsewhere, its chapters not on this device: ▶ opens its page, asked to play as it loads. */
    @Test
    public void aBookWithoutChaptersPlaysFromItsPage() throws Exception {
        String url = seed("Книга без глав", false);
        launch();
        awaitRow("Книга без глав", true);
        clickInRow("Книга без глав", R.id.continuePlay);
        await("the page asked to play", 5_000, () -> link.intertop.audiobooks.model.NextBook.playsOnOpen(url));
    }

    // ---------------------------------------------------------------------------------------------------------
    // TV

    @Test
    public void tvRemotePlayPauseAndMenu() throws Exception {
        assumeTrue("the remote of a TV", Tv.is(context));
        startServer();
        seed("Книга с главами", true);
        seed("Книга без глав", false);
        launch();
        awaitRow("Книга с главами", true);
        awaitRow("Книга без глав", true);

        focusInRow("Книга с главами", R.id.continueCard);
        key(KeyEvent.KEYCODE_DPAD_RIGHT);
        assertFocused("Книга с главами", R.id.continuePlay);
        key(KeyEvent.KEYCODE_DPAD_CENTER);
        await("playing from the remote", 10_000, () -> offersPause("Книга с главами"));
        assertFocused("Книга с главами", R.id.continuePlay);
        key(KeyEvent.KEYCODE_DPAD_CENTER);
        await("paused from the remote", 5_000, () -> offersPlay("Книга с главами"));
        assertFocused("Книга с главами", R.id.continuePlay);
        key(KeyEvent.KEYCODE_DPAD_RIGHT);
        assertFocused("Книга с главами", R.id.continueMore);
        key(KeyEvent.KEYCODE_DPAD_LEFT);
        assertFocused("Книга с главами", R.id.continuePlay);

        focusInRow("Книга без глав", R.id.continueCard);
        key(KeyEvent.KEYCODE_DPAD_RIGHT);
        assertFocused("Книга без глав", R.id.continuePlay);
        key(KeyEvent.KEYCODE_DPAD_RIGHT);
        assertFocused("Книга без глав", R.id.continueMore);
    }

    @Test
    public void tvRemoteReachesMenuWithoutChaptersAndUndoSurvivesLastRemoval() throws Exception {
        assumeTrue("the remote of a TV", Tv.is(context));
        seed("Книга без глав", false);
        launch();
        awaitRow("Книга без глав", true);
        assumeTrue("other books are in the list on this device", rowCount() == 1);

        removeWithRemote("Книга без глав");
        awaitRow("Книга без глав", false);
        await("the remote on «Отменить»", 5_000, () -> focusedId() == R.id.homeContinueUndo);
        Thread.sleep(4_000); //longer than a snackbar's LENGTH_LONG
        assertEquals(R.id.homeContinueUndo, (int) onMain(this::focusedId));
        assertFalse(undoGone());

        key(KeyEvent.KEYCODE_DPAD_UP);
        assertEquals("up from the bar", R.id.homeOpenCatalog, (int) onMain(this::focusedId));
        key(KeyEvent.KEYCODE_DPAD_DOWN);
        assertEquals("back down to the bar", R.id.homeContinueUndo, (int) onMain(this::focusedId));
        key(KeyEvent.KEYCODE_DPAD_CENTER);
        awaitRow("Книга без глав", true);
        await("the remote on the book that came back", 5_000,
                () -> isFocusedInRow("Книга без глав", R.id.continueCard));

        //with books left, up from the bar goes to the nearest card, not to the side menu
        seed("Другая книга", false);
        reenter();
        awaitRow("Другая книга", true);
        removeWithRemote("Книга без глав");
        awaitRow("Книга без глав", false);
        await("the remote on «Отменить»", 5_000, () -> focusedId() == R.id.homeContinueUndo);
        key(KeyEvent.KEYCODE_DPAD_UP);
        assertTrue("up from the bar left the list", onMain(() -> isFocusedInRow("Другая книга", R.id.continueCard)));
    }

    // ---------------------------------------------------------------------------------------------------------
    // Helpers

    /** A started book in the history, newest so far; with its chapter list when {@code chapters}. */
    private String seed(String name, boolean chapters) {
        String url = "https://test.invalid/home-continue/" + SystemClock.elapsedRealtimeNanos();
        books.add(url);
        urls.put(name, url);
        BookPOJO book = new BookPOJO();
        book.setUrl(url);
        book.setName(name);
        BooksDBModel history = new BooksDBModel(context);
        history.addHistory(book, LATER + 1000L * seeded++);
        history.closeDB();
        AudioDBModel places = new AudioDBModel(context);
        TimeStartPOJO place = new TimeStartPOJO();
        place.setUrl(url);
        place.setName(CHAPTER);
        place.setTime(5);
        places.add(place);
        places.closeDB();
        if (chapters) {
            AudioListPOJO row = new AudioListPOJO();
            row.setBookUrl(url);
            row.setBookName(name);
            row.setAudioName(CHAPTER);
            row.setAudioUrl(server != null ? server.url("/" + books.size() + ".wav").toString()
                    : "https://test.invalid/home-continue/1.wav");
            row.setTime(CHAPTER_SECONDS);
            AudioListDBModel list = new AudioListDBModel(context);
            list.add(row);
            list.closeDB();
        }
        return url;
    }

    /** A loopback HTTPS server of WAV chapters the player is allowed to reach; before {@link #seed}. */
    private void startServer() throws Exception {
        String localhost = InetAddress.getByName("localhost").getCanonicalHostName();
        HeldCertificate certificate = new HeldCertificate.Builder().addSubjectAlternativeName(localhost).build();
        HandshakeCertificates serverCertificates = new HandshakeCertificates.Builder()
                .heldCertificate(certificate).build();
        HandshakeCertificates clientCertificates = new HandshakeCertificates.Builder()
                .addTrustedCertificate(certificate.certificate()).build();
        server = new MockWebServer();
        server.useHttps(serverCertificates.sslSocketFactory(), false);
        final byte[] wav = wav(CHAPTER_SECONDS);
        server.setDispatcher(new Dispatcher() {
            @Override
            public MockResponse dispatch(RecordedRequest request) {
                int start = 0;
                String range = request.getHeader("Range");
                if (range != null && range.startsWith("bytes=")) {
                    String from = range.substring(6).split("-", 2)[0].trim();
                    if (!from.isEmpty()) {
                        start = (int) Math.min(Long.parseLong(from), wav.length);
                    }
                }
                MockResponse response = new MockResponse().setHeader("Content-Type", "audio/wav")
                        .setHeader("Accept-Ranges", "bytes")
                        .setBody(new Buffer().write(wav, start, wav.length - start));
                if (start > 0) {
                    response.setResponseCode(206)
                            .setHeader("Content-Range", "bytes " + start + "-" + (wav.length - 1) + "/" + wav.length);
                }
                return response;
            }
        });
        server.start();
        OkHttpClient client = new OkHttpClient.Builder()
                .sslSocketFactory(clientCertificates.sslSocketFactory(), clientCertificates.trustManager())
                .build();
        MediaPlayerService.setUpstreamFactoryForTest(new OkHttpDataSource.Factory(client));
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

    private void launch() {
        scenario = ActivityScenario.launch(MainActivity.sectionIntent(context, Consts.FRAGMENT_HOME));
    }

    /** Leaves the screen and comes back to it, as another app over it would. */
    private void reenter() {
        scenario.moveToState(Lifecycle.State.CREATED);
        scenario.moveToState(Lifecycle.State.RESUMED);
    }

    private Activity activity() {
        AtomicReference<Activity> found = new AtomicReference<>();
        scenario.onActivity(found::set);
        return found.get();
    }

    private RecyclerView list() {
        return activity().findViewById(R.id.homeContinueList);
    }

    /** The row of the book named {@code name}, or null; main thread. */
    private View row(String name) {
        RecyclerView list = list();
        if (list == null || !list.isShown()) {
            return null;
        }
        for (int i = 0; i < list.getChildCount(); i++) {
            View row = list.getChildAt(i);
            TextView title = row.findViewById(R.id.continueTitle);
            if (title != null && name.contentEquals(title.getText()) && row.getAlpha() > 0.99f
                    && list.getChildAdapterPosition(row) != RecyclerView.NO_POSITION) {
                return row;
            }
        }
        return null;
    }

    private boolean rowShown(String name) {
        return onMain(() -> row(name) != null);
    }

    private int rowCount() {
        return onMain(() -> list().getAdapter() == null ? 0 : list().getAdapter().getItemCount());
    }

    private void awaitRow(String name, boolean shown) throws InterruptedException {
        await(name + (shown ? " shown" : " gone"), 10_000, () -> (row(name) != null) == shown);
    }

    private View inRow(String name, int id) {
        View row = row(name);
        assertNotNull("no row " + name, row);
        return row.findViewById(id);
    }

    private void clickInRow(String name, int id) {
        onMain(() -> inRow(name, id).performClick());
    }

    private String rowUrl(String name) {
        return urls.get(name);
    }

    private boolean offersPause(String name) {
        View row = row(name);
        return row != null && context.getString(R.string.home_pause_book, name)
                .contentEquals(row.findViewById(R.id.continuePlay).getContentDescription());
    }

    private boolean offersPlay(String name) {
        View row = row(name);
        return row != null && context.getString(R.string.home_play_book, name)
                .contentEquals(row.findViewById(R.id.continuePlay).getContentDescription());
    }

    private void removeViaMenu(String name) throws InterruptedException {
        clickInRow(name, R.id.continueMore);
        if (Tv.is(context)) {
            //a TV has no touch: OK on the menu's one item, where the remote stands
            onView(withText(R.string.continue_remove)).inRoot(isDialog()).check(matches(isDisplayed()));
            key(KeyEvent.KEYCODE_DPAD_CENTER);
            return;
        }
        onView(withText(R.string.continue_remove)).inRoot(isPlatformPopup()).perform(click());
    }

    private void markViaMenu(String name) throws InterruptedException {
        clickInRow(name, R.id.continueMore);
        if (Tv.is(context)) {
            //the remote stands on the first item, «Убрать из списка»; the mark is the next one
            onView(withText(R.string.book_mark_listened)).inRoot(isDialog()).check(matches(isDisplayed()));
            key(KeyEvent.KEYCODE_DPAD_DOWN);
            key(KeyEvent.KEYCODE_DPAD_CENTER);
            return;
        }
        onView(withText(R.string.book_mark_listened)).inRoot(isPlatformPopup()).perform(click());
    }

    private void removeWithRemote(String name) throws InterruptedException {
        focusInRow(name, R.id.continueCard);
        key(KeyEvent.KEYCODE_DPAD_RIGHT);
        assertFocused(name, R.id.continuePlay);
        key(KeyEvent.KEYCODE_DPAD_RIGHT);
        assertFocused(name, R.id.continueMore);
        key(KeyEvent.KEYCODE_DPAD_CENTER); //the menu, on its one item
        Thread.sleep(500);
        key(KeyEvent.KEYCODE_DPAD_CENTER);
    }

    private void pressUndo() {
        if (Tv.is(context)) {
            onMain(() -> activity().findViewById(R.id.homeContinueUndo).performClick());
        } else {
            onView(withId(com.google.android.material.R.id.snackbar_action)).perform(click());
        }
    }

    private boolean undoGone() {
        if (Tv.is(context)) {
            return onMain(() -> activity().findViewById(R.id.homeContinueUndoBar).getVisibility() != View.VISIBLE);
        }
        try {
            onView(withId(com.google.android.material.R.id.snackbar_action)).check(doesNotExist());
            return true;
        } catch (AssertionError e) {
            return false;
        }
    }

    private void assertUndoGone() throws Exception {
        awaitOffMain("no undo after coming back", 5_000, this::undoGone);
    }

    private void focusInRow(String name, int id) throws InterruptedException {
        if (onMain(() -> activity().getWindow().getDecorView().isInTouchMode())) {
            key(KeyEvent.KEYCODE_DPAD_DOWN); //a key leaves the touch mode a tap of another test left
        }
        onMain(() -> {
            View view = inRow(name, id);
            assertTrue("cannot focus " + name, view.requestFocus());
            return null;
        });
    }

    private boolean isFocusedInRow(String name, int id) {
        View row = row(name);
        return row != null && row.findViewById(id).isFocused();
    }

    private void assertFocused(String name, int id) {
        assertTrue("focus is on " + onMain(this::focusName) + ", not " + context.getResources().getResourceEntryName(id)
                + " of " + name, onMain(() -> isFocusedInRow(name, id)));
    }

    private int focusedId() {
        View focused = activity().getCurrentFocus();
        return focused == null ? View.NO_ID : focused.getId();
    }

    private String focusName() {
        View focused = activity().getCurrentFocus();
        if (focused == null) {
            return "nothing";
        }
        return focused.getId() == View.NO_ID ? focused.getClass().getSimpleName()
                : context.getResources().getResourceEntryName(focused.getId());
    }

    private static void key(int code) throws InterruptedException {
        InstrumentationRegistry.getInstrumentation().sendKeyDownUpSync(code);
        InstrumentationRegistry.getInstrumentation().waitForIdleSync();
        Thread.sleep(300);
    }

    private static void awaitPlayerStopped() throws InterruptedException {
        long end = SystemClock.elapsedRealtime() + 5_000;
        while (MediaPlayerService.isRunning() && SystemClock.elapsedRealtime() < end) {
            Thread.sleep(50);
        }
        assertFalse("the player did not stop", MediaPlayerService.isRunning());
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
            Thread.sleep(100);
        }
        fail("timed out waiting for " + what + "; focus on " + onMain(this::focusName));
    }

    /** For a condition that runs Espresso itself: polled from the test thread. */
    private void awaitOffMain(String what, long timeoutMs, Callable<Boolean> condition) throws Exception {
        long end = SystemClock.elapsedRealtime() + timeoutMs;
        while (SystemClock.elapsedRealtime() < end) {
            if (Boolean.TRUE.equals(condition.call())) {
                return;
            }
            Thread.sleep(100);
        }
        fail("timed out waiting for " + what);
    }
}
