package link.intertop.audiobooks.view;

import android.content.Context;
import android.content.res.ColorStateList;
import android.graphics.Color;
import android.graphics.Outline;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.GradientDrawable;
import android.text.TextPaint;
import android.util.AttributeSet;
import android.util.TypedValue;
import android.view.View;
import android.view.ViewOutlineProvider;
import android.widget.LinearLayout;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.core.graphics.ColorUtils;

import com.google.android.material.button.MaterialButton;

import link.intertop.audiobooks.PaletteBinder;
import link.intertop.audiobooks.R;

import java.util.Map;
import java.util.WeakHashMap;

/**
 * The play button of a book's page with the download and the sharing at its ends: one shape of one colour, only cut by
 * thin lines. An end has its word beside the icon where the row is long enough for that, else under it, else no word.
 */
public class PlayBar extends LinearLayout {

    /** An end takes this share of the row, or as much as its word needs. */
    private static final float END = 0.2f;
    private static final int BESIDE = 1, UNDER = 2, NONE = 3;

    private final Map<View, String> mWords = new WeakHashMap<>();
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
        int ink = PaletteBinder.background(getContext());
        for (int i = 0; i < getChildCount(); i++) {
            MaterialButton button = (MaterialButton) getChildAt(i);
            // the user's own files: a mark, not a button
            int color = button.isEnabled() ? ink : ColorUtils.setAlphaComponent(ink, 0xB0);
            button.setBackgroundTintList(ColorStateList.valueOf(Color.TRANSPARENT));
            button.setTextColor(color);
            button.setIconTint(ColorStateList.valueOf(color));
            MediumText.apply(button, true);
            if (button.getId() != R.id.btnListenBook) {
                mWords.put(button, button.getText().toString());
            }
        }
    }

    /** The word of an end of the row: the row decides whether there is room for it. */
    public void setWord(@NonNull MaterialButton end, @NonNull String word) {
        if (!word.equals(mWords.put(end, word))) {
            requestLayout();
        }
    }

    @Override
    protected void onMeasure(int widthMeasureSpec, int heightMeasureSpec) {
        int room = MeasureSpec.getSize(widthMeasureSpec);
        float word = sp(room < 340 * mDp ? 11 : room < 480 * mDp ? 11.5f : 13);
        float beside = getResources().getDimension(R.dimen.book_page_button);
        float besideWidth = room * END, underWidth = room * END;
        int ends = 0;
        for (Map.Entry<View, String> end : mWords.entrySet()) {
            if (end.getKey().getVisibility() != GONE) {
                besideWidth = Math.max(besideWidth, width(end, beside) + 60 * mDp);
                underWidth = Math.max(underWidth, width(end, word) + 12 * mDp);
                ends++;
            }
        }
        // by the longest text it may have, so that the words do not come and go while a book plays
        MaterialButton play = findViewById(R.id.btnListenBook);
        String longest = getContext().getString(R.string.book_page_resume_at, "1:00:00");
        TextPaint paint = new TextPaint(play.getPaint());
        paint.setTextSize(getResources().getDimension(R.dimen.book_page_listen));
        float text = paint.measureText(longest), icon = 34 * mDp;
        int mode = besideWidth * ends + text + icon + 24 * mDp <= room ? BESIDE
                : underWidth * ends + text * 0.75f + icon <= room ? UNDER : NONE;
        float width = mode == BESIDE ? besideWidth : mode == UNDER ? underWidth : 54 * mDp;
        for (Map.Entry<View, String> end : mWords.entrySet()) {
            MaterialButton button = (MaterialButton) end.getKey();
            button.getLayoutParams().width = Math.round(width);
            int gravity = mode == BESIDE ? MaterialButton.ICON_GRAVITY_TEXT_START : MaterialButton.ICON_GRAVITY_TEXT_TOP;
            if (button.getIconGravity() != gravity) {
                Drawable shown = button.getIcon();
                button.setIcon(null); // before its first layout a button moves its icon by a new one only
                button.setIconGravity(gravity);
                button.setIcon(shown);
            }
            boolean first = button.getId() != R.id.btnShareBook; // the round side is narrower than it seems
            button.setPaddingRelative(Math.round((first ? 8 : 2) * mDp), 0, Math.round((first ? 2 : 8) * mDp), 0);
            button.setIconPadding(mode == BESIDE ? Math.round(8 * mDp) : 0);
            String said = mode == NONE ? "" : end.getValue();
            if (!said.contentEquals(button.getText())) {
                button.setText(said);
            }
            float size = mode == BESIDE ? beside : word;
            if (button.getTextSize() != size) {
                button.setTextSize(TypedValue.COMPLEX_UNIT_PX, size);
            }
        }
        super.onMeasure(widthMeasureSpec, heightMeasureSpec);
    }

    private static float width(Map.Entry<View, String> end, float size) {
        TextPaint paint = new TextPaint(((MaterialButton) end.getKey()).getPaint());
        paint.setTextSize(size);
        return paint.measureText(end.getValue());
    }

    private float sp(float value) {
        return TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_SP, value, getResources().getDisplayMetrics());
    }
}
