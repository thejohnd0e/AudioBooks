package link.intertop.audiobooks.dialogs;

import android.app.Activity;
import android.content.res.Resources;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.GradientDrawable;
import android.os.SystemClock;
import android.text.TextUtils;
import android.util.Log;
import android.util.TypedValue;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.appcompat.app.AlertDialog;
import androidx.appcompat.content.res.AppCompatResources;
import androidx.core.content.ContextCompat;
import androidx.core.graphics.ColorUtils;
import androidx.core.graphics.drawable.DrawableCompat;

import com.bumptech.glide.Glide;
import link.intertop.audiobooks.Consts;
import link.intertop.audiobooks.PaletteBinder;
import link.intertop.audiobooks.R;
import link.intertop.audiobooks.Url;
import link.intertop.audiobooks.fragment.SourceTexts;
import link.intertop.audiobooks.search.BookAvailability;
import link.intertop.audiobooks.search.BookAvailability.Result;
import link.intertop.audiobooks.search.BookAvailability.State;
import link.intertop.audiobooks.search.BookAvailability.Summary;
import link.intertop.audiobooks.search.SearchGrouper;
import link.intertop.audiobooks.search.SearchGrouper.Narration;
import link.intertop.audiobooks.search.SearchGrouper.Offer;
import link.intertop.audiobooks.search.SourceInfo;
import link.intertop.audiobooks.util.RussianResources;
import link.intertop.audiobooks.util.Tv;

import io.reactivex.android.schedulers.AndroidSchedulers;
import io.reactivex.disposables.Disposable;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * The recordings of one work, numbered, each with the sites that carry it; a site opens its card. While it is open the
 * sites are asked whether the book is still there ({@link BookAvailability}): each row says so as its answer comes, and
 * once all sites of a recording have answered those that do not play it leave the list, the recording too when none is
 * left. Any row can be chosen at any moment.
 */
public final class NarrationsDialog {

    /** Takes the card the listener chose. */
    public interface OnChosen {
        void open(String url);
    }

    private static final String TAG = "NarrationsDialog";
    private static final int FILL_ALPHA = 38;
    /** A touch this soon after the rows moved was meant for the row that stood there. */
    private static final long MOVED_MS = 400;

    private final Activity activity;
    private final List<Narration> narrations;
    private final OnChosen chosen;
    private final List<Offer> offers = new ArrayList<>();
    private final Map<String, Result> results = new HashMap<>();
    private final Map<String, View> rows = new HashMap<>();
    /** Each recording's part of the list, and the URLs of its rows as they stand. */
    private final Map<Narration, LinearLayout> blocks = new HashMap<>();
    private final Map<Narration, List<String>> shown = new HashMap<>();
    /** The recordings as they stand. */
    private List<Narration> order = new ArrayList<>();
    private final LinearLayout list;
    private final TextView subtitle;
    private final TextView summary;
    private final AlertDialog dialog;
    /** Offline nothing is asked and the rows say nothing. */
    private final boolean checks;
    private final int href;
    private final int muted;
    private long movedAt;
    @Nullable
    private Disposable checking;

    public NarrationsDialog(@NonNull Activity activity, @Nullable String title, @NonNull List<Narration> narrations,
            @NonNull OnChosen chosen) {
        this.activity = activity;
        this.narrations = narrations;
        this.chosen = chosen;
        href = PaletteBinder.accent(activity);
        muted = color(R.attr.subTextColor);
        checks = !Consts.isOffline(activity);
        for (Narration n : narrations) {
            for (Offer o : n.offers) {
                offers.add(o);
                Result known = BookAvailability.known(activity, o.url());
                results.put(o.url(), known != null ? known : Result.CHECKING);
            }
        }
        View head = activity.getLayoutInflater().inflate(R.layout.search_narrations_title, null);
        ((TextView) head.findViewById(R.id.narrationsTitle)).setText(
                title == null ? activity.getString(R.string.search_narrations_title) : title);
        subtitle = head.findViewById(R.id.narrationsSubtitle);
        summary = head.findViewById(R.id.narrationsState);
        summary.setVisibility(checks ? View.VISIBLE : View.GONE);
        list = new LinearLayout(activity);
        list.setOrientation(LinearLayout.VERTICAL);
        list.setPadding(0, 0, 0, dp(8));
        ScrollView scroll = new ScrollView(activity);
        scroll.addView(list);
        dialog = new PaletteDialogBuilder(activity)
                .setCustomTitle(head)
                .setView(scroll)
                .setNegativeButton(R.string.close, null)
                .setOnDismissListener(d -> stop())
                .create();
    }

