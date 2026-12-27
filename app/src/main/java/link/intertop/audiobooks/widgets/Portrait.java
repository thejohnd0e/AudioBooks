package link.intertop.audiobooks.widgets;

import android.content.Context;
import android.graphics.Matrix;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.GradientDrawable;
import android.util.TypedValue;
import android.view.View;
import android.view.ViewGroup;
import android.widget.ImageView;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.core.graphics.ColorUtils;

import com.bumptech.glide.Glide;
import com.bumptech.glide.load.engine.DiskCacheStrategy;
import com.bumptech.glide.request.target.CustomViewTarget;
import com.bumptech.glide.request.transition.Transition;
import com.bumptech.glide.signature.ObjectKey;

import link.intertop.audiobooks.PaletteBinder;
import link.intertop.audiobooks.R;
import link.intertop.audiobooks.net.WikiArticle;

import java.io.File;

/** Fills layout/author_portrait: the author's photo, the face kept in it, or the initials. */
public final class Portrait {

    /** Of the part of a tall photo that does not fit, as much is cut above: the head is near the top. */
    private static final float ABOVE = 0.18f;

    private Portrait() {
    }

    /** {@code name} as it is shown; the photo is the article's. */
    public static void bind(@NonNull View portrait, @NonNull String name, @NonNull WikiArticle article) {
        File photo = article.photo;
        Context context = portrait.getContext();
        float dp = context.getResources().getDisplayMetrics().density;
        ViewGroup.LayoutParams size = portrait.getLayoutParams();
        GradientDrawable back = new GradientDrawable();
        back.setCornerRadius((size.height > 130 * dp ? 14 : 10) * dp);
        int accent = PaletteBinder.accent(context);
        back.setColor(ColorUtils.blendARGB(PaletteBinder.surface(context), accent, 0.16f));
        portrait.setBackground(back);
        portrait.setClipToOutline(true);

        TextView letters = portrait.findViewById(R.id.portraitInitials);
        letters.setText(initials(name));
        letters.setTextColor(accent);
        letters.setTextSize(TypedValue.COMPLEX_UNIT_PX, size.width * 0.36f);

        ImageView image = portrait.findViewById(R.id.portraitPhoto);
        image.setVisibility(photo == null ? View.GONE : View.VISIBLE);
        if (photo == null) {
            Glide.with(image).clear(image);
            return;
        }
        Glide.with(image).load(photo).signature(new ObjectKey(article.photoTime)).fitCenter()
                .override(size.width * 2, size.height * 2).diskCacheStrategy(DiskCacheStrategy.NONE)
                .into(new CustomViewTarget<ImageView, Drawable>(image) {
                    @Override
                    protected void onResourceCleared(@Nullable Drawable placeholder) {
                        view.setImageDrawable(null);
                    }

                    @Override
                    public void onLoadFailed(@Nullable Drawable error) {
                        view.setVisibility(View.GONE); // the initials are under it
                    }

                    @Override
                    public void onResourceReady(@NonNull Drawable picture, @Nullable Transition<? super Drawable> t) {
                        float w = picture.getIntrinsicWidth(), h = picture.getIntrinsicHeight();
                        if (w <= 0 || h <= 0) {
                            onLoadFailed(null);
                            return;
                        }
                        float scale = Math.max(size.width / w, size.height / h);
                        Matrix place = new Matrix();
                        place.setScale(scale, scale);
                        place.postTranslate((size.width - w * scale) / 2, (size.height - h * scale) * ABOVE);
                        view.setScaleType(ImageView.ScaleType.MATRIX);
                        view.setImageMatrix(place);
                        view.setImageDrawable(picture);
                    }
                });
    }

    /** "Антон Чехов" → "АЧ" */
    @NonNull
    static String initials(@NonNull String name) {
        String[] words = name.trim().split("[\\s.]+");
        String first = words[0], last = words[words.length - 1];
        return (first.isEmpty() ? "" : first.substring(0, 1))
                + (words.length < 2 || last.isEmpty() ? "" : last.substring(0, 1));
    }
}
