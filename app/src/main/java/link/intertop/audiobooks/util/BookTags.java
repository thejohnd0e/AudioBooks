package link.intertop.audiobooks.util;

import androidx.annotation.NonNull;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.regex.Pattern;

/** What the tags of a folder's files say of the book: its chapters' names, its author and its reader. */
final class BookTags {
    private static final Pattern READER_MARK = Pattern.compile(
            "^(?:читает|читают|чтец|чтецы|диктор|исполнитель|исполняет|озвучка)(?:\\s*:\\s*|\\s+)",
            Pattern.CASE_INSENSITIVE | Pattern.UNICODE_CASE);

    /** In the files' order, each unique: the book's last chapter and its bookmarks are also kept by name. */
    final List<String> chapters;
    /** Empty when the tags name none. */
    final String author;
    final String reader;

    /** {@code fileNames} without extensions; {@code tags} in the same order, null for a file without them. */
    BookTags(@NonNull List<String> fileNames, @NonNull List<Id3Tag> tags) {
        List<String> titles = new ArrayList<>();
        List<String> artists = new ArrayList<>();
        List<String> albumArtists = new ArrayList<>();
        for (Id3Tag tag : tags) {
            titles.add(tag == null ? "" : clean(tag.title));
            artists.add(tag == null ? "" : clean(tag.artist));
            albumArtists.add(tag == null ? "" : clean(tag.albumArtist));
        }
        chapters = chapters(fileNames, titles);
        String artist = common(artists);
        String second = common(albumArtists);
        if (READER_MARK.matcher(artist).find() && !READER_MARK.matcher(second).find()) {
            String swapped = artist; // the files say themselves which of the two reads
            artist = second;
            second = swapped;
        }
        author = artist;
        String name = READER_MARK.matcher(second).replaceFirst("").trim();
        reader = sameName(name, author) ? "" : name;
    }

    private static List<String> chapters(List<String> fileNames, List<String> titles) {
        Map<String, Integer> counts = new HashMap<>();
        for (String title : titles) {
            counts.merge(title, 1, Integer::sum);
        }
        List<String> names = new ArrayList<>();
        for (int i = 0; i < titles.size(); i++) {
            String title = titles.get(i);
            int count = counts.get(title);
            if (title.isEmpty() || (count > 1 && count == titles.size())) {
                names.add(fileNames.get(i)); // one title for all tells no chapter from another
            } else {
                names.add(count > 1 ? title + " · " + fileNames.get(i) : title);
            }
        }
        return names;
    }

    /** The value of at least half of the files that have one: a collection's stories each have an author of their own. */
    private static String common(List<String> values) {
        Map<String, Integer> counts = new LinkedHashMap<>();
        int filled = 0;
        String best = "";
        for (String value : values) {
            if (!value.isEmpty()) {
                filled++;
                if (counts.merge(value, 1, Integer::sum) > counts.getOrDefault(best, 0)) {
                    best = value;
                }
            }
        }
        return counts.getOrDefault(best, 0) * 2 >= filled ? best : "";
    }

    /** "Грин Грэм" is "Грэм Грин". */
    private static boolean sameName(String a, String b) {
        return Arrays.equals(words(a), words(b));
    }

    private static String[] words(String name) {
        String[] words = name.toLowerCase(Locale.ROOT).replace('ё', 'е').split("[\\s,.]+");
        Arrays.sort(words);
        return words;
    }

    private static String clean(String text) {
        return text == null ? "" : text.replaceAll("[\\s\\p{Cntrl}]+", " ").trim();
    }
}