    public void show() {
        render();
        showSummary();
        dialog.show();
        if (Tv.is(activity) && !order.isEmpty()) {
            focus(shown.get(order.get(0)).get(0)); // a remote starts at the first site, not at «Закрыть»
        }
        if (!checks) {
            return;
        }
        List<Offer> asked = new ArrayList<>();
        for (Offer o : offers) {
            if (results.get(o.url()) == Result.CHECKING) {
                asked.add(o);
            }
        }
        if (!asked.isEmpty()) {
            checking = BookAvailability.check(asked)
                    .observeOn(AndroidSchedulers.mainThread())
                    .subscribe(this::onChecked, e -> Log.e(TAG, "check", e));
        }
    }

    public void dismiss() {
        stop();
        dialog.dismiss();
    }

    private void stop() {
        if (checking != null) {
            checking.dispose();
            checking = null;
        }
    }

    private void onChecked(BookAvailability.Checked checked) {
        results.put(checked.url, checked.result);
        BookAvailability.learn(activity, checked.url, checked.result);
        View row = rows.get(checked.url);
        if (row != null) {
            showState(row, checked.url);
        }
        for (Narration n : narrations) {
            if (holds(n, checked.url) && checked(n) && !urls(playable(n.offers)).equals(shown.get(n))) {
                // the recording's sites without the book go at once, not one by one under the finger
                render();
                movedAt = SystemClock.uptimeMillis();
            }
        }
        showSummary();
    }

    private static boolean holds(Narration n, String url) {
        for (Offer o : n.offers) {
            if (o.url().equals(url)) {
                return true;
            }
        }
        return false;
    }

    private boolean checked(Narration n) {
        for (Offer o : n.offers) {
            if (results.get(o.url()) == Result.CHECKING) {
                return false;
            }
        }
        return true;
    }

    private static List<String> urls(List<Offer> offers) {
        List<String> urls = new ArrayList<>();
        for (Offer o : offers) {
            urls.add(o.url());
        }
        return urls;
    }

    private boolean removed(Offer o) {
        Result r = results.get(o.url());
        return checks && r != null && r.state == State.REMOVED;
    }

    /** {@code offers} without those whose site does not play the book. */
    private List<Offer> playable(List<Offer> offers) {
        List<Offer> out = new ArrayList<>();
        for (Offer o : offers) {
            if (!removed(o)) {
                out.add(o);
            }
        }
        return out;
    }

    /** The recordings some site still plays, or may play. */
    private List<Narration> playable() {
        List<Narration> out = new ArrayList<>();
        for (Narration n : narrations) {
            if (!playable(n.offers).isEmpty()) {
                out.add(n);
            }
        }
        return out;
    }

    /** Draws the recordings anew; a remote's focus stays on its site, or goes to the first one when that one is gone. */
    private void render() {
        String focused = focused();
        order = playable();
        list.removeAllViews();
        rows.clear();
        blocks.clear();
        for (Narration n : order) {
            LinearLayout block = new LinearLayout(activity);
            block.setOrientation(LinearLayout.VERTICAL);
            blocks.put(n, block);
            list.addView(block);
            fill(n);
        }
        if (focused != null && !rows.containsKey(focused) && !order.isEmpty()) {
            focused = shown.get(order.get(0)).get(0);
        }
        focus(focused);
    }

