package link.intertop.audiobooks.util;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;

/**
 * A chapter's name for the line under the book's: many sites write the author and the book into the name of every
 * chapter («Владимир Сорокин. «Метель». Часть 1»), and under «Метель» only «Часть 1» is news. Only what the name
 * begins with is cut, and only where it plainly ends: «Метель началась» of «Метель» is a name of its own.
 */
public final class ChapterLine {

    /** The words a chapter's own name begins with, though nothing but a space parts them from the book's. */
    private static final Set<String> MARKERS = new HashSet<>(Arrays.asList("часть", "ч", "глава", "гл", "книга", "кн",
            "том", "раздел", "пролог", "эпилог", "предисловие", "послесловие", "введение", "вступление", "трек",
            "part", "chapter", "track", "disc", "cd"));
    private static final String OPENING = "«„“\"'([{№#";

    private ChapterLine() {
    }

    /** {@code chapter} without the author and the title it begins with; empty when there is nothing else in it. */
    @NonNull
    public static String of(@Nullable String chapter, @Nullable String title, @Nullable String author) {
        String name = chapter == null ? "" : chapter.trim();
        List<int[]> words = words(name);
        List<String> book = texts(title);
        List<String> people = texts(author);
        int first = 0;
        // «01. Сорокин - Метель - Часть 1»: the number of the file, kept when there is no other name
        if (words.size() > 1 && isNumber(word(name, words.get(0)))
                && (book.isEmpty() || !word(name, words.get(0)).equals(book.get(0)))) {
            first = 1;
        }
        int cut = first;
        boolean titled = false;
        for (int i = first; i < words.size(); ) {
            if (!titled && begins(name, words, i, book)) {
                i += book.size();
                titled = true;
            } else if (isPerson(word(name, words.get(i)), people)) {
                i++;
            } else {
                break;
            }
            if (ends(name, words, i)) {
                cut = i;
            }
        }
        if (cut == first) {
            return name;
        }
        if (cut == words.size()) {
            return first == 0 ? "" : word(name, words.get(0));
        }
        int from = words.get(cut)[0];
        while (from > 0 && OPENING.indexOf(name.charAt(from - 1)) >= 0) {
            from--;
        }
        return name.substring(from).trim();
    }

    /** Whether the name's beginning may end before the word {@code next}: at a sign, a number or a chapter's word. */
    private static boolean ends(String name, List<int[]> words, int next) {
        if (next >= words.size()) {
            return true;
        }
        for (int i = words.get(next - 1)[1]; i < words.get(next)[0]; i++) {
            char c = name.charAt(i);
            if (!Character.isWhitespace(c) && OPENING.indexOf(c) < 0) {
                return true;
            }
        }
        String word = word(name, words.get(next));
        return Character.isDigit(word.charAt(0)) || MARKERS.contains(word);
    }

    private static boolean begins(String name, List<int[]> words, int at, List<String> book) {
        if (book.isEmpty() || at + book.size() > words.size()) {
            return false;
        }
        for (int i = 0; i < book.size(); i++) {
            if (!word(name, words.get(at + i)).equals(book.get(i))) {
                return false;
            }
        }
        return true;
    }

    /** A word of the author's name, or its first letter: «Сорокин В.». */
    private static boolean isPerson(String word, List<String> people) {
        for (String part : people) {
            if (part.equals(word) || word.length() == 1 && Character.isLetter(word.charAt(0)) && part.startsWith(word)) {
                return true;
            }
        }
        return false;
    }

    private static boolean isNumber(String word) {
        for (int i = 0; i < word.length(); i++) {
            if (!Character.isDigit(word.charAt(i))) {
                return false;
            }
        }
        return !word.isEmpty();
    }

    private static List<String> texts(@Nullable String s) {
        List<String> texts = new ArrayList<>();
        if (s != null) {
            for (int[] place : words(s)) {
                texts.add(word(s, place));
            }
        }
        return texts;
    }

    /** Where the words of {@code s} begin and end. */
    private static List<int[]> words(String s) {
        List<int[]> words = new ArrayList<>();
        for (int i = 0; i < s.length(); ) {
            if (!Character.isLetterOrDigit(s.charAt(i))) {
                i++;
                continue;
            }
            int from = i;
            while (i < s.length() && Character.isLetterOrDigit(s.charAt(i))) {
                i++;
            }
            words.add(new int[] {from, i});
        }
        return words;
    }

    private static String word(String s, int[] place) {
        return s.substring(place[0], place[1]).toLowerCase(Locale.ROOT).replace('ё', 'е').replace('э', 'е');
    }
}
