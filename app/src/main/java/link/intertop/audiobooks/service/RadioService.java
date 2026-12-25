package link.intertop.audiobooks.service;

import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.app.Service;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.content.pm.ServiceInfo;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.IBinder;
import android.os.Looper;
import android.os.SystemClock;
import android.support.v4.media.MediaMetadataCompat;
import android.support.v4.media.session.MediaSessionCompat;
import android.support.v4.media.session.PlaybackStateCompat;
import android.util.Log;
import android.view.KeyEvent;
import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.annotation.OptIn;
import androidx.annotation.StringRes;
import androidx.core.app.NotificationCompat;
import androidx.core.app.ServiceCompat;
import androidx.core.content.ContextCompat;
import androidx.lifecycle.LiveData;
import androidx.lifecycle.MutableLiveData;
import androidx.media3.common.AudioAttributes;
import androidx.media3.common.C;
import androidx.media3.common.MediaItem;
import androidx.media3.common.Metadata;
import androidx.media3.common.PlaybackException;
import androidx.media3.common.Player;
import androidx.media3.common.util.UnstableApi;
import androidx.media3.datasource.DefaultHttpDataSource;
import androidx.media3.exoplayer.ExoPlayer;
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory;
import androidx.media3.extractor.metadata.icy.IcyInfo;
import androidx.preference.PreferenceManager;
import link.intertop.audiobooks.Consts;
import link.intertop.audiobooks.R;
import link.intertop.audiobooks.activity.MainActivity;
import link.intertop.audiobooks.android_equalizer.EqualizerFragment;
import link.intertop.audiobooks.net.SiteHttp;
import java.io.IOException;

/**
 * Plays a live stream of «Старое радио» ({@link RadioStation}). A player of its own, apart from the books'
 * ({@link MediaPlayerService}): a stream has no chapters, position, speed or history. The two never sound together:
 * each asks for the audio focus, so the one started later pauses the book or ends the radio.
 *
 * <p>Pausing (the notification, a headset, unplugged headphones) drops the connection and keeps the notification, so
 * Play goes on with what is on the air by then. Stop, another app that takes the sound for good, and the sleep timer
 * end the service. «Остановить, если долго не трогать» ({@link ForceStop}) holds for the radio too.
 */
@OptIn(markerClass = UnstableApi.class)
public final class RadioService extends Service {

    private static final String TAG = "RadioService";

    /** Whether the menu has «Радио» (default preferences), on unless turned off. */
    public static final String PREF_SHOWN = "show_radio";

    private static final String ACTION_PLAY = "radio.PLAY";
    private static final String ACTION_PAUSE = "radio.PAUSE";
    private static final String ACTION_CLOSE = "radio.CLOSE";
    private static final String ACTION_SLEEP = "radio.SLEEP";
    private static final String EXTRA_STATION = "station";
    private static final String EXTRA_MINUTES = "minutes";

    private static final String CHANNEL_ID = "radio";
    private static final int NOTIFICATION_ID = 104;

    /** Connecting longer than this is told to the listener, and the site is asked for a new address. */
    private static final long SLOW_MS = 15_000;
    /** After an interruption (a call) longer than this the radio joins the air anew, not what was buffered. */
    private static final long STALE_MS = 5_000;
    private static final long RETRY_MS = 4_000;
    private static final int MAX_RETRIES = 5;
    /** A paused radio nobody goes back to lets its service end. */
    private static final long PAUSED_MS = 30 * 60_000L;
    private static final int FADE_STEPS = 20;
    private static final long FADE_STEP_MS = 500;

    private static final MutableLiveData<RadioState> STATE = new MutableLiveData<>(RadioState.OFF);
    /** The service while it exists; main thread only. */
    @android.annotation.SuppressLint("StaticFieldLeak")
    @Nullable
    private static RadioService running;

    private final Handler handler = new Handler(Looper.getMainLooper());
    private final Runnable slow = this::onSlow;
    private final Runnable reconnect = this::connect;
    private final Runnable close = this::close;
    private final Runnable fade = this::fadeStep;