    /** One recording: a full line parts it from the one above, a short one its sites. */
    private void fill(Narration n) {
        LinearLayout block = blocks.get(n);
        if (block == null) {
            return;
        }
        LayoutInflater inflater = activity.getLayoutInflater();
        int line = ColorUtils.setAlphaComponent(muted, 64);
        int at = order.indexOf(n);
        block.removeAllViews();
        if (at > 0) {
            block.addView(divider(line, dp(24)));
        }
        block.addView(header(inflater, n, at + 1));
        List<Offer> sites = playable(n.offers);
        for (int i = 0; i < sites.size(); i++) {
            if (i > 0) {
                block.addView(divider(line, dp(64))); // under the site names, past the icons
            }
            Offer o = sites.get(i);
            View row = siteRow(inflater, o);
            row.setOnClickListener(v -> {
                if (SystemClock.uptimeMillis() - movedAt < MOVED_MS) {
                    return;
                }
                dialog.dismiss();
                chosen.open(o.url());
            });
            rows.put(o.url(), row);
            showState(row, o.url());
            block.addView(row);
        }
        shown.put(n, urls(sites));
    }

    /** The URL of the row with a remote's focus, or null. */
    @Nullable
    private String focused() {
        for (Map.Entry<String, View> e : rows.entrySet()) {
            if (e.getValue().isFocused()) {
                return e.getKey();
            }
        }
        return null;
    }

    private void focus(@Nullable String url) {
        View row = url == null ? null : rows.get(url);
        if (row != null) {
            row.requestFocus();
        }
    }

    /** A recording: its number, reader, and what is known of it. */
    private View header(LayoutInflater inflater, Narration n, int number) {
        View header = inflater.inflate(R.layout.search_narration_header, list, false);
        TextView badgeText = header.findViewById(R.id.narrationNumber);
        badgeText.setText(String.valueOf(number));
        badgeText.setTextColor(href);
        GradientDrawable badge = new GradientDrawable();
        badge.setShape(GradientDrawable.OVAL);
        badge.setColor(ColorUtils.setAlphaComponent(href, FILL_ALPHA));
        badgeText.setBackground(badge);
        String reader = n.best.book.getArtist();
        reader = reader == null || reader.trim().isEmpty() ? activity.getString(R.string.search_reader_unknown)
                : reader.trim();
        ((TextView) header.findViewById(R.id.narrationReader)).setText(link.intertop.audiobooks.adapter.FavoriteText.of(
                activity, link.intertop.audiobooks.model.FavoritePeople.READER, reader));
        List<String> facts = new ArrayList<>();
        List<Offer> offers = playable(n.offers);
        int sites = SearchGrouper.sites(offers);
        String time = timeOf(offers);
        if (!time.isEmpty()) {
            facts.add(time);
        }
        if (!n.edition.isEmpty()) {
            facts.add(n.edition);
        }
        if (sites > 1) {
            facts.add(RussianResources.of(activity).getQuantityString(R.plurals.search_sites, sites, sites));
        }
        TextView factsLine = header.findViewById(R.id.narrationFacts);
        factsLine.setText(TextUtils.join(" · ", facts));
        factsLine.setVisibility(facts.isEmpty() ? View.GONE : View.VISIBLE);
        header.setContentDescription(activity.getString(R.string.search_narration_spoken, number, reader)
                + (facts.isEmpty() ? "" : ", " + TextUtils.join(", ", facts)));
        return header;
    }

    /** A site of a recording: its icon (its letter until the icon is drawn), name and the card's own length. */
    private View siteRow(LayoutInflater inflater, Offer o) {
        View row = inflater.inflate(R.layout.search_narration_site, list, false);
        String name = o.source != null ? o.source.title : Url.hostOf(o.url());
        TextView letter = row.findViewById(R.id.siteLetter);
        letter.setText(o.source != null ? SourceTexts.letter(o.source) : "");
        letter.setBackground(SourceTexts.rounded(href, dp(7)));
        ImageView icon = row.findViewById(R.id.siteIcon);
        if (o.source != null) {
            Glide.with(icon).load(SourceInfo.uri(o.source, SourceInfo.ICON)).into(icon);
        }
        ((TextView) row.findViewById(R.id.siteName)).setText(name);
        String time = Consts.formatTimeDisplay(o.book.getTime());
        TextView length = row.findViewById(R.id.siteTime);
        length.setText(time);
        length.setVisibility(time.isEmpty() ? View.GONE : View.VISIBLE);
        row.setTag(time.isEmpty() ? name : name + ", " + time);
        row.setTag(R.id.dialog_first_focus, true);
        return row;
    }

