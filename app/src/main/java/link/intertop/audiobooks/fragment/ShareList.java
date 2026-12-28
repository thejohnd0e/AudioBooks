package link.intertop.audiobooks.fragment;

import android.view.View;
import androidx.annotation.NonNull;
import com.google.android.material.color.MaterialColors;
import link.intertop.audiobooks.PaletteBinder;
import link.intertop.audiobooks.R;
import link.intertop.audiobooks.activity.BookActivity;
import link.intertop.audiobooks.activity.BookLinks;

/** «Поделиться» of a book's page: the ways to do it ({@link BookLinks}) open downwards from the big button. */
final class ShareList extends FoldList {

    ShareList(@NonNull DescriptionBookFragment page, @NonNull View view) {
        super(page, view, view.findViewById(R.id.btnShareBook), view.findViewById(R.id.shareCard),
                view.findViewById(R.id.shareList), false);
        button.setOnClickListener(v -> {
            BookActivity book = (BookActivity) page.requireActivity();
            if (!isOpen() && BookLinks.ways(book.getBook()).size() == 1) {
                book.share(BookLinks.ways(book.getBook()).get(0)); // nothing to choose from
            } else {
                toggle();
            }
        });
        tell();
    }

    @Override
    void fill() {
        BookActivity book = (BookActivity) page.requireActivity();
        int color = MaterialColors.getColor(list, R.attr.colorPrimaryText);
        for (BookLinks.Way way : BookLinks.ways(book.getBook())) {
            row(book.getString(way.name), color, way.icon, PaletteBinder.accent(book), v -> {
                toggle();
                book.share(way);
            });
        }
        middle();
    }
}
