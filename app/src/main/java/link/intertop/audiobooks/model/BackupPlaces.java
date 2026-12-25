package link.intertop.audiobooks.model;

import android.content.Context;
import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import link.intertop.audiobooks.pojo.BackupPOJO;
import link.intertop.audiobooks.pojo.StorageUtil;
import link.intertop.audiobooks.pojo.TimeStartPOJO;
import link.intertop.audiobooks.room.BooksAudioEntity;
import link.intertop.audiobooks.service.Checkpoint;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * The places of a restored backup, put where the player resumes from. The book lists' own rows, which every backup has,
 * are not enough: the player reads only its checkpoints, and would start each restored book anew and write that start
 * over the restored row.
 */
public final class BackupPlaces {

    /** A book's chapter titles in the order the player numbers them; empty when none are stored. */
    interface Chapters {
        @NonNull
        List<String> of(String bookUrl);
    }

    private BackupPlaces() {
    }

    /** Call when the backup's chapters are in the database already. */
    public static void restore(@NonNull Context context, @NonNull BackupPOJO backup) {
        AudioListDBModel chapters = new AudioListDBModel(context);
        new StorageUtil(context).moveCheckpoints(places(backup.getPlaces(), backup.getAudio(), url -> {
            List<String> names = new ArrayList<>();
            for (BooksAudioEntity row : chapters.getRows(url)) {
                names.add(row.nameAudio);
            }
            return names;
        }));
    }

    /**
     * The {@code exact} places; for a book with none the chapter its row in {@code rows} names, at the row's seconds. A
     * book whose chapter is not among its stored ones has no place to give.
     */
    @NonNull
    static List<Checkpoint> places(@Nullable Map<String, String> exact, @Nullable List<TimeStartPOJO> rows,
            @NonNull Chapters chapters) {
        Map<String, Checkpoint> places = new LinkedHashMap<>();
        if (exact != null) {
            for (String stored : exact.values()) {
                Checkpoint place = Checkpoint.parse(stored);
                if (place != null) {
                    places.put(place.bookUrl, place);
                }
            }
        }
        if (rows != null) {
            for (TimeStartPOJO row : rows) {
                int chapter = places.containsKey(row.getUrl()) ? -1 : chapters.of(row.getUrl()).indexOf(row.getName());
                if (chapter >= 0) { // reached at an unknown time: a place another device has kept since is the later
                    places.put(row.getUrl(), new Checkpoint(row.getUrl(), chapter, row.getTime() * 1000L, 0));
                }
            }
        }
        return new ArrayList<>(places.values());
    }
}
