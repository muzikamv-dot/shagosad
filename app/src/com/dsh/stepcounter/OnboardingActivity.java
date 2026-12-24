package com.dsh.stepcounter;

import android.app.Activity;
import android.content.SharedPreferences;
import android.graphics.Color;
import android.graphics.drawable.GradientDrawable;
import android.os.Bundle;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.view.WindowInsets;
import android.widget.Button;
import android.widget.CheckBox;
import android.widget.EditText;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

/** Первое знакомство: что за игра, зачем цель, как получить карточку. */
public class OnboardingActivity extends Activity {

    private static final int GOAL_MIN = 1000;
    private static final int GOAL_MAX = 100000;

    private GameState game;
    private int chosen = 10000;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        Theme.load(this);
        setTheme(Theme.styleRes());
        super.onCreate(savedInstanceState);
        Theme.bars(this);
        getWindow().setStatusBarColor(Color.TRANSPARENT);
        game = GameState.load(this);
        chosen = game.goal;
        setContentView(build());
    }

    private int dp(int v) {
        return Math.round(TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_DIP, v,
                getResources().getDisplayMetrics()));
    }

    private View build() {
        final int pad = dp(Ui.SCREEN_PAD);

        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setBackgroundColor(Theme.BG_TOP);
        root.setOnApplyWindowInsetsListener(new View.OnApplyWindowInsetsListener() {
            @Override public WindowInsets onApplyWindowInsets(View v, WindowInsets in) {
                v.setPadding(pad, in.getSystemWindowInsetTop() + dp(Ui.S2),
                        pad, in.getSystemWindowInsetBottom() + dp(Ui.S2));
                return in;
            }
        });

        // содержимое прокручивается: на маленьких экранах всё влезает
        ScrollView scroll = new ScrollView(this);
        scroll.setFillViewport(true);
        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setGravity(Gravity.CENTER_HORIZONTAL);
        scroll.addView(box);

        // обложка: сад в сумерках, низ картинки тёмный — под ним живёт текст
        ImageView hero = new ImageView(this);
        hero.setImageResource(R.drawable.onboarding_hero);
        hero.setScaleType(ImageView.ScaleType.CENTER_CROP);
        LinearLayout.LayoutParams hlp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, dp(240));
        hlp.bottomMargin = dp(Ui.S2);
        box.addView(hero, hlp);

        TextView title = new TextView(this);
        title.setText("ШагоСад");
        title.setTextColor(Theme.TEXT);
        title.setTextSize(26);
        Ui.capTitle(title);
        title.setTypeface(Ui.medium());
        title.setGravity(Gravity.CENTER);
        box.addView(title);

        TextView sub = new TextView(this);
        sub.setText("Уютная коллекционная игра о шагах");
        sub.setTextColor(Theme.MUTED);
        sub.setTextSize(Ui.T_BODY);
        sub.setGravity(Gravity.CENTER);
        sub.setPadding(0, dp(Ui.S1), 0, dp(Ui.S3));
        box.addView(sub);

        step(box, "1", "Ставишь цель", "Сколько шагов в день комфортно именно тебе.");
        step(box, "2", "Проходишь их", "Лейки набегают по мере шагов. Десять поливов — и цветок твой.");
        step(box, "3", "Собираешь карточку", "Цветок уникален: своё имя, оттенок и пожелание. "
                + "Открытку можно сохранить в галерею.");

        TextView goalTitle = new TextView(this);
        goalTitle.setText("Цель на день");
        goalTitle.setTextColor(Theme.MUTED);
        goalTitle.setTextSize(Ui.T_CAPTION);
        goalTitle.setTypeface(Ui.medium());
        goalTitle.setPadding(0, dp(Ui.S3), 0, dp(Ui.S2));
        box.addView(goalTitle);

        final EditText goalInput = new EditText(this);
        goalInput.setInputType(android.text.InputType.TYPE_CLASS_NUMBER);
        goalInput.setText(String.valueOf(chosen));
        goalInput.setSelection(goalInput.getText().length());
        goalInput.setHint("Шагов в день");
        goalInput.setHintTextColor(Theme.FAINT);
        goalInput.setTextColor(Theme.TEXT);
        goalInput.setTextSize(22);
        goalInput.setGravity(Gravity.CENTER);
        goalInput.setPadding(dp(Ui.S3), dp(Ui.S2), dp(Ui.S3), dp(Ui.S2));
        goalInput.setMinHeight(dp(Ui.TOUCH));
        goalInput.setMinimumHeight(dp(Ui.TOUCH));
        GradientDrawable inp = new GradientDrawable();
        inp.setColor(Theme.SURFACE);
        inp.setCornerRadius(dp(Ui.R_MEDIUM));
        inp.setStroke(dp(1), Theme.STROKE);
        goalInput.setBackground(inp);
        LinearLayout.LayoutParams ip = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        box.addView(goalInput, ip);

        final TextView goalHint = new TextView(this);
        goalHint.setTextSize(Ui.T_CAPTION);
        goalHint.setGravity(Gravity.CENTER);
        goalHint.setLineSpacing(dp(2), 1f);
        goalHint.setPadding(0, dp(Ui.S2), 0, 0);
        box.addView(goalHint);

        final Button fix = Ui.secondary(this, "Исправить");
        fix.setContentDescription("Исправить норму шагов");
        fix.setVisibility(View.GONE);
        LinearLayout.LayoutParams flp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        flp.topMargin = dp(Ui.S2);
        box.addView(fix, flp);

        final TextView calc = new TextView(this);
        calc.setTextColor(Theme.MUTED);
        calc.setTextSize(Ui.T_CAPTION);
        calc.setGravity(Gravity.CENTER);
        calc.setPadding(0, dp(Ui.S2), 0, 0);
        box.addView(calc);

        final CheckBox check = new CheckBox(this);
        check.setText("Больше не показывать");
        check.setTextColor(Theme.DIM);
        check.setTextSize(Ui.T_CAPTION);
        check.setMinHeight(dp(Ui.TOUCH));
        check.setMinimumHeight(dp(Ui.TOUCH));
        // состояние берём из настроек: раньше галочка всегда открывалась отмеченной,
        // даже если пользователь её снимал и обучение показывалось снова
        check.setChecked(getSharedPreferences(Steps.PREFS, MODE_PRIVATE)
                .getBoolean("onboarding_off", true));

        final Button start = Ui.primary(this, "Начать");
        start.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) {
                if (!isGoalValidInput(goalInput.getText().toString())) return;
                game.setGoal(chosen);
                game.save(OnboardingActivity.this);
                SharedPreferences p = getSharedPreferences(Steps.PREFS, MODE_PRIVATE);
                p.edit().putInt("goal", chosen)
                        .putBoolean("onboarding_off", check.isChecked())
                        .putBoolean("onboarding_seen", true)
                        .apply();
                finish();
            }
        });

        goalInput.addTextChangedListener(new android.text.TextWatcher() {
            @Override public void beforeTextChanged(CharSequence s, int a, int b, int c) { }
            @Override public void onTextChanged(CharSequence s, int a, int b, int c) { }
            @Override public void afterTextChanged(android.text.Editable e) {
                applyGoalInput(e.toString(), calc, goalHint, fix, start);
            }
        });
        fix.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) {
                Object tag = fix.getTag();
                if (tag instanceof Integer) {
                    goalInput.setText(String.valueOf(tag));
                    goalInput.setSelection(goalInput.getText().length());
                }
            }
        });
        // сразу показываем подсказку и состояние кнопки для текущей нормы
        applyGoalInput(goalInput.getText().toString(), calc, goalHint, fix, start);

        root.addView(scroll, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f));

        // галочка и кнопка всегда на виду
        LinearLayout.LayoutParams clp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        clp.topMargin = dp(Ui.S2);
        root.addView(check, clp);
        LinearLayout.LayoutParams bp2 = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        bp2.topMargin = dp(Ui.S3);
        root.addView(start, bp2);
        return root;
    }

    /**
     * Проверка ввода нормы: за границами 1000–100000 не зажимаем молча,
     * а объясняем, что не так, и даём исправить (D-32).
     */
    private void applyGoalInput(String raw, TextView calc, TextView hint,
                                Button fix, Button start) {
        String s = raw == null ? "" : raw.trim();
        int v = -1;
        boolean parsed = false;
        if (!s.isEmpty()) {
            try {
                v = Integer.parseInt(s);
                parsed = true;
            } catch (Exception ignored) { }
        }
        boolean valid = parsed && v >= GOAL_MIN && v <= GOAL_MAX;
        if (valid) {
            chosen = v;
            calc.setVisibility(View.VISIBLE);
            updateCalc(calc, chosen);
            hint.setText("Норма — от 1 000 до 100 000 шагов в день.");
            hint.setTextColor(Theme.MUTED);
            fix.setVisibility(View.GONE);
            fix.setTag(null);
            start.setEnabled(true);
            start.setAlpha(1f);
            start.setContentDescription("Начать");
            return;
        }

        calc.setVisibility(View.GONE);
        hint.setTextColor(Theme.DANGER);
        start.setEnabled(false);
        start.setAlpha(0.5f);
        start.setContentDescription("Начать, сначала исправь норму шагов");

        if (s.isEmpty()) {
            hint.setText("Введи норму — от 1 000 до 100 000 шагов в день.");
            fix.setVisibility(View.GONE);
            fix.setTag(null);
        } else if (!parsed) {
            hint.setText("Норма — целое число от 1 000 до 100 000. Проверь ввод.");
            fix.setVisibility(View.GONE);
            fix.setTag(null);
        } else if (v < GOAL_MIN) {
            hint.setText("Слишком мало: минимум 1 000 шагов в день.");
            fix.setText("Поставить 1 000");
            fix.setContentDescription("Поставить минимальную норму 1 000 шагов");
            fix.setTag(Integer.valueOf(GOAL_MIN));
            fix.setVisibility(View.VISIBLE);
        } else {
            hint.setText("Слишком много: максимум 100 000 шагов в день.");
            fix.setText("Поставить 100 000");
            fix.setContentDescription("Поставить максимальную норму 100 000 шагов");
            fix.setTag(Integer.valueOf(GOAL_MAX));
            fix.setVisibility(View.VISIBLE);
        }
    }

    private boolean isGoalValidInput(String raw) {
        try {
            int v = Integer.parseInt(raw == null ? "" : raw.trim());
            return v >= GOAL_MIN && v <= GOAL_MAX;
        } catch (Exception e) {
            return false;
        }
    }

    private void updateCalc(TextView t, int goal) {
        int cost = Math.max(100, goal / 10);
        t.setText("Лейка = " + Ui.steps(cost) + " · весь цветок = " + Ui.steps(goal));
    }

    private void step(LinearLayout parent, String num, String title, String text) {
        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.TOP);
        LinearLayout.LayoutParams rp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        rp.bottomMargin = dp(Ui.S3);

        ImageView icon = new ImageView(this);
        int res = num.equals("1") ? R.drawable.onboarding_goal
                : num.equals("2") ? R.drawable.onboarding_steps
                : R.drawable.onboarding_card;
        icon.setImageResource(res);
        LinearLayout.LayoutParams bp = new LinearLayout.LayoutParams(dp(52), dp(52));
        bp.rightMargin = dp(Ui.S3);
        row.addView(icon, bp);

        LinearLayout col = new LinearLayout(this);
        col.setOrientation(LinearLayout.VERTICAL);

        TextView t1 = new TextView(this);
        t1.setText(title);
        t1.setTextColor(Theme.TEXT);
        t1.setTextSize(Ui.T_BODY);
        t1.setTypeface(Ui.medium());
        col.addView(t1);

        TextView t2 = new TextView(this);
        t2.setText(text);
        t2.setTextColor(Theme.MUTED);
        t2.setTextSize(Ui.T_BODY);
        t2.setLineSpacing(dp(2), 1f);
        col.addView(t2);

        row.addView(col, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        parent.addView(row, rp);
    }
}
