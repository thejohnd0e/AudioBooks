package link.intertop.audiobooks.util;

import android.content.Context;
import android.database.sqlite.SQLiteFullException;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import android.util.Log;
import android.widget.Toast;
import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import link.intertop.audiobooks.R;

/**
 * A full storage: a write to the database or a file that failed for want of space. On a worker it is no reason to
 * close the app (App's last handlers let it pass and say so); the main thread's writes are off it or catch it.
 */
public final class StorageFull {

    private static final String TAG = "StorageFull";

    /** Between two notices: a full storage fails every write, one after another. */
    private static final long NOTICE_GAP_MS = 30_000;

    private static long lastNotice = -NOTICE_GAP_MS;

    private StorageFull() {
    }

    /** Whether {@code error}, or one of its causes, is a write that found no space. */
    public static boolean is(@Nullable Throwable error) {
        for (Throwable t = error; t != null; t = t.getCause() == t ? null : t.getCause()) {
            if (t instanceof SQLiteFullException) {
                return true;
            }
            String message = t.getMessage();
            if (t instanceof java.io.IOException && message != null && message.contains("ENOSPC")) {
                return true;
            }
            if (t instanceof android.system.ErrnoException
                    && ((android.system.ErrnoException) t).errno == android.system.OsConstants.ENOSPC) {
                return true;
            }
        }
        return false;
    }

    /** Logs the write that failed and tells the user, at most once in {@link #NOTICE_GAP_MS}. */
    public static void tell(@NonNull Context context, @NonNull Throwable error) {
        Log.w(TAG, "a write found no space", error);
        final Context app = context.getApplicationContext();
        new Handler(Looper.getMainLooper()).post(() -> {
            long now = SystemClock.elapsedRealtime();
            if (now - lastNotice < NOTICE_GAP_MS) {
                return;
            }
            lastNotice = now;
            Toast.makeText(app, R.string.storage_full, Toast.LENGTH_LONG).show();
        });
    }
}
