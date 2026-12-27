package link.intertop.audiobooks.adapter;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import java.util.ArrayList;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Which people of a card's field («Иванов Иван, Петров Пётр») the listener follows, and where they stand in it: the
 * card shows those names in the colour of a favourite. Pure Java, no Android.
 */
final class LikedNames {

    private static final Pattern BREAKS = Pattern.compile("\\s*[,;/&]\\s*|\\s+и\\s+");
    private static final Pattern OTHERS = Pattern.compile("др\\.?");
    /** From this many people on a card may show only the first one, «Первый и др.». */
    private static final int MANY = 3;

    interface Liked {
        boolean is(@NonNull String name);
    }

    private LikedNames() {
    }

    /** Whether the field names more than one. */
    static boolean several(@NonNull String field) {
        return people(field).size() > 1;
    }

    /** The field with the followed people first when a card may leave them out («Первый и др.»), else as it is. */
    @Nullable
    static String arrange(@Nullable String field, @NonNull Liked liked) {
        if (field == null) {
            return null;
        }
        List<int[]> people = people(field);
        if (people.size() < MANY) {
            return field;
        }
        List<String> first = new ArrayList<>(), rest = new ArrayList<>();
        String tail = "";
        boolean moved = false;
        for (int i = 0; i < people.size(); i++) {
            String name = field.substring(people.get(i)[0], people.get(i)[1]);
            if (i == people.size() - 1 && OTHERS.matcher(name).matches()) {
                tail = " и " + name;
            } else if (liked.is(name)) {
                moved |= !rest.isEmpty();
                first.add(name);
            } else {
                rest.add(name);
            }
        }
        if (!moved) {
            return field;
        }
        first.addAll(rest);
        return String.join(", ", first) + tail;
    }

    /** For each of the field's people whether the listener follows them; null when none. */
    @Nullable
    static boolean[] flags(@Nullable String field, @NonNull Liked liked) {
        if (field == null) {
            return null;
        }
        List<int[]> people = people(field);
        boolean[] flags = new boolean[people.size()];
        boolean any = false;
        for (int i = 0; i < flags.length; i++) {
            flags[i] = liked.is(field.substring(people.get(i)[0], people.get(i)[1]));
            any |= flags[i];
        }
        return any ? flags : null;
    }

    /** Where the followed people stand in {@code shown}, the field or a shorter spelling of it: {start, end} each. */
    @NonNull
    static List<int[]> places(@Nullable boolean[] flags, @NonNull String shown) {
        List<int[]> places = new ArrayList<>();
        if (flags != null) {
            List<int[]> people = people(shown);
            for (int i = 0; i < people.size() && i < flags.length; i++) {
                if (flags[i]) {
                    places.add(people.get(i));
                }
            }
        }
        return places;
    }

    private static List<int[]> people(String field) {
        List<int[]> people = new ArrayList<>();
        Matcher breaks = BREAKS.matcher(field);
        int from = 0;
        while (breaks.find()) {
            add(people, field, from, breaks.start());
            from = breaks.end();
        }
        add(people, field, from, field.length());
        return people;
    }

    private static void add(List<int[]> people, String field, int from, int to) {
        while (from < to && blank(field.charAt(from))) {
            from++;
        }
        while (to > from && blank(field.charAt(to - 1))) {
            to--;
        }
        if (from < to) {
            people.add(new int[]{from, to});
        }
    }

    private static boolean blank(char c) {
        return Character.isWhitespace(c) || Character.isSpaceChar(c);
    }
}
