package link.intertop.audiobooks.util;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import link.intertop.audiobooks.pojo.AudioPOJO;
import link.intertop.audiobooks.room.BooksAudioEntity;
import link.intertop.audiobooks.service.Checkpoint;

/**
 * The chapters of the user's own book: one for each of its files, or those a file lists inside ({@link Mp4Chapters}).
 * The latter share the file's address, each with its start and end in it, as the chapters of a site's one stream do.
 */
public final class OwnChapters {
    static final class Chapter {
        final String url;
        final String name;
        /** In whole seconds of the file; -1: the whole file, and the end of its last chapter. */
        final int start;
        final int end;
        /** The chapter's length, 0 when unknown. */
        final int seconds;

        Chapter(String url, String name, int start, int end, int seconds) {
            this.url = url;
            this.name = name;
            this.start = start;
            this.end = end;
            this.seconds = seconds;
        }
    }

    private OwnChapters() {
    }

    /**
     * The chapters of the files {@code urls}, each {@code names}-d (by its tag or its own name); {@code inside}: what
     * each lists, null for one that could not be read, whose chapters stay as they are in {@code rows}. Every name is
     * the only one of its kind: the book's last chapter and its bookmarks are also kept by name.
     */
    @NonNull
    static List<Chapter> of(@NonNull List<String> urls, @NonNull List<String> names,
            @NonNull List<Mp4Chapters> inside, @NonNull List<BooksAudioEntity> rows) {
        List<Chapter> chapters = new ArrayList<>();
        List<String> files = new ArrayList<>(); // of each chapter that is a part, the file's name
        for (int i = 0; i < urls.size(); i++) {
            String url = urls.get(i);
            List<BooksAudioEntity> before = new ArrayList<>();
            for (BooksAudioEntity row : rows) {
                if (url.equals(row.urlAudio)) {
                    before.add(row);
                }
            }
            if (inside.get(i) == null && before.size() > 1) {
                for (BooksAudioEntity row : before) {
                    chapters.add(new Chapter(url, row.nameAudio, row.timeStart, row.timeEnd, row.time));
                    files.add(null); // named already
                }
                continue;
            }
            List<Chapter> parts = parts(url, inside.get(i));
            for (Chapter part : parts) {
                chapters.add(part);
                files.add(names.get(i));
            }
            if (parts.isEmpty()) {
                int known = before.size() == 1 && before.get(0).timeStart < 0 ? before.get(0).time : 0;
                chapters.add(new Chapter(url, names.get(i), -1, -1, known));
                files.add(null);
            }
        }
        return unique(chapters, files);
    }

    /** What the file lists, cut at whole seconds as the player cuts; empty when that is no more than the file itself. */
    private static List<Chapter> parts(String url, @Nullable Mp4Chapters inside) {
        List<Integer> starts = new ArrayList<>();
        List<String> titles = new ArrayList<>();
        long length = inside == null ? 0 : inside.durationMs / 1000;
        for (Mp4Chapters.Chapter chapter : inside == null ? new ArrayList<Mp4Chapters.Chapter>() : inside.chapters) {
            int start = (int) Math.min(chapter.startMs / 1000, Integer.MAX_VALUE);
            int last = starts.size() - 1;
            if (length > 0 && start >= length || last >= 0 && start < starts.get(last)) {
                continue; // past the end, or a list that goes back
            }
            if (last >= 0 && start == starts.get(last) || last == 0 && titles.get(0).isEmpty()) {
                // under a second, or a nameless beginning: it belongs to the chapter it leads to
                starts.remove(last);
                titles.remove(last);
            }
            starts.add(start);
            titles.add(chapter.title);
        }
        List<Chapter> parts = new ArrayList<>();
        for (int i = 0; i < starts.size() && starts.size() > 1; i++) {
            int start = i == 0 ? 0 : starts.get(i); // what comes before the first one is heard with it
            int end = i + 1 < starts.size() ? starts.get(i + 1) : -1;
            String title = titles.get(i).isEmpty() ? "Глава " + (i + 1) : titles.get(i);
            parts.add(new Chapter(url, title, start, end, end >= 0 ? end - start : (int) Math.max(0, length - start)));
        }
        return parts;
    }

    /** "Глава 1" of several files is told apart by the file, of one file by a number. */
    private static List<Chapter> unique(List<Chapter> chapters, List<String> files) {
        Map<String, Set<String>> owners = new HashMap<>();
        for (Chapter chapter : chapters) {
            owners.computeIfAbsent(chapter.name, name -> new HashSet<>()).add(chapter.url);
        }
        List<Chapter> named = new ArrayList<>();
        Set<String> used = new HashSet<>();
        for (int i = 0; i < chapters.size(); i++) {
            Chapter chapter = chapters.get(i);
            String name = chapter.name;
            if (files.get(i) != null && owners.get(name).size() > 1) {
                name += " · " + files.get(i);
            }
            String base = name;
            for (int n = 2; !used.add(name); n++) {
                name = base + " (" + n + ")";
            }
            named.add(new Chapter(chapter.url, name, chapter.start, chapter.end, chapter.seconds));
        }
        return named;
    }

