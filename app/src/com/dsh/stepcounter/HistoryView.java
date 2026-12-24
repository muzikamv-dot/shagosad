package com.dsh.stepcounter;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.DashPathEffect;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.Rect;
import android.graphics.RectF;
import android.graphics.Shader;
import android.graphics.Typeface;
import android.view.MotionEvent;
import android.view.View;
import android.view.accessibility.AccessibilityNodeProvider;

import java.util.Locale;

/**
 * Мини-график шагов за последние дни. Масштаб — по фактическим данным, а не по цели.
 *
 * D-15: подписи, цифры и «норма» — в sp (scaledDensity), высота строки подписей
 * считается по метрикам шрифта; если цифры над столбиками перестают помещаться
 * в шаг столбика (крупный шрифт, узкий экран), они не рисуются, чтобы не наезжать
 * друг на друга. D-34: у графика есть словесное описание, а у дней — узлы TalkBack.
 */
public class HistoryView extends View {

    private final Paint bar = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint barToday = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint barEmpty = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint label = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint value = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint goalLine = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint normLabel = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final RectF rect = new RectF();

    private int[] values = new int[0];
    private String[] labels = new String[0];
    private int goal = 10000;
    private float density;
    private float scaled;
    /** Показывать ли цифры над столбиками: при 30 и 90 днях они нечитаемы. */
    private boolean showValues = true;
    private CanvasA11y a11y;

