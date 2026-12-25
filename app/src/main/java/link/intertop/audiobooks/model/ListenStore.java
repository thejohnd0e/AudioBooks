package link.intertop.audiobooks.model;

import android.content.Context;
import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import link.intertop.audiobooks.room.AppDatabase;
import link.intertop.audiobooks.room.BookBaseEntity;
import link.intertop.audiobooks.room.FinishedBookEntity;
import link.intertop.audiobooks.room.ListenDayEntity;
import java.util.HashMap;
import java.util.Map;

/** The statistics in the database: the listening time per day and the books listened to the end. */
public final class ListenStore {

    private static volatile Runnable finishedListener;

    private ListenStore() {
    }

    /** Called after a book is recorded as finished for the first time (on the caller's background thread). */
    public static void setFinishedListener(@Nullable Runnable listener) {
        finishedListener = listener;
    }

    /** Adds {@code ms} (by local day) to the days stored, in one transaction. */
    public static void add(@NonNull Context context, @NonNull Map<Integer, Long> ms) {
        if (ms.isEmpty()) {
            return;
        }
        AppDatabase db = AppDatabase.getDatabase(context);
        db.runInTransaction(() -> {
            for (Map.Entry<Integer, Long> e : ms.entrySet()) {
                ListenDayEntity row = new ListenDayEntity();
                row.day = e.getKey();
                db.listenDayDao().insertIfAbsent(row);
                db.listenDayDao().add(e.getKey(), e.getValue());
            }
        });
    }

    /** Notes the book as listened to its end; a book finished before keeps its first date. */
    public static void finished(@NonNull Context context, @NonNull String bookUrl, long now) {
        AppDatabase db = AppDatabase.getDatabase(context);
        FinishedBookEntity row = new FinishedBookEntity();
        row.urlBook = bookUrl;
        row.finishedAt = now;
        BookBaseEntity meta = db.historyDao().getByUrl(bookUrl);
        if (meta == null) {
            meta = db.favoriteDao().getByUrl(bookUrl);
        }
        if (meta == null) {
            meta = db.savedDao().getByUrl(bookUrl);
        }
        if (meta != null) {
            row.name = meta.name;
            row.author = meta.author;
            row.artist = meta.artist;
            row.series = meta.series;
            row.time = meta.time;
        }
        if (db.finishedBookDao().insert(row) != -1L) {
            Runnable listener = finishedListener;
            if (listener != null) {
                listener.run();
            }
        }
    }

    /** Every stored day: the local day → milliseconds. */
    @NonNull
    public static Map<Integer, Long> days(@NonNull Context context) {
        Map<Integer, Long> days = new HashMap<>();
        for (ListenDayEntity row : AppDatabase.getDatabase(context).listenDayDao().getAll()) {
            days.put(row.day, row.listenedMs);
        }
        return days;
    }
}