    /** Whether {@code rows} are the same parts of the same files, whatever their names. */
    static boolean sameParts(@NonNull List<BooksAudioEntity> rows, @NonNull List<Chapter> chapters) {
        if (rows.size() != chapters.size()) {
            return false;
        }
        for (int i = 0; i < rows.size(); i++) {
            BooksAudioEntity row = rows.get(i);
            Chapter chapter = chapters.get(i);
            if (!chapter.url.equals(row.urlAudio) || chapter.start != row.timeStart || chapter.end != row.timeEnd) {
                return false;
            }
        }
        return true;
    }

    /** Likewise for two lists of the player's. */
    public static boolean sameList(@NonNull List<AudioPOJO> one, @NonNull List<AudioPOJO> other) {
        if (one.size() != other.size()) {
            return false;
        }
        for (int i = 0; i < one.size(); i++) {
            if (one.get(i).getTimeStart() != other.get(i).getTimeStart()
                    || !Objects.equals(one.get(i).getUrl(), other.get(i).getUrl())) {
                return false;
            }
        }
        return true;
    }

    /** Whether a list the player has is of {@code rows}: a file of its own may stand for one of their chapters. */
    public static boolean isListOf(@NonNull List<AudioPOJO> list, @NonNull List<BooksAudioEntity> rows) {
        if (list.size() != rows.size()) {
            return false;
        }
        for (int i = 0; i < list.size(); i++) {
            AudioPOJO chapter = list.get(i);
            BooksAudioEntity row = rows.get(i);
            boolean copy = chapter.getTimeStart() < 0 && !Objects.equals(chapter.getUrl(), row.urlAudio);
            if (!copy && chapter.getTimeStart() != row.timeStart) {
                return false;
            }
        }
        return true;
    }

    /** The files of {@code rows}, each once: a file's chapters are together. */
    @NonNull
    static List<String> files(@NonNull List<BooksAudioEntity> rows) {
        List<String> files = new ArrayList<>();
        for (BooksAudioEntity row : rows) {
            if (files.isEmpty() || !Objects.equals(files.get(files.size() - 1), row.urlAudio)) {
                files.add(row.urlAudio);
            }
        }
        return files;
    }

    /** A place in a chapter list: the chapter's index and the milliseconds in it. */
    public static final class Place {
        public final int index;
        public final long ms;

        Place(int index, long ms) {
            this.index = index;
            this.ms = ms;
        }
    }

    /** Where {@code ms} of the chapter {@code from} is in {@code to}, the same files divided anew; null when nowhere. */
    @Nullable
    static Place move(@NonNull BooksAudioEntity from, long ms, @NonNull List<BooksAudioEntity> to) {
        return find(from.urlAudio, from.timeStart, ms, to);
    }

    /** {@link #move} for a chapter as the player has it: {@code ms} from {@code timeStart} (seconds) of the file. */
    @Nullable
    public static Place find(@Nullable String url, int timeStart, long ms, @NonNull List<BooksAudioEntity> to) {
        long inFile = Math.max(0, timeStart) * 1000L + ms;
        Place place = null;
        for (int i = 0; i < to.size() && url != null; i++) {
            long start = Math.max(0, to.get(i).timeStart) * 1000L;
            if (url.equals(to.get(i).urlAudio) && start <= inFile) {
                place = new Place(i, inFile - start);
            }
        }
        return place;
    }

    /**
     * {@code at} in {@code chapters}: a place past its chapter's end is one in the chapters that follow in the same
     * file. It was kept when the file was still one chapter: by a player that had not yet heard of its chapters, or
     * by another device.
     */
    @NonNull
    public static Checkpoint within(@NonNull Checkpoint at, @NonNull List<AudioPOJO> chapters) {
        int index = at.chapterIndex;
        long ms = at.positionMs;
        while (index + 1 < chapters.size()) {
            AudioPOJO chapter = chapters.get(index);
            long length = (chapter.getTimeFinish() - Math.max(0, chapter.getTimeStart())) * 1000L;
            if (chapter.getTimeFinish() < 0 || ms <= length + 1000 || chapter.getUrl() == null
                    || !chapter.getUrl().equals(chapters.get(index + 1).getUrl())) {
                break;
            }
            index++;
            ms -= length;
        }
        return index == at.chapterIndex ? at : new Checkpoint(at.bookUrl, index, ms, at.at);
    }
}
