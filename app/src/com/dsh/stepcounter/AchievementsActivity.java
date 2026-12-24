package com.dsh.stepcounter;

import android.app.Activity;
import android.graphics.drawable.GradientDrawable;
import android.os.Bundle;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.view.WindowInsets;
import android.widget.Button;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ProgressBar;
import android.widget.ScrollView;
import android.widget.TextView;

/**
 * Экран «Достижения»: список всех медалей с прогрессом.
 *
 * Раньше это была пятая вкладка, но место внизу понадобилось для «Событий»,
 * поэтому достижения открываются кнопкой из профиля (Магазин и Коллекция,
 * под ними Сумка и Достижения).
 */
public class AchievementsActivity extends Activity {

    private GameState game;

    @Override
    protected void onCreate(Bundle b) {
        Theme.load(this);
        setTheme(Theme.styleRes());
        super.onCreate(b);
        Theme.bars(this);
        game = GameState.load(this);

        final int pad = dp(Ui.SCREEN_PAD);
        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setBackgroundColor(Theme.BG_TOP);
        root.setOnApplyWindowInsetsListener(new View.OnApplyWindowInsetsListener() {
            @Override public WindowInsets onApplyWindowInsets(View v, WindowInsets in) {
                v.setPadding(pad, in.getSystemWindowInsetTop() + dp(Ui.S2),
                        pad, in.getSystemWindowInsetBottom());
                return in;
            }
        });

        TextView title = new TextView(this);
        title.setText("Достижения");
        title.setTextColor(Theme.ACCENT_SOFT);
        title.setTextSize(Ui.T_TITLE);
        Ui.capTitle(title);
        title.setTypeface(Ui.medium());

        Button close = headerClose("Закрыть достижения");
        LinearLayout head = new LinearLayout(this);
        head.setOrientation(LinearLayout.HORIZONTAL);
        head.setGravity(Gravity.CENTER_VERTICAL);
        head.setPadding(0, 0, 0, dp(Ui.S2));
        head.addView(title, new LinearLayout.LayoutParams(0,
                ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        head.addView(close, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        root.addView(head);
        root.addView(Ui.divider(this));

        ScrollView scroll = new ScrollView(this);
        LinearLayout list = new LinearLayout(this);
        list.setOrientation(LinearLayout.VERTICAL);
        list.setPadding(0, dp(Ui.S3), 0, dp(Ui.S4));

        int opened = 0;
        for (Achievements.Ach a : Achievements.ALL) {
            if (game.unlocked.contains(a.id)) opened++;
        }

        TextView counter = new TextView(this);
        counter.setText("Открыто " + opened + " из " + Achievements.ALL.size());
        counter.setTextColor(Theme.MUTED);
        counter.setTextSize(Ui.T_CAPTION);
        counter.setTypeface(Ui.medium());
        LinearLayout.LayoutParams cp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        cp.topMargin = dp(Ui.S2);
        cp.bottomMargin = dp(Ui.S1);
        list.addView(counter, cp);

        // D-33: экран подсказывает следующий шаг, а не заканчивается пустотой
        TextView hint = new TextView(this);
        hint.setText("Медали открываются сами — шагай, собирай цветы и ухаживай за садом.");
        hint.setTextColor(Theme.FAINT);
        hint.setTextSize(Ui.T_CAPTION);
        hint.setLineSpacing(dp(Ui.S1), 1f);
        LinearLayout.LayoutParams hp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        hp.bottomMargin = dp(Ui.S3);
        list.addView(hint, hp);

        for (Achievements.Ach a : Achievements.ALL) {
            list.addView(card(a));
        }

        scroll.addView(list, new FrameLayoutParams());
        root.addView(scroll, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f));
        setContentView(root);
    }

    /** Обёртка, чтобы не тащить android.widget.FrameLayout.LayoutParams целиком. */
    private static class FrameLayoutParams extends android.widget.FrameLayout.LayoutParams {
        FrameLayoutParams() { super(android.widget.FrameLayout.LayoutParams.MATCH_PARENT,
                android.widget.FrameLayout.LayoutParams.WRAP_CONTENT); }
    }

    private int daySteps() {
        return Steps.refreshToday(this);
    }

    /** Обесцвечивание и лёгкое затемнение для ещё не открытых достижений. */
    private static android.graphics.ColorFilter grayFilter() {
        android.graphics.ColorMatrix m = new android.graphics.ColorMatrix();
        m.setSaturation(0.25f);
        m.postConcat(new android.graphics.ColorMatrix(new float[]{
                0.82f, 0, 0, 0, 0,
                0, 0.82f, 0, 0, 0,
                0, 0, 0.82f, 0, 0,
                0, 0, 0, 1, 0}));
        return new android.graphics.ColorMatrixColorFilter(m);
    }

    private View card(Achievements.Ach a) {
        boolean on = game.unlocked.contains(a.id);
        int cur = Math.min(Achievements.progress(a, game, daySteps()), a.target);
        boolean levelAch = a.metric == Achievements.Metric.LEVEL;
        if (levelAch) cur = Math.max(0, Math.min(a.target - 1, game.level() - 1));

        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        GradientDrawable bg = new GradientDrawable();
        // D-24: полученное достижение выглядит тише незакрытой цели —
        // ровная поверхность, обычное начертание и спокойная подпись «готово».
        bg.setColor(on ? Theme.SURFACE : Theme.SURFACE_HI);
        bg.setCornerRadius(dp(Ui.R_LARGE));
        bg.setStroke(dp(1), on ? Theme.CARD_STROKE : Theme.STROKE);
        row.setBackground(bg);
        row.setPadding(dp(Ui.S3), dp(Ui.S3), dp(Ui.S3), dp(Ui.S3));

        ImageView badge = new ImageView(this);
        try {
            // сначала медаль по теме и уровню, потом старая картинка на каждое достижение
            int rid = getResources().getIdentifier(a.medal(), "drawable", getPackageName());
            if (rid == 0) {
                rid = getResources().getIdentifier("medal_" + a.id, "drawable", getPackageName());
            }
            if (rid != 0) badge.setImageResource(rid);
            if (on) {
                badge.setColorFilter(null);
                badge.setAlpha(1f);
            } else {
                // не заработано: медаль обесцвечена и приглушена, но рисунок видно
                badge.setColorFilter(grayFilter());
                badge.setAlpha(0.5f);
            }
        } catch (Exception ignored) { }
        badge.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
        LinearLayout.LayoutParams blp = new LinearLayout.LayoutParams(
                dp(Ui.TOUCH), dp(Ui.TOUCH));
        blp.rightMargin = dp(Ui.S3);
        row.addView(badge, blp);

        LinearLayout col = new LinearLayout(this);
        col.setOrientation(LinearLayout.VERTICAL);

        TextView t = new TextView(this);
        t.setText(a.title);
        t.setTextSize(Ui.T_BODY);
        t.setTextColor(on ? Theme.DIM : Theme.TEXT);
        t.setTypeface(on ? Ui.sans() : Ui.medium());
        col.addView(t);

        TextView d = new TextView(this);
        d.setText(a.desc);
        d.setTextSize(Ui.T_CAPTION);
        d.setTextColor(Theme.MUTED);
        d.setPadding(0, dp(Ui.S1), 0, 0);
        d.setLineSpacing(dp(Ui.S1), 1f);
        col.addView(d);

        ProgressBar bar = new ProgressBar(this, null, android.R.attr.progressBarStyleHorizontal);
        bar.setMax(levelAch ? Math.max(1, a.target - 1) : a.target);
        bar.setProgress(cur);
        LinearLayout.LayoutParams brp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, dp(Ui.S2));
        brp.topMargin = dp(Ui.S2);
        col.addView(bar, brp);

        row.addView(col, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

        // Подпись состояния — под полосой прогресса: на 320 dp и при крупном
        // системном шрифте она переносится, не отбирая ширину у названия.
        TextView state = new TextView(this);
        state.setText(on ? "готово"
                : (levelAch ? "уровень " + game.level() + " из " + a.target
                            : cur + " / " + a.target));
        state.setTextSize(Ui.T_CAPTION);
        state.setTextColor(on ? Theme.MUTED : Theme.DIM);
        state.setGravity(Gravity.END);
        LinearLayout.LayoutParams stp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        stp.topMargin = dp(Ui.S1);
        col.addView(state, stp);

        LinearLayout.LayoutParams rp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        rp.bottomMargin = dp(Ui.S2);
        row.setLayoutParams(rp);
        return row;
    }

    /** Кнопка «закрыть» в шапке: цель касания 48 dp, осмысленное имя для TalkBack. */
    private Button headerClose(String description) {
        Button b = new Button(this);
        b.setText("Закрыть");
        b.setAllCaps(false);
        b.setTextSize(Ui.T_CAPTION);
        b.setTypeface(Ui.medium());
        b.setTextColor(Theme.MUTED);
        b.setMinHeight(dp(Ui.TOUCH));
        b.setMinimumHeight(dp(Ui.TOUCH));
        b.setMinWidth(dp(Ui.TOUCH));
        b.setMinimumWidth(dp(Ui.TOUCH));
        b.setPadding(dp(Ui.S2), 0, dp(Ui.S2), 0);
        b.setStateListAnimator(null);
        TypedValue tv = new TypedValue();
        if (getTheme().resolveAttribute(android.R.attr.selectableItemBackgroundBorderless, tv, true)) {
            b.setBackgroundResource(tv.resourceId);
        } else {
            b.setBackground(null);
        }
        b.setContentDescription(description);
        b.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { finish(); }
        });
        return b;
    }

    private int dp(int v) {
        return Math.round(getResources().getDisplayMetrics().density * v);
    }
}
