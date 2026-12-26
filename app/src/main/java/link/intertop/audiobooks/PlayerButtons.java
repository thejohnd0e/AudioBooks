package link.intertop.audiobooks;

import android.content.Context;
import android.util.AttributeSet;
import android.view.View;
import android.view.ViewGroup;
import android.widget.LinearLayout;

import androidx.annotation.Nullable;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * The player's two groups of buttons, one under the other or side by side. Where a row has less width than it asks for
 * (a small screen, the long step's two buttons, the sleep timer's time), it gives up first the room at its edges, then
 * the gaps, then some of the buttons' own width, so none is cut off. Groups that do not fit side by side even so go
 * one under the other. A row with more width than it asks for spreads its buttons, up to a limit.
 */
public class PlayerButtons extends LinearLayout {

    private static final int LEAST_EDGE_DP = 4, LEAST_GAP_DP = 2, LEAST_BUTTON_DP = 30, LEAST_NAMED_DP = 44;
    /** The room a wide row gives each side of a button, in the button's widths. */
    private static final float MOST_SPREAD = 0.4f;
    /** Over and under the buttons when the rows close up. */
    private static final int CLOSE_DP = 4;

    /** A width as it was set from outside, and as this view last made it. */
    private static final class Width {
        int full;
        int made = Integer.MIN_VALUE;

        /** What was set, given what is there now: a value other than this view's own is a new one. */
        int full(int now) {
            if (now != made) {
                full = now;
            }
            return full;
        }
    }

    /** Of every button and every group: start, end, width, and the height of a button that is a square. */
    private final Map<View, Width[]> mWidths = new HashMap<>();

    /** Side by side, as the layout asks; where they fit. */
    private final boolean mSideBySide;
    /** Each group's height, padding over and under it and its margin under, as the layout has them. */
    private final Map<View, int[]> mFull = new HashMap<>();
    private boolean mClosedUp;

    public PlayerButtons(Context context, @Nullable AttributeSet attrs) {
        super(context, attrs);
        mSideBySide = getOrientation() == HORIZONTAL;
    }

    @Override
    protected void onFinishInflate() {
        super.onFinishInflate();
        for (int i = 0; i < getChildCount(); i++) {
            View group = getChildAt(i);
            LayoutParams params = (LayoutParams) group.getLayoutParams();
            mFull.put(group, new int[] {params.height, group.getPaddingTop(), group.getPaddingBottom(),
                    params.bottomMargin});
        }
    }

    /** Takes the empty room over and under the buttons away, or gives it back. Called while the player is measured. */
    void closeUp(boolean close) {
        if (mClosedUp == close) {
            return;
        }
        mClosedUp = close;
        int room = Math.round(CLOSE_DP * getResources().getDisplayMetrics().density);
        for (Map.Entry<View, int[]> kept : mFull.entrySet()) {
            View group = kept.getKey();
            int[] full = kept.getValue();
            LayoutParams params = (LayoutParams) group.getLayoutParams();
            params.height = close ? LayoutParams.WRAP_CONTENT : full[0];
            params.bottomMargin = close ? 0 : full[3];
            int top = close ? Math.min(room, full[1]) : full[1], bottom = close ? Math.min(room, full[2]) : full[2];
            group.setPaddingRelative(group.getPaddingStart(), top, group.getPaddingEnd(), bottom);
            group.forceLayout();
        }
        forceLayout();
    }

    @Override
    protected void onMeasure(int widthSpec, int heightSpec) {
        int room = MeasureSpec.getSize(widthSpec) - getPaddingLeft() - getPaddingRight();
        if (MeasureSpec.getMode(widthSpec) != MeasureSpec.UNSPECIFIED) {
            List<ViewGroup> groups = new ArrayList<>();
            for (int i = 0; i < getChildCount(); i++) {
                groups.add((ViewGroup) getChildAt(i));
            }
            boolean aside = mSideBySide && fit(groups, room);
            if (!aside) {
                for (ViewGroup group : groups) {
                    fit(java.util.Collections.singletonList(group), room);
                }
            }
            int orientation = aside ? HORIZONTAL : VERTICAL;
            if (getOrientation() != orientation) {
                setOrientation(orientation);
            }
        }
        super.onMeasure(widthSpec, heightSpec);
    }

