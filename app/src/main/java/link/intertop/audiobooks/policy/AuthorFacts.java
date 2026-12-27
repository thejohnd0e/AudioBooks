package link.intertop.audiobooks.policy;

import android.content.Context;
import android.util.Log;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.ByteBuffer;
import java.util.List;
import java.util.SortedSet;
import java.util.TreeSet;

import link.intertop.audiobooks.search.TextNorm;

/**
 * When the authors lived, where they are from, and when the well-known books came out: assets/people/authors.bin, made
 * from Wikidata (CC0) by tools/authors/build_authors.py, where the format is described. The sites tell none of it. The
 * names are found by the hashes of their {@link PeopleList#key} words, so any order of them will do. Immutable.
 */
public final class AuthorFacts {

    /** Nobody is known. */
    public static final AuthorFacts NONE = new AuthorFacts(ByteBuffer.wrap(new byte[] {'A', 'U', 'T', '2', 0, 0, 0, 0, 0, 0,
            0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0}));

    private static final String ASSET = "people/authors.bin";
    /** The bit of the number of the set of countries that says {@link Person#unsure}. */
    private static final int UNSURE = 1 << 15;
    /** Endings of Russian surnames that hardly any other language has, and those that need a first name not foreign. */
    private static final String[] SURNAMES = {"ов", "ев", "ова", "ева", "ский", "ская", "цкий", "цкая", "енко"};
    private static final String[] MORE_SURNAMES = {"ин", "ын", "ина", "ына"};
    /** "Автор неизвестен", "Русские народные сказки", "Сборник рассказов": not a person nobody has heard of. */
    private static final String[] NOBODY = {"неизвест", "народн", "сборник", "коллектив", "фольклор", "автор", "разные",
            "подборк", "антологи", "писател"};

    static final class Person {
        /** 0 when unknown; below zero before our era. */
        final int born;
        /** 0 when alive or unknown. */
        final int died;
        /** {@link Country#bit}s; 0 when unknown. */
        final long countries;
        /** The name is as likely that of a namesake of our days: only a known book tells which of them it is. */
        final boolean unsure;

        Person(int born, int died, long countries, boolean unsure) {
            this.born = born;
            this.died = died;
            this.countries = countries;
            this.unsure = unsure;
        }
    }

    private static AuthorFacts sFacts;

    private final ByteBuffer mData;
    private final int mAuthors;
    private final int mBooks;
    /** Where the sets of countries start. */
    private static final int SETS_AT = 16;
    /** Where the hashes start: the authors', the books', the mostly Russian first names', the foreign ones'. */
    private final int mAuthorsAt;
    private final int mBooksAt;
    private final int mFirstAt;
    private final int mFirst;
    private final int mForeignAt;
    private final int mForeign;

    private AuthorFacts(@NonNull ByteBuffer data) {
        mData = data;
        if (data.getInt(0) != 0x41555432) { // AUT2
            throw new IllegalArgumentException("not an AUT2 table");
        }
        mAuthors = data.getInt(4);
        mBooks = data.getInt(8);
        mAuthorsAt = SETS_AT + 8 * data.getInt(12);
        mBooksAt = mAuthorsAt + 10 * mAuthors;
        int names = mBooksAt + 6 * mBooks;
        mFirst = data.getInt(names);
        mFirstAt = names + 4;
        mForeign = data.getInt(mFirstAt + 4 * mFirst);
        mForeignAt = mFirstAt + 4 * mFirst + 4;
    }

    @NonNull
    static AuthorFacts of(@NonNull InputStream in) throws IOException {
        ByteArrayOutputStream out = new ByteArrayOutputStream(1 << 19);
        byte[] buffer = new byte[1 << 16];
        for (int n; (n = in.read(buffer)) > 0; ) {
            out.write(buffer, 0, n);
        }
        return new AuthorFacts(ByteBuffer.wrap(out.toByteArray()));
    }

    /** The table of the app, read once, in some tens of milliseconds: only when a filter asks for it. */
    @NonNull
    public static synchronized AuthorFacts get(@NonNull Context context) {
        if (sFacts == null) {
            try (InputStream in = context.getApplicationContext().getAssets().open(ASSET)) {
                sFacts = of(in);
            } catch (IOException e) {
                Log.e("AuthorFacts", "the authors' table is not read", e);
                sFacts = NONE;
            }
        }
        return sFacts;
    }

    // ---------------------------------------------------------------- the facts

    /** Where the author is in the table, or -1. */
    private int at(@Nullable String name) {
        String whole = fullKey(name); // two namesakes may differ by the patronymic
        int at = whole == null ? -1 : find(mAuthorsAt, mAuthors, hash(whole));
        if (at < 0) {
            String key = key(name);
            at = key == null ? -1 : find(mAuthorsAt, mAuthors, hash(key));
        }
        return at;
    }

    /** The hash the author is known by, or null: {@link AuthorArticles} goes by the same one, so by the same person. */
    @Nullable
    Integer hashOf(@Nullable String name) {
        int at = at(name);
        return at < 0 ? null : mData.getInt(mAuthorsAt + 4 * at);
    }

