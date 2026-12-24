package com.dsh.stepcounter;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.StateListDrawable;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.Button;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.TextView;

/** Единая визуальная система: цвета, шрифты, отступы, кнопки. */
public final class Ui {

    // палитра
    
    
    
    
    
    

    
    
    
    

    
    
    
    
    

    // Сетка отступов (D-01, D-18): 4 / 8 / 16 / 24 / 32 / 40 dp.
    public static final int S1 = 4, S2 = 8, S3 = 16, S4 = 24, S5 = 32, S6 = 40;
    /** Боковое поле экрана по сетке (D-18). */
    public static final int SCREEN_PAD = 20;
    /** Минимальный зазор между соседними целями касания (D-17). */
    public static final int GAP = 8;

    // Радиусы (D-18): только 8 / 16 / 24 dp.
    public static final int R_SMALL = 8, R_MEDIUM = 16, R_LARGE = 24;
    /** Минимальная цель касания (D-16). */
    public static final int TOUCH = 48;

    // Движение (D-01): тайминги по токенам. Действующее поведение
    // анимаций не меняется — решение R-02.
    public static final long DUR_FAST = 100, DUR_BASE = 200, DUR_SLOW = 300, DUR_MAX = 500;

    // Шкала шрифтов: подписи ≥ 14 sp, body 16–18 sp, заголовки 22–30 sp.
    public static final float T_CAPTION = 14f;
    public static final float T_BODY = 16f;
    public static final float T_TITLE = 24f;
    public static final float T_VALUE = 18f;
    /** Устаревшее имя для подписей-секций; оставлено для совместимости. */
    public static final float T_CAPS = T_CAPTION;

    private Ui() { }

    /**
     * Базовая линия для вертикального центра текста по метрикам шрифта.
     * Без этого базовая линия подбирается на глаз и текст в разных блоках
     * «висит» по-разному.
     */
    public static float baseline(Paint paint, float centerY) {
        Paint.FontMetrics fm = paint.getFontMetrics();
        return centerY - (fm.ascent + fm.descent) / 2f;
    }

    /**
     * Русское склонение по числу: 1 лейка, 2 лейки, 5 леек.
     * Отдельные случаи — 11…14 леек и 21 лейка: правило «по последней цифре»
     * на них не работает, поэтому сначала проверяем остаток от 100.
     */
    public static String plural(int n, String one, String few, String many) {
        int a = Math.abs(n) % 100;
        if (a >= 11 && a <= 14) return many;
        switch (Math.abs(n) % 10) {
            case 1: return one;
            case 2:
            case 3:
            case 4: return few;
            default: return many;
        }
    }

    /** «1 лейка», «2 лейки», «5 леек». */
    public static String leeks(int n) {
        return num(n) + " " + plural(n, "лейка", "лейки", "леек");
    }

    /** «1 шаг», «2 шага», «5 шагов». */
    public static String steps(int n) {
        return num(n) + " " + plural(n, "шаг", "шага", "шагов");
    }

    /**
     * Время в движении: до часа — минуты, дальше часы и минуты.
     * «66 мин» человек ещё понимает, «950 мин» — уже нет.
     */
    public static String duration(int minutes) {
        if (minutes < 60) return minutes + " мин";
        int h = minutes / 60;
        int m = minutes % 60;
        if (m == 0) return h + " ч";
        return h + " ч " + m + " мин";
    }
    /** «1 цветок», «2 цветка», «5 цветов». */
    /** Только слово для числа: «шагов», «шага», «шаг». */
    public static String pluralWord(int n) {
        return plural(n, "шаг", "шага", "шагов");
    }

    /** Число с тонкими пробелами между разрядами: 93 906. */
    public static String num(int n) {
        String s = String.valueOf(Math.abs((long) n));
        StringBuilder out = new StringBuilder();
        for (int i = 0; i < s.length(); i++) {
            if (i > 0 && (s.length() - i) % 3 == 0) out.append(' ');
            out.append(s.charAt(i));
        }
        return (n < 0 ? "-" : "") + out;
    }

    public static String flowers(int n) {
        return plural(n, "цветок", "цветка", "цветов");
    }

