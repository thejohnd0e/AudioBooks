package link.intertop.audiobooks.reviews;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/**
 * Result of fetching reviews for a book from one {@link ReviewSource}.
 */
public final class BookReviewPage {

    @NonNull
    public final ReviewSource source;
    @Nullable
    public final String matchedTitle;
    @Nullable
    public final String matchedAuthor;
    @Nullable
    public final String bookUrl;
    @Nullable
    public final Double bookRating;
    public final int ratingScale;
    public final int ratingsCount;
    @NonNull
    public final List<BookReview> reviews;
    @Nullable
    public final String nextPageToken;
    public final boolean notFound;
    public final boolean blocked;
    @Nullable
    public final String errorMessage;

    public BookReviewPage(
            @NonNull ReviewSource source,
            @Nullable String matchedTitle,
            @Nullable String matchedAuthor,
            @Nullable String bookUrl,
            @Nullable Double bookRating,
            int ratingScale,
            int ratingsCount,
            @NonNull List<BookReview> reviews,
            @Nullable String nextPageToken,
            boolean notFound,
            boolean blocked,
            @Nullable String errorMessage) {
        this.source = source;
        this.matchedTitle = matchedTitle;
        this.matchedAuthor = matchedAuthor;
        this.bookUrl = bookUrl;
        this.bookRating = bookRating;
        this.ratingScale = ratingScale;
        this.ratingsCount = ratingsCount;
        this.reviews = Collections.unmodifiableList(new ArrayList<>(reviews));
        this.nextPageToken = nextPageToken;
        this.notFound = notFound;
        this.blocked = blocked;
        this.errorMessage = errorMessage;
    }

    public static BookReviewPage notFound(@NonNull ReviewSource source, @Nullable String searchUrl) {
        return new BookReviewPage(source, null, null, searchUrl, null,
                source.ratingScale, 0, Collections.emptyList(), null, true, false, null);
    }

    public static BookReviewPage blocked(@NonNull ReviewSource source, @Nullable String fallbackUrl) {
        return new BookReviewPage(source, null, null, fallbackUrl, null,
                source.ratingScale, 0, Collections.emptyList(), null, false, true, null);
    }

    public static BookReviewPage error(
            @NonNull ReviewSource source,
            @Nullable String message,
            @Nullable String fallbackUrl) {
        return new BookReviewPage(source, null, null, fallbackUrl, null,
                source.ratingScale, 0, Collections.emptyList(), null, false, false, message);
    }

    public boolean isSuccess() {
        return !notFound && !blocked && errorMessage == null;
    }

    public boolean hasReviews() {
        return isSuccess() && !reviews.isEmpty();
    }

    @NonNull
    public BookReviewPage appendPage(@NonNull BookReviewPage next) {
        List<BookReview> merged = new ArrayList<>(this.reviews.size() + next.reviews.size());
        merged.addAll(this.reviews);
        merged.addAll(next.reviews);
        return new BookReviewPage(
                source,
                matchedTitle != null ? matchedTitle : next.matchedTitle,
                matchedAuthor != null ? matchedAuthor : next.matchedAuthor,
                bookUrl != null ? bookUrl : next.bookUrl,
                bookRating != null ? bookRating : next.bookRating,
                ratingScale,
                ratingsCount > 0 ? ratingsCount : next.ratingsCount,
                merged,
                next.nextPageToken,
                false,
                false,
                null
        );
    }
}
