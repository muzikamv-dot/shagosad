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

import java.util.ArrayList;
import java.util.Calendar;

/**
 * Экран заданий: серия, три ежедневные цели, полоса недели.
 *
 * D-15: весь Canvas-текст в sp (scaledDensity), карточки сами считают высоту
 * по строкам и переносам; если при крупном системном шрифте содержимое не
 * помещается по высоте, экран прокручивается пальцем.
 * D-34: у каждого задания, серии и недели есть виртуальный узел TalkBack.
 */
public class QuestsView extends View {

    private static final Typeface SANS = Typeface.create("sans-serif", Typeface.NORMAL);
    private static final Typeface MED = Typeface.create("sans-serif-medium", Typeface.NORMAL);
    private static final String[] WEEK_LETTERS = {"П", "В", "С", "Ч", "П", "С", "В"};
    private static final String[] WEEK_FULL = {"понедельник", "вторник", "среда", "четверг",
            "пятница", "суббота", "воскресенье"};

    private final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint text = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint stroke = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final RectF r = new RectF();
    private GameState game;
    private final float d;
    private final float sd;
    private CanvasA11y a11y;

    // ---- раскладка, пересчитывается при смене данных/размера ----
    private static final class Line {
        String s;
        float x, y, sp;
        int color;
        Paint.Align align;
        boolean bold;
    }

    private final ArrayList<Line> lines = new ArrayList<>();
    private final float[] blockTop = new float[7];
    private final float[] blockH = new float[7];
    private final float[] barX = new float[5];
    private final float[] barY = new float[5];
    private final float[] barW = new float[5];
    private final float[] barH = new float[5];
    private final float[] barFrac = new float[5];
    private final int[] barTint = new int[5];
    private final float[] weekCx = new float[7];
    private float weekCy = 0f, weekRadius = 0f;
    private int todayIdx = 0;
    private float contentH = 0f;

    private int dataVersion = 0;
    private int laidVersion = -1;
    private float laidWidth = -1f, laidHeight = -1f;
    private float scrollY = 0f, maxScroll = 0f;

    private final float touchSlop;
    private float touchDownY = 0f, lastTouchY = 0f;
    private boolean scrolling = false;

    public QuestsView(Context ctx) {
        super(ctx);
        d = getResources().getDisplayMetrics().density;
        sd = getResources().getDisplayMetrics().scaledDensity;
        stroke.setStyle(Paint.Style.STROKE);
        touchSlop = ViewConfiguration.get(ctx).getScaledTouchSlop();
        a11y = new CanvasA11y(this, new CanvasA11y.Source() {
            @Override public int count() {
                return game == null ? 0 : 7;
            }

            @Override public CharSequence label(int index) {
                return CanvasA11y.plain(blockLabel(index));
            }

            @Override public void bounds(int index, Rect out) {
                ensureLayout();
                float pad = 18 * d;
                out.set((int) pad, (int) Math.floor(blockTop[index] - scrollY),
                        (int) (getWidth() - pad),
                        (int) Math.ceil(blockTop[index] + blockH[index] - scrollY));
            }

            @Override public void ensureVisible(int index) {
                revealBlock(index);
            }
        });
        setContentDescription("Задания");
    }

    public void setGame(GameState g) {
        game = g;
        dataVersion++;
        updateContentDescription();
        invalidate();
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
        if (game == null) {
            setContentDescription("Задания");
            return;
        }
        int claimed = 0;
        for (int q = 0; q < 5; q++) if (questClaimed(q)) claimed++;
        setContentDescription("Задания: серия " + game.streak + " "
                + Ui.plural(game.streak, "день", "дня", "дней")
                + ", получено наград " + claimed + " из 5");
    }

    // ---------------- данные заданий ----------------

    private String questTitle(int q) {
        switch (q) {
            case 0: return "Пройти " + Ui.num(game.q5Target) + " шагов";
            case 1: return "Пройти " + Ui.num(game.q4Target) + " шагов";
            case 2: return "Пройти " + Ui.num(game.q1Target) + " шагов";
            case 3: return "Вырастить цветок сегодня";
            default: return "Неделя: 7 цветов";
        }
    }

    private int questDone(int q) {
        switch (q) {
            case 0: return game.q5Done;
            case 1: return game.q4Done;
            case 2: return game.q1Done;
            case 3: return Math.min(1, game.flowersToday);
            default: return Math.min(7, game.weekFlowers);
        }
    }

