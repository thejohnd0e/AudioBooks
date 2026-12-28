package link.intertop.audiobooks.activity;

import android.app.Activity;
import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.os.Build;
import android.widget.Toast;
import androidx.annotation.DrawableRes;
import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.annotation.StringRes;
import link.intertop.audiobooks.R;
import link.intertop.audiobooks.Url;
import link.intertop.audiobooks.dialogs.QrDialog;
import link.intertop.audiobooks.pojo.BookPOJO;
import link.intertop.audiobooks.policy.PersonNames;
import link.intertop.audiobooks.util.BookHeader;
import link.intertop.audiobooks.util.DeletionPlanner;
import link.intertop.audiobooks.util.ShareLink;
import link.intertop.audiobooks.util.Tv;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;

/**
 * «Поделиться» of a book: the same ways from the button of its page and from the ⋮ menu. A link sent back opens the book
 * by a tap, or pasted into the search ({@link LoadBook}).
 */
public final class BookLinks {

    /** A way to share a book. */
    public enum Way {
        SEND(R.string.book_link_send, R.drawable.ic_bar_share),
        QR(R.string.book_link_qr, R.drawable.ic_qr_code),
        COPY(R.string.book_link_copy, R.drawable.ic_file_copy);

        @StringRes
        public final int name;
        @DrawableRes
        public final int icon;

        Way(int name, int icon) {
            this.name = name;
            this.icon = icon;
        }
    }

    private BookLinks() {
    }

    /** What can be done with the book; one of the user's own files has no page: nothing to copy or to show as a code. */
    @NonNull
    public static List<Way> ways(@NonNull BookPOJO book) {
        return DeletionPlanner.hasNoPage(Url.canonical(book.getUrl())) ? Collections.singletonList(Way.SEND)
                : Arrays.asList(Way.values());
    }

    static void share(@NonNull Activity a, @NonNull BookPOJO book, @NonNull Way way) {
        String url = Url.canonical(book.getUrl()); // a former host is shared as the current one
        if (way == Way.SEND) {
            send(a, book);
        } else if (way == Way.QR) {
            QrDialog.show(a, book.getName(), R.string.book_qr_text,
                    ShareLink.ofQr(url, book.getName(), book.getAutor(), book.getArtist()));
        } else {
            copy(a, book.getName(),
                    ShareLink.of(url, book.getName(), book.getAutor(), book.getArtist(), book.getPhoto()));
        }
    }

    /**
     * The book to a friend, by the app the user picks. A book of the user's own files has no page to open: what it is
     * is told, and where the app is.
     */
    private static void send(@NonNull Activity a, @NonNull BookPOJO book) {
        String url = Url.canonical(book.getUrl());
        boolean own = DeletionPlanner.hasNoPage(url);
        String name = BookHeader.title(book.getAutor(), book.getName()); // as on the page
        String link = own ? ShareLink.APP
                : ShareLink.of(url, book.getName(), book.getAutor(), book.getArtist(), book.getPhoto());
        Intent send = new Intent(Intent.ACTION_SEND).setType("text/plain")
                .putExtra(Intent.EXTRA_TEXT, message(name,
                        line(a, R.string.book_share_author, PersonNames.show(book.getAutor())),
                        line(a, R.string.book_share_reader, PersonNames.show(book.getArtist())),
                        a.getString(own ? R.string.book_share_app_own : R.string.book_share_app), link))
                .putExtra(Intent.EXTRA_SUBJECT, name);
        a.startActivity(Intent.createChooser(send, a.getString(R.string.book_share_button)).putExtra(Intent.EXTRA_EXCLUDE_COMPONENTS,
                new ComponentName[] {new ComponentName(a, LoadBook.class)})); // which opens a book sent to the app
    }

    /** «Поделиться» of the ⋮ menu. A TV has nothing to send with: a phone reads the link from its screen. */
    static void show(@NonNull Activity a, @NonNull BookPOJO book) {
        List<Way> ways = ways(book);
        if (Tv.is(a)) {
            if (ways.contains(Way.QR)) {
                share(a, book, Way.QR);
            } else {
                QrDialog.showApp(a);
            }
            return;
        }
        if (ways.size() == 1) {
            share(a, book, ways.get(0)); // nothing to choose from
            return;
        }
        CharSequence[] labels = new CharSequence[ways.size()];
        for (int i = 0; i < labels.length; i++) {
            labels[i] = a.getString(ways.get(i).name);
        }
        new link.intertop.audiobooks.dialogs.PaletteDialogBuilder(a)
                .setTitle(R.string.book_share_button)
                .setItems(labels, (d, which) -> share(a, book, ways.get(which)))
                .show();
    }

    /** The labelled {@code value}; null when the site does not name it. */
    @Nullable
    private static String line(Context context, int template, @Nullable String value) {
        return value == null || value.trim().isEmpty() ? null : context.getString(template, value.trim());
    }

    /**
     * The text sent to a friend, who may not have the app: what the book is and the link of its page on the app's site
     * ({@link ShareLink}), which opens the book in the app or offers to install it. The whole text pasted into the
     * app's search opens the book too ({@link LoadBook#linkIn}).
     */
    static String message(@Nullable String name, @Nullable String author, @Nullable String reader,
            @NonNull String invite, @NonNull String link) {
        StringBuilder text = new StringBuilder();
        if (name != null && !name.trim().isEmpty()) {
            text.append("\uD83C\uDFA7 ").append(name.trim()).append('\n'); // the headphones emoji
        }
        if (author != null) {
            text.append(author).append('\n');
        }
        if (reader != null) {
            text.append(reader).append('\n');
        }
        if (text.length() > 0) {
            text.append('\n');
        }
        return text.append(invite).append('\n').append(link).toString();
    }

    private static void copy(Context context, @Nullable String label, String url) {
        ClipboardManager clipboard = (ClipboardManager) context.getSystemService(Context.CLIPBOARD_SERVICE);
        if (clipboard == null) {
            return;
        }
        clipboard.setPrimaryClip(ClipData.newPlainText(label, url));
        // Android 13+ confirms a copy itself
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) {
            Toast.makeText(context, R.string.copied, Toast.LENGTH_SHORT).show();
        }
    }
}
