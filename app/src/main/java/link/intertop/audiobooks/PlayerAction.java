package link.intertop.audiobooks;

import android.content.Context;
import android.content.res.ColorStateList;
import android.graphics.Paint;
import android.util.AttributeSet;
import android.util.TypedValue;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.google.android.material.button.MaterialButton;
import com.google.android.material.color.MaterialColors;

/**
 * A button of the player's lower row: an icon and, under it, its name or what it is set to. While what it opens is at
 * work, both are in the palette's accent; its shape stays that of the others in the row. A name too long for the button
 * (a small screen, a large font) is written smaller, never cut.
 */
public class PlayerAction extends MaterialButton {

    /** The room kept at the sides of the name. */
    private static final float SIDE_DP = 1;
    /** The largest the name gets, of the icon's size: the button's height is in dp and does not grow with the font. */
    private static final float MOST_TEXT = 0.6f;

    private final Paint mMeasure = new Paint();
    private final float mTextSize;

    public PlayerAction(@NonNull Context context, @Nullable AttributeSet attrs) {
        super(context, attrs);
        mTextSize = Math.min(getTextSize(), getIconSize() * MOST_TEXT);
    }

    /** What the button opens is at work now, or not. */
    public void setAtWork(boolean atWork) {
        int color = atWork ? PaletteBinder.accent(getContext()) : MaterialColors.getColor(this, R.attr.colorPrimaryText);
        setIconTint(ColorStateList.valueOf(color));
        setTextColor(color);
    }

    @Override
    protected void onMeasure(int widthSpec, int heightSpec) {
        if (MeasureSpec.getMode(widthSpec) == MeasureSpec.EXACTLY && getText() != null) {
            float room = MeasureSpec.getSize(widthSpec) - 2 * SIDE_DP * getResources().getDisplayMetrics().density;
            mMeasure.set(getPaint());
            mMeasure.setTextSize(mTextSize);
            float size = fitting(mTextSize, mMeasure.measureText(getText().toString()), room);
            if (Math.abs(size - getTextSize()) > 0.1f) {
                setTextSize(TypedValue.COMPLEX_UNIT_PX, size);
            }
        }
        super.onMeasure(widthSpec, heightSpec);
    }

    /** The text's size that makes a text this wide at {@code size} fit {@code room}. */
    static float fitting(float size, float width, float room) {
        return width <= room || width <= 0 ? size : size * Math.max(0, room) / width;
    }
}
