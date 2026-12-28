package link.intertop.audiobooks.view;

import android.animation.ValueAnimator;
import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.drawable.Drawable;
import android.util.AttributeSet;
import android.view.View;
import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.appcompat.content.res.AppCompatResources;
import androidx.core.graphics.ColorUtils;
import link.intertop.audiobooks.Motion;
import link.intertop.audiobooks.R;

/**
 * The app's sign as the face of the radio: its «++» are the eyes, red while the radio is silent; as it starts to play
 * they turn into two green dots. They blink while it connects, and now and then while it plays, as on the app's site.
 */
public final class LogoEyesView extends View {

    /** The sign's canvas (drawable/logo_body) and the eyes on it. */
    private static final float W = 64f;
    private static final float H = 66f;
    private static final float LEFT_X = 24.35f;
    private static final float RIGHT_X = 39.82f;
    private static final float EYE_Y = 20f;
    private static final float ARM = 3.9f;
    private static final float THICK = 2f;
    private static final float DOT = 3.4f;

    private static final int RED = 0xFFE0574F;
    private static final int GREEN = 0xFF4FD07A;
    private static final int MAX_HEIGHT_DP = 260;
    private static final long TURN_MS = 450;
    private static final long BLINK_MS = 240;
    private static final long CONNECTING_BLINK_EVERY_MS = 900;
    private static final long PLAYING_BLINK_EVERY_MS = 6_000;

    private final Paint eye = new Paint(Paint.ANTI_ALIAS_FLAG);
    @Nullable
    private final Drawable body;

    private boolean playing;
    private boolean connecting;
    /** 0 for the red pluses, 1 for the green dots. */
    private float turn;
    /** How far the eyes are open, 1 for fully. */
    private float open = 1f;
    @Nullable
    private ValueAnimator turning;
    @Nullable
    private ValueAnimator blinking;
    private final Runnable blink = this::blink;

    public LogoEyesView(@NonNull Context context, @Nullable AttributeSet attrs) {
        super(context, attrs);
        body = AppCompatResources.getDrawable(context, R.drawable.logo_body);
        eye.setStrokeCap(Paint.Cap.ROUND);
        eye.setStrokeWidth(THICK);
    }

    public void show(boolean playing, boolean connecting) {
        if (this.connecting != connecting || this.playing != playing) {
            this.connecting = connecting;
            this.playing = playing;
            scheduleBlink();
        }
        float target = playing ? 1f : 0f;
        if (turning != null) {
            turning.cancel();
            turning = null;
        }
        if (turn == target) {
            return;
        }
        if (!isLaidOut() || !Motion.on(getContext())) {
            turn = target;
            invalidate();
            return;
        }
        turning = ValueAnimator.ofFloat(turn, target);
        turning.setDuration(TURN_MS);
        turning.addUpdateListener(a -> {
            turn = (float) a.getAnimatedValue();
            invalidate();
        });
        turning.start();
    }

    private void scheduleBlink() {
        removeCallbacks(blink);
        if (isAttachedToWindow() && (playing || connecting) && Motion.on(getContext())) {
            postDelayed(blink, connecting ? CONNECTING_BLINK_EVERY_MS : PLAYING_BLINK_EVERY_MS);
        }
    }

    private void blink() {
        if (blinking != null) {
            blinking.cancel();
        }
        blinking = ValueAnimator.ofFloat(1f, 0.12f, 1f);
        blinking.setDuration(BLINK_MS);
        blinking.addUpdateListener(a -> {
            open = (float) a.getAnimatedValue();
            invalidate();
        });
        blinking.start();
        scheduleBlink();
    }

    @Override
    protected void onAttachedToWindow() {
        super.onAttachedToWindow();
        scheduleBlink();
    }

    @Override
    protected void onDetachedFromWindow() {
        removeCallbacks(blink);
        if (blinking != null) {
            blinking.cancel();
            blinking = null;
        }
        if (turning != null) {
            turning.cancel();
            turning = null;
        }
        open = 1f;
        turn = playing ? 1f : 0f;
        super.onDetachedFromWindow();
    }

    @Override
    protected void onMeasure(int widthMeasureSpec, int heightMeasureSpec) {
        int width = MeasureSpec.getSize(widthMeasureSpec);
        int height = Math.min(Math.round(width * 0.6f),
                Math.round(MAX_HEIGHT_DP * getResources().getDisplayMetrics().density));
        if (MeasureSpec.getMode(heightMeasureSpec) != MeasureSpec.UNSPECIFIED) {
            height = Math.min(height, MeasureSpec.getSize(heightMeasureSpec));
        }
        setMeasuredDimension(width, height);
    }

    @Override
    protected void onDraw(@NonNull Canvas canvas) {
        float scale = Math.min(getWidth() / W, getHeight() / H);
        int left = Math.round((getWidth() - W * scale) / 2);
        int top = Math.round((getHeight() - H * scale) / 2);
        if (body != null) {
            body.setBounds(left, top, left + Math.round(W * scale), top + Math.round(H * scale));
            body.draw(canvas);
        }
        canvas.save();
        canvas.translate(left, top);
        canvas.scale(scale, scale);
        drawEye(canvas, LEFT_X);
        drawEye(canvas, RIGHT_X);
        canvas.restore();
    }

    private void drawEye(@NonNull Canvas canvas, float x) {
        int color = ColorUtils.blendARGB(RED, GREEN, turn);
        canvas.save();
        canvas.translate(x, EYE_Y);
        canvas.scale(1f, open);
        if (turn > 0f) {
            eye.setStyle(Paint.Style.FILL);
            eye.setColor(ColorUtils.setAlphaComponent(color, Math.round(0x30 * turn)));
            canvas.drawCircle(0, 0, DOT * 1.6f * turn, eye);
            eye.setColor(color);
            canvas.drawCircle(0, 0, DOT * turn, eye);
        }
        if (turn < 1f) {
            float arm = ARM * (1f - turn);
            eye.setStyle(Paint.Style.STROKE);
            eye.setColor(color);
            canvas.drawLine(-arm, 0, arm, 0, eye);
            canvas.drawLine(0, -arm, 0, arm, eye);
        }
        canvas.restore();
    }
}
