package link.intertop.audiobooks;

import android.content.Context;
import android.util.AttributeSet;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.LinearLayout;
import android.widget.TextView;
import androidx.annotation.Nullable;
import androidx.recyclerview.widget.RecyclerView;

/** A wrap-content list bounded by the space its column has left and approximately six single-line chapters. */
public class ChapterListView extends RecyclerView {
    public ChapterListView(Context context, @Nullable AttributeSet attrs) {
        super(context, attrs);
    }

    @Override protected void onMeasure(int widthSpec, int heightSpec) {
        int available = MeasureSpec.getSize(heightSpec);
        // the column has a stretching child (the cover), so it offers its whole height to every other one
        int max = ChapterListSizing.maxHeight(available, rowHeight(MeasureSpec.getSize(widthSpec)),
                othersHeight(widthSpec));
        super.onMeasure(widthSpec, MeasureSpec.makeMeasureSpec(max, MeasureSpec.AT_MOST));
    }

    /** The height of so many chapters, {@code width} wide, or of the few there are. */
    int leastHeight(int width, float rows) {
        int chapters = getAdapter() == null ? 0 : getAdapter().getItemCount();
        return Math.round(rowHeight(width) * Math.min(chapters, rows));
    }

    private int rowHeight(int width) {
        View sample = LayoutInflater.from(getContext()).inflate(R.layout.audio_recycler_item, this, false);
        ((TextView) sample.findViewById(R.id.title)).setText("Chapter");
        ((TextView) sample.findViewById(R.id.time)).setText("00:00:00");
        sample.measure(MeasureSpec.makeMeasureSpec(width, MeasureSpec.EXACTLY),
                MeasureSpec.makeMeasureSpec(0, MeasureSpec.UNSPECIFIED));
        return sample.getMeasuredHeight();
    }

    /** The height of the column's other rows, but for those that take only what is left (the cover). */
    private int othersHeight(int widthSpec) {
        if (!(getParent() instanceof LinearLayout)) {
            return 0;
        }
        LinearLayout column = (LinearLayout) getParent();
        ViewGroup.MarginLayoutParams own = (ViewGroup.MarginLayoutParams) getLayoutParams();
        int width = MeasureSpec.makeMeasureSpec(MeasureSpec.getSize(widthSpec) + own.getMarginStart()
                + own.getMarginEnd(), MeasureSpec.EXACTLY);
        int unbounded = MeasureSpec.makeMeasureSpec(0, MeasureSpec.UNSPECIFIED);
        int height = own.topMargin + own.bottomMargin;
        for (int i = 0; i < column.getChildCount(); i++) {
            View row = column.getChildAt(i);
            if (row == this || row.getVisibility() == GONE) {
                continue;
            }
            LinearLayout.LayoutParams params = (LinearLayout.LayoutParams) row.getLayoutParams();
            height += params.topMargin + params.bottomMargin;
            if (params.weight == 0) {
                row.measure(ViewGroup.getChildMeasureSpec(width, params.leftMargin + params.rightMargin, params.width),
                        ViewGroup.getChildMeasureSpec(unbounded, 0, params.height));
                height += row.getMeasuredHeight();
            }
        }
        return height;
    }
}
