package link.intertop.audiobooks.model;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import link.intertop.audiobooks.Url;
import link.intertop.audiobooks.activity.LoadBook;
import link.intertop.audiobooks.pojo.SeriesPOJO;
import link.intertop.audiobooks.search.Provider;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.function.Predicate;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Which book of a series ("цикл") comes after the one listened to. By the numbers the site gives only: the sites order
 * their lists differently (some newest first), so without numbers nothing is offered rather than the wrong book. Pure.
 */
public final class NextInSeries {

    /** "4", "4.", "#4", "№2.5", "2,5"; a range ("1-3", a collection) is no number. */
    private static final Pattern NUMBER = Pattern.compile("[#№]?\\s*(\\d{1,5}(?:[.,]\\d{1,3})?)\\s*[.)]?");

    private NextInSeries() {
    }

    /**
     * The recordings of the next book after {@code bookUrl}: several when the series lists more than one of it, empty
     * when there is none or the order is not known. A number any recording of which is {@code listened} is passed over.
     */
    @NonNull
    public static List<SeriesPOJO> find(@NonNull String bookUrl, @NonNull List<SeriesPOJO> series,
            @NonNull Predicate<String> listened) {
        Double current = null;
        for (SeriesPOJO entry : series) {
            if (isOpenBook(entry, bookUrl)) {
                current = number(entry.getNumber());
                break;
            }
        }
        List<SeriesPOJO> found = new ArrayList<>();
        if (current == null) {
            return found;
        }
        Set<Double> heard = new HashSet<>();
        for (SeriesPOJO entry : series) {
            Double number = number(entry.getNumber());
            if (number != null && number > current && !entry.getUrl().isEmpty() && listened.test(entry.getUrl())) {
                heard.add(number);
            }
        }
        double next = Double.MAX_VALUE;
        for (SeriesPOJO entry : series) {
            Double number = number(entry.getNumber());
            if (number == null || number <= current || number > next || heard.contains(number)
                    || isOpenBook(entry, bookUrl) || !opensAsBook(entry.getUrl())) {
                continue;
            }
            if (number < next) {
                next = number;
                found.clear();
            }
            if (!contains(found, entry.getUrl())) {
                found.add(entry);
            }
        }
        return found;
    }

    /** The number of a book in its series, or null when the text is not one. */
    @Nullable
    static Double number(@Nullable String text) {
        Matcher m = NUMBER.matcher(text == null ? "" : text.trim());
        return m.matches() ? Double.valueOf(m.group(1).replace(',', '.')) : null;
    }

    /** An entry without a link is the open book. */
    private static boolean isOpenBook(SeriesPOJO entry, String bookUrl) {
        return entry.getUrl().isEmpty() || Url.samePage(entry.getUrl(), bookUrl);
    }

    private static boolean opensAsBook(String url) {
        String canonical = Url.canonical(url);
        return Provider.parserOf(canonical) != null && !LoadBook.opensAsListing(canonical);
    }

    private static boolean contains(List<SeriesPOJO> books, String url) {
        for (SeriesPOJO book : books) {
            if (Url.samePage(book.getUrl(), url)) {
                return true;
            }
        }
        return false;
    }
}
