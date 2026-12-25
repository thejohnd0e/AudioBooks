package link.intertop.audiobooks.reviews;

import androidx.annotation.NonNull;
import java.io.IOException;

/**
 * Fetches text-book matches and reviews from a single external review provider.
 */
public interface ReviewSourceClient {

    @NonNull
    ReviewSource source();

    @NonNull
    BookReviewPage fetchInitial(@NonNull String bookTitle, @NonNull String bookAuthor) throws IOException;

    @NonNull
    BookReviewPage fetchNextPage(@NonNull BookReviewPage current) throws IOException;
}
