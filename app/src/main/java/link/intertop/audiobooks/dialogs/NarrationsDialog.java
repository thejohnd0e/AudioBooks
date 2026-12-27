package link.intertop.audiobooks.dialogs;

import android.app.Activity;
import android.app.Dialog;
import android.content.Context;
import android.content.res.ColorStateList;
import android.content.res.Resources;
import android.graphics.drawable.GradientDrawable;
import android.os.SystemClock;
import android.text.SpannableStringBuilder;
import android.text.Spanned;
import android.text.TextUtils;
import android.text.style.ForegroundColorSpan;
import android.util.Log;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.view.Window;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.core.graphics.ColorUtils;

import com.bumptech.glide.Glide;
import com.google.android.material.bottomsheet.BottomSheetBehavior;
import com.google.android.material.bottomsheet.BottomSheetDialog;
import com.google.android.material.button.MaterialButton;
import com.google.android.material.color.MaterialColors;
import link.intertop.audiobooks.Consts;
import link.intertop.audiobooks.PaletteBinder;
import link.intertop.audiobooks.R;
import link.intertop.audiobooks.Url;
import link.intertop.audiobooks.adapter.FavoriteText;
import link.intertop.audiobooks.fragment.SourceTexts;
import link.intertop.audiobooks.model.BookPlace;
import link.intertop.audiobooks.search.BookAvailability;
import link.intertop.audiobooks.search.BookAvailability.Result;
import link.intertop.audiobooks.search.BookAvailability.State;
import link.intertop.audiobooks.search.BookAvailability.Summary;
import link.intertop.audiobooks.search.NarrationChoice;
import link.intertop.audiobooks.search.SearchGrouper;
import link.intertop.audiobooks.search.SearchGrouper.Narration;
import link.intertop.audiobooks.search.SearchGrouper.Offer;
import link.intertop.audiobooks.search.SourceInfo;
import link.intertop.audiobooks.util.RussianResources;
import link.intertop.audiobooks.util.Tv;

import io.reactivex.Single;
import io.reactivex.android.schedulers.AndroidSchedulers;
import io.reactivex.disposables.Disposable;
import io.reactivex.schedulers.Schedulers;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * The recordings of one work: the reader first, for that is what is chosen, and one button that opens the recording from
 * the site {@link NarrationChoice} names. The other sites are under it for those who want another. While the window is
 * open the sites are asked whether the book is still there ({@link BookAvailability}); once all sites of a recording have
 * answered those that do not play it leave the list, the recording too when none is left.
 */
public final class NarrationsDialog {

    /** Takes the card the listener chose. */
    public interface OnChosen {
        void open(String url);
    }

    private static final String TAG = "NarrationsDialog";
    /** A touch this soon after the rows moved was meant for the row that stood there. */
    private static final long MOVED_MS = 400;
    /** The window's width on a tablet and a TV, where a sheet would run the whole screen. */
    private static final int WINDOW_DP = 620;

    private final Activity activity;
    private final List<Narration> narrations;
    private final OnChosen chosen;
    private final List<Offer> offers = new ArrayList<>();
    private final Map<String, Result> results = new HashMap<>();
    private final Map<String, BookPlace> places = new HashMap<>();
    private final NarrationChoice choice = new NarrationChoice(results, places);
    /** The recordings as they stand. */
    private final List<Block> blocks = new ArrayList<>();
    private final View content;
    private final LinearLayout list;
    private final TextView subtitle;
    private final TextView trouble;
    private final Dialog dialog;
    /** Offline nothing is asked. */
    private final boolean checks;
    private final int href;
    private final int muted;
    private long movedAt;
    @Nullable
    private Disposable loading;
    @Nullable
    private Disposable checking;

