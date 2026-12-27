package link.intertop.audiobooks.adapter;

import android.content.Context;
import android.text.SpannableString;
import android.text.Spanned;
import android.text.style.ForegroundColorSpan;
import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import com.google.android.material.color.MaterialColors;
import link.intertop.audiobooks.R;
import link.intertop.audiobooks.download.SeriesShelf;
import link.intertop.audiobooks.model.FavoritePeople;
import link.intertop.audiobooks.model.SeriesNumbers;
import link.intertop.audiobooks.pojo.BookPOJO;
import link.intertop.audiobooks.policy.PersonNames;

/**
 * Favourite authors, readers and followed series in the lists, in the colour the book's page marks them with: the eye
 * catches them while the list runs by.
 */
public final class FavoriteText {

    /** Wider than a space, and no place to break the line. */
    static final String APART = "\u00A0\u2002";

    private FavoriteText() {
    }

    /** {@code field} (people, or a series) with the followed ones coloured, people in the listener's order of names. */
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
        String shown = LikedNames.arrange(PersonNames.show(field), liked);
        return paint(shown, LikedNames.places(LikedNames.flags(shown, liked), shown), color(context));
    }

    /** «Книга 3 · Глубина»: the place, where it is known, first, so that a long name does not push it off the row. */
    @NonNull
    static CharSequence series(@NonNull Context context, @NonNull BookPOJO book) {
        String name = SeriesShelf.nameOf(book.getSeries()), number = SeriesNumbers.of(book);
        if (name == null) {
            return book.getSeries() == null ? "" : book.getSeries().trim();
        }
        CharSequence painted = of(context, FavoritePeople.SERIES, number == null ? book.getSeries().trim() : name);
        return number == null ? painted : new android.text.SpannableStringBuilder(context.getString(
                number.indexOf('–') > 0 ? R.string.series_places : R.string.series_place, number))
                .append(" · ").append(painted);
    }

    /** «Читает Имя»: the word pale and apart, so that it is not taken for a part of the name. */
    @NonNull
    public static CharSequence read(@NonNull Context context, @Nullable String field) {
        CharSequence names = of(context, FavoritePeople.READER, field);
        if (names == null || names.length() == 0) {
            return "";
        }
        android.text.SpannableStringBuilder line = new android.text.SpannableStringBuilder(
                context.getString(readsWord(names.toString())));
        line.setSpan(new ForegroundColorSpan(MaterialColors.getColor(context, R.attr.subTextColor, 0xFF7F8A83)), 0,
                line.length(), Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
        return line.append(APART).append(names);
    }

    /** «Читает», of several readers «Читают». */
    @androidx.annotation.StringRes
    public static int readsWord(@NonNull String readers) {
        return LikedNames.several(readers) ? R.string.read : R.string.reads;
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
