package link.intertop.audiobooks.dialogs;

import android.animation.ObjectAnimator;
import android.app.Activity;
import android.app.Dialog;
import android.content.Context;
import android.content.ContextWrapper;
import android.graphics.Color;
import android.graphics.drawable.ColorDrawable;
import android.os.Build;
import android.view.Gravity;
import android.view.KeyEvent;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewGroup;
import android.view.ViewPropertyAnimator;
import android.view.Window;
import android.view.WindowManager;
import android.widget.FrameLayout;
import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.core.graphics.Insets;
import androidx.core.view.ViewCompat;
import androidx.core.view.WindowCompat;
import androidx.core.view.WindowInsetsCompat;
import androidx.interpolator.view.animation.FastOutSlowInInterpolator;
import java.util.function.Supplier;
import link.intertop.audiobooks.Motion;
import link.intertop.audiobooks.PaletteBinder;

/**
 * A window that slides up from behind the player's button that opened it, as the list of chapters does from its row, and
 * back behind it: the thumb is there already, so what is used most belongs at the lower end of the card. Without room
 * over the button it stands in the middle of the screen and comes from its lower end. A tap beside the card closes it.
 */
public final class OverButtonDialog extends Dialog {

    /** The card's width on a tablet. */
    private static final int WIDTH_DP = 620;
    /** Less than this over the button, and the card stands in the middle of the screen. */
    private static final int ROOM_DP = 240;
    private static final int SIDE_DP = 12;
    private static final int GAP_DP = 4;

    private final FrameLayout root;
    /** The card's place: it cuts off what of the moving card is not out yet. */
    private final FrameLayout place;
    private final View card;
    private final ColorDrawable shade = new ColorDrawable(0x99000000);
    private final Supplier<View> button;
    private boolean shown, over, leaving;

