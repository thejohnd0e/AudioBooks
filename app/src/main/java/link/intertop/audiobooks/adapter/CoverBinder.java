package link.intertop.audiobooks.adapter;

import android.graphics.Bitmap;
import android.graphics.drawable.Drawable;
import android.net.Uri;
import android.widget.ImageView;
import androidx.annotation.NonNull;
import com.bumptech.glide.Glide;
import com.bumptech.glide.RequestBuilder;
import com.bumptech.glide.RequestManager;
import link.intertop.audiobooks.net.Covers;
import link.intertop.audiobooks.policy.CustomCover;
import link.intertop.audiobooks.policy.DefaultCover;
import link.intertop.audiobooks.policy.EmbeddedCover;
import link.intertop.audiobooks.policy.ParentalControl;
import link.intertop.audiobooks.pojo.BookPOJO;
import java.io.File;

/**
 * A book's cover in a view, by the same rules as the lists' cards (BooksListAddapter.bindCover): the parental
 * control's mask first, then the default cover of a book that has none (the one read from the audio when it is
 * known), then the cover file, content URI or the site's URL with its Referer, the default one when that does not
 * load. Unlike the list it does not ask for a cover that is not read yet: it shows the default one.
 */
public final class CoverBinder {

    private CoverBinder() {
    }

    public static void bind(@NonNull ImageView view, @NonNull BookPOJO book) {
        String photo = CustomCover.of(book);
        Drawable mask = ParentalControl.coverMask(view.getContext(), book);
        Drawable gradient = DefaultCover.gradient(view.getContext(), book.getUrl());
        if (mask != null) {
            Glide.with(view).load(mask).into(view);
        } else if (photo == null || photo.isEmpty() || DefaultCover.replaces(photo)) {
            Bitmap read = EmbeddedCover.memory(book.getUrl());
            File saved = read == null ? EmbeddedCover.saved(view.getContext(), book.getUrl()) : null;
            RequestManager glide = Glide.with(view);
            (read != null ? glide.load(read) : saved != null ? glide.load(saved) : glide.load(gradient))
                    .placeholder(gradient).into(view);
        } else {
            RequestBuilder<Drawable> cover = Glide.with(view).load(photo.startsWith("content://") ? Uri.parse(photo)
                    : photo.startsWith("/") || photo.contains(":\\") ? new File(photo) : Covers.glide(photo));
            cover.error(gradient).into(view);
        }
    }
}
