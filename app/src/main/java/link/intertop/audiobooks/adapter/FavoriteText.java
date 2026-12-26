package link.intertop.audiobooks.adapter;

import android.content.Context;
import android.text.SpannableString;
import android.text.Spanned;
import android.text.style.ForegroundColorSpan;
import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import com.google.android.material.color.MaterialColors;
import link.intertop.audiobooks.R;
import link.intertop.audiobooks.model.FavoritePeople;

/**
 * Favourite authors, readers and followed series in the lists, in the colour the book's page marks them with: the eye
 * catches them while the list runs by.
 */
public final class FavoriteText {

    private FavoriteText() {
    }

    /** {@code field} (people, or a series) with the followed ones coloured; the field itself when there are none. */
    @Nullable
    public static CharSequence of(@NonNull Context context, int kind, @Nullable String field) {
        if (field == null || field.isEmpty()) {
            return field;
        }
        if (kind == FavoritePeople.SERIES) {
            return FavoritePeople.get(context).has(kind, field)
                    ? paint(field, java.util.Collections.singletonList(new int[]{0, field.length()}), color(context))
                    : field;
        }
        LikedNames.Liked liked = liked(context, kind);
        String shown = LikedNames.arrange(field, liked);
        return paint(shown, LikedNames.places(LikedNames.flags(shown, liked), shown), color(context));
    }

    @NonNull
    static LikedNames.Liked liked(@NonNull Context context, int kind) {
        FavoritePeople favorites = FavoritePeople.get(context);
        return favorites.count(kind) == 0 ? name -> false : name -> favorites.has(kind, name);
    }

    static int color(@NonNull Context context) {
        return MaterialColors.getColor(context, R.attr.favoriteColor, 0xFFFFB74D);
    }

    @NonNull
    static CharSequence paint(@NonNull String text, @NonNull java.util.List<int[]> places, int color) {
        if (places.isEmpty()) {
            return text;
        }
        SpannableString painted = new SpannableString(text);
        for (int[] place : places) {
            painted.setSpan(new ForegroundColorSpan(color), place[0], place[1], Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
        }
        return painted;
    }
}
