package link.intertop.audiobooks.util;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * The folder of a downloaded book as the user writes it: "{автор}/{серия}/{название} ({чтец})", each "/" a folder in a
 * folder. A detail the book does not have leaves no trace: its empty brackets, the dash beside it and a folder it was
 * alone in are gone. Pure rules, no Android.
 */
public final class FolderTemplate {

    public static final String TITLE = "{название}", AUTHOR = "{автор}", READER = "{чтец}", SERIES = "{серия}";

    /** The ready templates of the setting's list. */
    public static final String AUTHOR_READER_TITLE = "{автор} ({чтец}) - {название}";
    public static final String AUTHOR_SERIES_TITLE = "{автор}/{серия}/{название} ({чтец})";

    /** The folders emptied by a deletion are removed this deep ({@link DeletionPlanner#prunableDepth}). */
    public static final int MAX_LEVELS = DeletionPlanner.BOOK_FOLDER_LEVELS;
    public static final int MAX_LENGTH = 120;

    private static final String[] DETAILS = {TITLE, AUTHOR, READER, SERIES};
    /** What stands for the details, in their order, while a folder's name is put in order; then one not known. */
    private static final char FIRST = '\uE000', NONE = '\uE00F';
    /** Left out of a name too long, in this order; the title stays. */
    private static final int[] SPARE = {2, 3, 1};

    private static final String DASH = "[-\u2013\u2014,.;_+|\u2022]";
    private static final Pattern EMPTY_BRACKETS = Pattern.compile(
            "[(\\[«][\\s" + NONE + "\\-\u2013\u2014,.;_+|\u2022]*[)\\]»]");
    private static final Pattern DASH_THEN_NONE = Pattern.compile("\\s*" + DASH + "+\\s*" + NONE);
    private static final Pattern NONE_FIRST = Pattern.compile("(^\\s*|[(\\[«]\\s*)" + NONE + "\\s*" + DASH + "*\\s*");
    private static final Pattern ENDS = Pattern.compile("^(?:\\s|" + DASH + ")+|(?:\\s|" + DASH + ")+$");
    /** "Колесо Времени (11)": some sites name the book's place with its series; the folder is the series'. */
    private static final Pattern PLACE = Pattern.compile("\\s*(?:\\(\\s*[#№]?\\s*\\d+(?:[.,]\\d+)?\\s*\\)|[#№]\\s*\\d+(?:[.,]\\d+)?)\\s*$");

    private FolderTemplate() {
    }

    /** What is wrong with a template. */
    public enum Fault { NO_TITLE, TOO_DEEP }

    /** The fault that keeps {@code template} from being used, or null. */
    @Nullable
    public static Fault fault(@NonNull String template) {
        if (!has(template, TITLE)) {
            return Fault.NO_TITLE; // every book would go to one folder
        }
        return levels(template).size() > MAX_LEVELS ? Fault.TOO_DEEP : null;
    }

    /** Whether the template names the {@code detail} (one of the constants above). */
    public static boolean has(@NonNull String template, @NonNull String detail) {
        return template.toLowerCase(Locale.ROOT).contains(detail);
    }

    /** The template as it is kept: one line, "/" between folders, none first or last. */
    @NonNull
    public static String clean(@NonNull String template) {
        return String.join("/", levels(template));
    }

    /**
     * The book's folder below the download folder, its parts separated by "/": each a safe name of at most
     * {@link StorageNames#MAX_FOLDER_BYTES} bytes, none hidden. A template with a {@link #fault} gives the flat folder
     * ({@link StorageNames#bookFolderName}). A reader who is the author is not named beside them.
     */
    @NonNull
    public static String folder(@NonNull String template, @Nullable String title, @Nullable String author,
            @Nullable String reader, @Nullable String series) {
        if (fault(template) != null) {
            return StorageNames.bookFolderName(title, author, reader);
        }
        String[] values = {safe(title), safe(author), safe(reader),
                safe(series == null ? null : PLACE.matcher(series).replaceFirst(""))};
        if (values[0].isEmpty()) {
            values[0] = "Unknown";
        }
        if (values[2].equalsIgnoreCase(values[1]) && has(template, AUTHOR)) {
            values[2] = "";
        }
        List<String> out = new ArrayList<>();
        for (String level : levels(template)) {
            String name = level(level, values);
            if (!name.isEmpty()) {
                out.add(name);
            }
        }
        return String.join("/", out);
    }

    /** One folder's name; "" when nothing the template puts in it is known. */
    private static String level(String level, String[] values) {
        String[] used = values.clone();
        String name = fill(level, used);
        for (int i = 0; i < SPARE.length && has(level, TITLE) && tooLong(name); i++) {
            used[SPARE[i]] = "";
            name = fill(level, used);
        }
        return tooLong(name) ? StorageNames.safeFolder(StorageNames.truncateUtf8(name, StorageNames.MAX_FOLDER_BYTES))
                : name;
    }

    private static boolean tooLong(String name) {
        return StorageNames.utf8Length(name) > StorageNames.MAX_FOLDER_BYTES;
    }

    private static String fill(String level, String[] values) {
        String name = level;
        boolean details = false, known = false;
        for (int i = 0; i < DETAILS.length; i++) {
            if (!has(name, DETAILS[i])) {
                continue;
            }
            details = true;
            known |= !values[i].isEmpty();
            char mark = values[i].isEmpty() ? NONE : (char) (FIRST + i);
            name = Pattern.compile(Pattern.quote(DETAILS[i]), Pattern.CASE_INSENSITIVE | Pattern.UNICODE_CASE)
                    .matcher(name).replaceAll(String.valueOf(mark));
        }
        if (details && !known) {
            return ""; // «Серия {серия}» of a book without one is no folder
        }
        // put in order before the values go in: a dash or a bracket of a title is the title's
        name = EMPTY_BRACKETS.matcher(name).replaceAll(String.valueOf(NONE));
        String before;
        do {
            before = name;
            name = NONE_FIRST.matcher(name).replaceAll("$1");
            name = DASH_THEN_NONE.matcher(name).replaceAll("");
        } while (!name.equals(before));
        name = ENDS.matcher(name.replace(String.valueOf(NONE), "")).replaceAll("").replaceAll("\\s+", " ");
        StringBuilder out = new StringBuilder();
        for (char c : name.toCharArray()) {
            if (c >= FIRST && c < FIRST + DETAILS.length) {
                out.append(values[c - FIRST]);
            } else {
                out.append(c);
            }
        }
        return StorageNames.safeFolder(out.toString());
    }

    private static String safe(@Nullable String value) {
        return value == null ? "" : StorageNames.safeName(value);
    }

    /** The folders the template asks for, outermost first. */
    private static List<String> levels(String template) {
        List<String> out = new ArrayList<>();
        for (String level : template.replaceAll("[\\p{Cntrl}\uE000-\uE00F]", " ").split("[/\\\\]")) {
            if (!level.trim().isEmpty()) {
                out.add(level.trim());
            }
        }
        return out;
    }
}
