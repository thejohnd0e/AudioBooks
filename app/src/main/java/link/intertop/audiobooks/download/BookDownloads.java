package link.intertop.audiobooks.download;

import android.content.Context;
import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.annotation.OptIn;
import androidx.media3.common.util.UnstableApi;
import androidx.media3.exoplayer.offline.Download;
import androidx.media3.exoplayer.offline.DownloadIndex;
import java.io.File;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import link.intertop.audiobooks.model.AudioListDBModel;
import link.intertop.audiobooks.pojo.AudioListPOJO;
import link.intertop.audiobooks.room.BooksAudioEntity;
import link.intertop.audiobooks.util.DeletionPlanner;
import link.intertop.audiobooks.util.DownloadStorageHelper;
import link.intertop.audiobooks.util.DownloadUtil;

/** How much of a book lies on the device: the mark on its card, and the site its recording opens from. */
public final class BookDownloads {

    public static final int NONE = 0;
    public static final int PART = 1;
    public static final int WHOLE = 2;

    private BookDownloads() {
    }

    /** Of the saved book {@code url}; reads the database and looks for the files. */
    @OptIn(markerClass = UnstableApi.class)
    public static int of(@NonNull Context ctx, @NonNull AudioListDBModel chapters, @Nullable DownloadIndex index,
            @NonNull String url) {
        if (DeletionPlanner.isImportedBook(url)) {
            return WHOLE;
        }
        List<AudioListPOJO> list = chapters.get(url);
        if (list.isEmpty()) {
            return NONE;
        }
        // A chapter counts as downloaded when its row's app-written copy or imported local file still exists, or when
        // its Media3 download (resolved by chapter identity) is complete.
        Set<String> withCopy = new HashSet<>();
        for (BooksAudioEntity row : chapters.getRows(url)) {
            if (DownloadStorageHelper.localCopyOf(ctx, row) != null) {
                withCopy.add(row.urlAudio);
            }
        }
        Map<String, Download> downloads = Collections.emptyMap();
        if (index != null) {
            List<String> urls = new ArrayList<>();
            for (AudioListPOJO chapter : list) {
                if (chapter != null && chapter.getAudioUrl() != null) {
                    urls.add(chapter.getAudioUrl());
                }
            }
            try {
                downloads = DownloadUtil.downloadsByChapterUrl(ctx, index, url, urls);
            } catch (Exception ignored) {
                // the files alone tell
            }
        }
        int count = 0;
        for (AudioListPOJO chapter : list) {
            if (chapter == null) {
                continue;
            }
            String audio = chapter.getAudioUrl();
            Download d = downloads.get(audio);
            if (withCopy.contains(audio) || audio != null && audio.startsWith("/") && new File(audio).exists()
                    || d != null && d.state == Download.STATE_COMPLETED) {
                count++;
            }
        }
        return count == 0 ? NONE : count >= list.size() ? WHOLE : PART;
    }
}
