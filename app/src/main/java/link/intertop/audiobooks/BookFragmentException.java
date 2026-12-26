package link.intertop.audiobooks;

/**
 * The source keeps only a trial of the book, the rest is sold elsewhere (LitRes): to look for it on other sites, as for
 * a book taken down, but told as what it is.
 */
public class BookFragmentException extends BookRemovedException {

    public BookFragmentException(String url) {
        super(url);
    }
}
