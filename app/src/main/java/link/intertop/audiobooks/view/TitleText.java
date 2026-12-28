package link.intertop.audiobooks.view;

import android.annotation.SuppressLint;
import android.content.Context;
import android.text.Layout;
import android.text.StaticLayout;
import android.text.TextUtils;
import android.util.AttributeSet;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.appcompat.widget.AppCompatTextView;

/**
 * A book's title in lines of about one length: «Темные проемы. / Тайные дела», not «Темные проемы. Тайные / дела». One
 * too long for its lines fills them to the edge as usual, so that no more of it is cut off than has to be.
 */
public class TitleText extends AppCompatTextView {

    public TitleText(@NonNull Context context) {
        this(context, null);
    }

    public TitleText(@NonNull Context context, @Nullable AttributeSet attrs) {
        super(context, attrs);
    }

    @SuppressLint("WrongConstant") // Layout's strategies are LineBreaker's, which is there from Android 10 only
    @Override
    protected void onMeasure(int widthMeasureSpec, int heightMeasureSpec) {
        int room = MeasureSpec.getSize(widthMeasureSpec) - getCompoundPaddingLeft() - getCompoundPaddingRight();
        if (room > 0 && !TextUtils.isEmpty(getText())) {
            int lines = StaticLayout.Builder.obtain(getText(), 0, getText().length(), getPaint(), room)
                    .setBreakStrategy(Layout.BREAK_STRATEGY_BALANCED).build().getLineCount();
            int wanted = lines <= getMaxLines() ? Layout.BREAK_STRATEGY_BALANCED : Layout.BREAK_STRATEGY_SIMPLE;
            if (getBreakStrategy() != wanted) {
                setBreakStrategy(wanted);
            }
        }
        super.onMeasure(widthMeasureSpec, heightMeasureSpec);
    }
}