    /** Makes the groups fit {@code room} side by side; false when they do not at their least. */
    private boolean fit(List<ViewGroup> groups, int room) {
        float density = getResources().getDisplayMetrics().density;
        List<View> buttons = new ArrayList<>();
        int size = 0;
        for (ViewGroup group : groups) {
            size += 2;
            for (int i = 0; i < group.getChildCount(); i++) {
                if (group.getChildAt(i).getVisibility() != GONE) {
                    buttons.add(group.getChildAt(i));
                }
            }
        }
        int[] edges = new int[size], gaps = new int[2 * buttons.size()], widths = new int[buttons.size()];
        int total = 0;
        for (int i = 0; i < groups.size(); i++) {
            ViewGroup group = groups.get(i);
            Width[] kept = widthsOf(group);
            total += edges[2 * i] = kept[0].full(group.getPaddingStart());
            total += edges[2 * i + 1] = kept[1].full(group.getPaddingEnd());
        }
        for (int i = 0; i < buttons.size(); i++) {
            View button = buttons.get(i);
            Width[] kept = widthsOf(button);
            MarginLayoutParams params = (MarginLayoutParams) button.getLayoutParams();
            total += gaps[2 * i] = kept[0].full(params.getMarginStart());
            total += gaps[2 * i + 1] = kept[1].full(params.getMarginEnd());
            int full = kept[2].full(params.width);
            if (full < 0) { // as wide as its text: that stays
                int free = MeasureSpec.makeMeasureSpec(0, MeasureSpec.UNSPECIFIED);
                button.measure(free, free);
                total += button.getMeasuredWidth();
            } else {
                total += full;
            }
            widths[i] = full;
        }
        int over = total - room;
        over -= squeeze(edges, Math.round(LEAST_EDGE_DP * density), over);
        over -= squeeze(gaps, Math.round(LEAST_GAP_DP * density), over);
        boolean named = !buttons.isEmpty() && buttons.get(buttons.size() - 1) instanceof PlayerAction;
        over -= squeeze(widths, Math.round((named && groups.size() == 1 ? LEAST_NAMED_DP : LEAST_BUTTON_DP) * density),
                over);
        for (int i = 0, left = -over; i < buttons.size() && left > 0; i++) {
            int side = spread(left, buttons.size(), widths[i]);
            gaps[2 * i] += side;
            gaps[2 * i + 1] += side;
        }
        if (over > 0 && groups.size() > 1) {
            return false; // nothing is changed yet
        }

        for (int i = 0; i < groups.size(); i++) {
            ViewGroup group = groups.get(i);
            Width[] kept = widthsOf(group);
            kept[0].made = edges[2 * i];
            kept[1].made = edges[2 * i + 1];
            if (group.getPaddingStart() != edges[2 * i] || group.getPaddingEnd() != edges[2 * i + 1]) {
                group.setPaddingRelative(edges[2 * i], group.getPaddingTop(), edges[2 * i + 1],
                        group.getPaddingBottom());
            }
        }
        for (int i = 0; i < buttons.size(); i++) {
            Width[] kept = widthsOf(buttons.get(i));
            MarginLayoutParams params = (MarginLayoutParams) buttons.get(i).getLayoutParams();
            boolean same = params.getMarginStart() == gaps[2 * i] && params.getMarginEnd() == gaps[2 * i + 1]
                    && params.width == widths[i];
            kept[0].made = gaps[2 * i];
            kept[1].made = gaps[2 * i + 1];
            kept[2].made = widths[i];
            int square = kept[3].full(params.height);
            if (square == kept[2].full && square > 0 && params.height != widths[i]) { // a circle stays a circle
                params.height = widths[i];
                kept[3].made = widths[i];
                same = false;
            }
            if (!same) {
                params.setMarginStart(gaps[2 * i]);
                params.setMarginEnd(gaps[2 * i + 1]);
                params.width = widths[i];
                buttons.get(i).setLayoutParams(params); // the margins' sides are resolved anew
            }
        }
        return true;
    }

    /** What a button this wide gets at each side of the {@code left} room, shared with the others of its row. */
    static int spread(int left, int buttons, int width) {
        return Math.max(0, Math.min(left / (2 * buttons), Math.round(MOST_SPREAD * width)));
    }

    private Width[] widthsOf(View view) {
        Width[] kept = mWidths.get(view);
        if (kept == null) {
            kept = new Width[] {new Width(), new Width(), new Width(), new Width()};
            mWidths.put(view, kept);
        }
        return kept;
    }

    /**
     * Takes {@code over} from the {@code sizes} above {@code least}, from each in proportion to what it can give; the
     * others (a size of its content, below 0, among them) stay. Returns what was taken: less than asked when there is
     * no more to give.
     */
    static int squeeze(int[] sizes, int least, int over) {
        int spare = 0;
        for (int size : sizes) {
            spare += Math.max(0, size - least);
        }
        if (over <= 0 || spare == 0) {
            return 0;
        }
        int taken = 0, passed = 0;
        int wanted = Math.min(over, spare);
        for (int i = 0; i < sizes.length; i++) {
            passed += Math.max(0, sizes[i] - least);
            int share = (int) ((long) wanted * passed / spare) - taken; // to the last pixel: the shares add up
            if (sizes[i] > least) {
                sizes[i] -= share;
                taken += share;
            }
        }
        return taken;
    }
}