    private int questTarget(int q) {
        switch (q) {
            case 0: return game.q5Target;
            case 1: return game.q4Target;
            case 2: return game.q1Target;
            case 3: return 1;
            default: return 7;
        }
    }

    private boolean questClaimed(int q) {
        switch (q) {
            case 0: return game.q5Claimed == 1;
            case 1: return game.q4Claimed == 1;
            case 2: return game.q1Claimed == 1;
            case 3: return game.flowersToday >= 1;
            default: return game.q3Claimed == 1;
        }
    }

    private String questReward(int q) {
        switch (q) {
            case 0: return "+10 очков";
            case 1: return "+50 очков";
            case 2: return "+100 очков";
            case 3: return "+100 очков";
            default: return "+700 очков";
        }
    }

    private int questColor(int q) {
        return q == 4 ? Theme.GOLD : Theme.ACCENT;
    }

    private String blockLabel(int index) {
        if (game == null) return "";
        if (index == 0) {
            String hint = game.streak > 0 ? "не разрывай цепочку" : "польёшь — начнётся";
            return "Серия: " + game.streak + " "
                    + Ui.plural(game.streak, "день", "дня", "дней") + ". " + hint;
        }
        if (index >= 1 && index <= 5) {
            int q = index - 1;
            return (q == 4 ? "Недельная цель: " : "") + questTitle(q)
                    + ", выполнено " + Ui.num(questDone(q)) + " из " + Ui.num(questTarget(q))
                    + ", " + (questClaimed(q) ? "награда получена" : "награда " + questReward(q));
        }
        return "Эта неделя: сегодня " + WEEK_FULL[currentDayIndex()];
    }

    private int currentDayIndex() {
        Calendar cal = Calendar.getInstance();
        int dow = cal.get(Calendar.DAY_OF_WEEK);
        return (dow + 5) % 7;
    }

    // ---------------- измерение и переносы ----------------

    private void configure(float sp, boolean bold) {
        text.setTextSize(sp * sd);
        text.setTypeface(bold ? MED : SANS);
    }

    private float textWidth(String s, float sp, boolean bold) {
        configure(sp, bold);
        return text.measureText(s);
    }

    private float textHeight(float sp, boolean bold) {
        configure(sp, bold);
        Paint.FontMetrics fm = text.getFontMetrics();
        return fm.descent - fm.ascent;
    }

    private float ascent(float sp, boolean bold) {
        configure(sp, bold);
        return text.getFontMetrics().ascent;
    }

    private float lead() {
        return Math.max(2f * d, 0.08f * 10f * sd);
    }

    private float centerBaseline(float sp, boolean bold, float cy) {
        configure(sp, bold);
        Paint.FontMetrics fm = text.getFontMetrics();
        return cy - (fm.ascent + fm.descent) / 2f;
    }

    private ArrayList<String> wrapText(String s, float sp, boolean bold, float maxW) {
        ArrayList<String> out = new ArrayList<>();
        if (s == null || s.length() == 0) return out;
        configure(sp, bold);
        String[] words = s.split(" ");
        StringBuilder cur = new StringBuilder();
        for (int i = 0; i < words.length; i++) {
            String w = words[i];
            if (w.length() == 0) continue;
            String trial = cur.length() == 0 ? w : cur.toString() + " " + w;
            if (cur.length() == 0 || text.measureText(trial) <= maxW) {
                cur.setLength(0);
                cur.append(trial);
            } else {
                out.add(cur.toString());
                cur.setLength(0);
                cur.append(w);
            }
        }
        if (cur.length() > 0) out.add(cur.toString());
        return out;
    }

    private void addText(String s, float x, float baseline, float sp, int color,
                         Paint.Align align, boolean bold) {
        Line ln = new Line();
        ln.s = s;
        ln.x = x;
        ln.y = baseline;
        ln.sp = sp;
        ln.color = color;
        ln.align = align;
        ln.bold = bold;
        lines.add(ln);
    }

