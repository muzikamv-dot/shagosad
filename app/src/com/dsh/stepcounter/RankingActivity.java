package com.dsh.stepcounter;

import android.app.AlertDialog;
import android.content.Intent;
import android.graphics.Color;
import android.graphics.drawable.GradientDrawable;
import android.os.Bundle;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewGroup;
import android.view.ViewConfiguration;
import android.view.WindowInsets;
import android.view.animation.DecelerateInterpolator;
import android.widget.Button;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import java.util.List;

/** Экран «Рейтинги»: шаги за сегодня, неделю, месяц и всё время. */
public class RankingActivity extends android.app.Activity {

    private static final String[] PERIODS = {"Сегодня", "Неделя", "Месяц", "Всё время"};
    private static final String[] SCOPES = {"Все", "Друзья"};
    /** Одна высота у переключателя и всех кнопок — ровная строка, цель касания ≥ 48 dp. */
    private static final int CHIP_DP = 48;
    private static final String[] PERIOD_KEYS = {"today", "week", "month", "all"};

    private GameState game;
    private LinearLayout listBox;
    private ScrollView scroll;
    /** Идёт ручное обновление свайпом: второй раз не запускаем. */
    private boolean refreshing = false;
    /** Где палец коснулся экрана — чтобы отличить свайп вниз от обычной прокрутки. */
    private float pullStartY = 0f;
    /** Следим за жестом от касания до отпускания (даже если палец лёг на кликабельную строку). */
    private boolean pullTracking = false;
    /** Палец уже потянул вниз настолько, что список поехал за ним. */
    private boolean pullCaptured = false;
    /** Насколько список сейчас вытянут вниз пальцем, px. */
    private float pullOffset = 0f;
    /** Подсказка, которая выезжает над списком, пока его тянут. */
    private TextView pullHint;
    /** Свайп срабатывает, если оттянули дальше этого. */
    private static final int PULL_TRIGGER_DP = 80;
    /** Дальше этого список за пальцем не идёт. */
    private static final int PULL_MAX_DP = 120;
    /** Опускание капсул вниз: два раза по полмиллиметра, 0,5 мм ≈ 3 dp (при 160 dpi). */
    private static final int CAPSULE_DOWN_DP = 6;
    // по умолчанию открываем «Друзья · Сегодня» — свежий шаг за день
    private int period = 0;    // 0 — сегодня, 1 — неделя, 2 — месяц, 3 — всё время
    /** 0 — общий рейтинг, 1 — только среди друзей. */
    private int scope = 1;
    /** Номер последнего запроса: ответ старого периода не должен затирать новый список. */
    private int loadSeq = 0;
    private TextView[] scopeViews;
    private TextView titleView;
    private Button[] periodButtons = new Button[4];
    /** Идёт помощь соседу: остальные кнопки «Помочь» в это время не срабатывают. */
    private boolean helpBusy = false;

    @Override protected void onCreate(Bundle b) {
        Theme.load(this);
        setTheme(Theme.styleRes());
        super.onCreate(b);
        Theme.bars(this);
        game = GameState.load(this);
        setContentView(build());
        Social.ensureAsync(this, game.nick, null);
        load();
    }

    /**
     * Свайп вниз на самом верху списка — ручное обновление. Жест ловим здесь,
     * до детей: карточки игроков кликабельны, и раньше касание по ним
     * «съедало» свайп — список не оттягивался и не обновлялся, особенно
     * когда карточек мало и прокрутки нет вовсе.
     */
    @Override
    public boolean dispatchTouchEvent(MotionEvent e) {
        if (scroll == null || listBox == null) return super.dispatchTouchEvent(e);
        switch (e.getActionMasked()) {
            case MotionEvent.ACTION_DOWN:
                pullTracking = !refreshing && insideScroll(e) && scroll.getScrollY() == 0;
                pullCaptured = false;
                pullStartY = e.getY();
                break;
            case MotionEvent.ACTION_MOVE:
                if (pullTracking) {
                    float dy = e.getY() - pullStartY;
                    int slop = ViewConfiguration.get(this).getScaledTouchSlop();
                    if (!pullCaptured && dy > slop && scroll.getScrollY() == 0) {
                        pullCaptured = true;
                        // гасим нажатие на карточку, иначе после свайпа откроется сводка
                        MotionEvent cancel = MotionEvent.obtain(e);
                        cancel.setAction(MotionEvent.ACTION_CANCEL);
                        super.dispatchTouchEvent(cancel);
                        cancel.recycle();
                    }
                    if (pullCaptured) {
                        if (dy > 0f) {
                            float offset = Math.min(Math.max(0f, dy - slop) * 0.5f,
                                    dp(PULL_MAX_DP));
                            setPull(offset, dy);
                        } else {
                            setPull(0f, 0f);
                        }
                        return true;
                    }
                }
                break;
            case MotionEvent.ACTION_UP:
                if (pullCaptured) {
                    float up = e.getY() - pullStartY;
                    pullTracking = false;
                    pullCaptured = false;
                    pullStartY = 0f;
                    if (!refreshing && scroll.getScrollY() == 0
                            && up > dp(PULL_TRIGGER_DP)) {
                        releaseBack();
                        refreshByPull();
                    } else {
                        releaseBack();
                    }
                    return true;
                }
                pullTracking = false;
                pullStartY = 0f;
                break;
            case MotionEvent.ACTION_CANCEL:
                if (pullCaptured) {
                    pullTracking = false;
                    pullCaptured = false;
                    pullStartY = 0f;
                    releaseBack();
                    return true;
                }
                pullTracking = false;
                pullStartY = 0f;
                break;
        }
        return super.dispatchTouchEvent(e);
    }

