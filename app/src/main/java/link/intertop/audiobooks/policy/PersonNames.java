package link.intertop.audiobooks.policy;

import android.content.Context;
import android.util.Log;
import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.annotation.VisibleForTesting;
import androidx.collection.LruCache;
import androidx.preference.PreferenceManager;
import link.intertop.audiobooks.App;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.ByteBuffer;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * One order of the names of authors and readers, the one the listener chose ({@link #PREF}): a half of the sites write
 * «Клюквин Александр», the other half «Александр Клюквин». Only what is shown and sorted by; the cards keep the names
 * as the sites have them. Which word is the first name tells assets/people/order.bin, made from the sites' own lists by
 * tools/people/build_order.py, where the format is described; {@link #core} and {@link #rule} are its twins. A name
 * that nothing tells about (a nickname as a rule) stays as the site writes it.
 */
public final class PersonNames {

    /** «Авторы и чтецы» of the settings: {@link #FIRST_NAME} or {@link #SURNAME} goes first. */
    public static final String PREF = "people_names";
    public static final String FIRST_NAME = "name", SURNAME = "surname";

    private static final String ASSET = "people/order.bin";
    private static final Pattern BREAKS = Pattern.compile("\\s*[,;/&]\\s*|[\\s\\u00A0]+и[\\s\\u00A0]+");
    private static final Pattern SPACES = Pattern.compile("[\\s\\u00A0\\u2000-\\u200B\\u3000]+");
    private static final Pattern INITIAL_BREAKS = Pattern.compile("[.\\-]");
    private static final Pattern NO_NAME = Pattern.compile("[\\d()\\[\\]\"«»:]");
    private static final Set<String> PARTICLES = new HashSet<>(Arrays.asList(("де ди да дю дел делла ла ле ван вон фон "
            + "тен тер ел ал бен ибн мак сан сент дос ден дер").split(" ")));
    private static final String[] SURNAMES = {"ов", "ев", "ова", "ева", "ский", "ская", "цкий", "цкая", "енко", "дзе",
            "швили", "чук"};
    private static final String[] ADJECTIVES = {"ый", "ий", "ой", "ая", "яя"};
    private static final String[] PATRONYMIC = {"ович", "евич", "ьич", "овна", "евна", "ична", "инична", "ыч"};
    private static final String[] NOBODY = {"неизвест", "народн", "сборник", "коллектив", "фольклор", "автор", "разные",
            "подборк", "антологи", "писател", "театр", "студи", "групп", "радио", "клуб", "проект", "журнал", "издател",
            "команд", "артист", "актер", "сказк", "искусственн"};
    private static final Set<String> NICK = new HashSet<>(Arrays.asList(("чтец диктор голос книг ии просто тетя дядя дед "
            + "баба мастер доктор отец кот").split(" ")));

    /** Knows nobody: every name stays as it is. */
    static final PersonNames NONE = new PersonNames(new int[0], new int[0]);

    private static PersonNames sNames;

    /** The hashes of the first names and of "first name|surname", ascending as unsigned. */
    private final int[] mFirst;
    private final int[] mWhole;
    private final LruCache<String, String> mShown = new LruCache<>(400);

    private PersonNames(int[] first, int[] whole) {
        mFirst = first;
        mWhole = whole;
    }

    @VisibleForTesting
    static PersonNames of(@NonNull InputStream in) throws IOException {
        ByteArrayOutputStream out = new ByteArrayOutputStream(1 << 16);
        byte[] buffer = new byte[1 << 14];
        for (int n; (n = in.read(buffer)) > 0; ) {
            out.write(buffer, 0, n);
        }
        ByteBuffer data = ByteBuffer.wrap(out.toByteArray());
        if (data.getInt() != 0x4F524431) { // ORD1
            throw new IOException("not an ORD1 table");
        }
        return new PersonNames(ints(data), ints(data));
    }

    private static int[] ints(ByteBuffer data) {
        int[] out = new int[data.getInt()];
        for (int i = 0; i < out.length; i++) {
            out[i] = data.getInt();
        }
        return out;
    }

    /** The table of the app, read once, in a millisecond or two. */
    @NonNull
    private static synchronized PersonNames get() {
        if (sNames == null) {
            Context app = App.getInstance();
            if (app == null) {
                return NONE; // a plain unit test
            }
            try (InputStream in = app.getAssets().open(ASSET)) {
                sNames = of(in);
            } catch (IOException e) {
                Log.e("PersonNames", "the table is not read", e);
                sNames = NONE;
            }
        }
        return sNames;
    }

    // ---------------------------------------------------------------- what the app shows

    /** {@code field}, one or several people, in the order the listener chose; null for null. */
    @Nullable
    public static String show(@Nullable String field) {
        Context app = field == null || field.isEmpty() ? null : App.getInstance();
        return app == null ? field : get().arranged(field, SURNAME.equals(
                PreferenceManager.getDefaultSharedPreferences(app).getString(PREF, FIRST_NAME)));
    }

    /** What to sort {@code field} by: the surname first, whatever is shown; "" for none. */
    @NonNull
    public static String sortKey(@Nullable String field) {
        return field == null ? "" : get().key(field.trim());
    }

    @VisibleForTesting
    @NonNull
    String key(@NonNull String field) {
        String key = arranged(field, true).toLowerCase(Locale.ROOT).replace('ё', 'е');
        int last = key.lastIndexOf(' ');
        Matcher breaks = BREAKS.matcher(key);
        return last > 0 && breaks.find() && isFirst(norm(key.substring(0, breaks.start())))
                ? key.substring(last + 1) + " " + key.substring(0, last) : key; // «Аркадий и Борис Стругацкие»
    }

    @NonNull
    private String arranged(@NonNull String field, boolean surnameFirst) {
        String key = (surnameFirst ? "2" : "1") + field;
        String shown = mShown.get(key);
        if (shown == null) {
            shown = arrange(field, surnameFirst);
            mShown.put(key, shown);
        }
        return shown;
    }

    @VisibleForTesting
    @NonNull
    String arrange(@NonNull String field, boolean surnameFirst) {
        if (mFirst.length == 0) {
            return field;
        }
        List<int[]> people = new ArrayList<>();
        Matcher breaks = BREAKS.matcher(field);
        int from = 0;
        while (breaks.find()) {
            people.add(new int[]{from, breaks.start()});
            from = breaks.end();
        }
        people.add(new int[]{from, field.length()});
        StringBuilder out = new StringBuilder(field.length());
        int at = 0;
        for (int[] place : people) {
            String name = field.substring(place[0], place[1]);
            if (people.size() > 1 && isFirst(norm(name.trim()))) {
                return field; // «Аркадий и Борис Стругацкие», «Кинг, Стивен»: not a name each
            }
            out.append(field, at, place[0]).append(one(name, surnameFirst));
            at = place[1];
        }
        return out.append(field, at, field.length()).toString();
    }

    /** One person's name in the order asked for. */
    private String one(String name, boolean surnameFirst) {
        int tail = name.indexOf('(') > 0 ? name.indexOf('(') : name.length(); // «Дюма Александр (отец)»
        String whole = name.substring(0, tail).trim();
        String[] tokens = SPACES.split(whole);
        List<Integer> core = core(whole, tokens);
        if (core == null) {
            return name;
        }
        int first, last; // the tokens of the surname
        if (core.size() == 1) { // «Толстой Л. Н.»
            if (isFirst(norm(tokens[core.get(0)]))) {
                return name;
            }
            first = last = core.get(0);
        } else {
            String[] words = new String[core.size()];
            for (int i = 0; i < words.length; i++) {
                words[i] = norm(tokens[core.get(i)]);
            }
            int split = split(words);
            if (split == 0) {
                return name;
            }
            first = core.get(split > 0 ? split : 0);
            last = core.get(split > 0 ? words.length - 1 : -split - 1);
        }
        List<String> surname = new ArrayList<>(), rest = new ArrayList<>();
        for (int i = 0; i < tokens.length; i++) {
            (i >= first && i <= last ? surname : rest).add(tokens[i]);
        }
        String a = String.join(" ", surnameFirst ? surname : rest), b = String.join(" ", surnameFirst ? rest : surname);
        String shown = a + " " + b;
        return shown.equals(whole) ? name : tail == name.length() ? shown : shown + " " + name.substring(tail);
    }

    // ---------------------------------------------------------------- the twins of build_order.py

    @VisibleForTesting
    static String norm(String word) {
        String s = word.toLowerCase(Locale.ROOT).replace('ё', 'е').replace('э', 'е');
        StringBuilder out = new StringBuilder(s.length());
        for (int i = 0; i < s.length(); i++) {
            char c = s.charAt(i);
            if (Character.isLetter(c) || c == '-') {
                out.append(c);
            }
        }
        int from = 0, to = out.length();
        while (from < to && out.charAt(from) == '-') {
            from++;
        }
        while (to > from && out.charAt(to - 1) == '-') {
            to--;
        }
        return out.substring(from, to > from && out.charAt(to - 1) == 'ь' ? to - 1 : to);
    }

    private static boolean isInitial(String token) {
        if (token.length() == 1) {
            return true;
        }
        if (token.indexOf('.') < 0) {
            return false;
        }
        for (String part : INITIAL_BREAKS.split(token)) {
            if (part.length() > 2) {
                return false;
            }
        }
        return true;
    }

    /** The tokens that make the order out: no initials, no patronymic; null when it is not a person's name. */
    @Nullable
    private static List<Integer> core(String name, String[] tokens) {
        if (tokens.length < 2 || tokens.length > 6 || NO_NAME.matcher(name).find()) {
            return null;
        }
        List<Integer> core = new ArrayList<>();
        boolean russian = false;
        for (int i = 0; i < tokens.length; i++) {
            if (isInitial(tokens[i])) {
                continue;
            }
            String word = norm(tokens[i]);
            if (word.isEmpty() || NICK.contains(word) || starts(word, NOBODY)) {
                return null;
            }
            for (int k = 0; core.isEmpty() && k < word.length(); k++) {
                russian |= word.charAt(k) >= 'а' && word.charAt(k) <= 'я';
            }
            core.add(i);
        }
        for (int i = 1; core.size() == 3 && i < 3; i++) {
            String word = norm(tokens[core.get(i)]);
            if (word.length() > 5 && ends(word, PATRONYMIC)) {
                core.remove(i);
            }
        }
        return russian ? core : null;
    }

    /** Where the surname starts when the first name leads, minus its length when the surname does; 0: nobody knows. */
    private int split(String[] words) {
        if (words.length == 2 && (isNick(words[0], words[1]) || isNick(words[1], words[0]))) {
            return 0;
        }
        for (int i = 1; i < words.length; i++) {
            String a = join(words, 0, i), b = join(words, i, words.length);
            if (find(mWhole, hash(a + "|" + b))) {
                return i;
            }
            if (find(mWhole, hash(b + "|" + a))) {
                return -i;
            }
        }
        List<String> units = new ArrayList<>();
        List<Integer> starts = new ArrayList<>();
        for (int i = words.length - 1; i >= 0; i--) { // «Ле Гуин» is one word
            if (PARTICLES.contains(words[i]) && !units.isEmpty()) {
                units.set(0, words[i] + " " + units.get(0));
                starts.set(0, i);
            } else {
                units.add(0, words[i]);
                starts.add(0, i);
            }
        }
        int rule = rule(units);
        return rule == 0 ? 0 : rule > 0 ? starts.get(rule) : -starts.get(-rule);
    }

    /** The same of whole units by the rules alone; the surname is one unit. */
    private int rule(List<String> units) {
        int n = units.size();
        if (n < 2) {
            return 0;
        }
        boolean lead = isFirst(units.get(0)), end = isFirst(units.get(n - 1));
        if (n == 2) {
            if (lead != end) {
                return lead ? 1 : -1;
            }
            boolean a = isSurname(units.get(0)), b = isSurname(units.get(1));
            return lead || a == b ? 0 : a ? -1 : 1;
        }
        if (lead && !end) {
            return n - 1;
        }
        boolean others = !lead;
        for (int i = 1; others && i < n; i++) {
            others = isFirst(units.get(i));
        }
        return others || rule(units.subList(0, 2)) == -1 ? -1 : 0; // «Толкин Джон» of «Толкин Джон Рональд Руэл»
    }

    /** «Пожилой Ксеноморф», but not «Чёрный Саша». */
    private boolean isNick(String word, String other) {
        return word.length() > 4 && ends(word, ADJECTIVES) && !isSurname(word) && !isFirst(word) && !isFirst(other);
    }

    private boolean isFirst(String word) {
        return !word.isEmpty() && find(mFirst, hash(word));
    }

    private static boolean isSurname(String word) {
        return word.length() > 4 && ends(word, SURNAMES);
    }

    private static boolean ends(String word, String[] ends) {
        for (String end : ends) {
            if (word.endsWith(end)) {
                return true;
            }
        }
        return false;
    }

    private static boolean starts(String word, String[] starts) {
        for (String start : starts) {
            if (word.startsWith(start)) {
                return true;
            }
        }
        return false;
    }

    private static String join(String[] words, int from, int to) {
        return String.join(" ", Arrays.asList(words).subList(from, to));
    }

    private static int hash(String text) {
        return AuthorFacts.hash(text);
    }

    private static boolean find(int[] sorted, int hash) {
        int lo = 0, hi = sorted.length - 1;
        while (lo <= hi) {
            int mid = (lo + hi) >>> 1;
            int c = Integer.compareUnsigned(sorted[mid], hash);
            if (c == 0) {
                return true;
            }
            if (c < 0) {
                lo = mid + 1;
            } else {
                hi = mid - 1;
            }
        }
        return false;
    }
}
