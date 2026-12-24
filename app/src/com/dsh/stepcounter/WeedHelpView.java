package com.dsh.stepcounter;

import android.animation.Animator;
import android.animation.AnimatorListenerAdapter;
import android.animation.ValueAnimator;
import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RectF;
import android.view.View;

/**
 * Маленькая сцена для сводки игрока: тяпка срезает сорняк на чужой грядке.
 * Рисуется кодом в цветах выбранной темы, без отдельных картинок.
 */
public final class WeedHelpView extends View {

    private static final long DURATION_MS = 1150L;
    private final float d;
    private final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
    private float t = -1f;
    private ValueAnimator anim;
    private Runnable done;

    public WeedHelpView(Context c) {
        super(c);
        d = getResources().getDisplayMetrics().density;
        setContentDescription("Анимация: тяпка срезает сорняк на грядке соседа");
    }

    /** Запустить анимацию; onEnd вызовется один раз после удара. */
    public void start(final Runnable onEnd) {
        cancel();
        done = onEnd;
        t = 0f;
        invalidate();
        anim = ValueAnimator.ofFloat(0f, 1f);
        anim.setDuration(DURATION_MS);
        anim.addUpdateListener(new ValueAnimator.AnimatorUpdateListener() {
            @Override public void onAnimationUpdate(ValueAnimator a) {
                t = (Float) a.getAnimatedValue();
                invalidate();
            }
        });
        anim.addListener(new AnimatorListenerAdapter() {
            @Override public void onAnimationEnd(Animator a) {
                t = 1f;
                invalidate();
                Runnable r = done;
                done = null;
                if (r != null) r.run();
            }
        });
        anim.start();
    }

    public void cancel() {
        if (anim != null) {
            anim.cancel();
            anim = null;
        }
        done = null;
    }

    public void reset() {
        cancel();
        t = -1f;
        invalidate();
    }

    @Override protected void onDraw(Canvas c) {
        float w = getWidth();
        float h = getHeight();
        if (w <= 0 || h <= 0) return;

        p.setStyle(Paint.Style.FILL);
        p.setColor(Theme.CHIP);
        c.drawRoundRect(new RectF(0, 0, w, h), 18 * d, 18 * d, p);
        p.setStyle(Paint.Style.STROKE);
        p.setStrokeWidth(d);
        p.setColor(Theme.CHIP_BORDER);
        c.drawRoundRect(new RectF(d, d, w - d, h - d), 18 * d, 18 * d, p);

        float size = Math.min(w * 0.62f, h * 0.94f);
        float cx = w * 0.5f;
        float groundY = h * 0.80f;
        p.setStyle(Paint.Style.FILL);
        p.setColor(Theme.SOIL_EDGE);
        c.drawOval(new RectF(cx - size * 0.64f, groundY - size * 0.05f,
                cx + size * 0.64f, groundY + size * 0.11f), p);

        float weedX = cx + size * 0.30f;
        drawSprout(c, cx - size * 0.28f, groundY, size * 0.60f);
        float tt = t < 0f ? 0f : t;
        boolean cut = tt >= 0.55f;
        if (!cut) drawWeed(c, weedX, groundY, size, tt);
        drawHoe(c, weedX, groundY, size, tt);
        if (cut) drawPieces(c, weedX, groundY, size, (tt - 0.55f) / 0.45f);
    }

    /** Соседский цветок слева — маленький росток, чтобы грядка не была пустой. */
    private void drawSprout(Canvas c, float x, float baseY, float s) {
        p.setStyle(Paint.Style.STROKE);
        p.setStrokeCap(Paint.Cap.ROUND);
        p.setStrokeWidth(2.6f * d);
        p.setColor(Theme.ACCENT_DEEP);
        c.drawLine(x, baseY, x, baseY - s * 0.34f, p);
        p.setStyle(Paint.Style.FILL);
        p.setColor(Theme.ACCENT);
        Path left = new Path();
        left.moveTo(x, baseY - s * 0.24f);
        left.quadTo(x - s * 0.20f, baseY - s * 0.46f, x - s * 0.24f, baseY - s * 0.24f);
        left.quadTo(x - s * 0.10f, baseY - s * 0.16f, x, baseY - s * 0.24f);
        c.drawPath(left, p);
        Path right = new Path();
        right.moveTo(x, baseY - s * 0.30f);
        right.quadTo(x + s * 0.20f, baseY - s * 0.52f, x + s * 0.24f, baseY - s * 0.30f);
        right.quadTo(x + s * 0.10f, baseY - s * 0.22f, x, baseY - s * 0.30f);
        c.drawPath(right, p);
    }

