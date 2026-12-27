package link.intertop.audiobooks.model;

import android.content.Context;
import android.util.Log;
import androidx.annotation.NonNull;
import androidx.annotation.OptIn;
import androidx.media3.common.util.UnstableApi;
import androidx.media3.exoplayer.offline.DownloadIndex;
import java.util.Collection;
import java.util.HashMap;
import java.util.Map;
import java.util.Set;
import link.intertop.audiobooks.download.BookDownloads;
import link.intertop.audiobooks.pojo.StorageUtil;
import link.intertop.audiobooks.service.Checkpoint;
import link.intertop.audiobooks.util.DownloadUtil;

/** What the listener has of a book of one site: the place it was left at and its downloads. Every site keeps its own. */
public final class BookPlace {

    /** Nothing: never listened to, not downloaded. */
    public static final BookPlace NONE = new BookPlace(false, -1, BookDownloads.NONE);

    /** It was started and not finished: opened elsewhere it would start over. */
    public final boolean begun;
    /** How much was listened to ({@link ListeningProgress}); -1 or 0 when unknown. */
    public final int percent;
    /** {@link BookDownloads}. */
    public final int downloads;

    public BookPlace(boolean started, int percent, int downloads) {
        this.begun = (started || percent > 0) && percent < 100;
        this.percent = percent;
        this.downloads = downloads;
    }

    public boolean listened() {
        return percent >= 100;
    }

    public boolean downloaded() {
        return downloads == BookDownloads.WHOLE;
    }

    /** The places in the books {@code urls}, those with none left out; reads the database. */
    @NonNull
    @OptIn(markerClass = UnstableApi.class)
    public static Map<String, BookPlace> of(@NonNull Context context, @NonNull Collection<String> urls) {
        Map<String, BookPlace> out = new HashMap<>();
        BooksDBModel books = new BooksDBModel(context);
        AudioListDBModel chapters = new AudioListDBModel(context);
        AudioDBModel positions = new AudioDBModel(context);
        try {
            DownloadIndex index = DownloadUtil.getDownloadManager().getDownloadIndex();
            Set<String> marked = ListenedMarks.marked(context);
            StorageUtil storage = new StorageUtil(context);
            for (String url : urls) {
                int percent = ListeningProgress.of(chapters, positions, url, marked);
                Checkpoint left = storage.loadCheckpoint(url);
                boolean started = left != null && (left.chapterIndex > 0 || left.positionMs > 0);
                int downloads = books.inSaved(url) ? BookDownloads.of(context, chapters, index, url) : BookDownloads.NONE;
                if (started || percent > 0 || downloads != BookDownloads.NONE) {
                    out.put(url, new BookPlace(started, percent, downloads));
                }
            }
        } catch (Exception e) {
            Log.e("BookPlace", "not read", e); // the sites then stand in their own order
        } finally {
            books.closeDB();
            chapters.closeDB();
            positions.closeDB();
        }
        return out;
    }
}
