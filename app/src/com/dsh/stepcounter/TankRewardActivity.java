package com.dsh.stepcounter;

import android.app.Activity;
import android.content.Context;
import android.content.Intent;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.RadialGradient;
import android.graphics.RectF;
import android.graphics.Shader;
import android.graphics.drawable.GradientDrawable;
import android.os.Bundle;
import android.os.SystemClock;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.view.WindowInsets;
import android.widget.Button;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;

/**
 * Вручение награды за 10 побед в «Танках» к 23 февраля.
 *
 * Сначала сверкающая карточка с семечком «Февральской розы», по кнопке «Дальше» —
 * карточка с открыткой к 23 февраля и кнопкой сохранения в галерею телефона.
 * Позади карточек идёт праздничный салют (тот же, что у достижений).
 */
public class TankRewardActivity extends Activity {

    private LinearLayout column;
    private Bitmap postcardBmp;
    /** Открытка уже сохранена в галерею — не плодим копии. */
    private boolean postcardSaved;
    /** Уже на экране открытки (а не семечка). */
    private boolean postcardShown;

    private int dp(float v) { return Ui.dp(this, v); }

    @Override protected void onCreate(Bundle saved) {
        Theme.load(this);
        setTheme(Theme.styleRes());
        super.onCreate(saved);
        Theme.bars(this);
        getWindow().setStatusBarColor(Color.TRANSPARENT);
        getWindow().setNavigationBarColor(Color.TRANSPARENT);

        final FrameLayout root = new FrameLayout(this);
        root.setBackgroundColor(Theme.BG_TOP);
        root.setOnApplyWindowInsetsListener(new View.OnApplyWindowInsetsListener() {
            @Override public WindowInsets onApplyWindowInsets(View v, WindowInsets insets) {
                v.setPadding(0, insets.getSystemWindowInsetTop(),
                        0, insets.getSystemWindowInsetBottom());
                return insets;
            }
        });

        AchievementActivity.Fireworks fireworks =
                new AchievementActivity.Fireworks(this, Theme.GOLD);
        fireworks.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
        root.addView(fireworks, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));

        ScrollView scroll = new ScrollView(this);
        scroll.setFillViewport(true);
        scroll.setVerticalScrollBarEnabled(false);
        column = new LinearLayout(this);
        column.setOrientation(LinearLayout.VERTICAL);
        column.setGravity(Gravity.CENTER);
        column.setPadding(dp(20), dp(16), dp(20), dp(16));
        scroll.addView(column, new ScrollView.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        root.addView(scroll, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));

