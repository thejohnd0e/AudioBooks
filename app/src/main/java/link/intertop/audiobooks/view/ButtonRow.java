package link.intertop.audiobooks.view;

import android.content.Context;
import android.content.res.ColorStateList;
import android.text.TextPaint;
import android.util.AttributeSet;
import android.view.View;
import android.widget.LinearLayout;
import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.core.widget.TextViewCompat;
import com.google.android.material.button.MaterialButton;

import link.intertop.audiobooks.PaletteBinder;

/**
 * The buttons under the book's play button (of width 0): equal ones where the longest text fits so, else each as wide as
 * its text needs, so that a long word does not shrink beside a short one that has room to spare.
 */
public class ButtonRow extends LinearLayout {

    public ButtonRow(@NonNull Context context) {
        this(context, null);
    }

    public ButtonRow(@NonNull Context context, @Nullable AttributeSet attrs) {
        super(context, attrs);
    }

    @Override
    protected void onFinishInflate() {
        super.onFinishInflate();
        // quieter than the play button above: letters of the plain weight, frames of one colour
        int text = PaletteBinder.quietText(getContext());
        int frame = PaletteBinder.quietFrame(getContext());
        for (int i = 0; i < getChildCount(); i++) {
            MaterialButton button = (MaterialButton) getChildAt(i);
            button.setTextColor(text);
            button.setStrokeColor(ColorStateList.valueOf(frame));
        }
    }

    @Override
    protected void onMeasure(int widthMeasureSpec, int heightMeasureSpec) {
        float room = MeasureSpec.getSize(widthMeasureSpec) - getPaddingLeft() - getPaddingRight();
        float widest = 0;
        int count = 0;
        for (int i = 0; i < getChildCount(); i++) {
            View child = getChildAt(i);
            if (child.getVisibility() != GONE) {
                LayoutParams params = (LayoutParams) child.getLayoutParams();
                room -= params.getMarginStart() + params.getMarginEnd();
                widest = Math.max(widest, needs(child));
                count++;
            }
        }
        for (int i = 0; i < getChildCount(); i++) {
            View child = getChildAt(i);
            ((LayoutParams) child.getLayoutParams()).weight = widest * count <= room ? 1 : needs(child);
        }
        super.onMeasure(widthMeasureSpec, heightMeasureSpec);
    }

    /** The width for the button's text at its full size, whatever size it is shrunk to now. */
    private static float needs(View child) {
        MaterialButton button = (MaterialButton) child;
        TextPaint paint = new TextPaint(button.getPaint());
        int size = TextViewCompat.getAutoSizeMaxTextSize(button);
        if (size > 0) {
            paint.setTextSize(size);
        }
        boolean icon = button.getIcon() != null && button.getIconGravity() != MaterialButton.ICON_GRAVITY_TOP
                && button.getIconGravity() != MaterialButton.ICON_GRAVITY_TEXT_TOP;
        return paint.measureText(button.getText().toString()) + button.getPaddingLeft() + button.getPaddingRight()
                + (icon ? button.getIconSize() + button.getIconPadding() : 0);
    }
}
