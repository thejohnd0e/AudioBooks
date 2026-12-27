package link.intertop.audiobooks.widgets;

import android.content.Context;
import android.graphics.Matrix;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.GradientDrawable;
import android.view.View;
import android.view.ViewGroup;
import android.widget.ImageView;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.core.graphics.ColorUtils;
import androidx.preference.PreferenceManager;

import com.bumptech.glide.Glide;
import com.bumptech.glide.load.engine.DiskCacheStrategy;
import com.bumptech.glide.request.target.CustomViewTarget;
import com.bumptech.glide.request.transition.Transition;
import com.bumptech.glide.signature.ObjectKey;

import link.intertop.audiobooks.PaletteBinder;
import link.intertop.audiobooks.R;
import link.intertop.audiobooks.net.WikiArticle;

import java.io.File;

/** Fills layout/author_portrait: the author's photo, the face kept in it; without one there is nothing to show. */
public final class Portrait {

    /** The setting "Фото автора": the block and the card with photos, shown unless switched off. */
    public static final String PREF = "author_photo";

    /** Of the part of a tall photo that does not fit, as much is cut above: the head is near the top. */
    private static final float ABOVE = 0.18f;

    private Portrait() {
    }

    /** Whether the user wants photos. */
    public static boolean shown(@NonNull Context context) {
        return PreferenceManager.getDefaultSharedPreferences(context).getBoolean(PREF, true);
    }

    /** The photo of the article; gone without one. */
    public static void bind(@NonNull View portrait, @NonNull WikiArticle article) {
        File photo = article.photo;
        portrait.setVisibility(photo == null ? View.GONE : View.VISIBLE);
        ImageView image = portrait.findViewById(R.id.portraitPhoto);
        if (photo == null) {
            Glide.with(image).clear(image);
            return;
        }
        Context context = portrait.getContext();
        float dp = context.getResources().getDisplayMetrics().density;
        ViewGroup.LayoutParams size = portrait.getLayoutParams();
        GradientDrawable back = new GradientDrawable();
        back.setCornerRadius((size.height > 130 * dp ? 14 : 10) * dp);
        back.setColor(ColorUtils.blendARGB(PaletteBinder.surface(context), PaletteBinder.accent(context), 0.16f));
        portrait.setBackground(back);
        portrait.setClipToOutline(true);

        Glide.with(image).load(photo).signature(new ObjectKey(article.photoTime)).fitCenter()
                .override(size.width * 2, size.height * 2).diskCacheStrategy(DiskCacheStrategy.NONE)
                .into(new CustomViewTarget<ImageView, Drawable>(image) {
                    @Override
                    protected void onResourceCleared(@Nullable Drawable placeholder) {
                        view.setImageDrawable(null);
                    }

                    @Override
                    public void onLoadFailed(@Nullable Drawable error) {
                        portrait.setVisibility(View.GONE);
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
}
