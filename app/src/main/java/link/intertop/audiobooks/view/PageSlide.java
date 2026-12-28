package link.intertop.audiobooks.view;

import android.animation.Animator;
import android.animation.AnimatorListenerAdapter;
import android.animation.ValueAnimator;
import android.graphics.Rect;
import android.view.View;
import android.view.ViewGroup;
import android.view.ViewTreeObserver;
import android.widget.ScrollView;
import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.annotation.VisibleForTesting;
import androidx.interpolator.view.animation.FastOutSlowInInterpolator;
import java.util.ArrayList;
import java.util.List;
import link.intertop.audiobooks.Motion;
import link.intertop.audiobooks.R;

/**
 * A part of a page that opens and folds: its lower end slides down, with all that stands under it, and back up. The page
 * is laid out once, with the part whole, and only shown shorter meanwhile. Of a long text the movement goes as far as the
 * screen does: the rest would pass in a flash. The end of a folded text ({@link FoldText}) goes along and melts away.
 */
public final class PageSlide implements ViewTreeObserver.OnPreDrawListener, View.OnLayoutChangeListener {

    private final ScrollView page;
    private final View part;
    /** How the part looks folded. */
    private final Folded folded;
    /** Folds the part, once its end is back up; null: it opens. */
    @Nullable
    private final Runnable fold;
    /** The part and what it stands in, up to the page's content, and where the last layout ended each. */
    private final List<View> chain = new ArrayList<>();
    private final int[] ends;
    private final ViewTreeObserver observer;
    private final ValueAnimator move;
    /** 0: as folded, 1: open as far as the screen shows. */
    private float shown;
    /** How far the end goes; -1 before the first frame. */
    private int way = -1;
    private int scrollFolded, scrollOpen;
    private boolean over;

    private PageSlide(ScrollView page, View part, Folded folded, @Nullable Runnable fold, float from) {
        this.page = page;
        this.part = part;
        this.folded = folded;
        this.fold = fold;
        shown = from;
        View content = page.getChildAt(0);
        for (View v = part; v != content && v.getParent() instanceof View; v = (View) v.getParent()) {
            chain.add(v);
        }
        ends = new int[chain.size()];
        for (int i = 0; i < ends.length; i++) {
            ends[i] = chain.get(i).getBottom();
            chain.get(i).addOnLayoutChangeListener(this);
        }
        move = ValueAnimator.ofFloat(from, fold == null ? 1 : 0)
                .setDuration(fold == null ? Motion.out(page.getContext()) : Motion.back(page.getContext()));
        move.setInterpolator(new FastOutSlowInInterpolator());
        move.addUpdateListener(a -> {
            shown = (float) a.getAnimatedValue();
            page.invalidate();
        });
        move.addListener(new AnimatorListenerAdapter() {
            @Override
            public void onAnimationEnd(@NonNull Animator animation) {
                finish();
            }
        });
        page.setTag(R.id.page_slide, this);
        if (folded.end != null) {
            part.getOverlay().add(folded.end);
        }
        observer = page.getViewTreeObserver();
        observer.addOnPreDrawListener(this);
        page.invalidate();
    }

    /** {@code open} makes {@code part} whole; it comes out from under its folded height. */
    public static void out(@NonNull ScrollView page, @NonNull View part, @NonNull Runnable open) {
        PageSlide before = running(page);
        boolean turned = before != null && before.part == part && before.fold != null;
        float from = turned ? before.shown : 0;
        Folded folded = turned ? before.folded : new Folded(part);
        if (before != null) {
            before.finish();
        }
        open.run();
        part.setTag(R.id.page_slide_folded, folded);
        if (part.isLaidOut() && Motion.on(page.getContext())) {
            new PageSlide(page, part, folded, null, from);
        }
    }

    /** {@code fold} makes {@code part} short again, after its end has slid up; at once if its folded height is unknown. */
    public static void back(@NonNull ScrollView page, @NonNull View part, @NonNull Runnable fold) {
        PageSlide before = running(page);
        float from = before != null && before.part == part && before.fold == null ? before.shown : 1;
        if (before != null) {
            before.finish();
        }
        Folded was = (Folded) part.getTag(R.id.page_slide_folded); // none after a turn of the screen
        if (was == null || was.width != part.getWidth() || was.height >= part.getHeight() || part.isLayoutRequested()
                || !Motion.on(page.getContext())) {
            fold.run();
            return;
        }
        int top = top(page, part) - Math.round(12 * page.getResources().getDisplayMetrics().density);
        if (page.getScrollY() > top) {
            page.scrollTo(0, Math.max(0, top)); // its beginning is what stays
        }
        new PageSlide(page, part, was, fold, from);
    }

    @Nullable
    private static PageSlide running(ScrollView page) {
        return (PageSlide) page.getTag(R.id.page_slide);
    }