    public static int dp(Context c, float v) {
        return Math.round(TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_DIP, v,
                c.getResources().getDisplayMetrics()));
    }

    public static Typeface sans() { return Typeface.create("sans-serif", Typeface.NORMAL); }
    public static Typeface medium() { return Typeface.create("sans-serif-medium", Typeface.NORMAL); }
    /** D-11: тонкие начертания из интерфейса убраны — только обычное. */
    public static Typeface light() { return sans(); }
    /** D-11, R-08: сериф в интерфейсе не используется (он остаётся в арте открыток). */
    public static Typeface serif() { return sans(); }

    /** Заголовок экрана: системный шрифт, обычный регистр, без разрядки (D-11, D-12). */
    public static TextView title(Context c, String text) {
        TextView t = new TextView(c);
        t.setText(text);
        t.setTextColor(Theme.TEXT);
        t.setTextSize(T_TITLE);
        capTitle(t);
        t.setTypeface(medium());
        return t;
    }

    /**
     * D-37: заголовок экрана при системном шрифте 200% растёт не больше чем в 1,5 раза,
     * иначе одно слово не помещается рядом с кнопкой «Закрыть» и ломается пополам.
     * Основной текст при этом продолжает расти до 200%.
     */
    public static void capTitle(TextView t) {
        float fs = t.getResources().getConfiguration().fontScale;
        if (fs > 1.5f) {
            float px = t.getTextSize() * (1.5f / fs);
            t.setTextSize(TypedValue.COMPLEX_UNIT_PX, px);
        }
    }

    /** Подпись-секция: без КАПСА и разрядки (D-12). */
    public static TextView section(Context c, String text) {
        TextView t = new TextView(c);
        t.setText(text);
        t.setTextColor(Theme.MUTED);
        t.setTextSize(T_CAPTION);
        t.setTypeface(medium());
        t.setPadding(0, dp(c, 20), 0, dp(c, 8));
        return t;
    }

    /** Карточка (D-02): единая поверхность, радиус 16 dp, поля 16 dp. */
    public static LinearLayout card(Context c) {
        return card(c, 16);
    }

    public static LinearLayout card(Context c, int paddingDp) {
        LinearLayout box = new LinearLayout(c);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setBackground(round(c, Theme.SURFACE, R_MEDIUM, Theme.STROKE));
        int p = dp(c, paddingDp);
        box.setPadding(p, p, p, p);
        return box;
    }

    /**
     * Кнопка-иконка с целью касания не меньше 48×48 dp (D-02, D-16).
     * Иконка центрируется, для TalkBack задаётся осмысленное имя.
     */
    public static FrameLayout iconButton(Context c, View icon, int iconDp, String description,
                                        View.OnClickListener onClick) {
        FrameLayout wrap = new FrameLayout(c);
        wrap.setMinimumWidth(dp(c, TOUCH));
        wrap.setMinimumHeight(dp(c, TOUCH));
        wrap.setContentDescription(description);
        wrap.setOnClickListener(onClick);
        wrap.setClickable(true);
        wrap.setFocusable(true);
        TypedValue tv = new TypedValue();
        if (c.getTheme().resolveAttribute(android.R.attr.selectableItemBackgroundBorderless, tv, true)) {
            wrap.setBackgroundResource(tv.resourceId);
        }
        if (icon != null) {
            FrameLayout.LayoutParams lp = new FrameLayout.LayoutParams(dp(c, iconDp), dp(c, iconDp));
            lp.gravity = Gravity.CENTER;
            wrap.addView(icon, lp);
        }
        return wrap;
    }

    /** Векторный шеврон вместо текстового глифа «›» (D-19). */
    public static View chevron(Context c, int color) {
        ChevronView v = new ChevronView(c, color);
        v.setLayoutParams(new LinearLayout.LayoutParams(dp(c, 20), dp(c, 20)));
        return v;
    }

    private static final class ChevronView extends View {
        private final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Path path = new Path();

        ChevronView(Context c, int color) {
            super(c);
            p.setColor(color);
            p.setStyle(Paint.Style.STROKE);
            p.setStrokeWidth(dp(c, 1.8f));
            p.setStrokeCap(Paint.Cap.ROUND);
            p.setStrokeJoin(Paint.Join.ROUND);
        }

        @Override protected void onDraw(Canvas canvas) {
            super.onDraw(canvas);
            float w = getWidth(), h = getHeight();
            float cx = w / 2f, cy = h / 2f, r = Math.min(w, h) * 0.18f;
            path.reset();
            path.moveTo(cx - r * 0.6f, cy - r * 1.6f);
            path.lineTo(cx + r * 0.8f, cy);
            path.lineTo(cx - r * 0.6f, cy + r * 1.6f);
            canvas.drawPath(path, p);
        }
    }

    public static TextView text(Context c, String s, float size, int color) {
        TextView t = new TextView(c);
        t.setText(s);
        t.setTextSize(size);
        t.setTextColor(color);
        t.setLineSpacing(dp(c, 2), 1f);
        return t;
    }

    private static GradientDrawable round(Context c, int color, int radiusDp, int strokeColor) {
        GradientDrawable d = new GradientDrawable();
        d.setColor(color);
        d.setCornerRadius(dp(c, radiusDp));
        if (strokeColor != 0) d.setStroke(dp(c, 1), strokeColor);
        return d;
    }

    private static void ripple(Button b, Context c, int base, int pressed, int radiusDp, int stroke) {
        StateListDrawable states = new StateListDrawable();
        states.addState(new int[]{android.R.attr.state_pressed},
                round(c, pressed, radiusDp, stroke));
        states.addState(new int[]{}, round(c, base, radiusDp, stroke));
        b.setBackground(states);
    }

    /** Главная кнопка: высота ≥ 48 dp, радиус 24 dp (D-02, D-16). */
    public static Button primary(Context c, String text) {
        Button b = baseButton(c, text, Theme.ON_ACCENT, T_BODY);
        ripple(b, c, Theme.ACCENT, Theme.ACCENT_DEEP, R_LARGE, 0);
        b.setMinHeight(dp(c, TOUCH));
        b.setMinimumHeight(dp(c, TOUCH));
        return b;
    }

    /** Второстепенная кнопка-контур: высота ≥ 48 dp. */
    public static Button secondary(Context c, String text) {
        Button b = baseButton(c, text, Theme.TEXT, T_BODY);
        ripple(b, c, Theme.SURFACE_HI, Theme.STROKE, R_LARGE, 1);
        b.setMinHeight(dp(c, TOUCH));
        b.setMinimumHeight(dp(c, TOUCH));
        return b;
    }

    /** Фирменный дизайн-диалог вместо системного серого AlertDialog. */
    public static UiDialog.Builder dialog(Context c) {
        return new UiDialog.Builder(c);
    }

    /** Строка-пункт списка с шевроном: высота 56 dp, текст 16 sp. */
    public static LinearLayout row(Context c, String text) {
        LinearLayout row = new LinearLayout(c);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        GradientDrawable d = round(c, Theme.SURFACE, R_MEDIUM, 0);
        row.setBackground(d);
        row.setPadding(dp(c, 16), 0, dp(c, 12), 0);
        row.setClickable(true);
        row.setFocusable(true);

        TextView t = text(c, text, T_BODY, Theme.TEXT);
        row.addView(t, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        row.addView(chevron(c, Theme.MUTED));

        row.setLayoutParams(new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, dp(c, 56)));
        return row;
    }

    /** Пустое состояние: объяснение и следующий шаг (D-02, D-32). */
    public static LinearLayout emptyState(Context c, String title, String hint) {
        LinearLayout box = card(c, 20);
        TextView t = text(c, title, T_BODY, Theme.TEXT);
        t.setTypeface(medium());
        box.addView(t);
        if (hint != null && !hint.isEmpty()) {
            TextView h = text(c, hint, T_CAPTION, Theme.MUTED);
            h.setPadding(0, dp(c, S2), 0, 0);
            box.addView(h);
        }
        return box;
    }

    private static Button baseButton(Context c, String text, int color, float size) {
        Button b = new Button(c);
        b.setText(text);
        b.setAllCaps(false);
        b.setTextSize(size);
        b.setTextColor(color);
        b.setTypeface(medium());
        b.setStateListAnimator(null);
        b.setPadding(dp(c, 16), 0, dp(c, 16), 0);
        b.setMinHeight(dp(c, TOUCH));
        b.setMinimumHeight(dp(c, TOUCH));
        return b;
    }

    public static View divider(Context c) {
        View v = new View(c);
        v.setBackgroundColor(Theme.STROKE);
        v.setLayoutParams(new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, Math.max(1, dp(c, 0.7f))));
        return v;
    }
}