    public HistoryView(Context ctx) {
        super(ctx);
        density = getResources().getDisplayMetrics().density;
        scaled = getResources().getDisplayMetrics().scaledDensity;

        barEmpty.setColor(Theme.SURFACE_HI);
        barEmpty.setAlpha(140);

        label.setColor(Theme.FAINT);
        label.setTextSize(10f * scaled);
        label.setTextAlign(Paint.Align.CENTER);

        value.setColor(Theme.ACCENT_SOFT);
        value.setTextSize(9.5f * scaled);
        value.setTextAlign(Paint.Align.CENTER);
        value.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));

        goalLine.setColor(Theme.STROKE);
        goalLine.setStrokeWidth(1f * density);

        normLabel.setTextSize(9f * scaled);
        normLabel.setTextAlign(Paint.Align.LEFT);

        a11y = new CanvasA11y(this, new CanvasA11y.Source() {
            @Override public int count() {
                return values.length;
            }

            @Override public CharSequence label(int index) {
                return CanvasA11y.plain(dayLabel(index));
            }

            @Override public void bounds(int index, Rect out) {
                float w = getWidth();
                float h = getHeight();
                if (values.length == 0 || w <= 0 || h <= 0) {
                    out.setEmpty();
                    return;
                }
                float slot = w / (float) values.length;
                out.set(Math.round(slot * index), 0, Math.round(slot * (index + 1)), Math.round(h));
            }

            @Override public boolean clickable(int index) {
                return dayTap != null;
            }

            @Override public void click(int index) {
                if (dayTap != null) dayTap.onDay(index);
            }
        });
        setContentDescription("График шагов");
    }

    public void setData(int[] values, String[] labels, int goal) {
        this.values = values == null ? new int[0] : values;
        this.labels = labels == null ? new String[0] : labels;
        this.goal = Math.max(1, goal);
        updateContentDescription();
        invalidate();
        if (a11y != null) a11y.notifyChanged();
    }

    /** Нажатие по столбику: индекс дня в массиве values. */
    public interface OnDayTap {
        void onDay(int index);
    }

    private OnDayTap dayTap;

    public void setOnDayTap(OnDayTap l) {
        dayTap = l;
        if (a11y != null) a11y.notifyChanged();
    }

    @Override
    public AccessibilityNodeProvider getAccessibilityNodeProvider() {
        return a11y.provider();
    }

    @Override
    protected boolean dispatchHoverEvent(MotionEvent event) {
        if (a11y.dispatchHoverEvent(event)) return true;
        return super.dispatchHoverEvent(event);
    }

    private void updateContentDescription() {
        if (values.length == 0) {
            setContentDescription("График шагов: данных пока нет");
            return;
        }
        int total = 0, best = 0;
        for (int i = 0; i < values.length; i++) {
            total += values[i];
            if (values[i] > best) best = values[i];
        }
        int today = values[values.length - 1];
        setContentDescription("График шагов за " + values.length + " "
                + Ui.plural(values.length, "день", "дня", "дней")
                + ": всего " + CanvasA11y.num(total) + " " + Ui.pluralWord(total)
                + ", лучший день " + CanvasA11y.num(best) + " " + Ui.pluralWord(best)
                + ", сегодня " + CanvasA11y.num(today) + " " + Ui.pluralWord(today)
                + " из цели " + CanvasA11y.num(goal));
    }

    private String dayLabel(int index) {
        if (index < 0 || index >= values.length) return "";
        int v = values[index];
        boolean today = index == values.length - 1;
        String prefix = today ? "Сегодня" : "День " + (index + 1) + " из " + values.length;
        StringBuilder sb = new StringBuilder(prefix);
        if (!today && index < labels.length && labels[index] != null
                && labels[index].length() > 0) {
            sb.append(", ").append(labels[index]);   // число месяца, если подпись есть
        }
        sb.append(", ").append(CanvasA11y.num(v)).append(' ').append(Ui.pluralWord(v));
        if (v >= goal) sb.append(", цель выполнена");
        else if (index == values.length - 1) sb.append(", цель ").append(CanvasA11y.num(goal));
        return sb.toString();
    }

    @Override
    public boolean onTouchEvent(MotionEvent e) {
        if (e.getActionMasked() != MotionEvent.ACTION_UP) {
            return e.getActionMasked() == MotionEvent.ACTION_DOWN;
        }
        if (values.length == 0) return true;
        float slot = getWidth() / (float) values.length;
        int idx = (int) (e.getX() / slot);
        if (idx < 0) idx = 0;
        if (idx >= values.length) idx = values.length - 1;
        if (dayTap != null) dayTap.onDay(idx);
        return true;
    }

    /** Цифры над столбиками: включаем только на недельном графике. */
    public void setShowValues(boolean on) {
        this.showValues = on;
        invalidate();
    }

    @Override
    protected void onDraw(Canvas c) {
        super.onDraw(c);
        if (values.length == 0) return;

        float w = getWidth(), h = getHeight();
        Paint.FontMetrics lfm = label.getFontMetrics();
        float labelH = Math.max(15f * density, (lfm.descent - lfm.ascent) + 3f * density);
        float chartH = h - labelH;
        float slot = w / values.length;
        float barW = Math.min(slot * 0.5f, 22f * density);

        // масштаб по максимуму, но не мельче нормы: иначе пунктир нормы не влезает,
        // а столбики упираются в верх без запаса
        int maxValue = 0;
        for (int v : values) maxValue = Math.max(maxValue, v);
        float scaleMax = Math.max(1000f, Math.max(maxValue, goal) * 1.25f);
        float scale = chartH / scaleMax;

        // Цифры над столбиками не должны наезжать друг на друга: при крупном
        // шрифте на недельном графике они шире шага столбика — тогда не рисуем их.
        Paint.FontMetrics vfm = value.getFontMetrics();
        float valueH = vfm.descent - vfm.ascent;
        float maxValW = 0f;
        for (int i = 0; i < values.length; i++) {
            if (values[i] > 0) maxValW = Math.max(maxValW, value.measureText(shortValue(values[i])));
        }
        boolean drawValues = showValues && slot >= maxValW + 4f * density;

        for (int i = 0; i < values.length; i++) {
            float cx = slot * i + slot / 2f;
            boolean today = i == values.length - 1;

            if (values[i] <= 0) {
                float dotW = Math.min(4f * density, barW);
                rect.set(cx - dotW / 2f, chartH - 3.5f * density, cx + dotW / 2f, chartH);
                c.drawRoundRect(rect, barW / 2f, barW / 2f, barEmpty);
            } else {
                float bh = Math.max(4f * density, values[i] * scale);
                float top = chartH - bh;
                rect.set(cx - barW / 2f, top, cx + barW / 2f, chartH);

                Paint p = bar;
                LinearGradient lg = new LinearGradient(0, top, 0, chartH,
                        today ? Theme.ACCENT : Theme.ACCENT_DEEP,
                        Theme.ACCENT_DEEP,
                        Shader.TileMode.CLAMP);
                p.setShader(lg);
                c.drawRoundRect(rect, barW / 2f, barW / 2f, p);

                if (drawValues) {
                    float labelY = top - 5f * density;
                    boolean inside = false;
                    // если подпись не помещается над столбиком — внутрь столбика,
                    // но только если столбик достаточно высокий
                    if (labelY + vfm.ascent < 2f * density) {
                        if (bh >= valueH + 5f * density) {
                            labelY = top + 3f * density - vfm.ascent;
                            inside = true;
                        } else {
                            labelY = Float.NaN;
                        }
                    }
                    if (!Float.isNaN(labelY)) {
                        value.setColor(inside ? Theme.ON_ACCENT : Theme.ACCENT_SOFT);
                        // на 30 и 90 днях столбики узкие: цифры налезают друг на друга и
                        // обрезаются краем. Там их нет — сегодняшние шаги и так в кольце выше
                        c.drawText(shortValue(values[i]), cx, labelY, value);
                    }
                }
            }

            if (i < labels.length) {
                label.setColor(today ? Theme.ACCENT_SOFT : Theme.FAINT);
                c.drawText(labels[i], cx, Ui.baseline(label, h - labelH / 2f), label);
            }
        }

        // Линия цели — поверх столбиков и пунктиром. Сплошная линия, нарисованная
        // до столбиков, «врезалась» в сегодняшний столбик и читалась как стык.
        if (goal <= scaleMax) {
            float gy = chartH - goal * scale;
            if (gy > 4f * density) {
                goalLine.setPathEffect(new DashPathEffect(
                        new float[]{5f * density, 5f * density}, 0f));
                c.drawLine(0, gy, w, gy, goalLine);
                goalLine.setPathEffect(null);
                // подпись у правого края: сразу видно, что это норма, а не средняя
                normLabel.setColor(Theme.STROKE);
                Paint.FontMetrics nfm = normLabel.getFontMetrics();
                float ny = gy - 4f * density;
                if (ny + nfm.ascent < 2f * density) {
                    ny = gy + 4f * density - nfm.ascent;
                }
                c.drawText("норма " + shortValue(goal), 2f * density, ny, normLabel);
            }
        }
    }

    private String shortValue(int v) {
        if (v >= 10000) return Math.round(v / 1000f) + "k";
        if (v >= 1000) return String.format(Locale.US, "%.1fk", v / 1000f);
        return String.valueOf(v);
    }
}