    @Nullable
    private ExoPlayer player;
    /** The player's equalizer and 3D room, the books' settings; lives as long as the player. */
    @Nullable
    private PlayerEffects effects;
    private final BroadcastReceiver soundChanges = new BroadcastReceiver() {
        @Override
        public void onReceive(Context context, Intent intent) {
            if (effects == null) {
                return;
            }
            if (EqualizerFragment.Broadcast_ReverbChanged.equals(intent.getAction())) {
                effects.applyReverb();
            } else {
                effects.onDialog(!intent.getBooleanExtra("enabled", false));
            }
        }
    };
    private MediaSessionCompat session;
    @Nullable
    private RadioStation station;
    @Nullable
    private RadioProgramme programme;
    private RadioState.Status status = RadioState.Status.OFF;
    @StringRes
    private int message;
    /** The stream's address the site gave instead of the known one, for this run. */
    @Nullable
    private String movedTo;
    private boolean addressAsked;
    private int retries;
    /** Since when another app holds the sound for a while (a call), {@link SystemClock#elapsedRealtime}; 0 for no. */
    private long suppressedAt;
    private long sleepAt;
    private int fadeLeft;
    private boolean foreground;

    // ---- commands ------------------------------------------------------------------------------------------------

    /** The state now and every change of it, on the main thread. */
    @NonNull
    public static LiveData<RadioState> state() {
        return STATE;
    }

    public static boolean isShown(@NonNull Context context) {
        return PreferenceManager.getDefaultSharedPreferences(context).getBoolean(PREF_SHOWN, true);
    }

    public static void play(@NonNull Context context, @NonNull RadioStation station) {
        ContextCompat.startForegroundService(context, command(context, ACTION_PLAY).putExtra(EXTRA_STATION, station.name()));
    }

    /** Ends the radio, if it is on. */
    public static void stop(@NonNull Context context) {
        if (running != null) {
            context.stopService(new Intent(context, RadioService.class));
        }
    }

    /** Stops the radio in {@code minutes}; 0 turns the timer off. */
    public static void sleepIn(@NonNull Context context, int minutes) {
        if (running != null) {
            context.startService(command(context, ACTION_SLEEP).putExtra(EXTRA_MINUTES, minutes));
        }
    }

    /** The audio session of the radio's sound, for the equalizer's dialog; 0 without one. */
    public static int audioSession() {
        return running == null || running.player == null ? 0 : running.player.getAudioSessionId();
    }

    /**
     * A media key that reached a screen of the app or the books' session: the radio's, while there is one, playing or
     * paused.
     *
     * @return false without the radio: the key is the book's
     */
    public static boolean mediaKey(int code) {
        RadioService radio = running;
        if (radio == null || radio.station == null) {
            return false;
        }
        switch (code) {
            case KeyEvent.KEYCODE_MEDIA_STOP:
                radio.close();
                break;
            case KeyEvent.KEYCODE_MEDIA_PLAY:
                radio.resume();
                break;
            case KeyEvent.KEYCODE_MEDIA_PAUSE:
                radio.pause();
                break;
            case KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE:
            case KeyEvent.KEYCODE_HEADSETHOOK:
                if (radio.isOn()) {
                    radio.pause();
                } else {
                    radio.resume();
                }
                break;
            default: // chapters and seeking mean nothing on the air
        }
        return true;
    }

    private static Intent command(@NonNull Context context, @NonNull String action) {
        return new Intent(context, RadioService.class).setAction(action);
    }

    // ---- the service ---------------------------------------------------------------------------------------------