    /** Добавляет строку с переносом по словам; возвращает нижний край текста. */
    private float addWrapped(String s, float x, float top, float maxW, float sp, int color,
                             Paint.Align align, boolean bold) {
        ArrayList<String> parts = wrapText(s, sp, bold, maxW);
        float y = top;
        for (int i = 0; i < parts.size(); i++) {
            float h = textHeight(sp, bold);
            addText(parts.get(i), x, y - ascent(sp, bold), sp, color, align, bold);
            y += h;
            if (i < parts.size() - 1) y += lead();
        }
        return y;
    }

    private void ensureLayout() {
        int w = getWidth();
        if (w <= 0) {
            contentH = 0f;
            maxScroll = 0f;
            return;
        }
        if (laidVersion == dataVersion && laidWidth == w && laidHeight == getHeight()) return;
        laidVersion = dataVersion;
        laidWidth = w;
        laidHeight = getHeight();
        buildLayout();
    }

    private void buildLayout() {
        lines.clear();
        for (int i = 0; i < 7; i++) {
            blockTop[i] = 0f;
            blockH[i] = 0f;
        }
        for (int q = 0; q < 5; q++) {
            barX[q] = 0f; barY[q] = 0f; barW[q] = 0f; barH[q] = 0f;
            barFrac[q] = 0f; barTint[q] = 0;
        }
        if (game == null) {
            contentH = 0f;
            maxScroll = 0f;
            return;
        }
        float w = getWidth();
        float pad = 18 * d;
        float cardW = Math.max(1f, w - pad * 2);
        float innerPad = 16 * d;
        float innerLeft = pad + innerPad;
        float innerRight = pad + cardW - innerPad;
        float innerW = Math.max(1f, innerRight - innerLeft);
        float gap = 4 * d;
        float y = pad;

        // ---- серия ----
        blockTop[0] = y;
        float top = y + innerPad;
        addText("Серия", innerLeft, top - ascent(10, false), 10, Theme.FAINT,
                Paint.Align.LEFT, false);
        top += textHeight(10, false) + gap;
        String streakVal = game.streak + " дн.";
        String hint = game.streak > 0 ? "не разрывай цепочку" : "польёшь — начнётся";
        float valW = textWidth(streakVal, 26, true);
        float hintW = textWidth(hint, 10, false);
        if (valW + hintW + 12 * d <= innerW) {
            float rowH = Math.max(textHeight(26, true), textHeight(10, false));
            addText(streakVal, innerLeft,
                    top + (rowH - textHeight(26, true)) / 2f - ascent(26, true),
                    26, Theme.TEXT, Paint.Align.LEFT, true);
            addText(hint, innerRight,
                    top + (rowH - textHeight(10, false)) / 2f - ascent(10, false),
                    10, Theme.MUTED, Paint.Align.RIGHT, false);
            top += rowH;
        } else {
            top = addWrapped(streakVal, innerLeft, top, innerW, 26, Theme.TEXT,
                    Paint.Align.LEFT, true) + gap;
            top = addWrapped(hint, innerLeft, top, innerW, 10, Theme.MUTED,
                    Paint.Align.LEFT, false);
        }
        blockH[0] = top + innerPad - y;
        y += blockH[0] + 12 * d;

        // ---- пять заданий ----
        for (int q = 0; q < 5; q++) {
            int bi = 1 + q;
            blockTop[bi] = y;
            top = y + innerPad;
            boolean weekly = q == 4;
            if (weekly) {
                // недельная цель заметно отличается от мелких ежедневных
                addText("На неделю", innerLeft, top - ascent(12, true), 12, Theme.GOLD,
                        Paint.Align.LEFT, true);
                top += textHeight(12, true) + gap;
            }
            String title = questTitle(q);
            boolean claimed = questClaimed(q);
            String rewardText = claimed ? "получено" : questReward(q);
            int rewardColor = claimed ? Theme.FAINT : Theme.ACCENT_SOFT;
            int titleColor = claimed ? Theme.MUTED : Theme.TEXT;
            float titleW = textWidth(title, 13, false);
            float rewardW = textWidth(rewardText, 10.5f, true);
            if (titleW + rewardW + 12 * d <= innerW) {
                float rowH = Math.max(textHeight(13, false), textHeight(10.5f, true));
                addText(title, innerLeft,
                        top + (rowH - textHeight(13, false)) / 2f - ascent(13, false),
                        13, titleColor, Paint.Align.LEFT, false);
                addText(rewardText, innerRight,
                        top + (rowH - textHeight(10.5f, true)) / 2f - ascent(10.5f, true),
                        10.5f, rewardColor, Paint.Align.RIGHT, true);
                top += rowH;
            } else {
                top = addWrapped(title, innerLeft, top, innerW, 13, titleColor,
                        Paint.Align.LEFT, false) + gap;
                top = addWrapped(rewardText, innerRight, top, innerW, 10.5f, rewardColor,
                        Paint.Align.RIGHT, true);
            }
            top += gap;
            float bh = 6 * d;
            barX[q] = innerLeft;
            barY[q] = top;
            barW[q] = innerW;
            barH[q] = bh;
            int target = questTarget(q);
            int done = questDone(q);
            barFrac[q] = target <= 0 ? 1f : Math.min(1f, done / (float) target);
            barTint[q] = claimed ? Theme.MUTED : questColor(q);
            top += bh + gap;
            String prog = Ui.num(done) + " / " + Ui.num(target);
            addText(prog, innerLeft, top - ascent(10, false), 10, Theme.FAINT,
                    Paint.Align.LEFT, false);
            top += textHeight(10, false);
            blockH[bi] = top + innerPad - y;
            y += blockH[bi] + 10 * d;
        }

        // ---- неделя ----
        blockTop[6] = y;
        top = y + innerPad;
        addText("Эта неделя", innerLeft, top - ascent(10, false), 10, Theme.FAINT,
                Paint.Align.LEFT, false);
        top += textHeight(10, false) + 8 * d;
        todayIdx = currentDayIndex();
        float letterH = textHeight(10, false);
        float radius = Math.max(12 * d, letterH / 2f + 4 * d);
        float spacing = 6 * d;
        if (radius * 14f + spacing * 6f > innerW) {
            radius = Math.max(6 * d, (innerW - spacing * 6f) / 14f);
        }
        if (radius * 14f + 2 * d * 6f > innerW) {
            spacing = Math.max(2 * d, (innerW - radius * 14f) / 6f);
        }
        float step = radius * 2f + spacing;
        float rowW = step * 7f - spacing;
        float startCx = innerLeft + (innerW - rowW) / 2f + radius;
        float rowH = Math.max(radius * 2f, letterH);
        weekRadius = radius;
        weekCy = top + rowH / 2f;
        for (int i = 0; i < 7; i++) {
            weekCx[i] = startCx + step * i;
            boolean isToday = i == todayIdx;
            addText(WEEK_LETTERS[i], weekCx[i],
                    centerBaseline(10, isToday, weekCy), 10,
                    isToday ? Theme.ON_ACCENT : Theme.FAINT,
                    Paint.Align.CENTER, isToday);
        }
        top += rowH;
        blockH[6] = top + innerPad - y;
        y += blockH[6];
        contentH = y + pad;
        maxScroll = Math.max(0f, contentH - getHeight());
        scrollY = Math.max(0f, Math.min(maxScroll, scrollY));
    }

