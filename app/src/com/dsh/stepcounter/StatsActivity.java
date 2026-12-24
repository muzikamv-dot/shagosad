package com.dsh.stepcounter;

import android.app.Activity;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.RectF;
import android.graphics.drawable.GradientDrawable;
import android.os.Bundle;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.view.WindowInsets;
import android.widget.Button;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import java.util.Locale;

/**
 * Статистика шагов: сегодня, рекорды, теплокарта за три месяца и недельная цель.
 *
 * Отдельный экран, чтобы главная вкладка осталась лёгкой: там только кольцо,
 * график и сад. Сюда заходят осознанно — из профиля.
 */
public class StatsActivity extends Activity {

    private GameState game;

    // выезжающая панель статистики за день
    private FrameLayout host;
    private LinearLayout mainRoot;
    private View dayPanel;
    private View dayScrim;
    private TextView dayTitle, daySteps, dayKm, dayTime, daySpeed, dayKcal, dayHint;
    private DayHoursView dayChart;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        Theme.load(this);
        setTheme(Theme.styleRes());
        super.onCreate(savedInstanceState);
        Theme.bars(this);
        getWindow().setStatusBarColor(Color.TRANSPARENT);
        game = GameState.load(this);
        setContentView(build());

        // пришли с главной по тапу на график — сразу показываем карточку этого дня
        final int dayY = getIntent().getIntExtra("day_y", -1);
        if (dayY > 0 && host != null) {
            final int dayM = getIntent().getIntExtra("day_m", 0);
            final int dayD = getIntent().getIntExtra("day_d", 1);
            host.post(new Runnable() {
                @Override public void run() { showDayPanel(dayY, dayM, dayD); }
            });
        }
    }

    private int dp(int v) {
        return Math.round(TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_DIP, v,
                getResources().getDisplayMetrics()));
    }

    /** Системный шрифт 200% и крупнее: карточки перестраиваются в строки, а не в колонки. */
    private boolean isBigFont() {
        return getResources().getConfiguration().fontScale >= 1.5f;
    }

    private int stepsToday() {
        // кэш читаем только за сегодня — иначе до первого замера покажет вчерашнее
        int cached = Steps.cachedToday(this);
        int[] last = Steps.lastDays(this, 1);
        return Math.max(cached, last.length > 0 ? last[0] : 0);
    }

    /**
     * Средняя скорость ходьбы: километры делим на время в движении.
     * Возвращает строку вида «4,6 км/ч» или null, если считать не из чего
     * (нет шагов или не набралось ни минуты).
     */
    private String kmhText(int steps, int minutes) {
        if (steps < 100 || minutes < 1) return null;
        double km = steps * Steps.strideMeters(this) / 1000.0;
        double kmh = km * 60.0 / minutes;
        if (kmh <= 0.1) return null;
        return String.format(Locale.US, "%.1f", kmh).replace('.', ',') + " км/ч";
    }

    private View build() {
        final int pad = dp(Ui.SCREEN_PAD);

        LinearLayout root = new LinearLayout(this);
        mainRoot = root;
        root.setOrientation(LinearLayout.VERTICAL);
        root.setBackgroundColor(Theme.BG_TOP);
        root.setOnApplyWindowInsetsListener(new View.OnApplyWindowInsetsListener() {
            @Override public WindowInsets onApplyWindowInsets(View v, WindowInsets in) {
                v.setPadding(pad, in.getSystemWindowInsetTop() + dp(Ui.S2),
                        pad, in.getSystemWindowInsetBottom() + dp(Ui.S2));
                return in;
            }
        });

        // ---------- шапка ----------
        LinearLayout head = new LinearLayout(this);
        head.setOrientation(LinearLayout.HORIZONTAL);
        head.setGravity(Gravity.CENTER_VERTICAL);
        head.setPadding(0, dp(Ui.S2), 0, dp(Ui.S2));

        TextView title = new TextView(this);
        title.setText("Статистика");
        title.setTextColor(Theme.ACCENT_SOFT);
        title.setTextSize(Ui.T_TITLE);
        Ui.capTitle(title);
        title.setTypeface(Ui.medium());
        head.addView(title, new LinearLayout.LayoutParams(0,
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
        close.setContentDescription("Закрыть статистику");
        close.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { finish(); }
        });
        head.addView(close);
        root.addView(head);
        root.addView(Ui.divider(this));

        ScrollView scroll = new ScrollView(this);
        LinearLayout col = new LinearLayout(this);
        col.setOrientation(LinearLayout.VERTICAL);
        col.setPadding(0, dp(Ui.S2), 0, dp(Ui.S4));
        scroll.addView(col);
        root.addView(scroll, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f));

        int steps = stepsToday();
        int[] week = Steps.lastDays(this, 7);
        int[] month = Steps.lastDays(this, 30);
        int[] quarter = Steps.lastDays(this, 91);

        // ---------- сегодня ----------
        int minutes = Steps.minutesShown(this, steps, null);
        String kmText = String.format(Locale.US, "%.1f", steps * Steps.strideMeters(this) / 1000.0)
                .replace('.', ',');
        boolean calOn = Steps.showCalories(this);

        // средняя скорость = пройденное расстояние / время в движении
        String speedText = kmhText(steps, minutes);
        if (speedText == null) speedText = "—";

        if (calOn) {
            col.addView(todayCard(steps, kmText, minutes, speedText, true));
        } else {
            col.addView(todayCard(steps, kmText, minutes, speedText, false));
        }

        // ---------- рекорды ----------
        int best = 0, bestIdx = -1;
        for (int i = 0; i < quarter.length; i++) {
            if (quarter[i] > best) { best = quarter[i]; bestIdx = i; }
        }
        int sumMonth = 0, daysMonth = 0;
        for (int v : month) { sumMonth += v; if (v > 0) daysMonth++; }
        // неделя считается с понедельника, а не «последние семь дней»
        int sumWeek = Steps.stepsThisWeek(this);
        int avgMonth = daysMonth > 0 ? Math.round(sumMonth / (float) daysMonth) : 0;
        int weekDays = Math.max(1, Steps.daysThisWeek());
        int avgWeek = Math.round(sumWeek / (float) weekDays);

        // в статистике ШАГОВ серия — про норму шагов, а не про поливы
        int normDays = 0;
        for (int v : quarter) if (v >= game.goal) normDays++;
        int normsStreak = Steps.stepsStreak(this, game.goal);
        int actStreak = Steps.activityStreak(this);

        col.addView(section("Рекорды"));
        col.addView(card(new String[][]{
                {fmt(best), "лучший день"},
                {fmt(avgMonth), "средн. за месяц"},
                {actStreak + " дн.", "серия дней"},
                {normsStreak + " дн.", "серия нормы"}
        }));
        col.addView(card(new String[][]{
                {fmt(avgWeek), "средн. за неделю"},
                {fmt(sumMonth), "шагов за 30 дней"},
                {normDays + " дн.", "дней с нормой"}
        }, 3));

        // ---------- недельная цель ----------
        // недельная цель = семь дневных норм и меняется вместе с нормой
        final int weekGoal = Math.max(1000, game.goal) * 7;
        int percent = Math.min(100, Math.round(sumWeek * 100f / weekGoal));
        col.addView(section("Неделя"));
        col.addView(weekCard(sumWeek, weekGoal, percent));

        // ---------- календарь месяца ----------
        col.addView(section("Календарь"));
        col.addView(calendarBlock());

        // панель за день живёт поверх содержимого и выезжает сверху
        host = new FrameLayout(this);
        host.addView(root, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
        buildDayPanel();
        return host;
    }


    /** Панель «статистика за день»: карточка с цифрами и графиком по часам. */
    private void buildDayPanel() {
        // Под затемнением остаётся ровный фон темы: сама страница на время
        // открытой карточки дня убирается с экрана и из обхода TalkBack.
        host.setBackgroundColor(Theme.BG_TOP);
        // затемнение: тап по нему закрывает панель; плоский тон темы без «стекла»
        dayScrim = new View(this);
        dayScrim.setBackgroundColor(Theme.BG_TOP);
        dayScrim.setAlpha(0.72f);
        dayScrim.setVisibility(View.GONE);
        dayScrim.setContentDescription("Закрыть статистику за день");
        dayScrim.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { hideDayPanel(); }
        });
        host.addView(dayScrim, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));

        LinearLayout panel = new LinearLayout(this);
        panel.setOrientation(LinearLayout.VERTICAL);
        GradientDrawable bg = new GradientDrawable();
        bg.setColor(Theme.SURFACE);
        float r = dp(Ui.R_LARGE);
        bg.setCornerRadii(new float[]{0, 0, 0, 0, r, r, r, r});
        bg.setStroke(dp(1), Theme.STROKE);
        panel.setBackground(bg);
        // отступ сверху с учётом строки состояния: иначе дата прячется под часами
        int statusH = 0;
        try {
            int id = getResources().getIdentifier("status_bar_height", "dimen", "android");
            if (id > 0) statusH = getResources().getDimensionPixelSize(id);
        } catch (Exception ignored) { }
        panel.setPadding(dp(Ui.SCREEN_PAD), dp(Ui.S3) + statusH,
                dp(Ui.SCREEN_PAD), dp(Ui.S4));

        // шапка: дата и кнопка закрытия
        LinearLayout head = new LinearLayout(this);
        head.setOrientation(LinearLayout.HORIZONTAL);
        head.setGravity(Gravity.CENTER_VERTICAL);
        dayTitle = new TextView(this);
        dayTitle.setTextColor(Theme.TEXT);
        dayTitle.setTextSize(18f);
        dayTitle.setTypeface(Ui.medium());
        head.addView(dayTitle, new LinearLayout.LayoutParams(0,
                ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        Button close = new Button(this);
        close.setText("Закрыть");
        close.setAllCaps(false);
        close.setTextColor(Theme.ACCENT_SOFT);
        close.setTextSize(Ui.T_CAPTION);
        close.setBackground(null);
        close.setPadding(dp(Ui.S3), 0, dp(Ui.S2), 0);
        close.setMinHeight(dp(Ui.TOUCH));
        close.setMinimumHeight(dp(Ui.TOUCH));
        close.setMinWidth(dp(Ui.TOUCH));
        close.setMinimumWidth(dp(Ui.TOUCH));
        close.setContentDescription("Закрыть карточку дня");
        close.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { hideDayPanel(); }
        });
        head.addView(close);
        panel.addView(head);

        // цифры за день
        final boolean bigFont = isBigFont();
        LinearLayout content = panel;
        if (bigFont) {
            // при 200% панель выше экрана: шапка остаётся, содержимое прокручивается
            PanelScroll scroller = new PanelScroll(
                    Math.round(getResources().getDisplayMetrics().heightPixels * 0.7f));
            content = new LinearLayout(this);
            content.setOrientation(LinearLayout.VERTICAL);
            scroller.addView(content, new FrameLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
            panel.addView(scroller, new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        }

        if (bigFont) {
            LinearLayout list = new LinearLayout(this);
            list.setOrientation(LinearLayout.VERTICAL);
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            lp.topMargin = dp(Ui.S2);
            content.addView(list, lp);

            daySteps = valueRow(list, "", "шаги", 16f, 0);
            dayKm = valueRow(list, "", "км", 16f, Ui.S2);
            dayTime = valueRow(list, "", "в пути", 16f, Ui.S2);
            daySpeed = valueRow(list, "", "скорость", 16f, Ui.S2);
            dayKcal = valueRow(list, "", "ккал", 16f, Ui.S2);
        } else {
            LinearLayout row = new LinearLayout(this);
            row.setOrientation(LinearLayout.HORIZONTAL);
            LinearLayout.LayoutParams rp = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            rp.topMargin = dp(Ui.S2);
            content.addView(row, rp);

            // «в пути» («1 ч 24 мин») и «скорость» («12,5 км/ч») шире остальных:
            // раньше пять равных колонок прижимали их к самым границам ячеек.
            daySteps = dayCell(row, "шаги", 1.1f);
            dayKm = dayCell(row, "км", 0.8f);
            dayTime = dayCell(row, "в пути", 1.4f);
            daySpeed = dayCell(row, "скорость", 1.4f);
            dayKcal = dayCell(row, "ккал", 0.8f);
        }

        dayChart = new DayHoursView(this);
        LinearLayout.LayoutParams cp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, dp(120));
        cp.topMargin = dp(Ui.S3);
        content.addView(dayChart, cp);

        dayHint = new TextView(this);
        dayHint.setTextColor(Theme.MUTED);
        dayHint.setTextSize(Ui.T_CAPTION);
        dayHint.setLineSpacing(dp(2), 1f);
        LinearLayout.LayoutParams hp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        hp.topMargin = dp(Ui.S2);
        content.addView(dayHint, hp);

        dayPanel = panel;
        dayPanel.setVisibility(View.GONE);
        FrameLayout.LayoutParams pp = new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        pp.gravity = Gravity.TOP;
        host.addView(dayPanel, pp);
    }

    /**
     * ScrollView с предельной высотой: при крупном шрифте содержимое панели дня
     * прокручивается, а шапка с кнопкой «Закрыть» остаётся на месте и затемнение
     * снизу не пропадает.
     */
    private final class PanelScroll extends ScrollView {
        private final int maxHeight;

        PanelScroll(int maxHeight) {
            super(StatsActivity.this);
            this.maxHeight = maxHeight;
        }

        @Override
        protected void onMeasure(int widthMeasureSpec, int heightMeasureSpec) {
            int mode = View.MeasureSpec.getMode(heightMeasureSpec);
            int size = View.MeasureSpec.getSize(heightMeasureSpec);
            if (mode == View.MeasureSpec.UNSPECIFIED) {
                heightMeasureSpec = View.MeasureSpec.makeMeasureSpec(maxHeight,
                        View.MeasureSpec.AT_MOST);
            } else if (size > maxHeight) {
                heightMeasureSpec = View.MeasureSpec.makeMeasureSpec(maxHeight, mode);
            }
            super.onMeasure(widthMeasureSpec, heightMeasureSpec);
        }
    }

    /**
     * Строка «значение — подпись» для большого системного шрифта: значение слева,
     * подпись занимает остаток ширины и переносится по словам, ничего не обрезая.
     */
    private TextView valueRow(LinearLayout parent, String valueText, String labelText,
                              float valueSp, int topMarginDp) {
        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        LinearLayout.LayoutParams rp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        if (topMarginDp > 0) rp.topMargin = dp(topMarginDp);
        parent.addView(row, rp);

        TextView value = new TextView(this);
        value.setText(valueText);
        value.setTextColor(Theme.TEXT);
        value.setTextSize(valueSp);
        value.setTypeface(Ui.medium());
        row.addView(value, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        TextView label = new TextView(this);
        label.setText(labelText);
        label.setTextColor(Theme.MUTED);
        label.setTextSize(Ui.T_CAPTION);
        label.setPadding(dp(Ui.S2), 0, 0, 0);
        row.addView(label, new LinearLayout.LayoutParams(0,
                ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        return value;
    }

    /** Маленькая ячейка «число + подпись». */
    private TextView dayCell(LinearLayout parent, String caption, float weight) {
        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setGravity(Gravity.CENTER_HORIZONTAL);
        box.setPadding(dp(2), 0, dp(2), 0);
        parent.addView(box, new LinearLayout.LayoutParams(0,
                ViewGroup.LayoutParams.WRAP_CONTENT, weight));

        TextView value = new TextView(this);
        value.setTextColor(Theme.TEXT);
        value.setTextSize(16);
        value.setTypeface(Ui.medium());
        value.setGravity(Gravity.CENTER_HORIZONTAL);
        // в панели пять ячеек: «1 ч 24 мин» должно влезать целиком, без сжатия ниже 14 sp
        value.setSingleLine(true);
        value.setAutoSizeTextTypeUniformWithConfiguration(14, 16, 1,
                TypedValue.COMPLEX_UNIT_SP);
        box.addView(value);

        TextView cap = new TextView(this);
        cap.setText(caption);
        cap.setTextColor(Theme.MUTED);
        cap.setTextSize(Ui.T_CAPTION);
        cap.setGravity(Gravity.CENTER_HORIZONTAL);
        box.addView(cap);
        return value;
    }

    private static final String[] MONTH_NAMES = {"января", "февраля", "марта", "апреля",
            "мая", "июня", "июля", "августа", "сентября", "октября", "ноября", "декабря"};

    /** Показать панель за конкретный день. */
    void showDayPanel(int year, int month0, int day) {
        if (dayPanel == null) return;
        int[] stats = Steps.dayStats(this, year, month0, day);
        int steps = stats[0];
        int minutes = stats[1];
        int[] hours = Steps.hourly(this, year, month0, day);
        int[] peak = Steps.peakHour(hours);

        dayTitle.setText(day + " " + MONTH_NAMES[month0] + " " + year);
        daySteps.setText(fmt(steps));
        String km = String.format(Locale.US, "%.1f", steps * Steps.strideMeters(this) / 1000.0)
                .replace('.', ',');
        dayKm.setText(km);
        dayTime.setText(minutes > 0 ? Ui.duration(minutes) : "—");
        String daySpeedText = kmhText(steps, minutes);
        daySpeed.setText(daySpeedText == null ? "—" : daySpeedText);
        dayKcal.setText(Steps.showCalories(this) && steps > 0
                ? fmt(Steps.calories(this, steps)) : "—");
        dayChart.setHours(hours);

        if (steps <= 0) {
            dayHint.setText("за этот день записей нет");
        } else if (peak[0] >= 0) {
            dayHint.setText("максимальная активность — " + peak[0] + ":00, "
                    + fmt(peak[1]) + " шагов");
        } else {
            dayHint.setText("шаги за день: " + fmt(steps));
        }
        // DayHoursView сам обновляет доступное описание по часам — не перекрываем его
        dayScrim.setVisibility(View.VISIBLE);
        dayPanel.setVisibility(View.VISIBLE);
        if (mainRoot != null) {
            mainRoot.setVisibility(View.INVISIBLE);
            mainRoot.setImportantForAccessibility(
                    View.IMPORTANT_FOR_ACCESSIBILITY_NO_HIDE_DESCENDANTS);
        }
        dayPanel.post(new Runnable() {
            @Override public void run() {
                dayPanel.setTranslationY(-dayPanel.getHeight() - dp(Ui.S2));
                dayPanel.animate().translationY(0f).setDuration(240L).start();
            }
        });
    }

    /** Убрать панель. */
    void hideDayPanel() {
        if (dayPanel == null || dayPanel.getVisibility() != View.VISIBLE) return;
        if (mainRoot != null) {
            mainRoot.setVisibility(View.VISIBLE);
            mainRoot.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_AUTO);
        }
        dayScrim.setVisibility(View.GONE);
        dayPanel.animate().translationY(-dayPanel.getHeight() - dp(Ui.S2)).setDuration(200L)
                .withEndAction(new Runnable() {
                    @Override public void run() {
                        dayPanel.setVisibility(View.GONE);
                    }
                }).start();
    }

    @Override
    public void onBackPressed() {
        if (dayPanel != null && dayPanel.getVisibility() == View.VISIBLE) {
            hideDayPanel();
            return;
        }
        super.onBackPressed();
    }

    /** Календарь месяца: шапка с переключением и сам календарь. */
    private View calendarBlock() {
        final java.util.Map<String, Integer> all = Steps.mergedDays(this);

        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);

        LinearLayout head = new LinearLayout(this);
        head.setOrientation(LinearLayout.HORIZONTAL);
        head.setGravity(Gravity.CENTER_VERTICAL);
        LinearLayout.LayoutParams hp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        hp.topMargin = dp(Ui.S2);
        box.addView(head, hp);

        final TextView title = new TextView(this);
        title.setTextColor(Theme.TEXT);
        title.setTextSize(Ui.T_BODY);
        title.setTypeface(Ui.medium());
        head.addView(title, new LinearLayout.LayoutParams(0,
                ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

        final MonthCalendarView view = new MonthCalendarView(this);
        view.setOnDayTap(new MonthCalendarView.OnDayTap() {
            @Override public void onDay(int y, int m, int d) {
                view.setSelectedDay(d);
                showDayPanel(y, m, d);
            }
        });

        final TextView summary = new TextView(this);
        summary.setTextColor(Theme.MUTED);
        summary.setTextSize(Ui.T_CAPTION);
        summary.setLineSpacing(dp(2), 1f);

        final String[] months = {"январь", "февраль", "март", "апрель", "май", "июнь",
                "июль", "август", "сентябрь", "октябрь", "ноябрь", "декабрь"};

        final java.util.Calendar now = java.util.Calendar.getInstance();
        final int thisYear = now.get(java.util.Calendar.YEAR);
        final int thisMonth = now.get(java.util.Calendar.MONTH);

        final Runnable[] show = new Runnable[1];
        final View[] nextBtn = new View[1];

        View prevChev = Ui.chevron(this, Theme.ACCENT_SOFT);
        prevChev.setRotation(180f);
        View prevBtn = Ui.iconButton(this, prevChev, 20, "Предыдущий месяц",
                new View.OnClickListener() {
            @Override public void onClick(View v) {
                int y = view.year(), m = view.month() - 1;
                if (m < 0) { m = 11; y--; }
                view.setMonth(y, m, new int[31], game.goal);
                if (show[0] != null) show[0].run();
            }
        });

        View nextChev = Ui.chevron(this, Theme.ACCENT_SOFT);
        View nextButton = Ui.iconButton(this, nextChev, 20, "Следующий месяц",
                new View.OnClickListener() {
            @Override public void onClick(View v) {
                int y = view.year(), m = view.month() + 1;
                if (m > 11) { m = 0; y++; }
                if (y > thisYear || (y == thisYear && m > thisMonth)) return;
                view.setMonth(y, m, new int[31], game.goal);
                if (show[0] != null) show[0].run();
            }
        });
        nextBtn[0] = nextButton;
        LinearLayout.LayoutParams prevLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        prevLp.rightMargin = dp(Ui.S2);
        head.addView(prevBtn, prevLp);
        head.addView(nextButton);

        LinearLayout.LayoutParams vp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        vp.topMargin = dp(Ui.S2);
        box.addView(view, vp);
        LinearLayout.LayoutParams sp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        sp.topMargin = dp(Ui.S2);
        box.addView(summary, sp);

        show[0] = new Runnable() {
            @Override public void run() {
                int y = view.year();
                int m = view.month();
                int days = new java.util.GregorianCalendar(y, m, 1)
                        .getActualMaximum(java.util.Calendar.DAY_OF_MONTH);
                int[] steps = new int[days];
                int sum = 0, active = 0;
                for (int day = 1; day <= days; day++) {
                    steps[day - 1] = MonthCalendarView.stepsOf(all, y, m, day);
                    sum += steps[day - 1];
                    if (steps[day - 1] > 0) active++;
                }
                view.setMonth(y, m, steps, game.goal);
                title.setText(months[m] + " " + y);
                summary.setText(fmt(sum) + " шагов за месяц · дней с прогулкой: " + active);
                // MonthCalendarView сам обновляет доступное описание месяца
                // будущие месяцы листать некуда
                boolean future = y > thisYear || (y == thisYear && m >= thisMonth);
                if (nextBtn[0] != null) {
                    nextBtn[0].setEnabled(!future);
                    nextBtn[0].setAlpha(future ? 0.35f : 1f);
                    nextBtn[0].setContentDescription(future
                            ? "Следующий месяц недоступен" : "Следующий месяц");
                }
            }
        };

        show[0].run();
        return box;
    }

    /** Заголовок секции: обычный регистр, без разрядки (D-12). */
    private TextView section(String text) {
        TextView t = new TextView(this);
        t.setText(text);
        t.setTextColor(Theme.MUTED);
        t.setTextSize(Ui.T_CAPTION);
        t.setTypeface(Ui.medium());
        LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        p.topMargin = dp(Ui.S3);
        p.bottomMargin = dp(Ui.S2);
        t.setLayoutParams(p);
        return t;
    }

    /** Карточка с колонками «значение — подпись». */
    private View card(String[][] items) {
        return card(items, items.length);
    }

    /** Карточка, где размер цифры зависит от числа ячеек: четыре — чуть мельче. */
    private View card(String[][] items, int cells) {
        final boolean bigFont = isBigFont();
        LinearLayout box = new LinearLayout(this);
        box.setOrientation(bigFont ? LinearLayout.VERTICAL : LinearLayout.HORIZONTAL);
        box.setPadding(dp(Ui.S3), dp(Ui.S3), dp(Ui.S3), dp(Ui.S3));
        GradientDrawable bg = new GradientDrawable();
        bg.setColor(Theme.CARD);
        bg.setCornerRadius(dp(Ui.R_MEDIUM));
        bg.setStroke(dp(1), Theme.CARD_STROKE);
        box.setBackground(bg);
        LinearLayout.LayoutParams bp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        bp.bottomMargin = dp(Ui.S2);
        box.setLayoutParams(bp);

        // чем больше ячеек в ряду, тем мельче цифра: пять — самые узкие
        float valueSize = cells >= 4 ? 16f : 18f;
        if (bigFont) {
            // 200%: вместо тесных колонок — вертикальный список «значение — подпись»
            for (int i = 0; i < items.length; i++) {
                valueRow(box, items[i][0], items[i][1], valueSize, i == 0 ? 0 : Ui.S2);
            }
            return box;
        }

        for (String[] it : items) {
            LinearLayout cell = new LinearLayout(this);
            cell.setOrientation(LinearLayout.VERTICAL);
            cell.setGravity(Gravity.CENTER);
            TextView value = new TextView(this);
            value.setText(it[0]);
            value.setTextColor(Theme.TEXT);
            value.setTextSize(valueSize);
            // «40 000» и «100 000» не должны вылезать из своей ячейки, но и не мельче 14 sp
            value.setSingleLine(true);
            value.setAutoSizeTextTypeUniformWithConfiguration(14, (int) valueSize, 1,
                    TypedValue.COMPLEX_UNIT_SP);
            value.setTypeface(Ui.medium());
            value.setGravity(Gravity.CENTER);
            cell.addView(value);
            TextView label = new TextView(this);
            label.setText(it[1]);
            label.setTextColor(Theme.MUTED);
            label.setTextSize(Ui.T_CAPTION);
            label.setGravity(Gravity.CENTER);
            label.setPadding(0, dp(Ui.S1), 0, 0);
            cell.addView(label);
            box.addView(cell, new LinearLayout.LayoutParams(0,
                    ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        }
        return box;
    }

    /**
     * Карточка «сегодня»: шаги крупно сверху, под ними одной строкой расстояние,
     * время, скорость и (если включены) калории. Две строки вместо одной тесной —
     * чтобы цифры читались, а не сжимались автоподбором.
     */
    private View todayCard(int steps, String kmText, int minutes, String speedText,
                           boolean caloriesOn) {
        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setPadding(dp(Ui.SCREEN_PAD), dp(Ui.SCREEN_PAD), dp(Ui.SCREEN_PAD), dp(Ui.S3));
        GradientDrawable bg = new GradientDrawable();
        bg.setColor(Theme.CARD);
        bg.setCornerRadius(dp(Ui.R_LARGE));
        bg.setStroke(dp(1), Theme.CARD_STROKE);
        box.setBackground(bg);
        LinearLayout.LayoutParams bp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        bp.topMargin = dp(Ui.S2);
        box.setLayoutParams(bp);

        TextView big = new TextView(this);
        big.setText(fmt(steps));
        big.setTextColor(Theme.TEXT);
        big.setTextSize(29f);
        big.setTypeface(Ui.medium());
        big.setGravity(Gravity.CENTER);
        big.setSingleLine(true);
        big.setAutoSizeTextTypeUniformWithConfiguration(22, 29, 1,
                TypedValue.COMPLEX_UNIT_SP);
        box.addView(big);

        TextView bigCaption = new TextView(this);
        bigCaption.setText("шагов сегодня");
        bigCaption.setTextColor(Theme.MUTED);
        bigCaption.setTextSize(Ui.T_CAPTION);
        bigCaption.setGravity(Gravity.CENTER);
        box.addView(bigCaption);

        String[][] items;
        if (caloriesOn) {
            items = new String[][]{
                    {kmText + " км", "дистанция"},
                    {Ui.duration(minutes), "в пути"},
                    {speedText, "скорость"},
                    {fmt(Steps.calories(this, steps)), "ккал"}
            };
        } else {
            items = new String[][]{
                    {kmText + " км", "дистанция"},
                    {Ui.duration(minutes), "в пути"},
                    {speedText, "скорость"}
            };
        }
        if (isBigFont()) {
            // 200%: каждая пара «значение — подпись» отдельной строкой, без колонок
            for (int i = 0; i < items.length; i++) {
                valueRow(box, items[i][0], items[i][1], 16f, i == 0 ? 16 : Ui.S2);
            }
        } else {
            box.addView(cellsRow(items, 16f, Ui.T_CAPTION, 16, 1));
        }
        return box;
    }

    /**
     * Ряд ячеек «значение — подпись» внутри готовой карточки.
     * Ячейка с номером wideIndex получает больше ширины: «1 ч 24 мин» длиннее
     * остальных цифр и без запаса сжималось автоподбором.
     */
    private View cellsRow(String[][] items, float valueSp, float labelSp, int topMarginDp,
                          int wideIndex) {
        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        LinearLayout.LayoutParams rp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        rp.topMargin = dp(topMarginDp);
        row.setLayoutParams(rp);

        for (int i = 0; i < items.length; i++) {
            String[] it = items[i];
            LinearLayout cell = new LinearLayout(this);
            cell.setOrientation(LinearLayout.VERTICAL);
            cell.setGravity(Gravity.CENTER);

            TextView value = new TextView(this);
            value.setText(it[0]);
            value.setTextColor(Theme.TEXT);
            value.setTextSize(valueSp);
            value.setSingleLine(true);
            value.setAutoSizeTextTypeUniformWithConfiguration(14, (int) valueSp, 1,
                    TypedValue.COMPLEX_UNIT_SP);
            value.setTypeface(Ui.medium());
            value.setGravity(Gravity.CENTER);
            cell.addView(value);

            TextView label = new TextView(this);
            label.setText(it[1]);
            label.setTextColor(Theme.MUTED);
            label.setTextSize(labelSp);
            label.setGravity(Gravity.CENTER);
            label.setPadding(0, dp(Ui.S1), 0, 0);
            cell.addView(label);

            row.addView(cell, new LinearLayout.LayoutParams(0,
                    ViewGroup.LayoutParams.WRAP_CONTENT, i == wideIndex ? 1.3f : 1f));
        }
        return row;
    }

    /** Недельная цель: полоска прогресса и подпись. */
    private View weekCard(int sum, int goal, int percent) {
        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setPadding(dp(Ui.S3), dp(Ui.S3), dp(Ui.S3), dp(Ui.S3));
        GradientDrawable bg = new GradientDrawable();
        bg.setColor(Theme.CARD);
        bg.setCornerRadius(dp(Ui.R_MEDIUM));
        bg.setStroke(dp(1), Theme.CARD_STROKE);
        box.setBackground(bg);
        LinearLayout.LayoutParams bp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        bp.bottomMargin = dp(Ui.S2);
        box.setLayoutParams(bp);

        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);

        TextView left = new TextView(this);
        left.setText(Ui.num(sum) + " шагов из " + fmt(goal));
        left.setTextColor(Theme.TEXT);
        left.setTextSize(Ui.T_BODY);
        row.addView(left, new LinearLayout.LayoutParams(0,
                ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

        TextView right = new TextView(this);
        right.setText(percent + "%");
        right.setTextColor(percent >= 100 ? Theme.SUCCESS : Theme.ACCENT_SOFT);
        right.setTextSize(Ui.T_BODY);
        right.setTypeface(Ui.medium());
        row.addView(right);
        box.addView(row);

        // Полоска прогресса — одна, скруглённая: серый трек и заливка на нём.
        // Раньше здесь стояли и пустой View-трек, и ProgressBar: выходили две
        // серые полосы, верхняя ничем не заполнялась.
        final int pct = Math.max(0, Math.min(100, percent));
        final float radius = dp(5);
        final Paint trackPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        trackPaint.setColor(Theme.SURFACE_HI);
        final Paint fillPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        fillPaint.setColor(percent >= 100 ? Theme.SUCCESS : Theme.ACCENT);
        View strip = new View(this) {
            final RectF rect = new RectF();
            @Override protected void onDraw(Canvas c) {
                float r = Math.min(radius, getHeight() / 2f);
                rect.set(0, 0, getWidth(), getHeight());
                c.drawRoundRect(rect, r, r, trackPaint);
                if (pct > 0) {
                    float fw = getWidth() * pct / 100f;
                    float fr = Math.min(r, fw / 2f);
                    rect.set(0, 0, fw, getHeight());
                    c.drawRoundRect(rect, fr, fr, fillPaint);
                }
            }
        };
        LinearLayout.LayoutParams slp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, dp(10));
        slp.topMargin = dp(Ui.S3);
        box.addView(strip, slp);
        return box;
    }

    private String fmt(int n) {
        return Ui.num(n);
    }
}