    public NarrationsDialog(@NonNull Activity activity, @Nullable String title, @NonNull List<Narration> narrations,
            @NonNull OnChosen chosen) {
        this.activity = activity;
        this.narrations = narrations;
        this.chosen = chosen;
        href = PaletteBinder.accent(activity);
        muted = MaterialColors.getColor(activity, R.attr.subTextColor, 0xFFA0A0A0);
        checks = !Consts.isOffline(activity);
        for (Narration n : narrations) {
            for (Offer o : n.offers) {
                offers.add(o);
                Result known = checks ? BookAvailability.known(activity, o.url()) : null;
                if (checks) {
                    results.put(o.url(), known != null ? known : Result.CHECKING);
                }
            }
        }
        content = activity.getLayoutInflater().inflate(R.layout.search_narrations, null);
        ((TextView) content.findViewById(R.id.narrationsTitle)).setText(
                title == null ? activity.getString(R.string.search_narrations_title) : title);
        subtitle = content.findViewById(R.id.narrationsSubtitle);
        trouble = content.findViewById(R.id.narrationsState);
        list = content.findViewById(R.id.narrationsList);
        dialog = isSheet() ? sheet() : window();
        dialog.setOnDismissListener(d -> stop());
        content.findViewById(R.id.narrationsClose).setOnClickListener(v -> dialog.dismiss());
    }

    private boolean isSheet() {
        return !Tv.is(activity) && activity.getResources().getConfiguration().smallestScreenWidthDp < 600;
    }

    private Dialog sheet() {
        BottomSheetDialog sheet = new BottomSheetDialog(activity, R.style.ThemeOverlay_App_SourceSheet);
        sheet.setContentView(content);
        sheet.getBehavior().setSkipCollapsed(true);
        sheet.getBehavior().setState(BottomSheetBehavior.STATE_EXPANDED);
        PaletteBinder.bindBottomSheet(content, sheet);
        return sheet;
    }

    private Dialog window() {
        return new PaletteDialogBuilder(activity).setView(content).create();
    }

    /** Opens once it is known where the listener left each of the books: nothing then changes places. */
    public void show() {
        List<String> urls = new ArrayList<>();
        for (Offer o : offers) {
            urls.add(o.url());
        }
        Context app = activity.getApplicationContext();
        loading = Single.fromCallable(() -> BookPlace.of(app, urls)).subscribeOn(Schedulers.io())
                .onErrorReturnItem(Collections.emptyMap())
                .observeOn(AndroidSchedulers.mainThread())
                .subscribe(this::open);
    }

    private void open(Map<String, BookPlace> found) {
        if (activity.isFinishing() || activity.isDestroyed()) {
            return;
        }
        places.putAll(found);
        for (Narration n : choice.order(narrations)) {
            Block block = new Block(n);
            blocks.add(block);
            list.addView(block.root);
        }
        showSummary();
        dialog.show();
        Window window = dialog.getWindow();
        if (window != null && !isSheet()) {
            int screen = activity.getResources().getDisplayMetrics().widthPixels;
            window.setLayout(Math.min(dp(WINDOW_DP), screen - dp(48)), ViewGroup.LayoutParams.WRAP_CONTENT);
        }
        if (Tv.is(activity) && !blocks.isEmpty()) {
            blocks.get(0).open.requestFocus(); // a remote starts at the first recording, not at the cross
        }
        if (checks) {
            check();
        }
    }