    // ---------------- отрисовка ----------------

    private void round(Canvas c, float x, float y, float w, float h, float rad, int fill, int border) {
        r.set(x, y, x + w, y + h);
        p.setStyle(Paint.Style.FILL);
        p.setColor(fill);
        c.drawRoundRect(r, rad, rad, p);
        if (border != 0) {
            stroke.setColor(border);
            stroke.setStrokeWidth(border == Theme.GOLD ? 2 * d : 1 * d);
            c.drawRoundRect(r, rad, rad, stroke);
        }
    }

    private void drawLine(Canvas c, Line ln) {
        configure(ln.sp, ln.bold);
        text.setColor(ln.color);
        text.setTextAlign(ln.align);
        c.drawText(ln.s, ln.x, ln.y, text);
    }

    @Override
    protected void onDraw(Canvas c) {
        super.onDraw(c);
        if (game == null) return;
        ensureLayout();
        float w = getWidth();
        float pad = 18 * d;
        float cardW = Math.max(1f, w - pad * 2);

        c.save();
        c.translate(0f, -scrollY);

        // карточки: недельная — с золотой рамкой, выполненные — тише
        for (int i = 0; i < 7; i++) {
            float rad = (i == 0 || i == 6) ? 20 * d : 18 * d;
            boolean weekly = i == 5;
            boolean claimed = i >= 1 && i <= 5 && questClaimed(i - 1);
            int fill = weekly ? Theme.SURFACE_HI : (claimed ? Theme.SURFACE : Theme.CARD);
            int border = weekly ? Theme.GOLD : (claimed ? Theme.STROKE : Theme.MUTED);
            round(c, pad, blockTop[i], cardW, blockH[i], rad, fill, border);
        }

        // полосы прогресса заданий
        for (int q = 0; q < 5; q++) {
            float bh = barH[q];
            round(c, barX[q], barY[q], barW[q], bh, bh / 2f, Theme.STROKE, 0);
            if (barFrac[q] > 0f) {
                round(c, barX[q], barY[q], barW[q] * barFrac[q], bh, bh / 2f, barTint[q], 0);
            }
        }

        // дни недели: горит только сегодняшний
        for (int i = 0; i < 7; i++) {
            boolean isToday = i == todayIdx;
            p.setStyle(Paint.Style.FILL);
            p.setColor(isToday ? Theme.ACCENT : Theme.SURFACE_HI);
            c.drawCircle(weekCx[i], weekCy, weekRadius, p);
            stroke.setColor(isToday ? Theme.ACCENT : Theme.CARD_STROKE);
            stroke.setStrokeWidth(isToday ? 2 * d : 1 * d);
            c.drawCircle(weekCx[i], weekCy, weekRadius, stroke);
        }

        // текст
        for (int i = 0; i < lines.size(); i++) drawLine(c, lines.get(i));

        c.restore();
    }