    @Nullable
    Person person(@Nullable String name) {
        int at = at(name);
        if (at < 0) {
            return null;
        }
        int years = mAuthorsAt + 4 * mAuthors + 2 * at;
        int set = mData.getShort(years + 4 * mAuthors);
        return new Person(mData.getShort(years), mData.getShort(years + 2 * mAuthors),
                mData.getLong(SETS_AT + 8 * (set & ~UNSURE & 0xFFFF)), (set & UNSURE) != 0);
    }

    /** The year the book came out; 0 when unknown. */
    int year(@Nullable String author, @Nullable String title) {
        String key = key(author);
        if (key == null || title == null || title.isEmpty()) {
            return 0;
        }
        for (String name : new String[] {TextNorm.splitEdition(title)[0],
                TextNorm.key(title.replaceAll("\\([^)]*\\)|\\[[^\\]]*\\]", " "))}) {
            int at = name.isEmpty() ? -1 : find(mBooksAt, mBooks, hash(key + "|" + fold(name)));
            if (at >= 0) {
                return mData.getShort(mBooksAt + 4 * mBooks + 2 * at);
            }
        }
        return 0;
    }

    /** The first name or the surname is a Russian one. */
    boolean looksRussian(@Nullable String name) {
        if (!isPerson(name)) {
            return false;
        }
        boolean surname = false;
        for (String word : words(name)) {
            if (find(mFirstAt, mFirst, hash(word)) >= 0 || ends(word, SURNAMES)) {
                return true;
            }
            surname |= ends(word, MORE_SURNAMES);
        }
        return surname && !looksForeign(name);
    }

    /**
     * A foreign first name, or one written in another alphabet. An author nobody has written about is a Russian one of
     * our days when it is not: the pen names of the web ("Пучок Перцепций", "Денис Старый") look like nothing else.
     */
    boolean looksForeign(@Nullable String name) {
        boolean russian = false;
        for (String word : TextNorm.tokens(name)) {
            if (word.equals("дж") || word.length() > 2 && find(mForeignAt, mForeign, hash(fold(word))) >= 0) {
                return true;
            }
            for (int i = 0; i < word.length(); i++) {
                char c = word.charAt(i);
                if ("іїєґ".indexOf(c) >= 0) {
                    return true;
                }
                russian |= c >= 'а' && c <= 'я';
            }
        }
        return !russian;
    }

    /** Whether this is somebody's name at all: it does not say that the author is unknown. */
    static boolean isPerson(@Nullable String name) {
        boolean word = false;
        for (String token : TextNorm.tokens(name)) {
            for (String nobody : NOBODY) {
                if (token.startsWith(nobody)) {
                    return false;
                }
            }
            word |= token.length() > 2;
        }
        return word;
    }

    private static boolean ends(@NonNull String word, @NonNull String[] endings) {
        for (String end : endings) {
            if (word.length() > 4 && word.endsWith(end)) {
                return true;
            }
        }
        return false;
    }

    // ---------------------------------------------------------------- the keys, as the builder makes them

    @Nullable
    static String key(@Nullable String name) {
        TextNorm.Person person = PeopleList.person(name);
        if (person.isEmpty()) {
            return null;
        }
        SortedSet<String> words = singular(person.words);
        String key = String.join(" ", words);
        return words.size() > 1 ? key : key + "|" + fold(String.join(" ", person.initials));
    }

    /** The sites spell "Габриэль" what Wikidata spells "Габриель". */
    @NonNull
    private static String fold(@NonNull String word) {
        return word.replace('э', 'е');
    }

    /** The same with the patronymic; null for a name of two words. */
    @Nullable
    private static String fullKey(@Nullable String name) {
        SortedSet<String> words = words(name);
        return words.size() > 2 ? String.join(" ", words) : null;
    }

    @NonNull
    private static SortedSet<String> words(@Nullable String name) {
        SortedSet<String> words = new TreeSet<>();
        for (String word : TextNorm.tokens(name == null ? null : PeopleList.spelling(name))) {
            if (word.length() > 2) {
                words.add(fold(word));
            }
        }
        return words;
    }

    /** "Борис Стругацкие", one of the two of "Аркадий и Борис Стругацкие". */
    @NonNull
    private static SortedSet<String> singular(@NonNull SortedSet<String> words) {
        SortedSet<String> out = new TreeSet<>();
        for (String word : words) {
            out.add(fold(word.length() > 5 && word.endsWith("кие") ? word.substring(0, word.length() - 1) + "й" : word));
        }
        return out;
    }

    /** FNV-1a over the chars. */
    static int hash(@NonNull String text) {
        int h = 0x811C9DC5;
        for (int i = 0; i < text.length(); i++) {
            h = (h ^ text.charAt(i)) * 0x01000193;
        }
        return h;
    }

    /** The index of {@code hash} among {@code count} ints ascending as unsigned from {@code from}, or -1. */
    private int find(int from, int count, int hash) {
        int lo = 0;
        int hi = count - 1;
        int wanted = hash ^ 0x80000000;
        while (lo <= hi) {
            int mid = (lo + hi) >>> 1;
            int got = mData.getInt(from + 4 * mid) ^ 0x80000000;
            if (got == wanted) {
                return mid;
            }
            if (got < wanted) {
                lo = mid + 1;
            } else {
                hi = mid - 1;
            }
        }
        return -1;
    }
}
