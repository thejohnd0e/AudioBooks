package link.intertop.audiobooks.policy;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import link.intertop.audiobooks.search.PersonSearch;
import link.intertop.audiobooks.search.TextNorm;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.regex.Pattern;

/** The people of one of the listener's lists, each found under any usual spelling of the name ({@link #of}). Immutable. */
final class PeopleList {

    /** "Дойл" and "Дойль" are two translations of one name. */
    private static final Pattern SOFT_SIGN = Pattern.compile("[ьЬ](?!\\p{L})");
    /** One of these alone is a nickname of somebody, not everybody of that name; a lone surname means all who bear it. */
    private static final Set<String> FIRST_NAMES = new HashSet<>();

    static {
        for (String name : ("александр александра алексей алена алина алиса алла анастасия анатолий андрей анна антон "
                + "аркадий арсений артем артур богдан борис вадим валентин валентина валерий валерия варвара василий вера "
                + "вероника виктор виктория виталий владимир владислав всеволод вячеслав галина геннадий георгий герман "
                + "глеб григорий данил даниил дарья денис диана дмитрий ева евгений евгения егор екатерина елена елизавета "
                + "жанна захар зинаида зоя иван игорь илья инна ирина кирилл константин кристина ксения лариса лев леонид "
                + "лидия любовь людмила макс максим маргарита марина мария марк матвей михаил надежда наталия наталья "
                + "никита николай нина оксана олег олеся ольга павел петр полина раиса роман руслан светлана святослав "
                + "семен сергей софия софья станислав степан таисия тамара татьяна тимофей тимур ульяна федор эдуард элина "
                + "юлия юрий яков яна ярослав джек джеймс джон роберт стивен").split(" ")) {
            FIRST_NAMES.add(spelling(name));
        }
    }

    /** Entries by the very name, its words in any order. */
    private final Map<String, String> mEntries = new LinkedHashMap<>();
    private final Map<String, TextNorm.Person> mPeople = new LinkedHashMap<>();

    PeopleList(@NonNull List<String> entries) {
        for (String entry : entries) {
            String key = key(entry);
            if (key != null) {
                mEntries.put(key, entry);
            }
        }
        for (String entry : mEntries.values()) {
            mPeople.put(entry, person(entry));
        }
    }

    boolean isEmpty() {
        return mEntries.isEmpty();
    }

    /** Whether the list has this very name. */
    boolean has(@Nullable String name) {
        return mEntries.containsKey(key(name));
    }

    /** The entry that means the person {@code name}: this very name, else another spelling of it; null for none. */
    @Nullable
    String of(@Nullable String name) {
        String exact = mEntries.get(key(name));
        if (exact != null || mPeople.isEmpty()) {
            return exact;
        }
        TextNorm.Person person = person(name);
        for (Map.Entry<String, TextNorm.Person> one : mPeople.entrySet()) {
            if (isOne(one.getValue(), person)) {
                return one.getKey();
            }
        }
        return null;
    }

    @NonNull
    PeopleList with(@NonNull String name) {
        List<String> entries = new ArrayList<>(mEntries.values());
        entries.add(name);
        return new PeopleList(entries);
    }

    /** The list without every entry that means {@code name}. */
    @NonNull
    PeopleList without(@NonNull String name) {
        TextNorm.Person person = person(name);
        List<String> entries = new ArrayList<>();
        for (Map.Entry<String, TextNorm.Person> one : mPeople.entrySet()) {
            if (!isOne(one.getValue(), person)) {
                entries.add(one.getKey());
            }
        }
        return new PeopleList(entries);
    }

    /** "Стивен Кинг" is "Кинг Стивен", "С. Кинг" and "Кинг", not "Оуэн Кинг"; the lone "Кинг" of a list is each of them. */
    static boolean isOne(@NonNull TextNorm.Person entry, @NonNull TextNorm.Person name) {
        TextNorm.Person less = entry.words.size() < name.words.size() ? entry : name;
        TextNorm.Person more = less == entry ? name : entry;
        if (less.words.size() == 1 && less.initials.isEmpty() && more.words.size() > 1) {
            String word = less.words.first();
            return !FIRST_NAMES.contains(word) && more.words.contains(word);
        }
        return PersonSearch.matches(entry, name);
    }

    /** The words of a full name in any order, without initials and patronymic; a lone surname keeps its initials. */
    @Nullable
    static String key(@Nullable String name) {
        TextNorm.Person person = person(name);
        return person.isEmpty() ? null : person.words.size() > 1 ? person.words.toString()
                : person.words + "|" + person.initials;
    }

    static TextNorm.Person person(@Nullable String name) {
        return TextNorm.person(name == null ? null : spelling(name));
    }

    static String spelling(@NonNull String name) {
        return SOFT_SIGN.matcher(name).replaceAll("");
    }
}