    /** Пучок жёстких травинок с жёлтым цветком. */
    private void drawWeed(Canvas c, float bx, float baseY, float size, float t) {
        p.setStyle(Paint.Style.STROKE);
        p.setStrokeCap(Paint.Cap.ROUND);
        p.setStrokeWidth(3f * d);
        p.setColor(Theme.SUCCESS);
        float h = size * 0.42f;
        float sway = (float) Math.sin(t * 5f) * size * 0.015f;
        for (int i = -1; i <= 1; i++) {
            Path blade = new Path();
            float x = bx + i * size * 0.045f;
            blade.moveTo(x, baseY);
            blade.quadTo(x + i * size * 0.05f + sway, baseY - h * 0.55f,
                    x + i * size * 0.10f + sway, baseY - h);
            c.drawPath(blade, p);
        }
        p.setStyle(Paint.Style.FILL);
        p.setColor(Theme.GOLD);
        c.drawCircle(bx + sway, baseY - h - 2 * d, 3.2f * d, p);
    }

    /** Удар тяпкой: замах, удар в землю у сорняка и короткий отскок. */
    private void drawHoe(Canvas c, float weedX, float baseY, float size, float t) {
        float strike;
        if (t < 0.55f) strike = (float) Math.pow(t / 0.55f, 1.6f);
        else strike = 1f - 0.22f * (float) Math.sin((t - 0.55f) / 0.45f * Math.PI);
        float angle = -62f + 74f * strike;

        p.setStyle(Paint.Style.STROKE);
        p.setStrokeCap(Paint.Cap.ROUND);
        p.setStrokeJoin(Paint.Join.ROUND);
        c.save();
        c.translate(weedX, baseY - size * 0.02f);
        c.rotate(angle);

        p.setStrokeWidth(size * 0.055f);
        p.setColor(Theme.SOIL_EDGE);
        c.drawLine(size * 0.04f, -size * 0.02f, size * 0.46f, -size * 0.34f, p);
        p.setStrokeWidth(size * 0.018f);
        p.setColor(Theme.TEXT);
        p.setAlpha(70);
        c.drawLine(size * 0.08f, -size * 0.05f, size * 0.43f, -size * 0.32f, p);
        p.setAlpha(255);

        Path blade = new Path();
        blade.moveTo(-size * 0.10f, -size * 0.02f);
        blade.lineTo(size * 0.10f, -size * 0.10f);
        blade.lineTo(size * 0.16f, size * 0.03f);
        blade.lineTo(-size * 0.04f, size * 0.09f);
        blade.close();
        p.setStyle(Paint.Style.FILL);
        p.setColor(Theme.MUTED);
        c.drawPath(blade, p);
        p.setStyle(Paint.Style.STROKE);
        p.setStrokeWidth(size * 0.016f);
        p.setColor(Theme.STROKE);
        c.drawPath(blade, p);
        c.restore();
    }

    /** Травинки разлетаются от удара. */
    private void drawPieces(Canvas c, float weedX, float baseY, float size, float k) {
        k = Math.max(0f, Math.min(1f, k));
        p.setStyle(Paint.Style.STROKE);
        p.setStrokeCap(Paint.Cap.ROUND);
        p.setStrokeWidth(2.6f * d);
        p.setColor(Theme.SUCCESS);
        p.setAlpha((int) (255 * Math.max(0f, 1f - k * 1.1f)));
        for (int i = 0; i < 7; i++) {
            float dir = (i - 3) / 3f;
            float dx = dir * size * 0.30f * k;
            float dy = -(size * 0.34f * k - size * 0.55f * k * k) - size * 0.04f * i;
            float x = weedX + dx;
            float y = baseY + dy;
            c.drawLine(x, y, x + dir * size * 0.03f, y - size * 0.05f, p);
        }
        p.setAlpha(255);
    }
}
