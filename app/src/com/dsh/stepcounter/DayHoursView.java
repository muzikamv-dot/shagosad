package com.dsh.stepcounter;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.RectF;
import android.util.TypedValue;
import android.view.View;

/**
 * График активности за день: 24 столбика по часам.
 *
 * Нужен в выезжающей панели статистики: человек тапает день в календаре и видит,
 * в какое время он ходил. Максимальный столбик подсвечен, подписи — каждые три часа.
 *
 * D-15: подписи часов в sp (scaledDensity), высота строки подписей считается по
 * метрикам шрифта. D-34: график описывается словами для TalkBack.
 */
public class DayHoursView extends View {

    private final float d;
    private final float sd;
    private final Paint bar = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint barPeak = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint line = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint label = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint value = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final RectF r = new RectF();

    private int[] hours = new int[24];

    public DayHoursView(Context c) {
        super(c);
        d = TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_DIP, 1,
                c.getResources().getDisplayMetrics());
        sd = c.getResources().getDisplayMetrics().scaledDensity;

        bar.setColor(Theme.ACCENT_DEEP);
        bar.setAlpha(150);

        barPeak.setColor(Theme.ACCENT);

        line.setColor(Theme.STROKE);
        line.setStrokeWidth(1f * d);

        label.setTextSize(8.5f * sd);
        label.setTextAlign(Paint.Align.CENTER);
        label.setColor(Theme.FAINT);

        value.setTextSize(9f * sd);
        value.setTextAlign(Paint.Align.CENTER);
        value.setColor(Theme.TEXT);
        setContentDescription("Активность по часам");
    }

    /** Число с пробелами: 5 942 (без слова «шагов», чтобы влезало над столбиком). */
    private static String num(int n) {
        StringBuilder sb = new StringBuilder();
        String raw = String.valueOf(Math.abs(n));
        for (int i = 0; i < raw.length(); i++) {
            if (i > 0 && (raw.length() - i) % 3 == 0) sb.append(' ');
            sb.append(raw.charAt(i));
        }
        return (n < 0 ? "-" : "") + sb;
    }

    void setHours(int[] h) {
        hours = h == null || h.length < 24 ? new int[24] : h;
        updateContentDescription();
        invalidate();
    }

    private void updateContentDescription() {
        int total = 0, max = 1, peak = -1;
        for (int i = 0; i < 24; i++) {
            int v = hours[i];
            if (v > 0) total += v;
            if (v > max) max = v;
            if (v == max && max > 1) peak = i;
        }
        if (total <= 0) {
            setContentDescription("Активность по часам: за этот день записей нет");
            return;
        }
        StringBuilder sb = new StringBuilder("Активность по часам: всего ")
                .append(CanvasA11y.num(total)).append(' ').append(Ui.pluralWord(total));
        if (peak >= 0) {
            sb.append(", максимум в ").append(peak).append(":00 — ")
                    .append(CanvasA11y.num(max)).append(' ').append(Ui.pluralWord(max));
        }
        setContentDescription(sb.toString());
    }

    @Override
    protected void onDraw(Canvas c) {
        super.onDraw(c);
        float w = getWidth();
        float h = getHeight();
        Paint.FontMetrics lfm = label.getFontMetrics();
        float labelH = Math.max(14f * d, (lfm.descent - lfm.ascent) + 3f * d);
        float chartH = h - labelH;
        float cw = w / 24f;

        // базовая линия
        c.drawLine(0, chartH, w, chartH, line);

        int max = 1;
        int peak = -1;
        for (int i = 0; i < 24; i++) {
            if (hours[i] > max) max = hours[i];
            if (hours[i] == max && max > 1) peak = i;
        }

        for (int i = 0; i < 24; i++) {
            int v = hours[i];
            if (v <= 0) continue;
            float bh = Math.max(2f * d, chartH * (v / (float) max));
            float cx = cw * i + cw / 2f;
            r.set(cx - cw * 0.32f, chartH - bh, cx + cw * 0.32f, chartH - 1f * d);
            c.drawRoundRect(r, cw * 0.28f, cw * 0.28f, i == peak ? barPeak : bar);
        }

        // подписи часов: центрируем строку подписей по метрикам шрифта
        float textH = lfm.descent - lfm.ascent;
        float labelTop = h - labelH + Math.max(0f, (labelH - textH) / 2f);
        float baseline = labelTop - lfm.ascent;
        for (int i = 0; i < 24; i += 3) {
            float cx = cw * i + cw / 2f;
            c.drawText(String.valueOf(i), cx, baseline, label);
        }
        // число над столбиком не пишем: на маленьком графике его всё равно не разобрать,
        // все цифры есть в строке-подсказке под графиком
    }
}
