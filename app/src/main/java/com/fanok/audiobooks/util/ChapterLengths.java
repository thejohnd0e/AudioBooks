package com.fanok.audiobooks.util;

import android.content.Context;
import android.util.Log;
import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.annotation.OptIn;
import androidx.annotation.WorkerThread;
import androidx.media3.common.C;
import androidx.media3.common.util.UnstableApi;
import androidx.media3.exoplayer.MetadataRetriever;
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory;
import androidx.media3.extractor.DefaultExtractorsFactory;
import com.fanok.audiobooks.model.AudioListDBModel;
import com.fanok.audiobooks.pojo.AudioPOJO;
import com.fanok.audiobooks.room.BooksAudioEntity;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.TimeUnit;

/**
 * Every chapter length a book's time line can know (BookProgress): the site's, else the one the player learned when
 * it played the chapter (its stored row), else, for a chapter held on the device, its file's own length, measured
 * once and stored. Nothing is read from the network.
 */
public final class ChapterLengths {

    private static final String TAG = "ChapterLengths";

    /** A file's length is read from its first bytes: a stuck read gives up rather than hold the page's worker. */
    private static final long PROBE_SECONDS = 15;

    private ChapterLengths() {
    }

    /**
     * The lengths of the book's whole chapter list, in seconds (0 = unknown). {@code playlist} is that list
     * ({@code ordinals} null) or the held subset of it, {@code ordinals} giving each one's index in the stored rows.
     */
    @WorkerThread
    @NonNull
    public static int[] complete(@NonNull Context context, @NonNull String bookUrl,
            @NonNull List<AudioPOJO> playlist, @Nullable int[] ordinals) {
        AudioListDBModel model = new AudioListDBModel(context);
        try {
            List<BooksAudioEntity> rows = model.getRows(bookUrl);
            int[] rowTimes = new int[rows.size()];
            for (int i = 0; i < rowTimes.length; i++) {
                rowTimes[i] = rows.get(i).time;
            }
            int[] seconds;
            if (ordinals == null) {
                List<String> urls = new ArrayList<>(playlist.size());
                for (AudioPOJO audio : playlist) {
                    urls.add(audio.getUrl());
                }
                seconds = merged(secondsOf(playlist), rowTimes, DownloadUtil.alignRows(rows, urls));
            } else {
                seconds = rowTimes.clone();
            }
            int before = known(seconds), clipped = 0, notHeld = 0, failed = 0, measured = 0;
            for (int k = 0; k < playlist.size(); k++) {
                int i = ordinals == null ? k : ordinals[k];
                AudioPOJO chapter = playlist.get(k);
                // a clipped chapter is a part of a longer stream: its file's length is not the chapter's
                if (i < 0 || i >= seconds.length || seconds[i] > 0) {
                    continue;
                }
                if (chapter.getTimeStart() > 0 || chapter.getTimeFinish() >= 0) {
                    clipped++;
                    continue;
                }
                DownloadUtil.Playback held = DownloadUtil.heldPlaybackFor(context, bookUrl, playlist, k);
                int length = held == null ? 0 : probe(context, held);
                if (length > 0) {
                    seconds[i] = length;
                    model.learnTime(bookUrl, i, chapter.getName(), length);
                    measured++;
                } else if (held == null) {
                    notHeld++;
                } else {
                    failed++;
                }
            }
            // why a book's time line shows «гл. N из M»: which lengths are still unknown, and why
            Log.i(TAG, "lengths of " + seconds.length + " (listed " + playlist.size() + ", rows " + rows.size()
                    + "): known " + before + ", measured " + measured + ", not held " + notHeld + ", unreadable "
                    + failed + ", clipped " + clipped + "; unknown " + (seconds.length - known(seconds)));
            return seconds;
        } finally {
            model.closeDB();
        }
    }

    private static int known(int[] seconds) {
        int n = 0;
        for (int s : seconds) {
            if (s > 0) {
                n++;
            }
        }
        return n;
    }

    /**
     * The site's lengths with its gaps filled from the stored rows: {@code rowOf[i]} is chapter i's row in
     * {@code rowTimes}, or -1.
     */
    @NonNull
    static int[] merged(@NonNull int[] site, @NonNull int[] rowTimes, @NonNull int[] rowOf) {
        int[] seconds = site.clone();
        for (int i = 0; i < seconds.length && i < rowOf.length; i++) {
            if (seconds[i] <= 0 && rowOf[i] >= 0 && rowOf[i] < rowTimes.length && rowTimes[rowOf[i]] > 0) {
                seconds[i] = rowTimes[rowOf[i]];
            }
        }
        return seconds;
    }

    @NonNull
    static int[] secondsOf(@NonNull List<AudioPOJO> chapters) {
        int[] seconds = new int[chapters.size()];
        for (int i = 0; i < seconds.length; i++) {
            seconds[i] = chapters.get(i).getTime();
        }
        return seconds;
    }

    /** The whole seconds of a held chapter's media, or 0 when they cannot be read. */
    @OptIn(markerClass = UnstableApi.class)
    @WorkerThread
    static int probe(@NonNull Context context, @NonNull DownloadUtil.Playback held) {
        DefaultMediaSourceFactory sources = new DefaultMediaSourceFactory(held.dataSourceFactory,
                new DefaultExtractorsFactory().setConstantBitrateSeekingEnabled(true)); // as the player reads it
        try (MetadataRetriever retriever = new MetadataRetriever.Builder(context, held.mediaItem.build())
                .setMediaSourceFactory(sources).build()) {
            long us = retriever.retrieveDurationUs().get(PROBE_SECONDS, TimeUnit.SECONDS);
            return us == C.TIME_UNSET || us <= 0 ? 0 : (int) (us / C.MICROS_PER_SECOND);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            return 0;
        } catch (Exception e) {
            Log.w(TAG, "cannot read a held chapter's length", e);
            return 0;
        }
    }
}
