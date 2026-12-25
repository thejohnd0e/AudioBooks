package link.intertop.audiobooks.reviews;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

/**
 * Single text-book review from an external source.
 */
public final class BookReview {

    @NonNull
    public final String author;
    @NonNull
    public final String date;
    @Nullable
    public final Double rating;
    public final int ratingScale;
    @Nullable
    public final String title;
    @NonNull
    public final String text;
    public final int likes;
    @NonNull
    public final ReviewSource source;

    public BookReview(
            @NonNull String author,
            @NonNull String date,
            @Nullable Double rating,
            int ratingScale,
            @Nullable String title,
            @NonNull String text,
            int likes,
            @NonNull ReviewSource source) {
        this.author = author;
        this.date = date;
        this.rating = rating;
        this.ratingScale = ratingScale;
        this.title = title;
        this.text = text;
        this.likes = likes;
        this.source = source;
    }
}
