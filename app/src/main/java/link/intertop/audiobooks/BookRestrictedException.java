package link.intertop.audiobooks;

/**
 * The source does not play the book in the listener's country: to look for it on other sites, as for a book taken down,
 * but not kept as one, as another route to the site may open it.
 */
public class BookRestrictedException extends BookRemovedException {

    public BookRestrictedException(String url) {
        super(url);
    }
}
