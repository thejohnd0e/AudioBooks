package link.intertop.audiobooks.policy;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import java.util.Arrays;
import java.util.Calendar;
import java.util.Collections;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import link.intertop.audiobooks.model.FavoritePeople;
import link.intertop.audiobooks.util.BookHeader;

/**
 * Years and a country: "XIX век", "Россия, с 1991 года". What a list is narrowed to, or what the listener does not want
 * to see. A book is told by the year it came out where {@link AuthorFacts} has it, else by the years its author wrote
 * in: most of them must be within these. Immutable.
 */
public final class Era {

    /** No bound. */
    public static final int MIN = Integer.MIN_VALUE;
    public static final int MAX = Integer.MAX_VALUE;

    /** The bounds the picker offers: an era is from the year after one to another. */
    public static final int[] STOPS = {MIN, 1700, 1800, 1850, 1900, 1910, 1920, 1930, 1940, 1950, 1960, 1970, 1980, 1990,
            2000, 2010, 2020, MAX};

    public static final Era ANY = new Era(MIN, MAX, null);

    /** Ready-made years, in the picker's order. */
    public static final List<Era> PRESETS = Collections.unmodifiableList(Arrays.asList(ANY, new Era(MIN, 1800, null),
            new Era(1801, 1900, null), new Era(1901, 1950, null), new Era(1951, 1990, null), new Era(1991, MAX, null)));

    /** An author starts to write at about this age, and hardly goes on past the other. */
    private static final int WRITES_FROM = 20;
    private static final int WRITES_TO = 85;

    private static final Pattern TEXT = Pattern.compile("([A-Z]+|\\*) (\\d*)-(\\d*)");

    public enum Answer { YES, NO, UNKNOWN }

    /** Whether a book is of the era, and how that is known: by its year, else by its author's birth; 0 when by neither. */
    public static final class Verdict {
        public final Answer answer;
        public final int year;
        public final int born;

        Verdict(@NonNull Answer answer, int year, int born) {
            this.answer = answer;
            this.year = year;
            this.born = born;
        }
    }

    public final int from;
    public final int to;
    @Nullable
    public final Country country;

    public Era(int from, int to, @Nullable Country country) {
        this.from = from;
        this.to = to;
        this.country = country;
    }

    /** The era between two thumbs on {@link #STOPS}. */
    @NonNull
    public static Era ofStops(int from, int to, @Nullable Country country) {
        return new Era(STOPS[from] == MIN ? MIN : STOPS[from] + 1, STOPS[to], country);
    }

    /** The thumb at the lower bound. */
    public int fromStop() {
        int at = 0;
        while (at < STOPS.length - 2 && from != MIN && STOPS[at + 1] < from) {
            at++;
        }
        return at;
    }

    public int toStop() {
        int at = STOPS.length - 1;
        while (at > fromStop() + 1 && STOPS[at - 1] >= to) {
            at--;
        }
        return at;
    }

    public boolean isAny() {
        return from == MIN && to == MAX && country == null;
    }

    /** The years alone. */
    @NonNull
    public Era years() {
        return new Era(from, to, null);
    }

    /** "RU 1991-", "* 1801-1900": how it is kept; "" for {@link #ANY}. */
    @NonNull
    public String key() {
        return isAny() ? "" : (country == null ? "*" : country.name()) + " " + (from == MIN ? "" : from) + "-"
                + (to == MAX ? "" : to);
    }

    /** The era kept as {@code key}, or {@link #ANY}, also for a country of another version. */
    @NonNull
    public static Era of(@Nullable String key) {
        Matcher m = TEXT.matcher(key == null ? "" : key.trim());
        if (!m.matches() || m.group(2).length() > 4 || m.group(3).length() > 4) {
            return ANY;
        }
        Country country = null;
        for (Country one : Country.values()) {
            if (one.name().equals(m.group(1))) {
                country = one;
            }
        }
        if (country == null && !m.group(1).equals("*")) {
            return ANY;
        }
        return new Era(m.group(2).isEmpty() ? MIN : Integer.parseInt(m.group(2)),
                m.group(3).isEmpty() ? MAX : Integer.parseInt(m.group(3)), country);
    }

    // ---------------------------------------------------------------- a book, an author

    /** {@code authors} is the author field of a card, {@code title} its title, null for the author alone. */
    @NonNull
    public Verdict of(@NonNull AuthorFacts facts, @Nullable String authors, @Nullable String title) {
        Verdict known = null;
        int strangers = 0;
        for (String author : FavoritePeople.split(authors)) {
            Verdict one = one(facts, author, title == null ? null : BookHeader.title(authors, title));
            if (one.answer == Answer.YES) {
                return one; // one of the authors is enough
            }
            if (one.answer == Answer.UNKNOWN) {
                strangers++;
            } else {
                strangers--;
                known = known == null ? one : known;
            }
        }
        // a collection goes by most of its authors
        return known != null && strangers <= 0 ? known : new Verdict(Answer.UNKNOWN, 0, 0);
    }

    @NonNull
    private Verdict one(@NonNull AuthorFacts facts, @NonNull String author, @Nullable String title) {
        AuthorFacts.Person person = facts.person(author);
        if (person == null) {
            return new Verdict(Answer.UNKNOWN, 0, 0);
        }
        if (country != null) {
            long countries = person.countries != 0 ? person.countries : facts.looksRussian(author) ? Country.RU.bit() : 0;
            if (countries == 0) {
                return new Verdict(Answer.UNKNOWN, 0, person.born);
            }
            if ((countries & country.bit()) == 0) {
                return new Verdict(Answer.NO, 0, person.born);
            }
        }
        if (from == MIN && to == MAX) {
            return new Verdict(Answer.YES, 0, 0); // the country alone decides
        }
        int year = facts.year(author, title);
        if (year != 0) {
            return new Verdict(from <= year && year <= to ? Answer.YES : Answer.NO, year, person.born);
        }
        if (person.unsure) {
            return new Verdict(Answer.UNKNOWN, 0, 0);
        }
        return new Verdict(mostly(person) ? Answer.YES : Answer.NO, 0, person.born);
    }

    /** Whether most of the years the author wrote in are of the era. */
    private boolean mostly(@NonNull AuthorFacts.Person person) {
        int now = Calendar.getInstance().get(Calendar.YEAR);
        // no years at all: one of our days whose birthday nobody has written down
        int end = person.died != 0 ? person.died : person.born == 0 ? now : Math.min(now, person.born + WRITES_TO);
        int start = person.born != 0 ? person.born + WRITES_FROM : end - WRITES_TO / 2;
        if (start > end) {
            start = end; // died young
        }
        int within = Math.min(end, to) - Math.max(start, from) + 1;
        return within * 2 > end - start + 1;
    }

    /**
     * Whether a book of authors nobody has heard of is likely of this era: they are of our days, so it must reach them,
     * and of the countries only Russia is told, by a name that is not foreign.
     */
    public boolean isLikely(@NonNull AuthorFacts facts, @Nullable String authors) {
        if (to != MAX || country != null && country != Country.RU) {
            return false;
        }
        for (String author : FavoritePeople.split(authors)) {
            if (AuthorFacts.isPerson(author) && (country == null || facts.looksRussian(author)
                    || !facts.looksForeign(author))) {
                return true;
            }
        }
        return false;
    }

    @Override
    public boolean equals(Object o) {
        return o instanceof Era && key().equals(((Era) o).key());
    }

    @Override
    public int hashCode() {
        return key().hashCode();
    }

    @NonNull
    @Override
    public String toString() {
        return key();
    }
}
