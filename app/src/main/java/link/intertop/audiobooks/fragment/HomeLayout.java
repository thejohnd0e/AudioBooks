package link.intertop.audiobooks.fragment;

import android.content.Context;
import android.util.AttributeSet;
import android.view.View;
import android.view.ViewParent;
import android.widget.LinearLayout;
import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import link.intertop.audiobooks.R;

/**
 * The root of «Продолжить» (fragment_home.xml). While the pinned undo bar shows (a TV), Down from the content goes to
 * «Отменить» instead of leaving the screen for the side menu, which on a wide screen can lie nearer below.
 */
public class HomeLayout extends LinearLayout {

    public HomeLayout(@NonNull Context context, @Nullable AttributeSet attrs) {
        super(context, attrs);
    }

    @Override
    public View focusSearch(View focused, int direction) {
        View next = super.focusSearch(focused, direction);
        if (direction != FOCUS_DOWN || focused == null) {
            return next;
        }
        View bar = findViewById(R.id.homeContinueUndoBar);
        View undo = findViewById(R.id.homeContinueUndo);
        if (bar == null || undo == null || bar.getVisibility() != VISIBLE || focused == undo
                || (next != null && isInside(next))) {
            return next;
        }
        return undo;
    }

    private boolean isInside(@NonNull View view) {
        for (ViewParent parent = view.getParent(); parent != null; parent = parent.getParent()) {
            if (parent == this) {
                return true;
            }
        }
        return false;
    }
}
