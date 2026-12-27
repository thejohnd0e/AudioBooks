package link.intertop.audiobooks.dialogs;

import android.app.Dialog;
import android.content.Context;
import android.view.View;
import android.widget.TextView;
import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import link.intertop.audiobooks.R;
import link.intertop.audiobooks.model.FavoritePeople;
import link.intertop.audiobooks.policy.Era;
import link.intertop.audiobooks.policy.HiddenBooks;
import link.intertop.audiobooks.policy.HideRules;
import link.intertop.audiobooks.policy.PersonNames;
import link.intertop.audiobooks.pojo.BookPOJO;
import java.util.ArrayList;
import java.util.List;

/**
 * «Не показывать…» in the book long-press sheet: the book, its author, reader or series; for a book that is hidden, what
 * shows it again. The choice goes to {@link HiddenBooks} at once and can be undone from the message about it.
 */
public final class HideBook {

    /** The lists changed: {@code text} says how, {@code undo} puts them back. */
    public interface Changed {
        void onChanged(@NonNull String text, @NonNull Runnable undo);
    }

    /** More of a book's authors or readers than this would be a list of a collection's. */
    private static final int MAX_PEOPLE = 3;

    private interface Action {
        @NonNull
        Runnable run();
    }

    private static final class Choice {
        final String label;
        final String done;
        final Action action;

        Choice(String label, String done, Action action) {
            this.label = label;
            this.done = done;
            this.action = action;
        }
    }

    private HideBook() {
    }

    /** Shows the sheet's row; {@code reason} is why the book is hidden now, null when it is not. */
    public static void bindRow(@NonNull View sheet, @NonNull BookPOJO book, @Nullable HideRules.Reason reason,
            @NonNull Dialog dialog, @NonNull Changed changed) {
        TextView row = sheet.findViewById(R.id.hide);
        row.setText(reason == null ? R.string.hide_row : R.string.hide_row_again);
        row.setVisibility(View.VISIBLE);
        row.setOnClickListener(v -> {
            Context context = v.getContext();
            dialog.dismiss();
            List<Choice> choices = reason == null ? hiding(context, book) : showing(context, book, reason);
            CharSequence[] labels = new CharSequence[choices.size()];
            for (int i = 0; i < labels.length; i++) {
                labels[i] = choices.get(i).label;
            }
            new PaletteDialogBuilder(context)
                    .setTitle(reason == null ? context.getString(R.string.settings_hidden) : reason(context, reason))
                    .setItems(labels, (d, which) -> {
                        Choice choice = choices.get(which);
                        Runnable undo = choice.action.run();
                        changed.onChanged(HiddenBooks.isOn(context) ? choice.done
                                : context.getString(R.string.hide_done_off, choice.done), undo);
                    })
                    .setNegativeButton(R.string.cancel, null)
                    .show();
        });
    }

    private static List<Choice> hiding(@NonNull Context context, @NonNull BookPOJO book) {
        List<Choice> choices = new ArrayList<>();
        choices.add(new Choice(context.getString(R.string.hide_this_book), context.getString(R.string.hide_done_book),
                () -> HiddenBooks.add(context, HiddenBooks.BOOKS, HideRules.book(book))));
        for (String author : people(book.getAutor())) {
            choices.add(new Choice(context.getString(R.string.hide_author, PersonNames.show(author)),
                    context.getString(R.string.hide_done_author, PersonNames.show(author)),
                    () -> HiddenBooks.add(context, HiddenBooks.AUTHORS, author)));
        }
        for (String reader : people(book.getArtist())) {
            choices.add(new Choice(context.getString(R.string.hide_reader, PersonNames.show(reader)),
                    context.getString(R.string.hide_done_reader, PersonNames.show(reader)),
                    () -> HiddenBooks.add(context, HiddenBooks.READERS, reader)));
        }
        String series = HideRules.series(book.getSeries());
        if (!series.isEmpty()) {
            choices.add(new Choice(context.getString(R.string.hide_series_named, series),
                    context.getString(R.string.hide_done_series, series),
                    () -> HiddenBooks.add(context, HiddenBooks.SERIES, series)));
        }
        return choices;
    }