    /** {@code card}: inflated in the screen's theme; {@code button}: asked again after a turn of the screen. */
    public OverButtonDialog(@NonNull Context context, @NonNull View card, @NonNull Supplier<View> button) {
        super(context, android.R.style.Theme_Translucent_NoTitleBar);
        this.card = card;
        this.button = button;
        card.setBackground(PaletteBinder.card(context, 16));
        card.setClipToOutline(true);
        card.setClickable(true); // a tap between the rows is not one beside the window
        card.setFocusable(false); // clickable, it would take a remote's focus
        card.setAlpha(0);
        PaletteBinder.tintControls(card, PaletteBinder.accent(context));

        root = new FrameLayout(context);
        root.setOnClickListener(v -> cancel());
        root.setFocusable(false);
        root.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
        shade.setAlpha(0);
        root.setBackground(shade);
        place = new FrameLayout(context);
        place.addView(card, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT));
        root.addView(place, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT,
                ViewGroup.LayoutParams.WRAP_CONTENT));
        // at every frame: after a turn of the screen the player takes its place later than this window
        root.getViewTreeObserver().addOnPreDrawListener(() -> !place());
        setContentView(root);
        clear(getWindow());
    }

    /** The whole screen, bars and all, and nothing on it but the card and the shade. */
    private static void clear(@Nullable Window window) {
        if (window == null) {
            return;
        }
        WindowCompat.setDecorFitsSystemWindows(window, false);
        window.addFlags(WindowManager.LayoutParams.FLAG_DRAWS_SYSTEM_BAR_BACKGROUNDS);
        window.setStatusBarColor(Color.TRANSPARENT);
        window.setNavigationBarColor(Color.TRANSPARENT);
        window.setWindowAnimations(0); // the card and the shade move by themselves
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            WindowManager.LayoutParams attributes = window.getAttributes();
            attributes.layoutInDisplayCutoutMode =
                    WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES;
            window.setAttributes(attributes);
        }
    }

    /** Puts the card where it belongs; true when it had to move. */
    private boolean place() {
        if (leaving) { // the button may be gone already
            return false;
        }
        WindowInsetsCompat insets = ViewCompat.getRootWindowInsets(root);
        Insets bars = insets == null ? Insets.NONE : insets.getInsets(WindowInsetsCompat.Type.systemBars()
                | WindowInsetsCompat.Type.displayCutout());
        int side = dp(SIDE_DP);
        int width = Math.min(dp(WIDTH_DP), root.getWidth() - bars.left - bars.right - 2 * side);
        int[] at = new int[2];
        root.getLocationOnScreen(at);
        int rootX = at[0];
        int rootY = at[1];
        View from = button.get();
        over = from != null && from.isShown();
        int middle = 0;
        int top = 0;
        if (over) {
            from.getLocationOnScreen(at);
            middle = at[0] - rootX + from.getWidth() / 2;
            top = at[1] - rootY;
            over = top < root.getHeight() - bars.bottom && top - bars.top >= dp(ROOM_DP);
        }

        FrameLayout.LayoutParams was = (FrameLayout.LayoutParams) place.getLayoutParams();
        FrameLayout.LayoutParams now = new FrameLayout.LayoutParams(width, ViewGroup.LayoutParams.WRAP_CONTENT,
                over ? Gravity.BOTTOM | Gravity.LEFT : Gravity.CENTER);
        now.topMargin = bars.top + side;
        if (over) {
            now.leftMargin = Math.max(bars.left + side,
                    Math.min(middle - width / 2, root.getWidth() - bars.right - side - width));
            now.bottomMargin = root.getHeight() - top + dp(GAP_DP);
        } else {
            now.bottomMargin = bars.bottom + side;
        }
        if (was.width != now.width || was.gravity != now.gravity || was.leftMargin != now.leftMargin
                || was.topMargin != now.topMargin || was.bottomMargin != now.bottomMargin) {
            place.setLayoutParams(now);
            return true;
        }
        if (!shown) {
            shown = true;
            card.setAlpha(1);
            card.setTranslationY(away());
            slide(0, 255, Motion.out(getContext()));
        }
        return false;
    }

    /** How far down the card goes to be out of sight: behind its button, or under the screen's end. */
    private int away() {
        root.setClipChildren(over); // a place in the middle of the screen has nothing to hide behind
        place.setClipChildren(over);
        return over ? card.getHeight() : root.getHeight() - place.getTop();
    }

    private ViewPropertyAnimator slide(int to, int dark, long time) {
        ObjectAnimator dim = ObjectAnimator.ofInt(shade, "alpha", dark).setDuration(time);
        dim.setAutoCancel(true); // closed half way: the one that brings the shade stops
        dim.start();
        return card.animate().translationY(to).setDuration(time).setInterpolator(new FastOutSlowInInterpolator());
    }

    /** The card goes first and the window after it; with the screen under it gone or going, the window goes at once. */
    @Override
    public void dismiss() {
        if (!shown || !root.isAttachedToWindow() || isScreenGoing()) {
            card.animate().cancel();
            super.dismiss();
            return;
        }
        if (leaving) {
            return;
        }
        leaving = true;
        slide(away(), 0, Motion.back(getContext())).withEndAction(() -> {
            if (root.isAttachedToWindow()) {
                super.dismiss();
            }
        });
    }

    @Override
    public boolean dispatchTouchEvent(@NonNull MotionEvent event) {
        return leaving || super.dispatchTouchEvent(event);
    }

    @Override
    public boolean dispatchKeyEvent(@NonNull KeyEvent event) {
        return leaving || super.dispatchKeyEvent(event);
    }

    private boolean isScreenGoing() {
        Context context = getContext();
        while (context instanceof ContextWrapper && !(context instanceof Activity)) {
            context = ((ContextWrapper) context).getBaseContext();
        }
        Activity screen = context instanceof Activity ? (Activity) context : null;
        return screen != null && (screen.isFinishing() || screen.isDestroyed() || screen.isChangingConfigurations());
    }

    private int dp(int dp) {
        return Math.round(dp * root.getResources().getDisplayMetrics().density);
    }
}
