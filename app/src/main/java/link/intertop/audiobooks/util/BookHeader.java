package link.intertop.audiobooks.util;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** The description page's header "Автор — Название". Pure. */
public final class BookHeader {

    /** What may stand between an author and the title in a site's title: "Роулинг Джоан - Гарри Поттер". */
    private static final Pattern SEPARATOR = Pattern.compile("[\\s\\-\\u2013\\u2014:.,]+");

    private static final Pattern WORD = Pattern.compile("[^\\s,]+");

    private BookHeader() {
    }

    /** The title without a leading {@code author} and separator, so the header does not name the author twice. */
    @NonNull
    public static String title(@Nullable String author, @Nullable String title) {
        String text = title == null ? "" : title.trim();
        String name = author == null ? "" : author.trim();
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

    /** How much of {@code text} its leading {@code name} takes, its words in any order ("Кинг Стивен"); 0 for none. */
    private static int leading(String name, String text) {
        if (name.isEmpty()) {
            return 0;
        }
        if (text.regionMatches(true, 0, name, 0, name.length())) {
            return name.length();
        }
        List<String> left = new ArrayList<>(Arrays.asList(name.toLowerCase(Locale.ROOT).split("[\\s,]+")));
        Matcher word = WORD.matcher(text);
        int end = 0;
        while (!left.isEmpty()) {
            if (!word.find() || !left.remove(word.group().toLowerCase(Locale.ROOT))) {
                return 0;
            }
            end = word.end();
        }
        return end;
    }
}