        setContentView(root);
        showSeed();
    }

    /** Карточка с семечком «Февральской розы». */
    private void showSeed() {
        column.removeAllViews();

        postcardShown = false;
        TextView kick = kicker("Награда за 10 побед получена");
        LinearLayout.LayoutParams klp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        klp.bottomMargin = dp(12);
        column.addView(kick, klp);

        LinearLayout content = new LinearLayout(this);
        content.setOrientation(LinearLayout.VERTICAL);
        content.setGravity(Gravity.CENTER_HORIZONTAL);
        content.setPadding(dp(18), dp(18), dp(18), dp(16));

        FrameLayout iconBox = new FrameLayout(this);
        iconBox.addView(new GlowView(this), new FrameLayout.LayoutParams(
                dp(200), dp(200), Gravity.CENTER));
        ImageView art = new ImageView(this);
        int icon = Rare.seedIcon(this, Rare.FEB);
        if (icon != 0) art.setImageResource(icon);
        art.setScaleType(ImageView.ScaleType.FIT_CENTER);
        art.setContentDescription("Семечко «Февральской розы»");
        iconBox.addView(art, new FrameLayout.LayoutParams(
                dp(160), dp(160), Gravity.CENTER));
        content.addView(iconBox, new LinearLayout.LayoutParams(dp(200), dp(200)));

        TextView title = rewardTitle("Семечко «Февральской розы»");
        LinearLayout.LayoutParams tlp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        tlp.topMargin = dp(12);
        content.addView(title, tlp);

        TextView text = rewardCaption(
                "Семечко уже в сумке. Нажми «Дальше» — там открытка к 23 февраля.");
        LinearLayout.LayoutParams clp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        clp.topMargin = dp(8);
        content.addView(text, clp);

        column.addView(shiningCard(content));

        Button next = Ui.primary(this, "Дальше");
        next.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { showPostcard(); }
        });
        LinearLayout.LayoutParams nlp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        nlp.topMargin = dp(14);
        column.addView(next, nlp);
    }

    /** Карточка с открыткой к 23 февраля и сохранением в галерею. */
    private void showPostcard() {
        if (postcardBmp == null) postcardBmp = TankEvent.postcard(this);
        postcardShown = true;
        column.removeAllViews();

        TextView kick = kicker("И ещё один подарок");
        LinearLayout.LayoutParams klp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        klp.bottomMargin = dp(12);
        column.addView(kick, klp);

        LinearLayout content = new LinearLayout(this);
        content.setOrientation(LinearLayout.VERTICAL);
        content.setGravity(Gravity.CENTER_HORIZONTAL);
        content.setPadding(dp(18), dp(18), dp(18), dp(16));

        FrameLayout photo = new FrameLayout(this);
        GradientDrawable pbg = new GradientDrawable();
        pbg.setColor(Color.BLACK);
        pbg.setCornerRadius(dp(Ui.R_MEDIUM));
        pbg.setStroke(dp(1), Theme.STROKE);
        photo.setBackground(pbg);
        photo.setClipToOutline(true);
        ImageView iv = new ImageView(this);
        if (postcardBmp != null) iv.setImageBitmap(postcardBmp);
        iv.setScaleType(ImageView.ScaleType.FIT_CENTER);
        iv.setContentDescription("Открытка к 23 февраля");
        photo.addView(iv, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
        content.addView(photo, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, dp(360)));

        TextView title = rewardTitle("Открытка к 23 февраля");
        LinearLayout.LayoutParams tlp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        tlp.topMargin = dp(12);
        content.addView(title, tlp);

        TextView text = rewardCaption(
                "Награда уже твоя, открытка — в коллекции. «Сохранить в галерею» или «Готово» — "
                        + "открытка в любом случае попадает в галерею телефона.");
        LinearLayout.LayoutParams clp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        clp.topMargin = dp(8);
        content.addView(text, clp);

        column.addView(shiningCard(content));

        Button save = Ui.primary(this, "Сохранить в галерею");
        save.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) {
                savePostcardIfNeeded(true);
                completeAndOpenEvent();
            }
        });
        LinearLayout.LayoutParams slp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        slp.topMargin = dp(14);
        column.addView(save, slp);

        Button done = Ui.secondary(this, "Готово");
        done.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) {
                savePostcardIfNeeded(false);
                completeAndOpenEvent();
            }
        });
        LinearLayout.LayoutParams dlp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        dlp.topMargin = dp(10);
        column.addView(done, dlp);
    }

    /** Сохранить открытку в галерею, если ещё не сохраняли. */
    private void savePostcardIfNeeded(boolean showMissingToast) {
        if (postcardSaved) return;
        if (postcardBmp == null) postcardBmp = TankEvent.postcard(this);
        if (postcardBmp == null) {
            if (showMissingToast) {
                Toast.makeText(this, "Открытка не найдена", Toast.LENGTH_SHORT).show();
            }
            return;
        }
        if (Postcard.saveToGalleryWithToast(this, postcardBmp, "ШагоСад-23февраля")) {
            postcardSaved = true;
        }
    }

    @Override public void onBackPressed() {
        // «Назад» не должен пропускать награду: с семечка — на открытку, с открытки — сохранить и выйти
        if (!postcardShown) {
            showPostcard();
            return;
        }
        savePostcardIfNeeded(false);
        completeAndOpenEvent();
    }

    /** Прогресс сброшен к 1 уровню (награда остаётся), открываем окно ивента «Танки». */
    private void completeAndOpenEvent() {
        GameState st = GameState.load(this);
        st.tankLevel = 0;
        st.save(this);
        TankEvent.openEventWindow(this);
        finish();
    }

    @Override protected void onActivityResult(int req, int res, Intent data) {
        super.onActivityResult(req, res, data);
        Postcard.onSaveResult(this, req, res, data);
    }

    private TextView kicker(String s) {
        TextView t = new TextView(this);
        t.setText(s);
        t.setTextSize(Ui.T_CAPTION + 2f);
        t.setTextColor(Theme.GOLD);
        t.setTypeface(Ui.medium());
        t.setGravity(Gravity.CENTER);
        t.setIncludeFontPadding(false);
        return t;
    }

    private TextView rewardTitle(String s) {
        TextView t = new TextView(this);
        t.setText(s);
        t.setTextSize(22f);
        Ui.capTitle(t);
        t.setTextColor(Theme.TEXT);
        t.setTypeface(Ui.medium());
        t.setGravity(Gravity.CENTER);
        t.setIncludeFontPadding(false);
        return t;
    }

    private TextView rewardCaption(String s) {
        TextView t = new TextView(this);
        t.setText(s);
        t.setTextSize(15f);
        t.setTextColor(Theme.DIM);
        t.setGravity(Gravity.CENTER);
        t.setLineSpacing(dp(3), 1f);
        return t;
    }

    /** Карточка с золотой рамкой, пробегающим бликом и искрами. */
    private ShiningCard shiningCard(View content) {
        final ShiningCard card = new ShiningCard(this);
        GradientDrawable bg = new GradientDrawable();
        bg.setColor(Theme.SURFACE);
        bg.setCornerRadius(dp(Ui.R_LARGE));
        bg.setStroke(dp(2), Theme.GOLD);
        card.setBackground(bg);
        card.setClipToOutline(true);
        card.addView(content, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        card.setAlpha(0f);
        card.setScaleX(0.92f);
        card.setScaleY(0.92f);
        card.animate().alpha(1f).scaleX(1f).scaleY(1f).setDuration(Ui.DUR_SLOW).start();
        return card;
    }

    /** Мягкое пульсирующее свечение за семечком. */
    private static final class GlowView extends View {
        private final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final long start = SystemClock.uptimeMillis();

        GlowView(Context c) { super(c); }

        @Override protected void onDraw(Canvas c) {
            int w = getWidth(), h = getHeight();
            if (w <= 0 || h <= 0) return;
            float pulse = 0.75f + 0.25f * (float) Math.sin((SystemClock.uptimeMillis() - start) / 700f);
            int center = (Theme.GOLD & 0x00FFFFFF) | ((int) (80 * pulse) << 24);
            int edge = Theme.GOLD & 0x00FFFFFF;
            float r = Math.min(w, h) * 0.5f;
            p.setShader(new RadialGradient(w / 2f, h / 2f, r, center, edge, Shader.TileMode.CLAMP));
            c.drawCircle(w / 2f, h / 2f, r, p);
            p.setShader(null);
            postInvalidateOnAnimation();
        }
    }

    /** Карточка с бегущим бликом и мерцающими искрами. */
    private static final class ShiningCard extends FrameLayout {
        private final Paint sweep = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint bmpPaint = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.FILTER_BITMAP_FLAG);
        private final Bitmap[] sprites = new Bitmap[8];
        private final RectF dst = new RectF();
        private final float density;
        private final long start = SystemClock.uptimeMillis();

        private static final float[][] SPARKS = {
                {0.06f, 0.10f, 0.9f, 0.0f, 24f},
                {0.94f, 0.13f, 0.7f, 1.7f, 28f},
                {0.09f, 0.90f, 0.8f, 2.4f, 22f},
                {0.92f, 0.88f, 0.75f, 3.1f, 26f},
                {0.50f, 0.03f, 0.6f, 4.2f, 20f},
                {0.03f, 0.50f, 0.65f, 5.0f, 18f},
                {0.97f, 0.52f, 0.6f, 5.6f, 22f},
                {0.34f, 0.24f, 0.55f, 1.2f, 15f},
                {0.68f, 0.32f, 0.5f, 3.4f, 16f},
                {0.30f, 0.74f, 0.5f, 4.8f, 14f},
                {0.72f, 0.78f, 0.55f, 0.6f, 16f}
        };

        ShiningCard(Context c) {
            super(c);
            density = getResources().getDisplayMetrics().density;
            for (int i = 0; i < sprites.length; i++) {
                int id = getResources().getIdentifier(
                        "fx_spark_0" + (i + 1), "drawable", getContext().getPackageName());
                if (id != 0) sprites[i] = BitmapFactory.decodeResource(getResources(), id);
            }
            setWillNotDraw(false);
        }

        @Override protected void dispatchDraw(Canvas c) {
            super.dispatchDraw(c);
            int w = getWidth(), h = getHeight();
            if (w <= 0 || h <= 0) return;
            long now = SystemClock.uptimeMillis() - start;

            // диагональный блик, пробегающий по карточке
            float phase = (now % 2800L) / 2800f;
            float band = w * 0.11f;
            float cx = -band * 1.6f + (w + band * 3.2f) * phase;
            sweep.setShader(new LinearGradient(cx - band, 0, cx + band, 0,
                    new int[]{0x00FFFFFF, 0x3DFFFFFF, 0x00FFFFFF},
                    new float[]{0f, 0.5f, 1f}, Shader.TileMode.CLAMP));
            int save = c.save();
            c.rotate(-18f, w / 2f, h / 2f);
            c.drawRect(cx - band, -h, cx + band, h * 2f, sweep);
            c.restoreToCount(save);
            sweep.setShader(null);

            // мерцающие искорки вокруг карточки и картинки
            for (int i = 0; i < SPARKS.length; i++) {
                float[] s = SPARKS[i];
                float tw = 0.5f + 0.5f * (float) Math.sin(now / 1000f * s[2] + s[3]);
                int alpha = (int) (255f * (0.15f + 0.85f * tw * tw));
                Bitmap b = sprites[i % sprites.length];
                if (b == null) continue;
                float half = s[4] * density * 0.5f * (0.6f + 0.5f * tw);
                float x = s[0] * w, y = s[1] * h;
                dst.set(x - half, y - half, x + half, y + half);
                bmpPaint.setAlpha(alpha);
                c.drawBitmap(b, null, dst, bmpPaint);
            }
            bmpPaint.setAlpha(255);
            postInvalidateOnAnimation();
        }
    }
}