    private static List<Choice> showing(@NonNull Context context, @NonNull BookPOJO book,
            @NonNull HideRules.Reason reason) {
        List<Choice> choices = new ArrayList<>();
        String entry = reason.entry;
        String title = HideRules.bookTitle(HideRules.book(book));
        switch (reason.kind) {
            case BOOK:
                choices.add(back(context, context.getString(R.string.hide_undo_book), title, HiddenBooks.BOOKS, entry));
                break;
            case AUTHOR:
                choices.add(back(context, context.getString(R.string.hide_undo_author, entry), entry,
                        HiddenBooks.AUTHORS, entry));
                break;
            case READER:
                choices.add(back(context, context.getString(R.string.hide_undo_reader, entry), entry,
                        HiddenBooks.READERS, entry));
                break;
            case SERIES:
                choices.add(back(context, context.getString(R.string.hide_undo_series, entry), entry,
                        HiddenBooks.SERIES, entry));
                break;
            default:
                break;
        }
        choices.add(new Choice(context.getString(R.string.keep_book), context.getString(R.string.hide_done_keep, title),
                () -> HiddenBooks.add(context, HiddenBooks.KEPT_BOOKS, HideRules.book(book))));
        if (reason.kind == HideRules.Kind.WORD || reason.kind == HideRules.Kind.GENRE
                || reason.kind == HideRules.Kind.ERA || reason.kind == HideRules.Kind.AUTHOR) {
            for (String author : people(book.getAutor())) {
                if (reason.kind == HideRules.Kind.AUTHOR && HideRules.isOneName(author, entry)) {
                    continue; // to be shown again, see above; another one may be a namesake or a co-author
                }
                choices.add(new Choice(context.getString(R.string.keep_author, author),
                        context.getString(R.string.hide_done_keep, author),
                        () -> HiddenBooks.add(context, HiddenBooks.KEPT_AUTHORS, author)));
            }
        }
        if (reason.kind == HideRules.Kind.WORD) {
            choices.add(back(context, context.getString(R.string.hide_undo_word, entry), entry, HiddenBooks.WORDS, entry));
        } else if (reason.kind == HideRules.Kind.LISTENED) {
            choices.add(new Choice(context.getString(R.string.hide_undo_listened),
                    context.getString(R.string.hide_done_listened), () -> {
                        HiddenBooks.setListened(context, false);
                        return () -> HiddenBooks.setListened(context, true);
                    }));
        } else if (reason.kind == HideRules.Kind.ERA) {
            if (reason.verdict == null) {
                choices.add(back(context, context.getString(R.string.hide_undo_unknown),
                        context.getString(R.string.hide_unknown), HiddenBooks.ERAS, HideRules.UNKNOWN));
            }
            String era = EraDialog.label(context, Era.of(entry));
            choices.add(back(context, context.getString(R.string.hide_undo_era, era), era, HiddenBooks.ERAS, entry));
        } else if (reason.topic != null) {
            String topic = context.getString(reason.topic.title);
            choices.add(new Choice(context.getString(R.string.hide_undo_topic, topic),
                    context.getString(R.string.hide_done_back, topic),
                    () -> HiddenBooks.remove(context, reason.topic)));
        }
        return choices;
    }

    private static Choice back(@NonNull Context context, @NonNull String label, @NonNull String what,
            @NonNull String key, @NonNull String entry) {
        return new Choice(label, context.getString(R.string.hide_done_back, what),
                () -> HiddenBooks.remove(context, key, entry));
    }

    private static List<String> people(@Nullable String field) {
        List<String> people = FavoritePeople.split(field);
        return people.size() > MAX_PEOPLE ? people.subList(0, MAX_PEOPLE) : people;
    }

    /** "Скрыто: автор Иван Петров". */
    @NonNull
    public static String reason(@NonNull Context context, @NonNull HideRules.Reason reason) {
        switch (reason.kind) {
            case AUTHOR:
                return context.getString(R.string.hide_reason_author, reason.entry);
            case READER:
                return context.getString(R.string.hide_reason_reader, reason.entry);
            case SERIES:
                return context.getString(R.string.hide_reason_series, reason.entry);
            case LISTENED:
                return context.getString(R.string.hide_reason_listened);
            case WORD:
                return context.getString(R.string.hide_reason_word, reason.entry);
            case GENRE:
                String topic = reason.topic == null ? "" : context.getString(reason.topic.title);
                return reason.word == null ? context.getString(R.string.hide_reason_topic, topic)
                        : context.getString(R.string.hide_reason_topic_word, topic, reason.word);
            case ERA:
                String era = EraDialog.label(context, Era.of(reason.entry));
                return reason.verdict == null ? context.getString(R.string.hide_reason_era_unknown, era)
                        : reason.verdict.year != 0
                        ? context.getString(R.string.hide_reason_era_year, era, reason.verdict.year)
                        : reason.verdict.born > 0
                        ? context.getString(R.string.hide_reason_era_born, era, reason.verdict.born)
                        : context.getString(R.string.hide_reason_era, era);
            default:
                return context.getString(R.string.hide_reason_book);
        }
    }
}
