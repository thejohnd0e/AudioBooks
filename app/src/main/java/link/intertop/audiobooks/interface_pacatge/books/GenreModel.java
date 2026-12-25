package link.intertop.audiobooks.interface_pacatge.books;

import link.intertop.audiobooks.pojo.GenrePOJO;
import link.intertop.audiobooks.search.ProviderPage;

import io.reactivex.Single;

public interface GenreModel {
    /** One page of a genre, author or performer listing at {@code url}. */
    Single<ProviderPage<GenrePOJO>> getBooks(String url, int page);
}