    @android.annotation.SuppressLint("MissingOnPlayFromSearch") // no browser service: the car searches the books' one
    @Override
    public void onCreate() {
        super.onCreate();
        running = this;
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            NotificationChannel channel = new NotificationChannel(CHANNEL_ID, getString(R.string.menu_radio),
                    NotificationManager.IMPORTANCE_LOW);
            channel.setShowBadge(false);
            getSystemService(NotificationManager.class).createNotificationChannel(channel);
        }
        session = new MediaSessionCompat(this, "Radio");
        session.setCallback(new MediaSessionCompat.Callback() {
            @Override
            public void onPlay() {
                resume();
            }

            @Override
            public void onPause() {
                pause();
            }

            @Override
            public void onStop() {
                close();
            }

            @Override
            public void onCustomAction(String action, Bundle extras) {
                if (ACTION_CLOSE.equals(action)) {
                    close(); // the button of Android 13's media card
                }
            }
        });
        IntentFilter sound = new IntentFilter(EqualizerFragment.Broadcast_EqualizerEnabled);
        sound.addAction(EqualizerFragment.Broadcast_ReverbChanged);
        ContextCompat.registerReceiver(this, soundChanges, sound, ContextCompat.RECEIVER_NOT_EXPORTED);
    }

    @Nullable
    @Override
    public IBinder onBind(Intent intent) {
        return null;
    }

    @Override
    public int onStartCommand(Intent intent, int flags, int startId) {
        String action = intent == null ? null : intent.getAction();
        if (ACTION_PLAY.equals(action)) {
            RadioStation asked = RadioStation.of(intent.getStringExtra(EXTRA_STATION));
            start(asked == null ? RadioStation.STAROE : asked);
        } else if (ACTION_PAUSE.equals(action)) {
            pause();
        } else if (ACTION_SLEEP.equals(action) && station != null) {
            int minutes = intent.getIntExtra(EXTRA_MINUTES, 0);
            sleepAt = minutes > 0 ? System.currentTimeMillis() + minutes * 60_000L : 0;
            touched();
            publish();
        } else {
            close();
        }
        return START_NOT_STICKY;
    }

    @Override
    public void onDestroy() {
        running = null;
        handler.removeCallbacksAndMessages(null);
        unregisterReceiver(soundChanges);
        if (effects != null) {
            effects.release();
            effects = null;
        }
        if (player != null) {
            player.release();
            player = null;
        }
        session.setActive(false);
        session.release();
        ServiceCompat.stopForeground(this, ServiceCompat.STOP_FOREGROUND_REMOVE);
        getSystemService(NotificationManager.class).cancel(NOTIFICATION_ID); // a paused one is not the foreground's
        STATE.setValue(RadioState.OFF);
        super.onDestroy();
    }

    // ---- playing -------------------------------------------------------------------------------------------------

    private boolean isOn() {
        return status == RadioState.Status.CONNECTING || status == RadioState.Status.PLAYING;
    }

    private void start(@NonNull RadioStation asked) {
        station = asked;
        programme = null;
        retries = 0;
        if (sleepAt < System.currentTimeMillis()) {
            sleepAt = 0; // ran out during a pause
        }
        addressAsked = false;
        movedTo = null;
        message = 0;
        status = RadioState.Status.CONNECTING;
        handler.removeCallbacks(close);
        publish();
        if (!enterForeground()) {
            close();
            return;
        }
        session.setActive(true);
        touched();
        connect();
    }

    /** Joins the air anew: a live stream is never resumed from where it was left. */
    private void connect() {
        RadioStation on = station;
        if (on == null) {
            return;
        }
        handler.removeCallbacks(reconnect);
        if (player == null) {
            player = newPlayer();
            effects = new PlayerEffects(this, player);
            effects.attach();
        }
        suppressedAt = 0;
        player.stop();
        player.setMediaItem(MediaItem.fromUri(movedTo != null ? movedTo : on.streamUrl()));
        player.prepare();
        player.setPlayWhenReady(true);
        handler.removeCallbacks(slow);
        handler.postDelayed(slow, SLOW_MS);
    }

    @NonNull
    private ExoPlayer newPlayer() {
        DefaultHttpDataSource.Factory http = new DefaultHttpDataSource.Factory()
                .setUserAgent(Consts.USER_AGENT)
                .setConnectTimeoutMs(SiteHttp.TIMEOUT_MS)
                .setReadTimeoutMs(SiteHttp.TIMEOUT_MS);
        //the books' renderers for their sink: the balance, the bass, the night sound and the boost
        ExoPlayer made = new ExoPlayer.Builder(this, new EndAwareRenderersFactory(this))
                .setMediaSourceFactory(new DefaultMediaSourceFactory(http)
                        .setLoadErrorHandlingPolicy(new PatientLoadErrorPolicy(this::isOnAnyThread)))
                .setAudioAttributes(new AudioAttributes.Builder()
                        .setUsage(C.USAGE_MEDIA)
                        .setContentType(C.AUDIO_CONTENT_TYPE_MUSIC)
                        .build(), true)
                .setHandleAudioBecomingNoisy(true)
                .setWakeMode(C.WAKE_MODE_NETWORK)
                .build();
        made.addListener(listener);
        return made;
    }

    private volatile boolean wanted;

    private boolean isOnAnyThread() {
        return wanted;
    }

    private final Player.Listener listener = new Player.Listener() {
        @Override
        public void onAudioSessionIdChanged(int audioSessionId) {
            if (effects != null) {
                effects.attach();
            }
        }

        @Override
        public void onIsPlayingChanged(boolean isPlaying) {
            if (isPlaying && isOn()) {
                handler.removeCallbacks(slow);
                retries = 0;
                message = 0;
                status = RadioState.Status.PLAYING;
                publish();
            }
        }

        @Override
        public void onPlaybackStateChanged(int playbackState) {
            if (!isOn()) {
                return;
            }
            if (playbackState == Player.STATE_ENDED) {
                retryOrFail(R.string.radio_silent); // the server closed the stream
            } else if (playbackState == Player.STATE_BUFFERING && status == RadioState.Status.PLAYING) {
                status = RadioState.Status.CONNECTING;
                handler.removeCallbacks(slow);
                handler.postDelayed(slow, SLOW_MS);
                publish();
            }
        }

        @Override
        public void onPlayWhenReadyChanged(boolean playWhenReady, int reason) {
            if (playWhenReady || !isOn()) {
                return;
            }
            if (reason == Player.PLAY_WHEN_READY_CHANGE_REASON_AUDIO_FOCUS_LOSS) {
                close(); // a book or another app plays now
            } else if (reason == Player.PLAY_WHEN_READY_CHANGE_REASON_AUDIO_BECOMING_NOISY) {
                pause();
            }
        }

        @Override
        public void onPlaybackSuppressionReasonChanged(int reason) {
            long now = SystemClock.elapsedRealtime();
            if (reason != Player.PLAYBACK_SUPPRESSION_REASON_NONE) {
                suppressedAt = now;
            } else if (suppressedAt != 0) {
                boolean stale = now - suppressedAt > STALE_MS;
                suppressedAt = 0;
                if (stale && isOn()) {
                    handler.post(reconnect);
                }
            }
        }

        @Override
        public void onMetadata(@NonNull Metadata metadata) {
            for (int i = 0; i < metadata.length(); i++) {
                if (metadata.get(i) instanceof IcyInfo) {
                    programme = RadioProgramme.parse(((IcyInfo) metadata.get(i)).title);
                    publish();
                }
            }
        }

        @Override
        public void onPlayerError(@NonNull PlaybackException error) {
            Log.w(TAG, "the stream failed: " + error.getErrorCodeName(), error);
            if (!isOn()) {
                return;
            }
            if (error.errorCode == PlaybackException.ERROR_CODE_IO_CLEARTEXT_NOT_PERMITTED) {
                fail(R.string.radio_moved);
                return;
            }
            askAddress();
            retryOrFail(R.string.radio_silent);
        }
    };

    private void retryOrFail(@StringRes int text) {
        if (++retries > MAX_RETRIES) {
            fail(text);
            return;
        }
        status = RadioState.Status.CONNECTING;
        publish();
        handler.removeCallbacks(reconnect);
        handler.postDelayed(reconnect, RETRY_MS);
    }

    private void fail(@StringRes int text) {
        rest(RadioState.Status.FAILED, text);
    }

    private void onSlow() {
        if (status == RadioState.Status.CONNECTING) {
            message = R.string.radio_slow;
            publish();
            askAddress();
        }
    }

    /** Once per start: the stream does not answer, so the site is asked whether it moved. */
    private void askAddress() {
        RadioStation asked = station;
        if (addressAsked || asked == null) {
            return;
        }
        addressAsked = true;
        Thread thread = new Thread(() -> {
            String address;
            try {
                address = RadioStation.addressIn(SiteHttp.body(SiteHttp.connect(asked.playlistUrl())
                        .ignoreContentType(true)));
            } catch (IOException | RuntimeException e) {
                Log.w(TAG, "cannot read the stream's address", e);
                return;
            }
            handler.post(() -> {
                if (address != null && !address.equals(asked.streamUrl()) && station == asked && isOn()) {
                    movedTo = address;
                    connect();
                }
            });
        }, "radio-address");
        thread.setDaemon(true);
        thread.start();
    }

    private void resume() {
        if (station != null && !isOn()) {
            start(station);
        }
    }

    private void pause() {
        if (isOn()) {
            rest(RadioState.Status.PAUSED, 0);
        }
    }

    /** Silent, with the notification left for Play. */
    private void rest(@NonNull RadioState.Status how, @StringRes int text) {
        status = how;
        message = text;
        programme = null;
        handler.removeCallbacks(slow);
        handler.removeCallbacks(reconnect);
        if (player != null) {
            player.setPlayWhenReady(false);
            player.stop();
        }
        touched();
        publish();
        ServiceCompat.stopForeground(this, ServiceCompat.STOP_FOREGROUND_DETACH);
        foreground = false;
        getSystemService(NotificationManager.class).notify(NOTIFICATION_ID, notification());
        handler.removeCallbacks(close);
        handler.postDelayed(close, PAUSED_MS);
    }

    private void close() {
        status = RadioState.Status.OFF;
        wanted = false;
        stopSelf();
    }

    // ---- the sleep timer and the stop when nobody touches it --------------------------------------------------------

    /** The listener did something: the volume is back, the stop is counted from now. */
    private void touched() {
        handler.removeCallbacks(fade);
        if (player != null) {
            player.setVolume(1f);
        }
        if (!isOn()) {
            return;
        }
        long untouched = ForceStop.limitMs(PreferenceManager.getDefaultSharedPreferences(this));
        long asleep = sleepAt == 0 ? 0 : Math.max(1, sleepAt - System.currentTimeMillis());
        long stop = untouched == 0 ? asleep : asleep == 0 ? untouched : Math.min(untouched, asleep);
        if (stop > 0) {
            fadeLeft = FADE_STEPS;
            handler.postDelayed(fade, Math.max(0, stop - FADE_STEPS * FADE_STEP_MS));
        }
    }

    private void fadeStep() {
        if (--fadeLeft <= 0) {
            close();
            return;
        }
        if (player != null) {
            player.setVolume((float) fadeLeft / FADE_STEPS);
        }
        handler.postDelayed(fade, FADE_STEP_MS);
    }

    // ---- what is shown --------------------------------------------------------------------------------------------

    private void publish() {
        wanted = isOn();
        STATE.setValue(new RadioState(status, station, programme, message, sleepAt));
        String name = station == null ? "" : getString(station.title);
        session.setMetadata(new MediaMetadataCompat.Builder()
                .putString(MediaMetadataCompat.METADATA_KEY_TITLE, programme == null ? name : programme.name)
                .putString(MediaMetadataCompat.METADATA_KEY_ARTIST, name)
                .putLong(MediaMetadataCompat.METADATA_KEY_DURATION, -1) // live: no seek bar
                .build());
        int state = status == RadioState.Status.PLAYING ? PlaybackStateCompat.STATE_PLAYING
                : status == RadioState.Status.CONNECTING ? PlaybackStateCompat.STATE_BUFFERING
                : PlaybackStateCompat.STATE_PAUSED;
        session.setPlaybackState(new PlaybackStateCompat.Builder()
                .setActions(PlaybackStateCompat.ACTION_PLAY | PlaybackStateCompat.ACTION_PAUSE
                        | PlaybackStateCompat.ACTION_PLAY_PAUSE | PlaybackStateCompat.ACTION_STOP)
                .addCustomAction(ACTION_CLOSE, getString(R.string.stop), R.drawable.ic_notification_close)
                .setState(state, PlaybackStateCompat.PLAYBACK_POSITION_UNKNOWN, 1f)
                .build());
        if (foreground) {
            getSystemService(NotificationManager.class).notify(NOTIFICATION_ID, notification());
        }
    }

    private boolean enterForeground() {
        try {
            ServiceCompat.startForeground(this, NOTIFICATION_ID, notification(),
                    Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q
                            ? ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PLAYBACK : 0);
            foreground = true;
            return true;
        } catch (IllegalStateException e) {
            Log.e(TAG, "startForeground refused", e);
            return false;
        }
    }

    @NonNull
    private Notification notification() {
        boolean on = isOn();
        String name = station == null ? getString(R.string.menu_radio) : getString(station.title);
        String text = message != 0 ? getString(message)
                : status == RadioState.Status.CONNECTING ? getString(R.string.radio_connecting)
                : name;
        Intent toggle = command(this, on ? ACTION_PAUSE : ACTION_PLAY)
                .putExtra(EXTRA_STATION, station == null ? null : station.name());
        int flags = PendingIntent.FLAG_IMMUTABLE | PendingIntent.FLAG_UPDATE_CURRENT;
        PendingIntent toggleIntent = on || Build.VERSION.SDK_INT < Build.VERSION_CODES.O
                ? PendingIntent.getService(this, on ? 1 : 0, toggle, flags)
                : PendingIntent.getForegroundService(this, 0, toggle, flags);
        PendingIntent closeIntent = PendingIntent.getService(this, 2, command(this, ACTION_CLOSE), flags);
        return new NotificationCompat.Builder(this, CHANNEL_ID)
                .setSmallIcon(android.R.drawable.stat_sys_headset)
                .setVisibility(NotificationCompat.VISIBILITY_PUBLIC)
                .setShowWhen(false)
                .setOnlyAlertOnce(true)
                .setSilent(true)
                .setCategory(NotificationCompat.CATEGORY_TRANSPORT)
                .setContentTitle(programme == null ? name : programme.name)
                .setContentText(text)
                .setOngoing(on)
                .setContentIntent(PendingIntent.getActivity(this, 104, MainActivity.radioIntent(this), flags))
                .setDeleteIntent(closeIntent)
                .addAction(on ? R.drawable.ic_notification_pause : R.drawable.ic_notification_play,
                        getString(on ? R.string.pause : R.string.play), toggleIntent)
                .addAction(R.drawable.ic_notification_close, getString(R.string.stop), closeIntent)
                .setStyle(new androidx.media.app.NotificationCompat.MediaStyle()
                        .setShowActionsInCompactView(0, 1)
                        .setMediaSession(session.getSessionToken()))
                .build();
    }
}