    /** Asks the sites not known yet, those the recordings open from first. */
    private void check() {
        List<Offer> asked = new ArrayList<>();
        for (Block b : blocks) {
            if (b.site != null && results.get(b.site.url()) == Result.CHECKING) {
                asked.add(b.site);
            }
        }
        for (Offer o : offers) {
            if (results.get(o.url()) == Result.CHECKING && !asked.contains(o)) {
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
        if (loading != null) {
            loading.dispose();
            loading = null;
        }
        if (checking != null) {
            checking.dispose();
            checking = null;
        }
    }

    private void onChecked(BookAvailability.Checked checked) {
        results.put(checked.url, checked.result);
        BookAvailability.learn(activity, checked.url, checked.result);
        for (Block b : new ArrayList<>(blocks)) {
            if (b.holds(checked.url)) {
                b.bind();
            }
        }
        showSummary();
    }

    private boolean checked(Narration n) {
        for (Offer o : n.offers) {
            if (results.get(o.url()) == Result.CHECKING) {
                return false;
            }
        }
        return true;
    }

    private void choose(@NonNull String url) {
        if (SystemClock.uptimeMillis() - movedAt < MOVED_MS) {
            return;
        }
        dialog.dismiss();
        chosen.open(url);
    }

    /** One recording. Its views stay as they are made: a finger or a remote's focus on them is not lost to an answer. */
    private final class Block {

        final Narration narration;
        final ViewGroup root;
        final MaterialButton open;
        private final TextView facts, place, siteName, others;
        private final ImageView siteIcon;
        private final View sites;
        private final LinearLayout rows;
        private final String reader;
        /** The card the button opens. */
        @Nullable
        Offer site;
        /** The sites as listed under it. */
        private List<Offer> listed = Collections.emptyList();
        private boolean opened;

        Block(Narration n) {
            narration = n;
            root = (ViewGroup) activity.getLayoutInflater().inflate(R.layout.search_narration, list, false);
            GradientDrawable card = new GradientDrawable();
            card.setCornerRadius(dp(16));
            card.setColor(PaletteBinder.blockSurface(activity));
            root.setBackground(card);
            root.setClipToOutline(true);
            // sites put wide spaces into and after the names
            String name = n.best.book.getArtist() == null ? ""
                    : n.best.book.getArtist().replaceAll("[\\s\\u00A0\\u2000-\\u200B\\u3000]+", " ").trim();
            TextView who = root.findViewById(R.id.narrationReader);
            if (name.isEmpty()) {
                who.setText(R.string.search_reader_none);
                reader = activity.getString(R.string.search_reader_none);
            } else {
                who.setText(FavoriteText.read(activity, name));
                reader = activity.getString(FavoriteText.readsWord(name)) + " "
                        + link.intertop.audiobooks.policy.PersonNames.show(name);
            }
            facts = root.findViewById(R.id.narrationFacts);
            place = root.findViewById(R.id.narrationPlace);
            place.setTextColor(href);
            open = root.findViewById(R.id.narrationOpen);
            open.setBackgroundTintList(ColorStateList.valueOf(href));
            open.setTextColor(PaletteBinder.on(href));
            open.setTag(R.id.dialog_first_focus, true);
            open.setOnClickListener(v -> {
                if (site != null) {
                    choose(site.url());
                }
            });
            sites = root.findViewById(R.id.narrationSites);
            siteIcon = root.findViewById(R.id.narrationSiteIcon);
            siteName = root.findViewById(R.id.narrationSite);
            others = root.findViewById(R.id.narrationOthers);
            others.setTextColor(href);
            rows = root.findViewById(R.id.narrationList);
            sites.setOnClickListener(v -> {
                opened = !opened;
                bindSites();
            });
            bind();
        }

        boolean holds(String url) {
            for (Offer o : narration.offers) {
                if (o.url().equals(url)) {
                    return true;
                }
            }
            return false;
        }

        /** Shows what is known now; the recording leaves the window when no site plays it. */
        void bind() {
            // the sites without the book go at once, not one by one under the finger
            List<Offer> now = listed.isEmpty() || checked(narration) ? choice.playable(narration.offers) : listed;
            Offer was = site;
            site = choice.of(narration.offers);
            if (site == null) {
                boolean focused = root.hasFocus();
                blocks.remove(this);
                list.removeView(root);
                movedAt = SystemClock.uptimeMillis();
                if (focused && !blocks.isEmpty()) {
                    blocks.get(0).open.requestFocus();
                }
                return;
            }
            if (!listed.isEmpty() && now.size() != listed.size() && opened) {
                movedAt = SystemClock.uptimeMillis();
            }
            listed = now;
            bindFacts();
            if (was != site) {
                bindSite();
            }
            bindSites();
        }

        private void bindFacts() {
            List<String> parts = new ArrayList<>();
            String time = timeOf(listed);
            if (!time.isEmpty()) {
                parts.add(time);
            }
            if (!narration.edition.isEmpty()) {
                parts.add(narration.edition);
            }
            int count = SearchGrouper.sites(listed);
            if (count > 1) {
                parts.add(RussianResources.of(activity).getQuantityString(R.plurals.search_sites, count, count));
            }
            facts.setText(TextUtils.join(" · ", parts));
            facts.setVisibility(parts.isEmpty() ? View.GONE : View.VISIBLE);

            BookPlace left = choice.place(site);
            String own = ownPlace(left);
            place.setText(own);
            place.setVisibility(own.isEmpty() ? View.GONE : View.VISIBLE);
            open.setText(left.begun ? R.string.action_resume : R.string.open);
            open.setContentDescription(open.getText() + ". " + reader + (parts.isEmpty() ? ""
                    : ", " + TextUtils.join(", ", parts)) + (own.isEmpty() ? "" : ", " + own));
        }

        private void bindSite() {
            if (site.source != null) {
                Glide.with(activity).load(SourceInfo.uri(site.source, SourceInfo.ICON)).into(siteIcon);
            }
            siteIcon.setVisibility(site.source == null ? View.GONE : View.VISIBLE);
        }

        /** The site the button opens, and the others when asked for. */
        private void bindSites() {
            SpannableStringBuilder name = new SpannableStringBuilder(nameOf(site));
            if (stateOf(site) == State.UNKNOWN) {
                int from = name.length();
                name.append(" · ").append(activity.getString(R.string.source_book_unknown));
                name.setSpan(new ForegroundColorSpan(muted), from, name.length(), Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
            }
            siteName.setText(name);
            int more = listed.size() - 1;
            int moreSites = SearchGrouper.sites(listed) - 1;
            others.setVisibility(more > 0 ? View.VISIBLE : View.GONE);
            others.setText(opened ? activity.getString(R.string.collapse) : moreSites > 0
                    ? activity.getString(R.string.search_other_sites, moreSites)
                    : activity.getString(R.string.search_other_cards, more));
            sites.setClickable(more > 0);
            sites.setFocusable(more > 0);
            sites.setContentDescription(name + (more > 0 ? ". " + others.getText() : ""));
            if (!opened || more <= 0) {
                rows.removeAllViews();
                rows.setVisibility(View.GONE);
                return;
            }
            View focus = rows.getFocusedChild();
            String focused = focus == null ? null : (String) focus.getTag();
            boolean same = rows.getChildCount() == listed.size();
            for (int i = 0; same && i < listed.size(); i++) {
                same = listed.get(i).url().equals(rows.getChildAt(i).getTag());
            }
            if (!same) {
                rows.removeAllViews();
                for (Offer o : listed) {
                    rows.addView(row(o));
                }
            }
            for (int i = 0; i < listed.size(); i++) {
                bindRow(rows.getChildAt(i), listed.get(i));
                if (!same && listed.get(i).url().equals(focused)) {
                    rows.getChildAt(i).requestFocus();
                }
            }
            if (focused != null && rows.getFocusedChild() == null) {
                sites.requestFocus();
            }
            rows.setVisibility(View.VISIBLE);
        }

        private View row(Offer o) {
            View row = LayoutInflater.from(activity).inflate(R.layout.search_narration_site, rows, false);
            row.setTag(o.url());
            TextView letter = row.findViewById(R.id.siteLetter);
            letter.setText(o.source != null ? SourceTexts.letter(o.source) : "");
            letter.setBackground(SourceTexts.rounded(href, dp(6)));
            ImageView icon = row.findViewById(R.id.siteIcon);
            if (o.source != null) {
                Glide.with(activity).load(SourceInfo.uri(o.source, SourceInfo.ICON)).into(icon);
            }
            ((TextView) row.findViewById(R.id.siteName)).setText(nameOf(o));
            row.setOnClickListener(v -> choose(o.url()));
            return row;
        }

        private void bindRow(View row, Offer o) {
            boolean on = o == site;
            State state = stateOf(o);
            TextView line = row.findViewById(R.id.siteState);
            String own = ownPlace(choice.place(o));
            String said = !own.isEmpty() ? own : state == State.UNKNOWN ? activity.getString(R.string.source_book_unknown)
                    : state == State.REMOVED ? activity.getString(R.string.source_book_removed) : "";
            line.setText(said);
            line.setTextColor(own.isEmpty() ? muted : href);
            line.setVisibility(said.isEmpty() ? View.GONE : View.VISIBLE);

            List<String> parts = new ArrayList<>();
            Result r = results.get(o.url());
            if (state == State.AVAILABLE && r != null) {
                parts.add(RussianResources.of(activity).getQuantityString(R.plurals.download_chapters_count,
                        r.chapters, r.chapters));
            }
            String time = Consts.formatTimeDisplay(o.book.getTime());
            if (!time.isEmpty() && !time.equals(timeOf(listed))) {
                parts.add(time); // the recording's own length is above
            }
            TextView length = row.findViewById(R.id.siteTime);
            length.setText(TextUtils.join(" · ", parts));
            length.setVisibility(parts.isEmpty() ? View.GONE : View.VISIBLE);
            row.setAlpha(state == State.REMOVED && !choice.place(o).downloaded() ? 0.5f : 1f);
            row.setSelected(on);
            TextView name = row.findViewById(R.id.siteName);
            name.setTextColor(on ? href : MaterialColors.getColor(activity, R.attr.colorPrimaryText, 0xFFECEDE8));
            if (!said.isEmpty()) {
                parts.add(0, said);
            }
            parts.add(0, nameOf(o));
            row.setContentDescription(TextUtils.join(", ", parts));
        }
    }

    @NonNull
    private static String nameOf(Offer o) {
        return o.source != null ? o.source.title : Url.hostOf(o.url());
    }

    @Nullable
    private State stateOf(Offer o) {
        Result r = results.get(o.url());
        return r == null ? null : r.state;
    }

    /** «Прослушано 40% · скачана»; empty when the listener has nothing of it. */
    @NonNull
    private String ownPlace(BookPlace place) {
        List<String> parts = new ArrayList<>();
        if (place.listened()) {
            parts.add(activity.getString(R.string.search_place_listened));
        } else if (place.begun) {
            parts.add(place.percent > 0 ? activity.getString(R.string.search_place_percent, place.percent)
                    : activity.getString(R.string.search_place_begun));
        }
        if (place.downloaded()) {
            String held = activity.getString(R.string.next_book_held);
            parts.add(parts.isEmpty() ? held : held.toLowerCase(java.util.Locale.ROOT));
        }
        return TextUtils.join(" · ", parts);
    }

    private void showSummary() {
        Resources res = RussianResources.of(activity);
        List<Offer> playable = new ArrayList<>();
        for (Block b : blocks) {
            playable.addAll(b.listed);
        }
        int sites = SearchGrouper.sites(playable);
        StringBuilder text = new StringBuilder();
        if (!blocks.isEmpty()) {
            text.append(res.getQuantityString(R.plurals.search_narrations, blocks.size(), blocks.size())).append(' ')
                    .append(res.getQuantityString(R.plurals.search_on_sites, sites, sites));
        }
        int left = 0;
        for (Result r : results.values()) {
            left += r == Result.CHECKING ? 1 : 0;
        }
        if (left > 0) {
            text.append(text.length() == 0 ? "" : " · ")
                    .append(activity.getString(R.string.book_sites_checking, results.size() - left, results.size()));
        }
        subtitle.setText(text);
        subtitle.setVisibility(text.length() == 0 ? View.GONE : View.VISIBLE);

        Summary s = Summary.of(offers, results);
        String bad = !checks || left > 0 || s.available > 0 ? null
                : blocks.isEmpty() ? activity.getString(R.string.book_sites_all_removed)
                : s.unknown > 0 ? activity.getString(R.string.book_sites_none, s.unknown) : null;
        trouble.setText(bad);
        trouble.setVisibility(bad == null ? View.GONE : View.VISIBLE);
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

    private int dp(int dp) {
        return Math.round(dp * activity.getResources().getDisplayMetrics().density);
    }
}
