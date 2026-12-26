package link.intertop.audiobooks.model;

import link.intertop.audiobooks.App;
import link.intertop.audiobooks.net.SiteHttp;
import link.intertop.audiobooks.pojo.BookPOJO;
import link.intertop.audiobooks.search.PlayableCheck;
import link.intertop.audiobooks.search.Provider;
import link.intertop.audiobooks.search.ProviderPage;
import link.intertop.audiobooks.search.SearchMatcher;
import link.intertop.audiobooks.search.SearchRequest;
import link.intertop.audiobooks.search.SearchUrls;
import io.reactivex.Single;

import java.io.IOException;

/**
 * Book listings and book search: one fetch per page through {@link SiteHttp}, one parser per provider.
 * Parsers are static and take a {@link Document}, so they are tested from saved pages.
 */
public class BooksModel implements link.intertop.audiobooks.interface_pacatge.books.BooksModel {

    @Override
    public Single<ProviderPage<BookPOJO>> getBooks(String url, int page) {
        return Single.fromCallable(() -> listing(url, page));
    }

    @Override
    public ProviderPage<BookPOJO> search(Provider provider, String query, int page) throws IOException {
        String url = SearchUrls.url(provider, SearchUrls.Category.BOOKS, query, page);
        if (url == null) {
            return ProviderPage.empty();
        }
        ProviderPage<BookPOJO> found = provider.parser.searchResults(provider.parser.fetch(url), page);
        SearchRequest asked = SearchRequest.anywhere(query);
        return PlayableCheck.keepFound(App.getInstance(), provider, found, book -> SearchMatcher.isWorth(book, asked));
    }

    /** A page of a listing, without the books its site does not play ({@link PlayableCheck}). */
    public static ProviderPage<BookPOJO> listing(String url, int page) throws IOException {
        Provider provider = Provider.ofUrl(url);
        if (provider == null) {
            return ProviderPage.empty();
        }
        return PlayableCheck.keep(App.getInstance(), provider, provider.parser.loadListing(url, page));
    }
}
