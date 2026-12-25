package link.intertop.audiobooks.model;

import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import androidx.annotation.NonNull;
import androidx.annotation.WorkerThread;
import link.intertop.audiobooks.pojo.AudioListPOJO;
import link.intertop.audiobooks.pojo.StorageUtil;
import link.intertop.audiobooks.pojo.TimeStartPOJO;
import link.intertop.audiobooks.room.AppDatabase;
import link.intertop.audiobooks.service.Checkpoint;
import java.util.List;

/**
 * Versions up to 8.6.18 recorded a book's first chapter as its last one as soon as its page was opened (the player
 * prepared it paused), so «Продолжить слушать» offered books never listened to. The player now records a chapter only
 * once it plays; this takes those false records away, once. The book's place and history stay.
 */
public final class ContinueCleanup {

    private static final String DONE = "continue_cleanup_opened_v2";

    private ContinueCleanup() {
    }

    /**
     * Runs {@link #run} unless it already ran on this device; when it dropped any, the lists that show them
     * («Продолжить», the TV row, the history) are told ({@link BooksDBModel#ACTION_CHANGED}).
     */
    @WorkerThread
    public static void once(@NonNull Context context) {
        SharedPreferences prefs = context.getSharedPreferences(StorageUtil.STORAGE, Context.MODE_PRIVATE);
        if (prefs.getBoolean(DONE, false)) {
            return;
        }
        int dropped = run(context);
        prefs.edit().putBoolean(DONE, true).apply();
        if (dropped > 0) {
            context.sendBroadcast(new Intent(BooksDBModel.ACTION_CHANGED).setPackage(context.getPackageName()));
        }
    }

    /**
     * Drops the recorded chapter of every book standing at the very start of its first chapter (by the player's own
     * place when it has one, {@link ContinueListening#begun}); how many were dropped.
     */
    @WorkerThread
    public static int run(@NonNull Context context) {
        Context app = context.getApplicationContext();
        SharedPreferences places = app.getSharedPreferences(StorageUtil.STORAGE, Context.MODE_PRIVATE);
        AudioDBModel position = new AudioDBModel(app);
        AudioListDBModel chapters = new AudioListDBModel(app);
        int dropped = 0;
        try {
            for (TimeStartPOJO record : position.getAll()) {
                String url = record.getUrl();
                String chapter = record.getName();
                if (url == null || url.isEmpty() || chapter == null || chapter.trim().isEmpty()) {
                    continue;
                }
                List<AudioListPOJO> list = chapters.get(url);
                Checkpoint place = Checkpoint.parse(places.getString(Checkpoint.key(url), null));
                if (place == null && list.isEmpty()) {
                    continue; // neither the player's place nor which chapter is the first is known: left as it is
                }
                boolean begun = place != null
                        ? ContinueListening.begun(list, chapter, record.getTime(), place.chapterIndex, place.positionMs)
                        : ContinueListening.begun(list, chapter, record.getTime(), -1, 0);
                if (!begun) {
                    AppDatabase.getDatabase(app).audioDao().deleteByUrl(url);
                    dropped++;
                }
            }
        } finally {
            position.closeDB();
            chapters.closeDB();
        }
        return dropped;
    }
}