    /** What the site answered, under its name. */
    private void showState(View row, String url) {
        TextView line = row.findViewById(R.id.siteState);
        Result r = results.get(url);
        if (!checks || r == null) {
            line.setVisibility(View.GONE);
            row.setContentDescription((String) row.getTag());
            return;
        }
        boolean available = r.state == State.AVAILABLE;
        String text;
        Drawable mark = null;
        switch (r.state) {
            case AVAILABLE:
                text = RussianResources.of(activity).getQuantityString(R.plurals.download_chapters_count, r.chapters,
                        r.chapters);
                Drawable check = AppCompatResources.getDrawable(activity, R.drawable.ic_check);
                if (check != null) {
                    mark = DrawableCompat.wrap(check.mutate());
                    DrawableCompat.setTint(mark, href);
                    mark.setBounds(0, 0, dp(16), dp(16));
                }
                break;
            case REMOVED: // seen only until the recording's other sites have answered
                text = activity.getString(R.string.source_book_removed);
                break;
            case UNKNOWN:
                text = activity.getString(R.string.source_book_unknown);
                break;
            default:
                text = activity.getString(R.string.source_book_checking);
        }
        line.setText(text);
        line.setTextColor(available ? href : muted);
        line.setCompoundDrawablesRelative(mark, null, null, null);
        line.setVisibility(View.VISIBLE);
        row.setAlpha(r.state == State.REMOVED ? 0.5f : 1f);
        row.setContentDescription(row.getTag() + ", "
                + (available ? activity.getString(R.string.source_book_available) + ", " : "") + text);
    }

    private void showSummary() {
        Resources res = RussianResources.of(activity);
        int sites = SearchGrouper.sites(playable(offers));
        subtitle.setText(order.isEmpty() ? "" : res.getQuantityString(R.plurals.search_narrations, order.size(), order.size())
                + " " + res.getQuantityString(R.plurals.search_on_sites, sites, sites));
        subtitle.setVisibility(order.isEmpty() ? View.GONE : View.VISIBLE);
        if (!checks) {
            return;
        }
        Summary s = Summary.of(offers, results);
        int left = 0;
        for (Result r : results.values()) {
            left += r == Result.CHECKING ? 1 : 0;
        }
        String text;
        if (left > 0) {
            text = activity.getString(R.string.book_sites_checking, results.size() - left, results.size());
        } else if (s.available > 0) {
            text = activity.getString(R.string.book_sites_available,
                    res.getQuantityString(R.plurals.search_on_sites, s.available, s.available));
        } else if (s.unknown == 0) {
            text = activity.getString(R.string.book_sites_all_removed);
        } else {
            text = activity.getString(R.string.book_sites_none, s.unknown);
        }
        boolean said = left == 0 && s.available == sites && s.available > 0; // every site shown plays it: the line above says so
        if (said && summary.getVisibility() != View.GONE) {
            movedAt = SystemClock.uptimeMillis();
        }
        summary.setVisibility(said ? View.GONE : View.VISIBLE);
        summary.setText(text);
        summary.setTextColor(left == 0 && s.available > 0 ? href : muted);
    }

    /** The first known length of {@code offers} (the best card first); empty when none says. */
    private static String timeOf(List<Offer> offers) {
        for (Offer o : offers) {
            String time = Consts.formatTimeDisplay(o.book.getTime());
            if (!time.isEmpty()) {
                return time;
            }
        }
        return "";
    }

    /** A 1dp line from {@code start} to 24dp before the end. */
    private View divider(int color, int start) {
        View line = new View(activity);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,
                Math.max(1, dp(1)));
        lp.setMarginStart(start);
        lp.setMarginEnd(dp(24));
        line.setLayoutParams(lp);
        line.setBackgroundColor(color);
        return line;
    }

    private int dp(int dp) {
        return Math.round(dp * activity.getResources().getDisplayMetrics().density);
    }

    private int color(int attr) {
        TypedValue value = new TypedValue();
        activity.getTheme().resolveAttribute(attr, value, true);
        return value.resourceId != 0 ? ContextCompat.getColor(activity, value.resourceId) : value.data;
    }
}
