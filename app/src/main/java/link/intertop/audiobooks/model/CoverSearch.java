package link.intertop.audiobooks.model;

import androidx.annotation.NonNull;
import link.intertop.audiobooks.pojo.BookPOJO;
import link.intertop.audiobooks.policy.DefaultCover;
import link.intertop.audiobooks.search.Provider;
import link.intertop.audiobooks.search.SearchUrls;
import link.intertop.audiobooks.search.Sources;
import link.intertop.audiobooks.search.TextNorm;
import io.reactivex.Observable;
import io.reactivex.schedulers.Schedulers;
import java.io.IOException;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import java.util.concurrent.TimeUnit;
import java.util.regex.Pattern;

/**
 * Covers of a book on the active sites, its own included: one book search per site, all at once, for any recording of
 * the book (another reader's cover serves as well). A site that fails or is slow gives none.
 */
public final class CoverSearch {

    /** A cover and the site that shows it. */
    public static final class Found {
        public final Provider site;
        public final String url;

        Found(@NonNull Provider site, @NonNull String url) {
            this.site = site;
            this.url = url;
        }
    }

    /** A site's picture for a book without a cover: izib.uk/images/poster.png, …/no-cover2.jpg, …/no-img.png. */
    private static final Pattern STAND_IN = Pattern.compile(
            "/(?:images/poster|no-?(?:cover|poster|image|img|photo)[^/]*|placeholder)\\.[a-z]+(?:\\?.*)?$",
            Pattern.CASE_INSENSITIVE);

    private CoverSearch() {
    }

    /** The covers as the sites answer; completes when all have, never fails. A cover may come twice. */
    @NonNull
    public static Observable<List<Found>> find(@NonNull BookPOJO book) {
        List<Observable<List<Found>>> sites = new ArrayList<>();
        for (Provider site : Sources.active()) {
            if (DefaultCover.replaces(site.server)) {
                continue; // its covers are never requested
            }
            sites.add(Observable.<List<Found>>create(emitter -> {
                try {
                    emitter.onNext(search(site, book));
                    emitter.onComplete();
                } catch (Exception e) {
                    emitter.tryOnError(e); // after a timeout nobody listens: dropped, not a crash
                }
            }).subscribeOn(Schedulers.io()).timeout(Math.max(10, site.requestSeconds()), TimeUnit.SECONDS)
                    .onErrorResumeNext(Observable.<List<Found>>empty()));
        }
        return sites.isEmpty() ? Observable.<List<Found>>empty()
                : Observable.merge(sites, sites.size());
    }

    /** By title and author; a site whose search takes no author with the title finds nothing so: then by title. */
    private static List<Found> search(Provider site, BookPOJO book) throws IOException {
        List<Found> found = page(site, book, OtherSourceModel.query(book.getName(), book.getAutor()));
        return found.isEmpty() && !OtherSourceModel.isBlank(book.getAutor()) ? page(site, book, book.getName().trim())
                : found;
    }

    private static List<Found> page(Provider site, BookPOJO book, String words) throws IOException {
        String url = site.parser.searchUrl(SearchUrls.Category.BOOKS, words, 1);
        return url == null ? new ArrayList<>()
                : covers(site, site.parser.searchResults(site.parser.fetch(url), 1).items, book);
    }

    /** The covers of those of {@code results} that are {@code book}. */
    @NonNull
    static List<Found> covers(@NonNull Provider site, @NonNull List<BookPOJO> results, @NonNull BookPOJO book) {
        Set<String> urls = new LinkedHashSet<>();
        for (BookPOJO result : results) {
            String photo = result.getPhoto();
            if (photo != null && (photo.startsWith("https://") || photo.startsWith("http://"))
                    && !STAND_IN.matcher(photo).find() && !DefaultCover.replaces(photo) && sameWork(result, book)) {
                urls.add(photo);
            }
        }
        List<Found> found = new ArrayList<>();
        for (String url : urls) {
            found.add(new Found(site, url));
        }
        return found;
    }

    /** The same title, editions aside, and an author in common when both name one. */
    static boolean sameWork(@NonNull BookPOJO a, @NonNull BookPOJO b) {
        String title = title(a);
        if (title.isEmpty() || !title.equals(title(b))) {
            return false;
        }
        List<TextNorm.Person> ours = TextNorm.persons(a.getAutor()), theirs = TextNorm.persons(b.getAutor());
        if (ours.isEmpty() || theirs.isEmpty()) {
            return true;
        }
        for (TextNorm.Person one : ours) {
            for (TextNorm.Person other : theirs) {
                if (TextNorm.samePerson(one, other)) {
                    return true;
                }
            }
        }
        return false;
    }

    private static String title(BookPOJO book) {
        String name = book.getName() == null ? "" : book.getName();
        String author = book.getAutor() == null ? "" : book.getAutor();
        return TextNorm.splitEdition(OtherSourceModel.withoutAuthor(name, author))[0];
    }
}