    @Override
    protected void onSizeChanged(int w, int h, int ow, int oh) {
        super.onSizeChanged(w, h, ow, oh);
        laidVersion = -1;
        laidWidth = -1f;
        laidHeight = -1f;
    }

    // ---------------- прокрутка ----------------

    private void revealBlock(int index) {
        ensureLayout();
        float top = blockTop[index];
        float bottom = top + blockH[index];
        float visible = getHeight();
        float target = scrollY;
        if (top < scrollY) target = top;
        else if (bottom > scrollY + visible) target = bottom - visible;
        target = Math.max(0f, Math.min(maxScroll, target));
        if (Math.abs(target - scrollY) > 0.5f) {
            scrollY = target;
            invalidate();
        }
    }

    private boolean scrollBy(float delta) {
        float old = scrollY;
        scrollY = Math.max(0f, Math.min(maxScroll, scrollY + delta));
        if (Math.abs(scrollY - old) > 0.01f) {
            invalidate();
            a11y.notifyChanged();
            return true;
        }
        return false;
    }

    @Override
    public boolean onTouchEvent(MotionEvent e) {
        if (maxScroll <= 0f) return super.onTouchEvent(e);
        switch (e.getActionMasked()) {
            case MotionEvent.ACTION_DOWN:
                touchDownY = e.getY();
                lastTouchY = touchDownY;
                scrolling = false;
                return true;
            case MotionEvent.ACTION_MOVE:
                if (!scrolling && Math.abs(e.getY() - touchDownY) > touchSlop) scrolling = true;
                if (scrolling) {
                    float dy = lastTouchY - e.getY();
                    lastTouchY = e.getY();
                    scrollY = Math.max(0f, Math.min(maxScroll, scrollY + dy));
                    invalidate();
                }
                return true;
            case MotionEvent.ACTION_UP:
            case MotionEvent.ACTION_CANCEL:
                if (scrolling) a11y.notifyChanged();
                scrolling = false;
                return true;
        }
        return super.onTouchEvent(e);
    }

    @Override
    public void onInitializeAccessibilityNodeInfo(AccessibilityNodeInfo info) {
        super.onInitializeAccessibilityNodeInfo(info);
        if (maxScroll > 0.5f) {
            info.setScrollable(true);
            info.addAction(AccessibilityNodeInfo.ACTION_SCROLL_FORWARD);
            info.addAction(AccessibilityNodeInfo.ACTION_SCROLL_BACKWARD);
        }
    }

    @Override
    public boolean performAccessibilityAction(int action, Bundle args) {
        if (action == AccessibilityNodeInfo.ACTION_SCROLL_FORWARD) {
            return scrollBy(getHeight() * 0.75f);
        }
        if (action == AccessibilityNodeInfo.ACTION_SCROLL_BACKWARD) {
            return scrollBy(-getHeight() * 0.75f);
        }
        return super.performAccessibilityAction(action, args);
    }
}
