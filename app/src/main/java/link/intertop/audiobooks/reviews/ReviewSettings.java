package link.intertop.audiobooks.reviews;

import android.content.SharedPreferences;
import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import java.util.ArrayList;
import java.util.List;

/**
 * Preference keys and resolution rules for book review sources.
 */
public final class ReviewSettings {

    public static final String KEY_PRIORITY = "review_source_priority";
    public static final String KEY_LITRES = "review_source_litres";
    public static final String KEY_FANTLAB = "review_source_fantlab";
    public static final String KEY_LIVELIB = "review_source_livelib";

    private ReviewSettings() {
    }

    public static boolean isEnabled(@Nullable SharedPreferences prefs, @NonNull ReviewSource source) {
        if (prefs == null) {
            return true;
        }
        switch (source) {
            case LITRES:
                return prefs.getBoolean(KEY_LITRES, true);
            case FANTLAB:
                return prefs.getBoolean(KEY_FANTLAB, true);
            case LIVELIB:
                return prefs.getBoolean(KEY_LIVELIB, true);
            default:
                return true;
        }
    }

    @NonNull
    public static ReviewSource priority(@Nullable SharedPreferences prefs) {
        if (prefs == null) {
            return ReviewSource.LITRES;
        }
        return ReviewSource.fromKey(prefs.getString(KEY_PRIORITY, ReviewSource.LITRES.key));
    }

    @NonNull
    public static List<ReviewSource> orderedEnabled(@Nullable SharedPreferences prefs) {
        List<ReviewSource> result = new ArrayList<>();
        ReviewSource prio = priority(prefs);
        if (isEnabled(prefs, prio)) {
            result.add(prio);
        }
        for (ReviewSource source : ReviewSource.values()) {
            if (source != prio && isEnabled(prefs, source)) {
                result.add(source);
            }
        }
        return result;
    }

    public static boolean isAnyEnabled(@Nullable SharedPreferences prefs) {
        for (ReviewSource source : ReviewSource.values()) {
            if (isEnabled(prefs, source)) {
                return true;
            }
        }
        return false;
    }
}
