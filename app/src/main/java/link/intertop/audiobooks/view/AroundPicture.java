package link.intertop.audiobooks.view;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.text.Layout;
import android.text.SpannableString;
import android.text.Spanned;
import android.text.style.LeadingMarginSpan;
import android.view.View;
import android.view.ViewGroup;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.annotation.VisibleForTesting;

/**
 * Paragraphs that flow around a picture, as in a printed book: the first child is the picture, at the start of the top,
 * the others are texts one under another. The lines beside the picture are short, those under it are whole. Where too
 * little is left beside it (a small screen, large letters), the texts go under it.
 */
public final class AroundPicture extends ViewGroup {

    /** Less than this beside the picture, in the text's size, is two words a line. */
    private static final float NARROW = 10;
    private static final int UNDER_DP = 12;

    public AroundPicture(@NonNull Context context) {
        super(context);
    }

    @Override
    protected void onMeasure(int widthSpec, int heightSpec) {
        int width = MeasureSpec.getSize(widthSpec), y = 0, bottom = 0, indent = 0;
        float dp = getResources().getDisplayMetrics().density;
        View picture = getChildAt(0);
        if (picture != null && picture.getVisibility() != GONE) {
            MarginLayoutParams size = (MarginLayoutParams) picture.getLayoutParams();
            picture.measure(MeasureSpec.makeMeasureSpec(size.width, MeasureSpec.EXACTLY),
                    MeasureSpec.makeMeasureSpec(size.height, MeasureSpec.EXACTLY));
            bottom = size.height;
            indent = size.width + size.getMarginEnd();
            if (getChildCount() == 1 || width - indent < NARROW * ((TextView) getChildAt(1)).getTextSize()) {
                y = bottom + Math.round(UNDER_DP * dp);
            }
        }
        for (int i = 1; i < getChildCount(); i++) {
            TextView text = (TextView) getChildAt(i);
            MarginLayoutParams place = (MarginLayoutParams) text.getLayoutParams();
            place.topMargin = y;
            Beside.set(text, indent, lines(bottom - y, text.getLineHeight()));
            text.measure(MeasureSpec.makeMeasureSpec(width, MeasureSpec.EXACTLY),
                    MeasureSpec.makeMeasureSpec(0, MeasureSpec.UNSPECIFIED));
            y += text.getMeasuredHeight() + place.bottomMargin;
        }
        setMeasuredDimension(width, Math.max(y, bottom));
    }

    /** How many lines of a text are beside a picture that ends {@code left} pixels under the text's top. */
    @VisibleForTesting
    static int lines(int left, int lineHeight) {
        return left <= 0 || lineHeight <= 0 ? 0 : (left + lineHeight - 1) / lineHeight;
    }

    @Override
    protected void onLayout(boolean changed, int left, int top, int right, int bottom) {
        boolean rtl = getLayoutDirection() == LAYOUT_DIRECTION_RTL;
        for (int i = 0; i < getChildCount(); i++) {
            View child = getChildAt(i);
            if (child.getVisibility() == GONE) {
                continue;
            }
            int x = rtl ? right - left - child.getMeasuredWidth() : 0;
            int y = i == 0 ? 0 : ((MarginLayoutParams) child.getLayoutParams()).topMargin;
            child.layout(x, y, x + child.getMeasuredWidth(), y + child.getMeasuredHeight());
        }
    }

    @Override
    protected LayoutParams generateDefaultLayoutParams() {
        return new MarginLayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT);
    }

    @Override
    public LayoutParams generateLayoutParams(android.util.AttributeSet attrs) {
        return new MarginLayoutParams(getContext(), attrs);
    }

    @Override
    protected LayoutParams generateLayoutParams(LayoutParams from) {
        return from instanceof MarginLayoutParams ? new MarginLayoutParams((MarginLayoutParams) from)
                : new MarginLayoutParams(from);
    }

    @Override
    protected boolean checkLayoutParams(LayoutParams params) {
        return params instanceof MarginLayoutParams;
    }

    /** Moves the first lines of a paragraph away from the picture. */
    private static final class Beside implements LeadingMarginSpan.LeadingMarginSpan2 {

        private final int indent, lines;

        private Beside(int indent, int lines) {
            this.indent = indent;
            this.lines = lines;
        }

        static void set(TextView text, int indent, int lines) {
            CharSequence was = text.getText();
            Beside[] old = was instanceof Spanned ? ((Spanned) was).getSpans(0, was.length(), Beside.class) : new Beside[0];
            if (old.length == 0 ? lines == 0 : old[0].lines == lines && old[0].indent == indent) {
                return;
            }
            SpannableString now = new SpannableString(was.toString());
            if (lines > 0) {
                now.setSpan(new Beside(indent, lines), 0, now.length(), Spanned.SPAN_INCLUSIVE_INCLUSIVE);
            }
            text.setText(now); // a changed span alone does not break the lines anew
        }

        @Override
        public int getLeadingMarginLineCount() {
            return lines;
        }

        @Override
        public int getLeadingMargin(boolean first) {
            return first ? indent : 0;
        }

        @Override
        public void drawLeadingMargin(Canvas c, Paint p, int x, int dir, int top, int baseline, int bottom,
                                      CharSequence text, int start, int end, boolean first, Layout layout) {
        }
    }
}
