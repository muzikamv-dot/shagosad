package com.dsh.stepcounter;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Rect;
import android.graphics.RectF;
import android.graphics.Typeface;
import android.os.Bundle;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewConfiguration;
import android.view.accessibility.AccessibilityNodeInfo;
import android.view.accessibility.AccessibilityNodeProvider;

import java.util.Calendar;
import java.util.Locale;
import java.util.Map;

/**
 * Настоящий календарь месяца: дни недели, числа, заливка по шагам.
 *
 * Пустые квадратики-теплокарта заменили на календарь — человеку проще:
 * видно число, день недели и где были пропуски.
 *
 * R-07 (уточнено 20.12.2026): семь колонок всегда делят доступную ширину,
 * месяц целиком помещается в экран — без горизонтальной прокрутки. На HONOR
 * клетка выходит около 43×48 dp, на 320 dp — около 37×48 dp: ширина меньше
 * 48 dp — осознанное исключение, чтобы календарь не уезжал за край.
 * Высота вьюхи сама подстраивается под число рядов месяца: родитель может
 * задать меньшую высоту, календарь не сожмёт клетки ради неё.
 * D-15: текст в sp; высота шапки недели растёт вместе со шрифтом.
 * D-34: каждый день — виртуальный узел TalkBack.
 */
public class MonthCalendarView extends View {

    private static final String[] MONTHS_GEN = {"января", "февраля", "марта", "апреля",
            "мая", "июня", "июля", "августа", "сентября", "октября", "ноября", "декабря"};
    private static final String[] MONTHS_NOM = {"январь", "февраль", "март", "апрель",
            "май", "июнь", "июль", "август", "сентябрь", "октябрь", "ноябрь", "декабрь"};
    private static final String[] WEEK_FULL = {"воскресенье", "понедельник", "вторник",
            "среда", "четверг", "пятница", "суббота"};

    private final Paint cellBg = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint cellRing = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint num = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint numMuted = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint week = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint today = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final RectF r = new RectF();

    private final float d;
    private final float sd;
    private CanvasA11y a11y;
    private int year;
    private int month;
    private int[] daySteps = new int[0];
    private int goal = 10000;
    private int selectedDay = 0;

    private float scrollX = 0f, maxScrollX = 0f;
    private final float touchSlop;

    /** Нажатие на день календаря. */
    interface OnDayTap {
        void onDay(int year, int month0, int day);
    }

    private OnDayTap tapListener;

    void setOnDayTap(OnDayTap l) {
        tapListener = l;
    }

    /** Выделить день рамкой (после открытия панели). */
    void setSelectedDay(int day) {
        selectedDay = day;
        invalidate();
        if (a11y != null) a11y.notifyChanged();
    }

