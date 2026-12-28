package link.intertop.audiobooks.view;

import android.content.Context;
import android.content.res.ColorStateList;
import android.graphics.Color;
import android.graphics.Outline;
import android.graphics.drawable.GradientDrawable;
import android.util.AttributeSet;
import android.view.View;
import android.view.ViewOutlineProvider;
import android.widget.LinearLayout;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.appcompat.widget.TooltipCompat;
import androidx.core.graphics.ColorUtils;

import com.google.android.material.button.MaterialButton;

import link.intertop.audiobooks.PaletteBinder;
import link.intertop.audiobooks.R;

/**
 * The play button of a book's page with the download and the sharing at its ends: one shape of one colour, only cut by
 * thin lines. The ends have no words, so that the play button is the main one; a tooltip tells what they are.
 */
public class PlayBar extends LinearLayout {

    private final float mDp = getResources().getDisplayMetrics().density;

    public PlayBar(@NonNull Context context) {
        this(context, null);
    }

    public PlayBar(@NonNull Context context, @Nullable AttributeSet attrs) {
        super(context, attrs);
        GradientDrawable line = new GradientDrawable();
        line.setColor(PaletteBinder.background(context));
        line.setSize(Math.round(1.5f * mDp), 0);
        setDividerDrawable(line);
        setShowDividers(SHOW_DIVIDER_MIDDLE);
        setBackgroundColor(PaletteBinder.accent(context));
        setOutlineProvider(new ViewOutlineProvider() {
            @Override
            public void getOutline(View view, Outline outline) {
                outline.setRoundRect(0, 0, view.getWidth(), view.getHeight(), view.getHeight() / 2f);
            }
        });
        setClipToOutline(true);
    }

    @Override
    protected void onFinishInflate() {
        super.onFinishInflate();
        int ink = PaletteBinder.ink(getContext());
        for (int i = 0; i < getChildCount(); i++) {
            MaterialButton button = (MaterialButton) getChildAt(i);
            // the user's own files: a mark, not a button
            int color = button.isEnabled() ? ink : ColorUtils.setAlphaComponent(ink, 0xB0);
            button.setBackgroundTintList(ColorStateList.valueOf(Color.TRANSPARENT));
            button.setTextColor(color);
            button.setIconTint(ColorStateList.valueOf(color));
            if (button.getId() == R.id.btnListenBook) {
                MediumText.apply(button, true);
            } else {
                TooltipCompat.setTooltipText(button, button.getContentDescription());
            }
        }
    }

    /** An end of the row: what it is called, and how much is done while it works, under its icon. */
    public void setEnd(@NonNull MaterialButton end, @NonNull String name, @NonNull String done) {
        if (!name.contentEquals(end.getContentDescription() == null ? "" : end.getContentDescription())) {
            end.setContentDescription(name);
            TooltipCompat.setTooltipText(end, name);
        }
        if (!done.contentEquals(end.getText())) {
            end.setText(done);
        }
    }

    @Override
    protected void onMeasure(int widthMeasureSpec, int heightMeasureSpec) {
        int room = MeasureSpec.getSize(widthMeasureSpec);
        int width = Math.round((room < 340 * mDp ? 54 : room < 600 * mDp ? 70 : 96) * mDp);
        for (int i = 0; i < getChildCount(); i++) {
            View child = getChildAt(i);
            if (child.getId() != R.id.btnListenBook) {
                child.getLayoutParams().width = width;
                boolean last = child.getId() == R.id.btnShareBook; // the round side is narrower than it seems
                child.setPaddingRelative(last ? 0 : Math.round(4 * mDp), 0, last ? Math.round(4 * mDp) : 0, 0);
            }
        }
        super.onMeasure(widthMeasureSpec, heightMeasureSpec);
    }
}