    /** Касание началось внутри области списка, а не на шапке или кнопках периода. */
    private boolean insideScroll(MotionEvent e) {
        int[] loc = new int[2];
        scroll.getLocationOnScreen(loc);
        float x = e.getRawX();
        float y = e.getRawY();
        return x >= loc[0] && x < loc[0] + scroll.getWidth()
                && y >= loc[1] && y < loc[1] + scroll.getHeight();
    }

    private int dp(int v) { return Ui.dp(this, v); }

    /** Системный шрифт 150% и крупнее: экран перестраивается, чтобы подписи помещались. */
    private boolean bigFont() {
        return getResources().getConfiguration().fontScale >= 1.5f;
    }

    private View build() {
        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setBackgroundColor(Theme.BG_TOP);
        final int pad = dp(Ui.SCREEN_PAD);
        root.setOnApplyWindowInsetsListener(new View.OnApplyWindowInsetsListener() {
            @Override public WindowInsets onApplyWindowInsets(View v, WindowInsets in) {
                v.setPadding(pad, in.getSystemWindowInsetTop() + dp(Ui.S2),
                        pad, in.getSystemWindowInsetBottom() + dp(Ui.S2));
                return in;
            }
        });

        LinearLayout head = new LinearLayout(this);
        head.setOrientation(LinearLayout.HORIZONTAL);
        head.setGravity(Gravity.CENTER_VERTICAL);
        titleView = new TextView(this);
        titleView.setText("Рейтинг топ-50");
        titleView.setTextColor(Theme.ACCENT_SOFT);
        titleView.setTextSize(Ui.T_TITLE);
        Ui.capTitle(titleView);
        titleView.setTypeface(Ui.medium());
        head.addView(titleView, new LinearLayout.LayoutParams(0,
                ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        Button close = new Button(this);
        close.setText("Закрыть");
        close.setAllCaps(false);
        close.setTextColor(Theme.MUTED);
        close.setTextSize(Ui.T_CAPTION);
        close.setBackground(null);
        close.setPadding(dp(Ui.S3), 0, dp(Ui.S2), 0);
        close.setMinHeight(dp(Ui.TOUCH));
        close.setMinimumHeight(dp(Ui.TOUCH));
        close.setMinWidth(dp(Ui.TOUCH));
        close.setMinimumWidth(dp(Ui.TOUCH));
        close.setContentDescription("Закрыть рейтинг");
        close.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { finish(); }
        });
        head.addView(close);
        root.addView(head);
        root.addView(Ui.divider(this));

        // один компактный переключатель: Все / Друзья (два сегмента в общей рамке).
        // При системном шрифте 150%+ подписи не помещаются в фиксированную половину
        // 96 dp: переключатель занимает всю ширину, половины делят её поровну,
        // а высота растёт по содержимому (не меньше 48 dp на половину).
        final boolean big = bigFont();
        LinearLayout scopeSwitch = new LinearLayout(this);
        scopeSwitch.setOrientation(LinearLayout.HORIZONTAL);
        GradientDrawable switchBg = new GradientDrawable();
        switchBg.setColor(Theme.SURFACE_HI);
        switchBg.setCornerRadius(dp(Ui.R_LARGE));
        switchBg.setStroke(dp(1), Theme.STROKE);
        scopeSwitch.setBackground(switchBg);
        scopeSwitch.setPadding(0, 0, 0, 0);
        LinearLayout.LayoutParams swp = big
                ? new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,
                        ViewGroup.LayoutParams.WRAP_CONTENT)
                : new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, dp(CHIP_DP));
        swp.topMargin = dp(Ui.S3);
        swp.bottomMargin = dp(Ui.S2);
        scopeViews = new TextView[SCOPES.length];
        for (int i = 0; i < SCOPES.length; i++) {
            final int idx = i;
            TextView t = new TextView(this);
            t.setText(SCOPES[i]);
            t.setTextSize(Ui.T_CAPTION);
            t.setTypeface(Ui.medium());
            t.setGravity(Gravity.CENTER);
            if (big) {
                // подпись может переноситься; внутренние отступы не дают
                // тексту прилипнуть к рамке, высота — по содержимому
                t.setPadding(dp(Ui.S3), dp(Ui.S2), dp(Ui.S3), dp(Ui.S2));
                t.setIncludeFontPadding(false);
                t.setMinHeight(dp(Ui.TOUCH));
                t.setMinimumHeight(dp(Ui.TOUCH));
            } else {
                t.setPadding(0, 0, 0, 0);
                t.setIncludeFontPadding(false);
                t.setSingleLine(true);
            }
            t.setClickable(true);
            t.setFocusable(true);
            t.setOnClickListener(new View.OnClickListener() {
                @Override public void onClick(View v) {
                    scope = idx;
                    paintChips();
                    load();
                }
            });
            scopeViews[i] = t;
            // обе половины одинаковой ширины: переключатель симметричный;
            // между целями касания — зазор 8 dp (D-17)
            LinearLayout.LayoutParams tlp = big
                    ? new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.MATCH_PARENT, 1f)
                    : new LinearLayout.LayoutParams(dp(96), ViewGroup.LayoutParams.MATCH_PARENT);
            if (i > 0) tlp.leftMargin = dp(Ui.S2);
            scopeSwitch.addView(t, tlp);
        }
        root.addView(scopeSwitch, swp);

        // период: четыре кнопки. На обычном экране — в один ряд, на узком
        // (320 dp) и при крупном шрифте — сеткой 2×2, чтобы «Всё время» не обрезалось.
        final boolean twoPeriodRows = big
                || getResources().getConfiguration().screenWidthDp < 350;
        LinearLayout periods = new LinearLayout(this);
        periods.setOrientation(twoPeriodRows ? LinearLayout.VERTICAL : LinearLayout.HORIZONTAL);
        periods.setPadding(0, dp(Ui.S2), 0, dp(Ui.S2));
        LinearLayout periodRow = null;
        for (int i = 0; i < PERIODS.length; i++) {
            final int idx = i;
            if (twoPeriodRows && i % 2 == 0) {
                periodRow = new LinearLayout(this);
                periodRow.setOrientation(LinearLayout.HORIZONTAL);
                LinearLayout.LayoutParams rlp = new LinearLayout.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
                if (i > 0) rlp.topMargin = dp(Ui.S2);
                periods.addView(periodRow, rlp);
            }
            Button b = chip(PERIODS[i]);
            b.setOnClickListener(new View.OnClickListener() {
                @Override public void onClick(View v) {
                    period = idx;
                    paintChips();
                    load();
                }
            });
            periodButtons[i] = b;
            LinearLayout parent = twoPeriodRows ? periodRow : periods;
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                    0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
            boolean lastInRow = twoPeriodRows ? (i % 2 == 1) : (i == PERIODS.length - 1);
            lp.rightMargin = lastInRow ? 0 : dp(Ui.S2);
            parent.addView(b, lp);
        }
        root.addView(periods);

        scroll = new ScrollView(this);
        listBox = new LinearLayout(this);
        listBox.setOrientation(LinearLayout.VERTICAL);
        scroll.addView(listBox, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        // подсказка лежит под списком: когда список отъехал вниз, её видно
        pullHint = new TextView(this);
        pullHint.setText("Тяни вниз…");
        pullHint.setTextSize(Ui.T_CAPTION);
        pullHint.setTextColor(Theme.MUTED);
        pullHint.setGravity(Gravity.CENTER);
        pullHint.setAlpha(0f);
        pullHint.setVisibility(View.GONE);

        FrameLayout pullFrame = new FrameLayout(this);
        pullFrame.addView(pullHint, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, dp(Ui.TOUCH),
                Gravity.TOP | Gravity.CENTER_HORIZONTAL));
        pullFrame.addView(scroll, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
        root.addView(pullFrame, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f));

        paintChips();
        return root;
    }

    private Button chip(String text) {
        Button b = new Button(this);
        b.setText(text);
        b.setAllCaps(false);
        b.setTextSize(Ui.T_CAPTION);
        b.setTag(text);
        // у стандартной кнопки свои внутренние отступы и минимальная высота:
        // при маленькой высоте они и срезают текст
        b.setPadding(0, 0, 0, 0);
        b.setMinHeight(dp(Ui.TOUCH));
        b.setMinWidth(0);
        b.setMinimumHeight(dp(Ui.TOUCH));
        b.setMinimumWidth(0);
        b.setIncludeFontPadding(false);
        b.setGravity(Gravity.CENTER);
        return b;
    }

    private void paintChips() {
        if (titleView != null) {
            titleView.setText(scope == 0 ? "Рейтинг топ-50" : "Рейтинг друзей");
        }
        // «Все / Друзья»: выбранная половина — акцентная плашка внутри общей рамки;
        // выбор виден не только цветом: жирнее шрифт и подпись «выбрано» для TalkBack
        if (scopeViews != null) {
            for (int i = 0; i < scopeViews.length; i++) {
                TextView t = scopeViews[i];
                boolean active = i == scope;
                GradientDrawable bg = new GradientDrawable();
                bg.setCornerRadius(dp(Ui.R_LARGE));
                bg.setColor(active ? Theme.ACCENT : Color.TRANSPARENT);
                t.setBackground(bg);
                t.setTextColor(active ? Theme.ON_ACCENT : Theme.MUTED);
                t.setTypeface(active ? Ui.medium() : Ui.sans());
                t.setSelected(active);
                t.setContentDescription("Среди: " + SCOPES[i] + (active ? ", выбрано" : ""));
            }
        }
        for (int i = 0; i < periodButtons.length; i++) {
            boolean active = i == period;
            style(periodButtons[i], active);
            if (periodButtons[i] != null) {
                periodButtons[i].setContentDescription("Период: " + PERIODS[i]
                        + (active ? ", выбрано" : ""));
            }
        }
    }

    private void style(Button b, boolean active) {
        if (b == null) return;
        GradientDrawable bg = new GradientDrawable();
        bg.setCornerRadius(dp(Ui.R_LARGE));
        bg.setColor(active ? Theme.ACCENT : Theme.CARD);
        bg.setStroke(dp(active ? 2 : 1), active ? Theme.ACCENT : Theme.STROKE);
        b.setBackground(bg);
        b.setTextColor(active ? Theme.ON_ACCENT : Theme.TEXT);
        b.setTypeface(active ? Ui.medium() : Ui.sans());
        b.setSelected(active);
    }

    private void load() {
        load(false, null);
    }

    /**
     * force — запросить топ в обход кэша; done — что сделать после отрисовки
     * (свайп держит «Обновляю…», пока не вернётся список).
     */
    private void load(final boolean force, final Runnable done) {
        if (listBox == null) { if (done != null) done.run(); return; }
        final int seq = ++loadSeq;
        final int reqPeriod = period;
        final boolean onlyFriends = scope == 1;
        listBox.removeAllViews();
        listBox.addView(note("Загружаю…"));
        Social.top(this, "steps", PERIOD_KEYS[reqPeriod], onlyFriends, force,
                new Social.TopCallback() {
            @Override public void done(List<Social.Friend> rows, String error) {
                try {
                    if (seq != loadSeq) return;
                    renderRows(rows, error, onlyFriends, reqPeriod);
                } finally {
                    if (done != null) done.run();
                }
            }
        });
    }

    /** Понятный текст вместо сырой ошибки сервера (D-31). */
    private static String friendlyError(String error, boolean onlyFriends) {
        if ("нет кода сада".equals(error)) {
            if (onlyFriends) {
                return "Код для друзей ещё готовится. Загляни на экран «Друзья» или попробуй ещё раз.";
            }
            return "Код для друзей ещё готовится. Проверь связь и попробуй ещё раз.";
        }
        if (error == null || error.isEmpty() || "нет связи".equals(error)) {
            return "Нет связи с сервером. Проверь подключение и попробуй ещё раз.";
        }
        if ("код для друзей не подошёл".equals(error)) {
            return "Код для друзей не подошёл. Загляни на экран «Друзья» и проверь код.";
        }
        if ("такого сада нет".equals(error)) {
            return "Такого сада нет. Проверь код друга на экране «Друзья».";
        }
        return "Не удалось загрузить рейтинг. Попробуй ещё раз.";
    }

    /** Рисует список по ответу сервера: отдельно, чтобы finally мог отпустить свайп. */
    private void renderRows(List<Social.Friend> rows, String error, boolean onlyFriends,
                            int reqPeriod) {
        if (isFinishing() || listBox == null) return;
        listBox.removeAllViews();
        if (error != null) {
            listBox.addView(errorBox(friendlyError(error, onlyFriends)));
            return;
        }
        if (rows == null || rows.isEmpty()) {
            if (onlyFriends) {
                LinearLayout empty = Ui.emptyState(this, "Среди друзей пока пусто",
                        "Добавь друга по коду — и здесь появится твоё соревнование.");
                Button open = Ui.secondary(this, "Открыть «Друзья»");
                open.setOnClickListener(new View.OnClickListener() {
                    @Override public void onClick(View v) {
                        startActivity(new Intent(RankingActivity.this, FriendsActivity.class));
                    }
                });
                LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                        ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
                lp.topMargin = dp(Ui.S2);
                empty.addView(open, lp);
                listBox.addView(empty);
            } else {
                String hint = reqPeriod == 0
                        ? "Сегодня ещё нет шагов — пройди первые, и они появятся в рейтинге."
                        : "Пройди первые шаги — и они появятся в рейтинге.";
                listBox.addView(Ui.emptyState(this, "Пока пусто", hint));
            }
            return;
        }
        int place = 1;
        for (Social.Friend f : rows) {
            listBox.addView(row(place++, f));
        }
        String me = Social.gardenId(this);
        if (me == null || me.isEmpty()) {
            listBox.addView(note("Код для друзей появится здесь, когда будет связь."));
        }
    }

    /** Ошибка с кнопкой «Повторить» (D-31). */
    private View errorBox(String message) {
        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setPadding(0, dp(Ui.S2), 0, dp(Ui.S2));
        TextView t = new TextView(this);
        t.setText(message);
        t.setTextColor(Theme.DANGER);
        t.setTextSize(Ui.T_BODY);
        t.setLineSpacing(dp(2), 1f);
        box.addView(t);
        Button retry = Ui.secondary(this, "Повторить");
        retry.setContentDescription("Повторить загрузку рейтинга");
        retry.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { load(); }
        });
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.topMargin = dp(Ui.S2);
        box.addView(retry, lp);
        return box;
    }

    /** Список тянется за пальцем: сдвиг, подсказка и цвет, когда уже можно отпускать. */
    private void setPull(float offset, float rawDy) {
        if (scroll == null || pullHint == null) return;
        pullOffset = offset;
        scroll.animate().cancel();
        scroll.setTranslationY(offset);
        boolean show = offset > 0f;
        if (!show) { pullHint.setVisibility(View.GONE); return; }
        boolean ready = rawDy > dp(PULL_TRIGGER_DP);
        pullHint.setText(ready ? "Отпусти — обновлю" : "Тяни вниз…");
        pullHint.setTextColor(ready ? Theme.ACCENT : Theme.MUTED);
        pullHint.setAlpha(Math.min(1f, offset / dp(24)));
        pullHint.setVisibility(View.VISIBLE);
    }

    /** Пружинкой вернуть список на место — быстро, будто окно захлопнулось. */
    private void releaseBack() {
        if (scroll == null) return;
        if (pullOffset > 0f) {
            scroll.animate().translationY(0f).setDuration(180)
                    .setInterpolator(new DecelerateInterpolator(1.6f)).start();
            pullOffset = 0f;
        }
        if (pullHint != null && pullHint.getVisibility() == View.VISIBLE) {
            pullHint.animate().alpha(0f).setDuration(120).start();
            pullHint.postDelayed(new Runnable() {
                @Override public void run() {
                    if (pullHint != null && pullOffset == 0f) pullHint.setVisibility(View.GONE);
                }
            }, 130);
        }
    }

    /** Свайп вниз: принудительная отправка счёта, затем свежий топ. */
    private void refreshByPull() {
        if (refreshing || listBox == null) return;
        refreshing = true;
        listBox.removeAllViews();
        listBox.addView(note("Обновляю…"));
        // Перечитываем сад с диска: пока экран был открыт, шаги и цветы могли измениться.
        game = GameState.load(this);
        Social.pushScore(getApplicationContext(), game, true, new Runnable() {
            @Override public void run() {
                load(true, new Runnable() {
                    @Override public void run() { refreshing = false; }
                });
            }
        });
    }

    private TextView note(String text) {
        TextView t = new TextView(this);
        t.setText(text);
        t.setTextColor(Theme.MUTED);
        t.setTextSize(Ui.T_BODY);
        t.setPadding(0, dp(Ui.S2), 0, dp(Ui.S2));
        return t;
    }

    /** Карточка игрока по нажатию на аватар: полный ник и всё, что знает рейтинг. */
    private void showPlayerCard(int place, Social.Friend f) {
        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setPadding(dp(Ui.SCREEN_PAD), dp(Ui.S2), dp(Ui.SCREEN_PAD), dp(Ui.S2));

        LinearLayout head = new LinearLayout(this);
        head.setOrientation(LinearLayout.HORIZONTAL);
        head.setGravity(Gravity.CENTER_VERTICAL);

        AvatarView av = new AvatarView(this);
        if ("photo".equals(f.avatar)) {
            android.graphics.Bitmap ph = Social.decodePhoto(f.photo);
            if (ph != null) av.setPhoto(ph);
        } else if (!f.avatar.isEmpty()) {
            try { av.setArtIndex(Integer.parseInt(f.avatar)); } catch (Exception ignored) { }
        }
        av.setFrame(f.frame);
        // как в профиле: там аватар 130 dp, и в сводке игрока он должен быть того же
        // размера — на прежних 75 dp человек в рейтинге открывался мелким кружком
        LinearLayout.LayoutParams alp = new LinearLayout.LayoutParams(dp(130), dp(130));
        alp.rightMargin = dp(Ui.S3);
        head.addView(av, alp);

        LinearLayout names = new LinearLayout(this);
        names.setOrientation(LinearLayout.VERTICAL);
        TextView nick = new TextView(this);
        nick.setText(f.nick);
        nick.setTextColor(Theme.TEXT);
        nick.setTextSize(18f);
        nick.setTypeface(Ui.medium());
        nick.setMaxLines(5);
        names.addView(nick);
        TextView sub = new TextView(this);
        sub.setText((f.self ? "это ты · " : "") + "#" + place + " · "
                + (scope == 1 ? "друзья" : "все"));
        sub.setTextColor(Theme.MUTED);
        sub.setTextSize(Ui.T_CAPTION);
        sub.setPadding(0, dp(Ui.S1), 0, 0);
        names.addView(sub);
        head.addView(names, new LinearLayout.LayoutParams(0,
                ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        box.addView(head);

        if (f.weeds > 0) {
            TextView g = new TextView(this);
            g.setText(f.self ? "Сад зарос · сорняков: " + f.weeds
                    : "Сад зарос · сорняков: " + f.weeds + " · можно помочь соседу");
            g.setTextColor(Theme.WARNING);
            g.setTextSize(Ui.T_CAPTION);
            g.setLineSpacing(dp(2), 1f);
            LinearLayout.LayoutParams glp = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            glp.topMargin = dp(Ui.S2);
            box.addView(g, glp);
        }

        int steps = f.steps;
        // старый кэш мог не знать поле steps — подставляем значение строки
        if (steps == 0) steps = f.value;
        infoLine(box, "Период", PERIODS[period]);
        infoLine(box, "Шаги", Ui.num(steps) + " " + Ui.pluralWord(steps));
        // Цветы остались от прежнего цветочного топа: за неделю, месяц и всё
        // время сервер их знает, а за сегодня — нет, поэтому в сегодняшнем срезе не врём.
        if (period != 0) {
            infoLine(box, "Цветы", Ui.num(f.flowers) + " " + Ui.flowers(f.flowers));
            if (f.today > 0) {
                infoLine(box, "Сегодня", Ui.num(f.today) + " " + Ui.pluralWord(f.today));
            }
        }
        String when = ago(f.updated);
        if (!when.isEmpty()) infoLine(box, "Обновлено", when);
        // Сервер присылает модель и систему одной строкой — «samsung SM-S928B ·
        // Android 17». В сводке это две записи: «Телефон» и «Операционная система»
        // (слово владельца 15.12.2026).
        String phone = f.model == null ? "" : f.model.trim();
        String os = "";
        int sep = phone.lastIndexOf(" · Android ");
        if (sep > 0) {
            String version = phone.substring(sep + " · Android ".length()).trim();
            if (!version.isEmpty()) {
                os = "Android " + version;
                phone = phone.substring(0, sep).trim();
            }
        }
        if (!phone.isEmpty()) infoLine(box, "Телефон", phone);
        if (!os.isEmpty()) infoLine(box, "Операционная система", os);
        if (f.anomaly) {
            TextView warn = new TextView(this);
            warn.setText("Шаги за этот период выглядят необычно большими. Это не ошибка: "
                    + "отметка снимется сама, когда активность станет обычной.");
            warn.setTextColor(Theme.WARNING);
            warn.setTextSize(Ui.T_CAPTION);
            warn.setLineSpacing(dp(2), 1f);
            warn.setPadding(0, dp(Ui.S2), 0, 0);
            box.addView(warn);
        }

        final UiDialog dialog = Ui.dialog(this)
                .setTitle("Сводка игрока")
                .setView(box)
                .setPositiveButton("Закрыть", null)
                .create();
        dialog.show();
    }

    /** Помочь можно только соседу, у которого есть сорняк и известен его сад. */
    private boolean canHelp(Social.Friend f) {
        return !f.self && f.weeds > 0 && f.pid != null && !f.pid.isEmpty();
    }

    /** Плашка-капсула: и шаги, и «Помочь» строятся одинаково. */
    private TextView capsule(String text) {
        TextView t = new TextView(this);
        t.setText(text);
        t.setTextColor(Theme.TEXT);
        t.setTextSize(Ui.T_BODY);
        t.setTypeface(Ui.medium());
        t.setGravity(Gravity.CENTER);
        t.setIncludeFontPadding(false);
        t.setMinWidth(dp(78));
        t.setPadding(dp(Ui.S3), dp(Ui.S2), dp(Ui.S3), dp(Ui.S2));
        GradientDrawable pill = new GradientDrawable();
        pill.setColor(Theme.CHIP);
        pill.setCornerRadius(dp(Ui.R_MEDIUM));
        pill.setStroke(dp(1), Theme.CHIP_BORDER);
        t.setBackground(pill);
        return t;
    }

    /** Капсула и её зона касания 48 dp: визуально как плашка шагов. */
    private static final class HelpCapsule {
        FrameLayout hit;
        TextView pill;
    }

    /** Капсула «Помочь» под аватаркой: активна, только если сад соседа зарос. */
    private HelpCapsule helpButton(final Social.Friend f) {
        final HelpCapsule cap = new HelpCapsule();
        cap.hit = new FrameLayout(this);
        cap.hit.setClickable(true);
        cap.hit.setFocusable(true);
        cap.pill = capsule("Помочь");
        cap.pill.setSingleLine(true);
        // Описание у зоны касания, чтобы TalkBack не читал «Помочь» дважды.
        cap.pill.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
        // Капсула сверху зоны касания — на той же высоте, что и плашка шагов.
        cap.hit.addView(cap.pill, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT,
                Gravity.TOP | Gravity.CENTER_HORIZONTAL));
        paintHelpButton(cap, f);
        cap.hit.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) {
                startHelp(f, cap);
            }
        });
        return cap;
    }

    /** Та же капсула, что у шагов; текст тусклее, когда помочь нельзя. */
    private void paintHelpButton(HelpCapsule cap, Social.Friend f) {
        boolean can = canHelp(f);
        cap.pill.setText("Помочь");
        // Активная капсула выделена цветом, форма и размер — как у плашки шагов;
        // неактивная остаётся приглушённой.
        GradientDrawable bg = new GradientDrawable();
        bg.setCornerRadius(dp(Ui.R_MEDIUM));
        bg.setColor(can ? Theme.ACCENT : Theme.CHIP);
        bg.setStroke(dp(1), can ? Theme.ACCENT : Theme.CHIP_BORDER);
        cap.pill.setBackground(bg);
        cap.pill.setTextColor(can ? Theme.ON_ACCENT : Theme.MUTED);
        // Неактивная капсула тоже нажимается — по тапу показываем подсказку.
        cap.hit.setEnabled(true);
        if (can) {
            cap.hit.setContentDescription("Помочь соседу " + f.nick + " выполоть сорняк");
        } else if (f.self) {
            cap.hit.setContentDescription("Свой сад — помочь нельзя");
        } else {
            cap.hit.setContentDescription("Помочь соседу " + f.nick + ": сорняков нет");
        }
    }

    /** Помощь соседу: анимация прополки, списание тяпки, +1 лейка. */
    private void startHelp(final Social.Friend f, final HelpCapsule helpCap) {
        if (helpBusy) return;
        if (!canHelp(f)) {
            String msg;
            if (f.self) {
                msg = "Это твой сад — помочь можно соседу, у которого вырос сорняк.";
            } else if (f.weeds <= 0) {
                msg = "У соседа нет сорняков — помогать некому.";
            } else {
                msg = "Сад соседа ещё не готов. Попробуй чуть позже.";
            }
            Ui.dialog(this)
                    .setTitle("Помочь соседу")
                    .setMessage(msg)
                    .setPositiveButton("Понятно", null)
                    .create().show();
            return;
        }
        if (game.hoes <= 0) {
            Ui.dialog(this)
                    .setTitle("Помочь соседу")
                    .setMessage("Нужна тяпка — купи её в магазине, тогда сможешь помочь.")
                    .setPositiveButton("Понятно", null)
                    .create().show();
            return;
        }
        helpBusy = true;
        helpCap.hit.setEnabled(false);

        // Анимация — в отдельном маленьком окне: рейтинг не раздувается
        // и его список остаётся на месте.
        LinearLayout animBox = new LinearLayout(RankingActivity.this);
        animBox.setOrientation(LinearLayout.VERTICAL);
        final WeedHelpView helpAnim = new WeedHelpView(RankingActivity.this);
        LinearLayout.LayoutParams animLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, dp(150));
        animLp.topMargin = dp(Ui.S2);
        animBox.addView(helpAnim, animLp);
        final TextView animNote = new TextView(RankingActivity.this);
        animNote.setText("Помогаем " + f.nick + "…");
        animNote.setTextColor(Theme.MUTED);
        animNote.setTextSize(Ui.T_BODY);
        animNote.setLineSpacing(dp(2), 1f);
        LinearLayout.LayoutParams anlp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        anlp.topMargin = dp(Ui.S2);
        animBox.addView(animNote, anlp);
        final UiDialog helpDialog = Ui.dialog(RankingActivity.this)
                .setTitle("Помочь соседу")
                .setView(animBox)
                .setPositiveButton("Закрыть", null)
                .create();
        helpDialog.show();

        final boolean[] animDone = {false};
        final boolean[] serverDone = {false};
        final boolean[] okResult = {false};
        final int[] leftResult = {f.weeds};
        final String[] errResult = {""};
        final Runnable finish = new Runnable() {
            @Override public void run() {
                if (!animDone[0] || !serverDone[0] || isFinishing()) return;
                if (okResult[0]) {
                    f.weeds = Math.max(0, leftResult[0]);
                    String doneText = f.weeds > 0
                            ? "Сорняк срезан! В саду " + f.nick + " осталось ещё "
                                    + f.weeds + ". Тебе — 1 лейка."
                            : "Сорняк срезан! Спасибо, что помог соседу. Тебе — 1 лейка.";
                    animNote.setText(doneText);
                    animNote.setTextColor(Theme.SUCCESS);
                    paintHelpButton(helpCap, f);
                    helpBusy = false;
                    // строка рейтинга позади окна должна обновиться сразу
                    Social.clearTopCache(RankingActivity.this);
                    load();
                    // дать прочитать итог и закрыть окно анимации
                    animBox.postDelayed(new Runnable() {
                        @Override public void run() {
                            if (!isFinishing() && helpDialog.isShowing()) helpDialog.dismiss();
                        }
                    }, 1600);
                } else {
                    animNote.setText(errResult[0]);
                    animNote.setTextColor(Theme.DANGER);
                    Button okBtn = helpDialog.getButton(UiDialog.BUTTON_POSITIVE);
                    if (okBtn != null) okBtn.setText("Понятно");
                    paintHelpButton(helpCap, f);
                    helpBusy = false;
                }
            }
        };
        Social.help(RankingActivity.this, f.pid, new Social.HelpCallback() {
            @Override public void done(boolean ok, int left, String error) {
                if (ok) {
                    // награду начисляем сразу после успеха сервера,
                    // даже если окно уже закрыли: помощь не пропадёт
                    if (game.helpNeighbour()) game.save(getApplicationContext());
                }
                if (isFinishing()) return;
                serverDone[0] = true;
                okResult[0] = ok;
                leftResult[0] = left;
                if (!ok) errResult[0] = helpErrorText(error);
                finish.run();
            }
        });
        helpAnim.start(new Runnable() {
            @Override public void run() {
                animDone[0] = true;
                finish.run();
            }
        });
    }

    /** Понятный текст ошибки помощи соседу. */
    private static String helpErrorText(String error) {
        if (error == null || error.isEmpty() || "нет связи".equals(error)) {
            return "Нет связи с сервером. Попробуй ещё раз.";
        }
        if ("сорняк уже срезан".equals(error)) {
            return "Сорняк уже срезан — помощь не нужна.";
        }
        if ("такого сада нет".equals(error)) {
            return "Сад соседа не найден.";
        }
        if ("нет кода сада".equals(error)) {
            return "Код для друзей ещё готовится. Попробуй ещё раз.";
        }
        return "Не получилось помочь. " + error;
    }

    private void infoLine(LinearLayout parent, String label, String value) {
        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setPadding(0, dp(Ui.S2), 0, 0);
        TextView l = new TextView(this);
        l.setText(label);
        l.setTextColor(Theme.MUTED);
        l.setTextSize(Ui.T_CAPTION);
        // Подпись занимает свою ширину и не сжимается длинным значением:
        // иначе «Телефон» ломался на «Тел / еф / он». Всё оставшееся место
        // получает значение и переносится по словам, оставаясь у правого края.
        row.addView(l);
        TextView v = new TextView(this);
        v.setText(value);
        v.setTextColor(Theme.TEXT);
        v.setTextSize(Ui.T_BODY);
        v.setGravity(Gravity.END);
        row.addView(v, new LinearLayout.LayoutParams(0,
                ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        parent.addView(row);
    }

    /** «5 мин назад» — по отметке последнего обновления сада на сервере. */
    private static String ago(long tsSec) {
        if (tsSec <= 0) return "";
        long min = (System.currentTimeMillis() / 1000L - tsSec) / 60L;
        if (min < 0) min = 0;
        if (min < 1) return "только что";
        if (min < 60) return min + " мин назад";
        long h = min / 60L;
        if (h < 24) return h + " ч назад";
        return (h / 24L) + " дн назад";
    }

    private View row(int place, Social.Friend f) {
        // Карточка двухъярусная: справа сверху ник и свежесть, под ними —
        // плашка со значением. Слева номер, а рядом колонка с аватаркой и
        // капсулой «Помочь» под ней; аватарка поднята к верху карточки.
        // Длинный ник получает всю ширину правой части и не ломается по слогам.
        LinearLayout card = new LinearLayout(this);
        card.setOrientation(LinearLayout.HORIZONTAL);
        card.setGravity(Gravity.START | Gravity.TOP);
        GradientDrawable bg = new GradientDrawable();
        bg.setColor(f.self ? Theme.CHIP : Theme.CARD);
        bg.setCornerRadius(dp(Ui.R_MEDIUM));
        bg.setStroke(dp(f.self ? 2 : 1), f.self ? Theme.ACCENT : Theme.STROKE);
        card.setBackground(bg);
        card.setPadding(dp(Ui.S3), dp(Ui.S3), dp(Ui.S3), dp(Ui.S3));
        card.setClickable(true);
        card.setFocusable(true);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.bottomMargin = dp(Ui.S2);
        card.setLayoutParams(lp);

        // Номер места — отдельно слева, а аватарка с кнопкой помощи —
        // своей колонкой: аватарка поднята к верху карточки, кнопка ровно под ней.
        TextView pos = new TextView(this);
        pos.setText(String.valueOf(place));
        pos.setTextColor(Theme.ACCENT_SOFT);
        pos.setTextSize(Ui.T_BODY);
        pos.setTypeface(Ui.medium());
        pos.setMinWidth(dp(20));
        pos.setMinHeight(dp(52));
        pos.setGravity(Gravity.START | Gravity.CENTER_VERTICAL);
        pos.setIncludeFontPadding(false);
        card.addView(pos);

        LinearLayout lead = new LinearLayout(this);
        lead.setOrientation(LinearLayout.VERTICAL);
        lead.setGravity(Gravity.CENTER_HORIZONTAL);
        LinearLayout.LayoutParams leadLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        leadLp.gravity = Gravity.TOP;
        leadLp.leftMargin = dp(Ui.S1);
        leadLp.rightMargin = dp(Ui.S2);
        card.addView(lead, leadLp);

        AvatarView av = new AvatarView(this);
        if ("photo".equals(f.avatar)) {
            android.graphics.Bitmap ph = Social.decodePhoto(f.photo);
            if (ph != null) av.setPhoto(ph);
        } else if (!f.avatar.isEmpty()) {
            try { av.setArtIndex(Integer.parseInt(f.avatar)); } catch (Exception ignored) { }
        }
        av.setFrame(f.frame);
        av.setContentDescription("Игрок " + f.nick);
        av.setFocusable(true);
        // D-35: вся строка уже описана и нажимается; аватар — только картинка,
        // без второго одинакового пункта в обходе TalkBack.
        av.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
        av.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { showPlayerCard(place, f); }
        });
        LinearLayout.LayoutParams alp = new LinearLayout.LayoutParams(dp(52), dp(52));
        lead.addView(av, alp);

        // Под аватаркой — капсула «Помочь», как плашка шагов: активна,
        // только если у соседа есть сорняк; иначе неактивна.
        HelpCapsule help = helpButton(f);
        LinearLayout.LayoutParams helpLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, dp(Ui.TOUCH));
        // опущена на полмиллиметра, как и плашка шагов справа
        helpLp.topMargin = dp(CAPSULE_DOWN_DP);
        helpLp.gravity = Gravity.CENTER_HORIZONTAL;
        lead.addView(help.hit, helpLp);

        LinearLayout texts = new LinearLayout(this);
        texts.setOrientation(LinearLayout.VERTICAL);
        LinearLayout nameRow = new LinearLayout(this);
        nameRow.setOrientation(LinearLayout.HORIZONTAL);
        nameRow.setGravity(Gravity.CENTER_VERTICAL);
        TextView nick = new TextView(this);
        nick.setText(f.nick);
        nick.setTextColor(Theme.TEXT);
        nick.setTextSize(Ui.T_BODY);
        nick.setTypeface(Ui.medium());
        // Длинный ник переносим на следующую строку, а не обрезаем:
        // «Садовник 4567» должен остаться целиком.
        nick.setMaxLines(Integer.MAX_VALUE);
        nick.setEllipsize(null);
        nameRow.addView(nick, new LinearLayout.LayoutParams(0,
                ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        if (f.self) {
            // Своя строка видна сразу: метка «ты» рядом с ником, акцентная рамка и фон.
            TextView meTag = new TextView(this);
            meTag.setText("ты");
            meTag.setTextColor(Theme.ON_ACCENT);
            meTag.setTextSize(Ui.T_CAPTION);
            meTag.setTypeface(Ui.medium());
            meTag.setPadding(dp(Ui.S2), dp(1), dp(Ui.S2), dp(1));
            GradientDrawable tagBg = new GradientDrawable();
            tagBg.setColor(Theme.ACCENT);
            tagBg.setCornerRadius(dp(Ui.R_LARGE));
            meTag.setBackground(tagBg);
            LinearLayout.LayoutParams mlp = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            mlp.leftMargin = dp(Ui.S2);
            nameRow.addView(meTag, mlp);
        }
        texts.addView(nameRow, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        // когда сад последний раз присылал счёт: свежесть видно сразу,
        // а не «цифра выглядит свежей, даже если ей неделя»
        String when = ago(f.updated);
        if (!when.isEmpty()) {
            TextView fresh = new TextView(this);
            fresh.setText("обновлено " + when);
            fresh.setTextColor(Theme.MUTED);
            fresh.setTextSize(Ui.T_CAPTION);
            fresh.setPadding(0, dp(Ui.S1), 0, 0);
            texts.addView(fresh);
        }
        if (f.anomaly) {
            TextView warn = new TextView(this);
            warn.setText("Необычная активность");
            warn.setTextColor(Theme.WARNING);
            warn.setTextSize(Ui.T_CAPTION);
            warn.setPadding(0, dp(Ui.S1), 0, 0);
            texts.addView(warn);
        }
        // Правая колонка: ник со свежестью сверху, плашка со значением снизу.
        LinearLayout body = new LinearLayout(this);
        body.setOrientation(LinearLayout.VERTICAL);
        LinearLayout.LayoutParams blp = new LinearLayout.LayoutParams(0,
                ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        card.addView(body, blp);
        body.addView(texts, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        String valueText = Ui.num(f.value) + " " + Ui.pluralWord(f.value);
        TextView val = capsule(valueText);
        // Плашка значения уходит под ник и свежесть, к правому краю правой
        // колонки: ник остаётся над ней и получает всю её ширину.
        LinearLayout.LayoutParams vlp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        vlp.topMargin = dp(Ui.S2) + dp(CAPSULE_DOWN_DP);
        vlp.gravity = Gravity.END;
        body.addView(val, vlp);

        final int placeFinal = place;
        card.setContentDescription("Игрок " + f.nick + (f.self ? ", это ты" : "")
                + (f.weeds > 0 ? ", сад зарос" : "")
                + (canHelp(f) ? ", можно помочь" : "")
                + ", место " + placeFinal + ", " + valueText
                + ". Нажми, чтобы открыть сводку.");
        card.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { showPlayerCard(placeFinal, f); }
        });
        return card;
    }
}