    public MonthCalendarView(Context c) {
        super(c);
        d = getResources().getDisplayMetrics().density;
        sd = getResources().getDisplayMetrics().scaledDensity;
        touchSlop = ViewConfiguration.get(c).getScaledTouchSlop();

        num.setTextSize(13f * sd);
        num.setTextAlign(Paint.Align.CENTER);
        num.setColor(Theme.TEXT);

        numMuted.setTextSize(13f * sd);
        numMuted.setTextAlign(Paint.Align.CENTER);
        numMuted.setColor(Theme.FAINT);

        week.setTextSize(9.5f * sd);
        week.setTextAlign(Paint.Align.CENTER);
        week.setColor(Theme.FAINT);
        week.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));

        cellRing.setStyle(Paint.Style.STROKE);
        cellRing.setStrokeWidth(1.6f * d);
        cellRing.setColor(Theme.ACCENT);

        today.setStyle(Paint.Style.FILL);

        Calendar now = Calendar.getInstance();
        year = now.get(Calendar.YEAR);
        month = now.get(Calendar.MONTH);
        a11y = new CanvasA11y(this, new CanvasA11y.Source() {
            @Override public int count() {
                return daysInMonth();
            }

            @Override public CharSequence label(int index) {
                return dayLabel(index + 1);
            }

            @Override public void bounds(int index, Rect out) {
                cellBounds(index + 1, out);
            }

            @Override public boolean clickable(int index) {
                return tapListener != null;
            }

            @Override public boolean selected(int index) {
                return index + 1 == selectedDay;
            }

            @Override public int hitTest(float x, float y) {
                int day = dayAt(x, y);
                return day > 0 ? day - 1 : -1;
            }

            @Override public void click(int index) {
                int day = index + 1;
                if (tapListener != null) tapListener.onDay(year, month, day);
            }

            @Override public void ensureVisible(int index) {
                revealDay(index + 1);
            }
        });
        updateContentDescription();
    }

    /** Данные месяца: массив по дням (индекс 0 — первое число). */
    void setMonth(int year, int month, int[] steps, int goalSteps) {
        this.year = year;
        this.month = month;
        this.daySteps = steps == null ? new int[0] : steps;
        this.goal = Math.max(1000, goalSteps);
        updateContentDescription();
        requestLayout();   // число рядов могло измениться — высота подстраивается
        invalidate();
        if (a11y != null) a11y.notifyChanged();
    }

    int year() { return year; }
    int month() { return month; }

    private void updateContentDescription() {
        String label = "Календарь: " + MONTHS_NOM[Math.max(0, Math.min(11, month))] + " " + year;
        setContentDescription(label);
    }

    // ---------------- геометрия ----------------

    private int daysInMonth() {
        Calendar cal = Calendar.getInstance();
        cal.set(year, month, 1);
        return cal.getActualMaximum(Calendar.DAY_OF_MONTH);
    }

    /** Понедельник — первый столбец: Calendar.MONDAY = 2. */
    private int firstCol() {
        Calendar cal = Calendar.getInstance();
        cal.set(year, month, 1);
        return (cal.get(Calendar.DAY_OF_WEEK) + 5) % 7;
    }

    private int rowsInMonth() {
        return (firstCol() + daysInMonth() + 6) / 7;
    }

    private float gap() {
        return 4f * d;
    }

    private float cellH() {
        return Ui.TOUCH * d;
    }

    /** Семь колонок всегда делят доступную ширину — календарь не уезжает за экран. */
    private float cellW() {
        float w = getWidth();
        if (w <= 0) return Ui.TOUCH * d;
        return Math.max(1f, (w - gap() * 6f) / 7f);
    }

    private float contentW() {
        return 7f * cellW() + gap() * 6f;
    }

    private float headerH() {
        Paint.FontMetrics fm = week.getFontMetrics();
        return (fm.descent - fm.ascent) + 8f * d;
    }

    private float headerBaseline() {
        Paint.FontMetrics fm = week.getFontMetrics();
        return 4f * d - fm.ascent;
    }

    private float neededHeight() {
        return headerH() + rowsInMonth() * cellH() + (rowsInMonth() - 1) * gap() + 4f * d;
    }

    private void updateScrollBounds() {
        maxScrollX = Math.max(0f, contentW() - getWidth());
        scrollX = Math.max(0f, Math.min(maxScrollX, scrollX));
    }

    @Override
    protected void onMeasure(int wSpec, int hSpec) {
        int wMode = MeasureSpec.getMode(wSpec);
        int wSize = MeasureSpec.getSize(wSpec);
        int w;
        if (wMode == MeasureSpec.EXACTLY) {
            w = wSize;
        } else if (wMode == MeasureSpec.AT_MOST) {
            w = Math.min((int) Math.ceil(contentW()), wSize);
        } else {
            w = (int) Math.ceil(contentW());
        }
        // Клетки не сжимаем под заданную родителем высоту: календарю нужно
        // ровно столько места, сколько занимают ряды по 48 dp с зазорами 8 dp.
        int h = (int) Math.ceil(neededHeight());
        int hMode = MeasureSpec.getMode(hSpec);
        int hSize = MeasureSpec.getSize(hSpec);
        if (hMode == MeasureSpec.EXACTLY && hSize > h) h = hSize;
        setMeasuredDimension(w, h);
    }

    @Override
    protected void onSizeChanged(int w, int h, int ow, int oh) {
        super.onSizeChanged(w, h, ow, oh);
        updateScrollBounds();
    }

    @Override
    protected void onDraw(Canvas c) {
        super.onDraw(c);
        updateScrollBounds();
        int days = daysInMonth();
        int first = firstCol();
        float cw = cellW();
        float ch = cellH();
        float g = gap();
        float headH = headerH();

        Calendar now = Calendar.getInstance();
        boolean thisMonth = now.get(Calendar.YEAR) == year && now.get(Calendar.MONTH) == month;
        int todayDay = now.get(Calendar.DAY_OF_MONTH);

        c.save();
        c.translate(-scrollX, 0f);

        String[] names = {"пн", "вт", "ср", "чт", "пт", "сб", "вс"};
        for (int i = 0; i < 7; i++) {
            float cx = (cw + g) * i + cw / 2f;
            c.drawText(names[i], cx, headerBaseline(), week);
        }

        float inset = Math.max(1f, Math.min(cw, ch) * 0.04f);
        float radius = Math.min(cw, ch) * 0.24f;
        Paint.FontMetrics nfm = num.getFontMetrics();
        for (int day = 1; day <= days; day++) {
            int idx = first + day - 1;
            int col = idx % 7;
            int row = idx / 7;
            float left = (cw + g) * col;
            float top = headH + (ch + g) * row;
            float cx = left + cw / 2f;
            float cy = top + ch / 2f;
            r.set(left + inset, top + inset, left + cw - inset, top + ch - inset);

            int steps = day < daySteps.length ? daySteps[day - 1] : 0;
            boolean future = thisMonth && day > todayDay;
            boolean isToday = thisMonth && day == todayDay;

            if (steps > 0) {
                float k = Math.min(1f, steps / (float) goal);
                cellBg.setColor(tint(Theme.ACCENT, 0.16f + 0.55f * k));
                c.drawRoundRect(r, radius, radius, cellBg);
            }
            if (isToday || day == selectedDay) {
                c.drawRoundRect(r, radius, radius, cellRing);
            }

            Paint p = (steps > 0 || isToday) ? num : (future ? numMuted : num);
            float baseline = cy - (nfm.ascent + nfm.descent) / 2f;
            c.drawText(String.valueOf(day), cx, baseline, p);
        }
        c.restore();
    }

    @Override
    public boolean onTouchEvent(MotionEvent e) {
        switch (e.getActionMasked()) {
            case MotionEvent.ACTION_DOWN:
                downX = e.getX();
                downY = e.getY();
                downScrollX = scrollX;
                scrolling = false;
                return true;
            case MotionEvent.ACTION_MOVE:
                if (maxScrollX > 0f) {
                    float dx = e.getX() - downX;
                    float dy = e.getY() - downY;
                    if (!scrolling && Math.abs(dx) > touchSlop && Math.abs(dx) > Math.abs(dy)) {
                        scrolling = true;
                    }
                    if (scrolling) {
                        scrollX = Math.max(0f, Math.min(maxScrollX, downScrollX - dx));
                        invalidate();
                    }
                }
                return true;
            case MotionEvent.ACTION_UP:
                if (scrolling) {
                    scrolling = false;
                    if (a11y != null) a11y.notifyChanged();
                    return true;
                }
                int day = dayAt(e.getX(), e.getY());
                if (day > 0 && tapListener != null) {
                    tapListener.onDay(year, month, day);
                }
                return true;
            case MotionEvent.ACTION_CANCEL:
                scrolling = false;
                return true;
        }
        return super.onTouchEvent(e);
    }

    private float downX = 0f, downY = 0f, downScrollX = 0f;
    private boolean scrolling = false;

    /** Какое число под точкой (0 — мимо). Геометрия та же, что в onDraw. */
    private int dayAt(float viewX, float viewY) {
        int days = daysInMonth();
        int first = firstCol();
        float cw = cellW();
        float ch = cellH();
        float g = gap();
        float headH = headerH();
        if (viewY < headH) return 0;
        float x = viewX + scrollX;
        if (x < 0f || x >= contentW()) return 0;
        int col = (int) (x / (cw + g));
        float lx = x - col * (cw + g);
        if (col < 0 || col > 6 || lx > cw) return 0;   // зазор между клетками — не цель
        float y = viewY - headH;
        int row = (int) (y / (ch + g));
        float ly = y - row * (ch + g);
        if (row < 0 || row > 5 || ly > ch) return 0;
        int idx = row * 7 + col;
        int day = idx - first + 1;
        return (day >= 1 && day <= days) ? day : 0;
    }

    /** Акцентный цвет с прозрачностью: чем больше шагов, тем плотнее заливка. */
    private int tint(int color, float alpha) {
        int a = Math.max(0, Math.min(255, Math.round(alpha * 255)));
        return (a << 24) | (color & 0x00FFFFFF);
    }

    /** Шаги за конкретный день месяца — helper для внешних экранов. */
    static int stepsOf(Map<String, Integer> days, int year, int month, int day) {
        String key = String.format(Locale.US, "%04d-%02d-%02d", year, month + 1, day);
        Integer v = days.get(key);
        return v == null ? 0 : v;
    }

    // ---------------- доступность (D-34) ----------------

    @Override
    public AccessibilityNodeProvider getAccessibilityNodeProvider() {
        return a11y.provider();
    }

    @Override
    protected boolean dispatchHoverEvent(MotionEvent event) {
        if (a11y.dispatchHoverEvent(event)) return true;
        return super.dispatchHoverEvent(event);
    }

    private String dayLabel(int day) {
        Calendar cal = Calendar.getInstance();
        cal.set(year, month, day);
        String name = WEEK_FULL[cal.get(Calendar.DAY_OF_WEEK) - 1];
        String cap = Character.toUpperCase(name.charAt(0)) + name.substring(1);
        int steps = day < daySteps.length ? daySteps[day - 1] : 0;
        Calendar now = Calendar.getInstance();
        boolean thisMonth = now.get(Calendar.YEAR) == year && now.get(Calendar.MONTH) == month;
        boolean isToday = thisMonth && day == now.get(Calendar.DAY_OF_MONTH);
        boolean future = thisMonth && day > now.get(Calendar.DAY_OF_MONTH);
        StringBuilder sb = new StringBuilder();
        if (isToday) sb.append("Сегодня, ").append(name);
        else sb.append(cap);
        sb.append(", ").append(day).append(' ')
                .append(MONTHS_GEN[Math.max(0, Math.min(11, month))])
                .append(", ").append(CanvasA11y.num(steps)).append(' ')
                .append(Ui.pluralWord(steps));
        if (steps >= goal) sb.append(", норма выполнена");
        else if (future) sb.append(", впереди");
        return sb.toString();
    }

    /** Границы клетки дня в координатах view (с учётом горизонтальной прокрутки). */
    private void cellBounds(int day, Rect out) {
        int first = firstCol();
        int idx = first + day - 1;
        int col = idx % 7;
        int row = idx / 7;
        float cw = cellW();
        float ch = cellH();
        float g = gap();
        float left = (cw + g) * col - scrollX;
        float top = headerH() + (ch + g) * row;
        out.set(Math.round(left), Math.round(top),
                Math.round(left + cw), Math.round(top + ch));
    }

    private void revealDay(int day) {
        int first = firstCol();
        int idx = first + day - 1;
        int col = idx % 7;
        float cw = cellW();
        float g = gap();
        float left = (cw + g) * col;
        float right = left + cw;
        float target = scrollX;
        if (left < scrollX) target = left;
        else if (right > scrollX + getWidth()) target = right - getWidth();
        target = Math.max(0f, Math.min(maxScrollX, target));
        if (Math.abs(target - scrollX) > 0.5f) {
            scrollX = target;
            invalidate();
        }
    }

    private boolean scrollBy(float delta) {
        float old = scrollX;
        scrollX = Math.max(0f, Math.min(maxScrollX, scrollX + delta));
        if (Math.abs(scrollX - old) > 0.01f) {
            invalidate();
            a11y.notifyChanged();
            return true;
        }
        return false;
    }

    @Override
    public void onInitializeAccessibilityNodeInfo(AccessibilityNodeInfo info) {
        super.onInitializeAccessibilityNodeInfo(info);
        if (maxScrollX > 0.5f) {
            info.setScrollable(true);
            info.addAction(AccessibilityNodeInfo.ACTION_SCROLL_FORWARD);
            info.addAction(AccessibilityNodeInfo.ACTION_SCROLL_BACKWARD);
        }
    }

    @Override
    public boolean performAccessibilityAction(int action, Bundle args) {
        if (action == AccessibilityNodeInfo.ACTION_SCROLL_FORWARD) {
            return scrollBy(getWidth() * 0.6f);
        }
        if (action == AccessibilityNodeInfo.ACTION_SCROLL_BACKWARD) {
            return scrollBy(-getWidth() * 0.6f);
        }
        return super.performAccessibilityAction(action, args);
    }
}
