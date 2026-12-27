package link.intertop.audiobooks.model;

import android.content.Context;
import android.content.SharedPreferences;
import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import link.intertop.audiobooks.App;
import link.intertop.audiobooks.R;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * The questions to an AI on the book's page, under «Спросить AI»: the app's three ({@link #ABOUT}, {@link #SIMILAR},
 * {@link #AUTHOR_LIFE}), which the user may change but not delete, and up to {@link #MAX_OWN} of the user's own. A question may name its AI app, and is
 * then asked there; otherwise by the one picked for them all ({@link link.intertop.audiobooks.util.AskAi}).
 *
 * <p>Kept as flat entries, which the sync merges one by one: id → "order|app|name|text". The app is blank when it is
 * the one picked for them all. The app's own questions have an entry only when changed, and a blank name or text in it is the
 * app's current one. Synced and backed up as these entries ({@link #entries}, {@link #applySynced}, {@link #restore}).
 */
public final class AiQuestions {

    public static final String ABOUT = "about";
    public static final String SIMILAR = "similar";
    public static final String AUTHOR_LIFE = "author";
    public static final int MAX_NAME = 40;
    public static final int MAX_TEXT = 1500;
    public static final int MAX_OWN = 10;

    /** What {@link #fill} puts the book's details in place of, as the user sees them in the text. */
    public static final String TITLE = "{название}", AUTHOR = "{автор}", READER = "{чтец}", SERIES = "{серия}";

    /** One question, as shown: the app's own with their words filled in. */
    public static final class Question {
        @NonNull
        public final String id;
        @NonNull
        public final String name;
        @NonNull
        public final String text;
        /** The id of its AI app ({@code AskAi.App}); blank: the one picked for them all. */
        @NonNull
        public final String app;
        /** One of the app's own: it can be set back, not deleted. */
        public final boolean builtIn;
        /** One of the app's own with another name, text or AI than the app gave it. */
        public final boolean changed;
        final long order;

        Question(@NonNull String id, @NonNull String name, @NonNull String text, @NonNull String app,
                boolean builtIn, boolean changed, long order) {
            this.id = id;
            this.name = name;
            this.text = text;
            this.app = app;
            this.builtIn = builtIn;
            this.changed = changed;
            this.order = order;
        }
    }

    private static final String FILE = "ai_questions";
    private static final Object LOCK = new Object();
    private static final Pattern DETAIL = Pattern.compile("\\{\\s*(название|автор|чтец|серия)\\s*\\}",
            Pattern.CASE_INSENSITIVE | Pattern.UNICODE_CASE);
    /** Told when the user changed the questions on this device, not when a sync did. */
    @Nullable
    private static volatile Runnable userListener;

    private AiQuestions() {
    }

    // ---------------------------------------------------------------- reading

    /** Every question in the user's order. */
    @NonNull
    public static List<Question> all(@NonNull Context context) {
        return questions(entries(), defaults(context));
    }

    @Nullable
    public static Question get(@NonNull Context context, @Nullable String id) {
        for (Question question : all(context)) {
            if (question.id.equals(id)) {
                return question;
            }
        }
        return null;
    }

    /** Whether there is room for one more question of the user's own. */
    public static boolean canAdd(@NonNull Context context) {
        int own = 0;
        for (Question question : all(context)) {
            own += question.builtIn ? 0 : 1;
        }
        return own < MAX_OWN;
    }

    /** Told on the main thread of every change, a sync's too. Held weakly: the caller keeps the reference. */
    public static void follow(@NonNull SharedPreferences.OnSharedPreferenceChangeListener listener) {
        prefs().registerOnSharedPreferenceChangeListener(listener);
    }

    public static void unfollow(@NonNull SharedPreferences.OnSharedPreferenceChangeListener listener) {
        prefs().unregisterOnSharedPreferenceChangeListener(listener);
    }

    /** The one follower of the user's own changes (the sync, which sends them). */
    public static void setUserListener(@Nullable Runnable listener) {
        userListener = listener;
    }

    // ---------------------------------------------------------------- the user's changes

    /** Changes the question {@code id}, or adds one when null, the last. The name and the text must not be blank. */
    public static void save(@NonNull Context context, @Nullable String id, @NonNull String name, @NonNull String text,
            @NonNull String app) {
        String cleanName = cleanName(name), cleanText = cleanText(text);
        if (cleanName.isEmpty() || cleanText.isEmpty()) {
            return;
        }
        synchronized (LOCK) {
            Question old = get(context, id);
            String[] own = defaults(context).get(id == null ? "" : id);
            if (own != null) { // the app's own words are not kept: a later version may better them
                cleanName = cleanName.equals(own[0]) ? "" : cleanName;
                cleanText = cleanText.equals(own[1]) ? "" : cleanText;
            }
            String key = id == null ? UUID.randomUUID().toString().substring(0, 8) : id;
            // deleted meanwhile on another device: what the user has just written stays, as a new one
            long order = old == null ? System.currentTimeMillis() : old.order;
            prefs().edit().putString(key, value(order, app, cleanName, cleanText)).apply();
        }
        changed();
    }

    /** Deletes a question of the user's own. */
    public static void delete(@NonNull String id) {
        synchronized (LOCK) {
            prefs().edit().remove(id).apply();
        }
        changed();
    }

    /** Gives one of the app's questions its first name and text, and the common AI; its place stays. */
    public static void reset(@NonNull Context context, @NonNull String id) {
        synchronized (LOCK) {
            Question question = get(context, id);
            if (question == null || !question.builtIn) {
                return;
            }
            prefs().edit().putString(id, value(question.order, "", "", "")).apply();
        }
        changed();
    }

    /** Moves the question one place up ({@code by} −1) or down (+1); at the end of the list, nothing. */
    public static void move(@NonNull Context context, @NonNull String id, int by) {
        synchronized (LOCK) {
            Map<String, String> entries = entries();
            Map<String, String> moved = moved(entries, defaults(context), id, by);
            SharedPreferences.Editor edit = prefs().edit();
            for (Map.Entry<String, String> e : moved.entrySet()) {
                edit.putString(e.getKey(), e.getValue());
            }
            edit.apply();
        }
        changed();
    }

    private static void changed() {
        Runnable listener = userListener;
        if (listener != null) {
            listener.run();
        }
    }

    // ---------------------------------------------------------------- the cloud and the backup

    @NonNull
    public static Map<String, String> entries() {
        Map<String, String> out = new HashMap<>();
        for (Map.Entry<String, ?> e : prefs().getAll().entrySet()) {
            if (e.getValue() instanceof String) {
                out.put(e.getKey(), (String) e.getValue());
            }
        }
        return out;
    }

    /**
     * Takes a synced state: what {@code merged} changed against {@code mine}, the {@link #entries} the sync read,
     * unless the entry changed here since.
     */
    public static void applySynced(@NonNull Map<String, String> mine, @NonNull Map<String, String> merged) {
        Set<String> keys = new HashSet<>(mine.keySet());
        keys.addAll(merged.keySet());
        synchronized (LOCK) {
            SharedPreferences.Editor edit = prefs().edit();
            for (String key : keys) {
                String was = mine.get(key), to = merged.get(key);
                if (Objects.equals(was, to) || !Objects.equals(prefs().getString(key, null), was)) {
                    continue; // the same, or changed here meanwhile: the next sync takes it up
                }
                if (to == null) {
                    edit.remove(key);
                } else {
                    edit.putString(key, to);
                }
            }
            edit.apply();
        }
    }

    /** A backup's questions in place of this device's. */
    public static void restore(@NonNull Map<String, String> backup) {
        applySynced(entries(), backup);
    }

    // ---------------------------------------------------------------- the entries

    /**
     * The questions of {@code entries} in their order, with those of {@code defaults} (id → name and text) that have
     * no entry; an entry that cannot be read is left out.
     */
    @NonNull
    static List<Question> questions(@NonNull Map<String, String> entries, @NonNull Map<String, String[]> defaults) {
        List<Question> out = new ArrayList<>();
        Set<String> ids = new HashSet<>(entries.keySet());
        ids.addAll(defaults.keySet());
        for (String id : ids) {
            String[] own = defaults.get(id);
            String value = entries.get(id);
            String[] parts = value == null ? new String[0] : value.split("\\|", 4);
            long order = 0;
            boolean readable = parts.length == 4;
            try {
                order = readable ? Long.parseLong(parts[0]) : 0;
            } catch (NumberFormatException e) {
                readable = false;
            }
            if (own != null && !readable) {
                out.add(new Question(id, own[0], own[1], "", true, false,
                        id.equals(ABOUT) ? 1 : id.equals(SIMILAR) ? 2 : 3));
                continue;
            }
            if (!readable) {
                continue;
            }
            String app = parts[1], name = cleanName(parts[2]), text = cleanText(parts[3]);
            if (own != null) {
                out.add(new Question(id, name.isEmpty() ? own[0] : name, text.isEmpty() ? own[1] : text, app, true,
                        !name.isEmpty() || !text.isEmpty() || !app.isEmpty(), order));
            } else if (!name.isEmpty() && !text.isEmpty()) {
                out.add(new Question(id, name, text, app, false, false, order));
            }
        }
        out.sort((a, b) -> a.order != b.order ? Long.compare(a.order, b.order) : a.id.compareTo(b.id));
        return out;
    }

    /** The entries that change when the question {@code id} trades places with its neighbour; none at the end. */
    @NonNull
    static Map<String, String> moved(@NonNull Map<String, String> entries, @NonNull Map<String, String[]> defaults,
            @NonNull String id, int by) {
        Map<String, String> out = new HashMap<>();
        List<Question> list = questions(entries, defaults);
        int from = -1;
        for (int i = 0; i < list.size(); i++) {
            from = list.get(i).id.equals(id) ? i : from;
        }
        int to = from + by;
        if (from < 0 || to < 0 || to >= list.size()) {
            return out;
        }
        long[] orders = new long[list.size()]; // the same places' numbers, made to differ
        for (int i = 0; i < orders.length; i++) {
            orders[i] = i == 0 ? list.get(i).order : Math.max(list.get(i).order, orders[i - 1] + 1);
        }
        java.util.Collections.swap(list, from, to);
        for (int i = 0; i < orders.length; i++) {
            Question question = list.get(i);
            if (question.order == orders[i]) {
                continue;
            }
            String value = entries.get(question.id);
            String[] parts = value == null ? new String[0] : value.split("\\|", 4);
            out.put(question.id, parts.length == 4 ? value(orders[i], parts[1], parts[2], parts[3])
                    : value(orders[i], "", "", ""));
        }
        return out;
    }

    private static String value(long order, String app, String name, String text) {
        return order + "|" + app + "|" + name + "|" + text;
    }

    /** The name as it is kept: one line, no spaces around, no «|», at most {@link #MAX_NAME} characters. */
    @NonNull
    public static String cleanName(@NonNull String name) {
        String clean = name.replace('|', '/').replaceAll("\\s+", " ").trim();
        return clean.length() > MAX_NAME ? clean.substring(0, MAX_NAME).trim() : clean;
    }

    @NonNull
    public static String cleanText(@NonNull String text) {
        String clean = text.trim();
        return clean.length() > MAX_TEXT ? clean.substring(0, MAX_TEXT).trim() : clean;
    }

    // ---------------------------------------------------------------- the book in the text

    /** The question about a book: its details in their places, «—» for one not known. */
    @NonNull
    public static String fill(@NonNull String text, @Nullable String title, @Nullable String author,
            @Nullable String reader, @Nullable String series) {
        Matcher matcher = DETAIL.matcher(text);
        StringBuilder out = new StringBuilder();
        int from = 0;
        while (matcher.find()) { // in one pass: a book's title with braces is no detail
            String what = matcher.group(1).toLowerCase(java.util.Locale.ROOT);
            String detail = TITLE.contains(what) ? title : AUTHOR.contains(what) ? author
                    : READER.contains(what) ? reader : series;
            out.append(text, from, matcher.start())
                    .append(detail == null || detail.trim().isEmpty() ? "—" : detail.trim());
            from = matcher.end();
        }
        return out.append(text, from, text.length()).toString();
    }

    /** Whether the text says which book it is about; without the title an AI cannot know. */
    public static boolean namesBook(@NonNull String text) {
        Matcher matcher = DETAIL.matcher(text);
        while (matcher.find()) {
            if (TITLE.contains(matcher.group(1).toLowerCase(java.util.Locale.ROOT))) {
                return true;
            }
        }
        return false;
    }

    private static Map<String, String[]> defaults(Context context) {
        Map<String, String[]> out = new HashMap<>();
        out.put(ABOUT, new String[] {context.getString(R.string.ask_ai), context.getString(R.string.ask_ai_question)});
        out.put(SIMILAR, new String[] {context.getString(R.string.ask_ai_similar),
                context.getString(R.string.ask_ai_similar_question)});
        out.put(AUTHOR_LIFE, new String[] {context.getString(R.string.ask_ai_author),
                context.getString(R.string.ask_ai_author_question)});
        return out;
    }

    private static SharedPreferences prefs() {
        return App.getInstance().getSharedPreferences(FILE, Context.MODE_PRIVATE);
    }
}
