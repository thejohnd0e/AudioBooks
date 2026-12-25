package link.intertop.audiobooks.download;

import android.content.Context;
import android.util.Log;
import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import link.intertop.audiobooks.Url;
import link.intertop.audiobooks.model.BooksDBModel;
import link.intertop.audiobooks.pojo.BookPOJO;
import link.intertop.audiobooks.pojo.SeriesPOJO;
import io.reactivex.schedulers.Schedulers;
import java.util.ArrayList;
import java.util.List;
import java.util.regex.Pattern;

/**
 * A whole series put on a shelf at once. A shelf holds favourites, and a favourite is a book's card, while the list of
 * a series tells only a name, a cover and a link. So the books are put there with what the list tells, and the rest of
 * each card (author, reader, genre, length, annotation) is read from the book's page afterwards, one page at a time.
 */
public final class SeriesShelf {

    private static final String TAG = "SeriesShelf";
    /** Between two book pages of a site, as when a series is queued for download. */
    private static final long PAUSE_MS = 1_500;

    /** The book's place some sites write after the name of its series: «Гарри Поттер (1)», «Ведьмак #3». */
    private static final Pattern PLACE = Pattern.compile("\\s*(?:\\(\\s*[#№]?\\s*\\d{1,3}(?:[.,]\\d+)?\\s*\\)|[#№]\\s*\\d{1,3})\\s*$");

    private SeriesShelf() {
    }

    /** The series' name without the place of one book in it; null for none. */
    @Nullable
    public static String nameOf(@Nullable String series) {
        String name = series == null ? "" : PLACE.matcher(series).replaceFirst("").trim();
        return name.isEmpty() ? null : name;
    }

    /**
     * The cards of the series' books in its order ({@link SeriesDownloader#books}): the {@code open} book's own, the
     * others made of their entries, with the name of the series the open book has.
     */
    @NonNull
    public static List<BookPOJO> cards(@NonNull BookPOJO open, @NonNull List<SeriesPOJO> series) {
        List<BookPOJO> cards = new ArrayList<>();
        for (String url : SeriesDownloader.books(open.getUrl(), series)) {
            if (url.equals(open.getUrl())) {
                cards.add(open);
                continue;
            }
            for (SeriesPOJO entry : series) {
                if (!entry.getUrl().isEmpty() && !entry.getName().trim().isEmpty()
                        && (url.equals(Url.canonical(entry.getUrl())) || Url.samePage(url, entry.getUrl()))) {
                    BookPOJO card = new BookPOJO();
                    card.setUrl(url);
                    card.setName(entry.getName().trim());
                    card.setPhoto(entry.getPhoto());
                    card.setSeries(nameOf(open.getSeries()));
                    card.setUrlSeries(open.getUrlSeries());
                    cards.add(card);
                    break;
                }
            }
        }
        return cards;
    }

    /**
     * Reads the rest of the cards that are favourites and have only what a series' list tells. Best effort, in the
     * background: a page not read leaves its card as it is.
     */
    public static void fillIn(@NonNull Context context, @NonNull List<BookPOJO> cards) {
        BooksDBModel books = new BooksDBModel(context.getApplicationContext());
        List<String> urls = new ArrayList<>();
        for (BookPOJO card : cards) {
            urls.add(card.getUrl());
        }
        Schedulers.io().scheduleDirect(() -> {
            try {
                urls.removeIf(url -> !isBare(books.getFavorite(url)));
                SeriesDownloader.queueAll(urls, new SeriesDownloader.Steps() {
                    @Override
                    public int queue(String url) {
                        BookPOJO full = BookPOJO.getDescription(url).blockingFirst();
                        BookPOJO card = books.getFavorite(url);
                        if (isBare(card)) { // not taken off the favourites, nor opened and filled in, meanwhile
                            books.addFavorite(merge(card, full));
                        }
                        return 1;
                    }

                    @Override
                    public boolean stopped() {
                        return false;
                    }

                    @Override
                    public void done(int count) {
                    }

                    @Override
                    public void pause() throws InterruptedException {
                        Thread.sleep(PAUSE_MS);
                    }
                });
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
            } catch (RuntimeException e) {
                Log.w(TAG, "cards of a series not filled in", e);
            }
        });
    }

    /** A card made of a series' list: nobody is named on it. */
    static boolean isBare(@Nullable BookPOJO card) {
        return card != null && blank(card.getAutor()) && blank(card.getArtist()) && blank(card.getTime())
                && blank(card.getGenre()) && blank(card.getDesc());
    }

    /** The page's card at the address the shelf knows, keeping what only the list told. */
    @NonNull
    static BookPOJO merge(@NonNull BookPOJO card, @NonNull BookPOJO page) {
        page.setUrl(card.getUrl());
        if (blank(page.getPhoto())) {
            page.setPhoto(card.getPhoto());
        }
        if (blank(page.getSeries())) {
            page.setSeries(card.getSeries());
            page.setUrlSeries(card.getUrlSeries());
        }
        return page;
    }

    private static boolean blank(@Nullable String text) {
        return text == null || text.trim().isEmpty();
    }
}
