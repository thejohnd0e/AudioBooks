package link.intertop.audiobooks.util;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import java.text.Normalizer;
import java.util.ArrayList;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** The description page's header "Автор — Название". Pure. */
public final class BookHeader {

    /** What may stand between an author and the title in a site's title: "Роулинг Джоан - Гарри Поттер". */
    private static final Pattern SEPARATOR = Pattern.compile("[\\s\\-\\u2013\\u2014:.,]+");

    /** A word of a name, without the full stop after it: an initial's, or the one between the author and the title. */
    private static final Pattern WORD = Pattern.compile("[^\\s,]*[^\\s,.]");

    private BookHeader() {
    }

    /** The title without a leading {@code author} and separator, so the header does not name the author twice. */
    @NonNull
    public static String title(@Nullable String author, @Nullable String title) {
        String text = title == null ? "" : whole(title.trim());
        String name = author == null ? "" : whole(author.trim());
        int named = leading(name, text);
        if (named == 0 || named >= text.length()) {
            return text;
        }
        Matcher separator = SEPARATOR.matcher(text).region(named, text.length());
        if (!separator.lookingAt() || separator.end() == text.length()) {
            return text; //a longer word ("Кинг" in "Кингсли ...") or nothing after it
        }
        return text.substring(separator.end());
    }

    /** Some files are named with "й" of two signs, "и" and a breve: the same to the eye, not to a comparison. */
    private static String whole(String text) {
        return Normalizer.normalize(text, Normalizer.Form.NFC);
    }

    /** {@code text} for comparing, letter for letter: small letters, "ё" as "е" (sites and files write either). */
    @NonNull
    public static String fold(@NonNull String text) {
        char[] letters = text.toCharArray();
        for (int i = 0; i < letters.length; i++) {
            char small = Character.toLowerCase(letters[i]);
            letters[i] = small == 'ё' ? 'е' : small;
        }
        return new String(letters);
    }

    /** How much of {@code text} its leading {@code name} takes, its words in any order ("Кинг Стивен"); 0 for none. */
    private static int leading(String name, String text) {
        if (name.isEmpty()) {
            return 0;
        }
        String wanted = fold(name);
        String folded = fold(text); // as long as the text itself
        if (folded.startsWith(wanted)) {
            return wanted.length();
        }
        List<String> left = new ArrayList<>();
        for (Matcher part = WORD.matcher(wanted); part.find(); ) {
            left.add(part.group());
        }
        Matcher word = WORD.matcher(folded);
        int end = 0;
        while (!left.isEmpty()) {
            if (!word.find() || !left.remove(word.group())) {
                return 0;
            }
            end = word.end();
        }
        return end;
    }
}
