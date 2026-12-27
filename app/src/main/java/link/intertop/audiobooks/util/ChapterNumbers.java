package link.intertop.audiobooks.util;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** Whether a chapter list says the chapters' numbers beside their names: not where the names tell them already. Pure. */
public final class ChapterNumbers {

    private static final Pattern NUMBER = Pattern.compile("\\d{1,6}");

    private ChapterNumbers() {
    }

    /** False for a list of one chapter, and when most names hold the chapter's own number: "Глава 5", "05_Дорога". */
    public static boolean needed(@NonNull List<String> names) {
        int told = 0;
        for (int i = 0; i < names.size(); i++) {
            if (tells(names.get(i), i + 1)) {
                told++;
            }
        }
        return names.size() > 1 && told * 2 < names.size();
    }

    private static boolean tells(@Nullable String name, int number) {
        if (name == null) {
            return false;
        }
        Matcher found = NUMBER.matcher(name);
        while (found.find()) {
            if (Integer.parseInt(found.group()) == number) {
                return true;
            }
        }
        return false;
    }
}