    @Override
    public void onLayoutChange(View v, int left, int top, int right, int bottom, int oldLeft, int oldTop, int oldRight,
            int oldBottom) {
        ends[chain.indexOf(v)] = bottom;
    }

    @Override
    public boolean onPreDraw() {
        int more = ends[0] - part.getTop() - folded.height;
        if (way < 0) { // laid out now
            int screen = page.getScrollY() + page.getHeight() - page.getPaddingBottom() - page.getPaddingTop();
            way = way(more, screen - top(page, part) - folded.height);
            scrollOpen = page.getScrollY();
            int longest = page.getChildAt(0).getHeight() - hide(more, false) + page.getPaddingTop()
                    + page.getPaddingBottom() - page.getHeight();
            scrollFolded = Math.min(scrollOpen, Math.max(0, longest));
            move.start();
        }
        if (over) { // the system's animations are off
            return true;
        }
        hide(Math.max(0, more - Math.round(way * shown)), true);
        if (folded.end != null) {
            folded.end.setBounds(0, 0, part.getWidth(), part.getHeight());
            folded.end.setAlpha(Math.round(255 * (1 - shown)));
        }
        if (fold != null && scrollFolded != scrollOpen) { // the folded page ends higher: it comes down with the movement
            page.scrollTo(0, Math.round(scrollFolded + (scrollOpen - scrollFolded) * shown));
        }
        return true;
    }

    /** How far the end of a part goes that grows by {@code more} with {@code room} on the screen under its folded one. */
    @VisibleForTesting
    static int way(int more, int room) {
        return Math.max(0, Math.min(more, room));
    }

    /** Where {@code part} begins in the page's content. */
    private static int top(ScrollView page, View part) {
        Rect place = new Rect();
        View content = page.getChildAt(0);
        ((ViewGroup) content).offsetDescendantRectToMyCoords(part, place);
        return place.top;
    }

    /**
     * Shows the page as if {@code px} of the part's end were not there: what stands under it moves up, what it stands in
     * ends higher. Returns by how much the page itself is shorter then; {@code really} false: only counts that.
     */
    private int hide(int px, boolean really) {
        for (int i = 0; i < ends.length; i++) {
            View view = chain.get(i);
            if (really) {
                view.setBottom(ends[i] - px);
                if (i == 0) {
                    view.setClipBounds(new Rect(0, 0, view.getWidth(), view.getHeight()));
                }
            }
            ViewGroup in = (ViewGroup) view.getParent();
            boolean under = false;
            int beside = 0;
            for (int c = 0; c < in.getChildCount(); c++) {
                View child = in.getChildAt(c);
                if (child == view || child.getVisibility() == View.GONE) {
                    continue;
                }
                if (child.getTop() >= ends[i]) {
                    under = true;
                    if (really) {
                        child.setTranslationY(-px);
                    }
                } else {
                    beside = Math.max(beside, child.getBottom());
                }
            }
            if (!under) { // another column may hold the row's height
                int height = i + 1 < ends.length ? ends[i + 1] - in.getTop() : in.getHeight();
                px = Math.min(px, Math.max(0, height - in.getPaddingBottom() - beside));
            }
        }
        return px;
    }

    /** Ends the movement at once, where it was going. */
    private void finish() {
        if (over) {
            return;
        }
        over = true;
        move.cancel();
        if (observer.isAlive()) {
            observer.removeOnPreDrawListener(this);
        } else {
            page.getViewTreeObserver().removeOnPreDrawListener(this);
        }
        for (View view : chain) {
            view.removeOnLayoutChangeListener(this);
        }
        hide(0, true);
        part.setClipBounds(null);
        if (folded.end != null) {
            part.getOverlay().remove(folded.end);
        }
        page.setTag(R.id.page_slide, null);
        if (fold != null) {
            fold.run();
        }
    }

    /** A folded part: its size, and the end of its text, if that goes out. */
    private static final class Folded {
        final int width, height;
        @Nullable
        final FoldEnd end;

        Folded(View part) {
            width = part.getWidth();
            height = part.getHeight();
            FoldText text = cutText(part);
            if (text == null) {
                end = null;
            } else {
                Rect place = new Rect();
                ((ViewGroup) part).offsetDescendantRectToMyCoords(text, place);
                end = FoldEnd.over(text, place.left, height - place.top - text.textEnd());
            }
        }

        @Nullable
        private static FoldText cutText(View in) {
            if (in.getVisibility() != View.VISIBLE) {
                return null;
            }
            if (in instanceof FoldText) {
                return ((FoldText) in).hasArrow() ? (FoldText) in : null;
            }
            if (in instanceof ViewGroup) {
                for (int i = 0; i < ((ViewGroup) in).getChildCount(); i++) {
                    FoldText found = cutText(((ViewGroup) in).getChildAt(i));
                    if (found != null) {
                        return found;
                    }
                }
            }
            return null;
        }
    }
}
