package link.intertop.audiobooks.reviews;

import androidx.annotation.NonNull;

/**
 * Supported external sources for text-book reviews (separate from audiobook site comments).
 */
public enum ReviewSource {
    LITRES("litres", "ЛитРес", 5),
    FANTLAB("fantlab", "Фантлаб", 10),
    LIVELIB("livelib", "LiveLib", 5);

    public final String key;
    public final String displayName;
    public final int ratingScale;

    ReviewSource(@NonNull String key, @NonNull String displayName, int ratingScale) {
        this.key = key;
        this.displayName = displayName;
        this.ratingScale = ratingScale;
    }

    @NonNull
    public static ReviewSource fromKey(String key) {
        if (key != null) {
            for (ReviewSource source : values()) {
                if (source.key.equalsIgnoreCase(key.trim())) {
                    return source;
                }
            }
        }
        return LITRES;
    }
}
