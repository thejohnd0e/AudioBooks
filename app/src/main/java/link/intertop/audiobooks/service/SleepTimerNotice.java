package link.intertop.audiobooks.service;

import android.Manifest;
import android.annotation.SuppressLint;
import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.os.Build;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import android.text.format.DateFormat;
import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.core.app.NotificationCompat;
import androidx.core.app.NotificationManagerCompat;
import androidx.core.content.ContextCompat;
import link.intertop.audiobooks.R;
import link.intertop.audiobooks.activity.SleepTimerActivity;
import link.intertop.audiobooks.presenter.SleepTimerPresenter;
import link.intertop.audiobooks.util.SleepTimerText;
import link.intertop.audiobooks.util.Tv;
import java.util.Date;

/**
 * The silent notification of a running sleep timer. Android counts the time down itself (a chronometer), so it is
 * posted again only when the end moves: more time, a pause, and in end-of-chapter mode a seek or another speed.
 */
final class SleepTimerNotice {

    private static final int NOTIFICATION_ID = 105;
    private static final String CHANNEL_ID = "sleep_timer";
    /** A tick comes late by a little: only an end moved by more than this is another end. */
    static final long DRIFT_MS = 2_000;
    /** Should the process die, the system removes the notification this long after its end. */
    private static final long LINGER_MS = 5_000;

    /** Android drops updates beyond five a second, the player's own included, without a word: the last is sent twice. */
    private static final long REPEAT_MS = 1_500;

    private final Context context;
    private final Handler handler = new Handler(Looper.getMainLooper());
    private Notification last;
    private final Runnable repeat = this::send;
    private boolean shown;
    private boolean shownPaused;
    private int shownMode;
    /** The end on the elapsed clock; for a paused timer the time left. */
    private long shownEnd;

    SleepTimerNotice(@NonNull Context context) {
        this.context = context;
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O && !Tv.is(context)) {
            NotificationChannel channel = new NotificationChannel(CHANNEL_ID, context.getString(R.string.sleep_timer),
                    NotificationManager.IMPORTANCE_LOW);
            channel.setShowBadge(false);
            NotificationManagerCompat.from(context).createNotificationChannel(channel);
        }
        cancel(); // one a killed process left
    }

    static boolean moved(long shownEnd, long end) {
        return Math.abs(end - shownEnd) > DRIFT_MS;
    }

    /** The timer's state, on every tick: posts only what the notification does not show yet. */
    void update(long remainingMs, boolean paused, int mode) {
        if (Tv.is(context) || Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU
                && ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS)
                != PackageManager.PERMISSION_GRANTED) {
            return;
        }
        if (remainingMs <= 0) {
            return; // the end, or a chapter whose length is not known yet
        }
        long end = paused ? remainingMs : SystemClock.elapsedRealtime() + remainingMs;
        if (shown && shownPaused == paused && shownMode == mode && !moved(shownEnd, end)) {
            return;
        }
        shown = true;
        shownPaused = paused;
        shownMode = mode;
        shownEnd = end;
        last = build(remainingMs, paused, mode).build();
        handler.removeCallbacks(repeat);
        send();
        handler.postDelayed(repeat, REPEAT_MS);
    }

    @SuppressLint("MissingPermission") // update() has checked it
    private void send() {
        NotificationManagerCompat.from(context).notify(NOTIFICATION_ID, last);
    }

    void cancel() {
        shown = false;
        handler.removeCallbacks(repeat);
        NotificationManagerCompat.from(context).cancel(NOTIFICATION_ID);
    }

    @NonNull
    private NotificationCompat.Builder build(long remainingMs, boolean paused, int mode) {
        long endsAt = System.currentTimeMillis() + remainingMs;
        String text = paused ? context.getString(R.string.sleep_timer_notice_paused,
                SleepTimerText.shortLeft(context, remainingMs))
                : mode == SleepTimerPresenter.MODE_END_OF_CHAPTER
                        ? context.getString(R.string.sleep_timer_notice_chapter)
                        : context.getString(R.string.sleep_timer_stops_at,
                                DateFormat.getTimeFormat(context).format(new Date(endsAt)));
        NotificationCompat.Builder builder = new NotificationCompat.Builder(context, CHANNEL_ID)
                .setSmallIcon(R.drawable.ic_notification_timer_on)
                .setContentTitle(context.getString(R.string.sleep_timer))
                .setContentText(text)
                .setVisibility(NotificationCompat.VISIBILITY_PUBLIC)
                .setPriority(NotificationCompat.PRIORITY_LOW)
                .setOnlyAlertOnce(true)
                .setSilent(true)
                .setOngoing(!paused)
                .setContentIntent(PendingIntent.getActivity(context, NOTIFICATION_ID,
                        new Intent(context, SleepTimerActivity.class), PendingIntent.FLAG_IMMUTABLE));
        if (paused) {
            builder.setShowWhen(false);
        } else {
            builder.setShowWhen(true).setWhen(endsAt).setUsesChronometer(true).setChronometerCountDown(true)
                    .setTimeoutAfter(remainingMs + LINGER_MS);
        }
        if (mode != SleepTimerPresenter.MODE_END_OF_CHAPTER) {
            builder.addAction(0, context.getString(R.string.sleep_timer_extend),
                    action(MediaPlayerService.ACTION_TIMER_EXTEND, 8));
        }
        return builder.addAction(0, context.getString(R.string.sleep_timer_notice_off),
                action(MediaPlayerService.ACTION_TIMER_OFF, 9));
    }

    @Nullable
    private PendingIntent action(@NonNull String action, int requestCode) {
        return PendingIntent.getService(context, requestCode,
                new Intent(context, MediaPlayerService.class).setAction(action), PendingIntent.FLAG_IMMUTABLE);
    }
}
