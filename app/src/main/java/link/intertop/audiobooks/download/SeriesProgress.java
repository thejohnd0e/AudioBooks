package link.intertop.audiobooks.download;

import androidx.annotation.NonNull;
import java.util.List;

/** How far the download of a whole series is, from the status of each of its books. Pure arithmetic. */
public final class SeriesProgress {

    /** What the series does now, the most telling first: one book downloads while the others wait. */
    private static final int[] BY_IMPORTANCE = {DownloadStatus.DOWNLOADING, DownloadStatus.STALLED,
            DownloadStatus.WAITING_NETWORK, DownloadStatus.PAUSED, DownloadStatus.QUEUED, DownloadStatus.FAILED};

    public final int books;
    public final int booksDone;
    /** 0..100, every book counting the same: the sizes of those not read yet are unknown. */
    public final int percent;
    /** The {@link DownloadStatus} state that tells about the whole; COMPLETE once every book is held, else NONE. */
    public final int state;

    private SeriesProgress(int books, int booksDone, int percent, int state) {
        this.books = books;
        this.booksDone = booksDone;
        this.percent = percent;
        this.state = state;
    }

    /** {@code statuses}: one per book of the series; {@link DownloadStatus#NONE} for a book with no download. */
    @NonNull
    public static SeriesProgress of(@NonNull List<DownloadStatus> statuses) {
        int done = 0;
        int sum = 0;
        for (DownloadStatus s : statuses) {
            if (s.isCompleteBook()) {
                done++;
            }
            sum += percentOf(s);
        }
        int books = statuses.size();
        int state = books > 0 && done == books ? DownloadStatus.COMPLETE : DownloadStatus.NONE;
        for (int candidate : BY_IMPORTANCE) {
            if (state == DownloadStatus.NONE && has(statuses, candidate)) {
                state = candidate;
            }
        }
        return new SeriesProgress(books, done, books == 0 ? 0 : sum / books, state);
    }

    /**
     * 0..100 of the whole book: by its chapters, or by bytes where they share one stream and are held only all at
     * once. Bytes alone would go back: a finished chapter moved to its folder no longer counts among them.
     */
    public static int percentOf(@NonNull DownloadStatus s) {
        if (s.isCompleteBook()) {
            return 100;
        }
        return s.chaptersTotal <= 0 ? 0
                : Math.max(100 * s.chaptersDone, s.percent() * s.chaptersSelected) / s.chaptersTotal;
    }

    private static boolean has(List<DownloadStatus> statuses, int state) {
        for (DownloadStatus s : statuses) {
            if (s.state == state) {
                return true;
            }
        }
        return false;
    }

    /** Downloads under way, paused or waiting: their place is «Загрузки», a new start would only queue them again. */
    public boolean isRunning() {
        return state != DownloadStatus.NONE && state != DownloadStatus.COMPLETE && state != DownloadStatus.FAILED;
    }
}
