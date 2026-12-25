package link.intertop.audiobooks.util;

import java.util.concurrent.Future;
import androidx.media3.datasource.DataSource;
import androidx.annotation.VisibleForTesting;
import android.net.ConnectivityManager;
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
import link.intertop.audiobooks.model.AudioListDBModel;
import link.intertop.audiobooks.pojo.AudioPOJO;
import link.intertop.audiobooks.room.BooksAudioEntity;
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
            int before = known(seconds), clipped = 0, failed = 0, measured = 0, fetched = 0;
            List<Integer> online = new ArrayList<>(); // positions in playlist of chapters only online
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
                if (held == null) {
                    online.add(k);
                    continue;
                }
                int length = probe(context, held);
                if (length > 0) {
                    seconds[i] = length;
                    model.learnTime(bookUrl, i, chapter.getName(), length);
                    measured++;
                } else {
                    failed++;
                }
            }
            // the rest from the site itself: a file's first bytes tell its length, read once and stored
            if (!online.isEmpty() && hasNetwork(context)) {
                List<DownloadUtil.Playback> remote = new ArrayList<>(online.size());
                for (int k : online) {
                    remote.add(remotePlayback(context, bookUrl, playlist, k));
                }
                int[] found = probeAll(context, remote);
                for (int j = 0; j < found.length; j++) {
                    int k = online.get(j);
                    int i = ordinals == null ? k : ordinals[k];
                    if (found[j] > 0) {
                        seconds[i] = found[j];
                        model.learnTime(bookUrl, i, playlist.get(k).getName(), found[j]);
                        fetched++;
                    }
                }
            }
            // why a book's time line shows «гл. N из M»: which lengths are still unknown, and why
            Log.i(TAG, "lengths of " + seconds.length + " (listed " + playlist.size() + ", rows " + rows.size()
                    + "): known " + before + ", measured " + measured + ", online " + online.size() + " (read " + fetched + "), unreadable "
                    + failed + ", clipped " + clipped + "; unknown " + (seconds.length - known(seconds)));
            return seconds;
        } finally {
            model.closeDB();
        }
    }

    /** Chapters read from the network at once: a book's 30 chapters in a few rounds, not one long queue. */
    private static final int PARALLEL = 4;

    @Nullable
    private static DataSource.Factory upstreamForTest;

    /** Tests: the network the lengths of online chapters are read from (null: the site's, as the player). */
    @VisibleForTesting
    public static void setUpstreamForTest(@Nullable DataSource.Factory upstream) {
        upstreamForTest = upstream;
    }

    private static DownloadUtil.Playback remotePlayback(Context context, String bookUrl, List<AudioPOJO> playlist,
            int k) {
        DownloadUtil.Playback playback = DownloadUtil.playbackFor(context, bookUrl, playlist, k);
        return upstreamForTest == null ? playback
                : new DownloadUtil.Playback(playback.mediaItem, upstreamForTest, playback.ownCopy);
    }

    private static boolean hasNetwork(Context context) {
        ConnectivityManager network = context.getSystemService(ConnectivityManager.class);
        return network != null && network.getActiveNetwork() != null;
    }

    /** The whole seconds of each of {@code playbacks} (0 where unreadable), {@link #PARALLEL} at a time. */
    @OptIn(markerClass = UnstableApi.class)
    @WorkerThread
    static int[] probeAll(@NonNull Context context, @NonNull List<DownloadUtil.Playback> playbacks) {
        int[] seconds = new int[playbacks.size()];
        for (int from = 0; from < playbacks.size(); from += PARALLEL) {
            int to = Math.min(playbacks.size(), from + PARALLEL);
            List<MetadataRetriever> retrievers = new ArrayList<>();
            List<Future<Long>> durations = new ArrayList<>();
            try {
                for (int j = from; j < to; j++) {
                    MetadataRetriever retriever = retriever(context, playbacks.get(j));
                    retrievers.add(retriever);
                    durations.add(retriever.retrieveDurationUs());
                }
                for (int j = from; j < to; j++) {
                    seconds[j] = wholeSeconds(durations.get(j - from));
                }
            } catch (RuntimeException e) {
                Log.w(TAG, "cannot read chapters' lengths", e);
            } finally {
                for (MetadataRetriever retriever : retrievers) {
                    retriever.close();
                }
            }
        }
        return seconds;
    }

    @OptIn(markerClass = UnstableApi.class)
    private static MetadataRetriever retriever(Context context, DownloadUtil.Playback playback) {
        DefaultMediaSourceFactory sources = new DefaultMediaSourceFactory(playback.dataSourceFactory,
                new DefaultExtractorsFactory().setConstantBitrateSeekingEnabled(true)); // as the player reads it
        return new MetadataRetriever.Builder(context, playback.mediaItem.build()).setMediaSourceFactory(sources)
                .build();
    }

    /** A retrieved duration in whole seconds, or 0 when it cannot be had in time. */
    @OptIn(markerClass = UnstableApi.class)
    private static int wholeSeconds(Future<Long> duration) {
        try {
            long us = duration.get(PROBE_SECONDS, TimeUnit.SECONDS);
            return us == C.TIME_UNSET || us <= 0 ? 0 : (int) (us / C.MICROS_PER_SECOND);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            return 0;
        } catch (Exception e) {
            Log.w(TAG, "cannot read a chapter's length: " + e);
            return 0;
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
    @WorkerThread
    static int probe(@NonNull Context context, @NonNull DownloadUtil.Playback held) {
        return probeAll(context, java.util.Collections.singletonList(held))[0];
    }
}
