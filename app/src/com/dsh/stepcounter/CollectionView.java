package com.dsh.stepcounter;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Rect;
import android.graphics.RectF;
import android.graphics.Typeface;
import android.view.MotionEvent;
import android.view.View;
import android.view.accessibility.AccessibilityNodeProvider;

import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;

/**
 * Коллекция по сезонам: у каждого сезона своя полка с собранными цветами.
 * Счётчика «из 365» больше нет — сбор не заканчивается, виды идут дальше.
 *
 * D-15: заголовки полок в sp (scaledDensity), высота шапки полки считается
 * по строкам и переносится, если не помещается по ширине.
 * D-16: колонок не больше, чем помещается клеток не меньше 48 dp при зазоре 8 dp;
 * на узком экране сетка сама переходит с пяти колонок на четыре.
 * D-34: каждая клетка — виртуальный узел TalkBack «Название, собрано».
 */
public class CollectionView extends View {

    public interface Listener {
        /** Нажали на собранный цветок: показать его открытку. */
        void onSpeciesTap(int species, boolean collected);
    }

    private static final int MAX_COLS = 5;

    private final Paint cellPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint strokePaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint imgPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint titlePaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final RectF r = new RectF();
    private final HashMap<Integer, Bitmap> cache = new HashMap<>();

    /** Полка одного сезона. */
    private static final class Shelf {
        String key = "", title = "";
        final ArrayList<Integer> species = new ArrayList<>();
    }

    /** Есть ли вообще открытки: если да, пустая подсказка не нужна. */
    private boolean anyCards = false;

    private final ArrayList<Shelf> shelves = new ArrayList<>();
    /** Плоский список клеток для TalkBack: вид и его место на полке. */
    private final ArrayList<Integer> flatSpecies = new ArrayList<>();
    private final ArrayList<Integer> flatShelf = new ArrayList<>();
    private final ArrayList<Integer> flatPos = new ArrayList<>();

    private final float d;
    private final float sd;
    private float offset = 0, maxOffset = 0, lastY = 0, velocity = 0;
    private boolean dragging = false;
    private float downX = 0, downY = 0;
    private boolean moved = false;
    private Listener listener;
    private CanvasA11y a11y;

    public CollectionView(Context ctx) {
        super(ctx);
        d = getResources().getDisplayMetrics().density;
        sd = getResources().getDisplayMetrics().scaledDensity;
        strokePaint.setStyle(Paint.Style.STROKE);
        strokePaint.setStrokeWidth(1 * d);
        titlePaint.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
        titlePaint.setTextSize(11 * sd);
        a11y = new CanvasA11y(this, new CanvasA11y.Source() {
            @Override public int count() {
                return flatSpecies.size();
            }

            @Override public CharSequence label(int index) {
                return CanvasA11y.plain(cellLabel(index));
            }

            @Override public void bounds(int index, Rect out) {
                cellBounds(index, out);
            }

            @Override public boolean clickable(int index) {
                return listener != null && index >= 0 && index < flatSpecies.size();
            }

            @Override public boolean selected(int index) {
                return false;
            }

            @Override public int hitTest(float x, float y) {
                return nodeAt(x, y);
            }

            @Override public void click(int index) {
                if (listener != null && index >= 0 && index < flatSpecies.size()) {
                    listener.onSpeciesTap(flatSpecies.get(index), true);
                }
            }

            @Override public void ensureVisible(int index) {
                revealCell(index);
            }
        });
        setContentDescription("Коллекция цветов");
    }

    public void setListener(Listener l) { listener = l; }

    /** Разложить собранные цветы по сезонам: новые сезоны сверху. */
    public void setCards(List<GameState.Card> cards) {
        LinkedHashMap<String, Shelf> map = new LinkedHashMap<>();
        // необычные цветы (из магазина) идут в отдельный блок, в сезоны не попадают,
        // но если они есть — пустую подсказку показывать не надо
        anyCards = cards != null && !cards.isEmpty();
        for (GameState.Card c : cards) {
            if (c == null || c.species < 0) continue;   // праздничные — в блоке «ИЗ ИВЕНТОВ»
            String k = Season.key(c.date);
            Shelf s = map.get(k);
            if (s == null) {
                s = new Shelf();
                s.key = k;
                map.put(k, s);
            }
            s.species.add(c.species);
        }
        shelves.clear();
        shelves.addAll(map.values());
        Collections.sort(shelves, new Comparator<Shelf>() {
            @Override public int compare(Shelf a, Shelf b) {
                return Long.compare(Season.order(b.key), Season.order(a.key));
            }
        });
        for (Shelf s : shelves) {
            s.title = Season.label(s.key) + " · "
                    + s.species.size() + " " + flowersWord(s.species.size());
        }
        flatSpecies.clear();
        flatShelf.clear();
        flatPos.clear();
        for (int si = 0; si < shelves.size(); si++) {
            Shelf s = shelves.get(si);
            for (int p = 0; p < s.species.size(); p++) {
                flatSpecies.add(s.species.get(p));
                flatShelf.add(si);
                flatPos.add(p);
            }
        }
        cache.clear();
        offset = 0;
        maxOffset = Math.max(0, contentHeight() - getHeight());
        updateContentDescription();
        invalidate();
        if (a11y != null) a11y.notifyChanged();
    }

    private void updateContentDescription() {
        if (flatSpecies.isEmpty()) {
            setContentDescription("Коллекция цветов: пока пусто — вырасти первый цветок");
        } else {
            setContentDescription("Коллекция цветов: собрано "
                    + flatSpecies.size() + " " + flowersWord(flatSpecies.size()));
        }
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

    private String speciesName(int species) {
        return Rare.isRare(species) ? Rare.name(species) : Species.name(species);
    }

    private String cellLabel(int index) {
        if (index < 0 || index >= flatSpecies.size()) return "";
        // сейчас на полках только собранные виды; состояние оставляем в подписи,
        // чтобы формат не менялся, если появятся и несобранные клетки
        return speciesName(flatSpecies.get(index)) + ", собрано";
    }

    /** Склонение: 1 цветок, 2 цветка, 5 цветов. */
    private static String flowersWord(int n) {
        int m10 = n % 10, m100 = n % 100;
        if (m10 == 1 && m100 != 11) return "цветок";
        if (m10 >= 2 && m10 <= 4 && (m100 < 12 || m100 > 14)) return "цветка";
        return "цветов";
    }

    /** Растянуть вьюху на всю высоту содержимого: тогда листается вся страница. */
    private boolean expand = false;

    void setExpand(boolean on) {
        expand = on;
        if (on) offset = 0;
        requestLayout();
    }

    private float pad() { return 12 * d; }

    private float gap() { return 8 * d; }

    private float minCell() { return Ui.TOUCH * d; }

    /** Сколько колонок помещается с клетками не меньше 48 dp и зазором 8 dp. */
    private int colsFor(float width) {
        float usable = width - pad() * 2;
        for (int cols = MAX_COLS; cols >= 1; cols--) {
            float c = (usable - gap() * (cols - 1)) / cols;
            if (c >= minCell()) return cols;
        }
        return 1;
    }

    private float cellFor(float width) {
        int cols = colsFor(width);
        float w = width - pad() * 2 - gap() * (cols - 1);
        return Math.max(1f, w / cols);
    }

    private float cell() { return cellFor(getWidth()); }

    private float titleLineH() {
        Paint.FontMetrics fm = titlePaint.getFontMetrics();
        return fm.descent - fm.ascent;
    }

    private float titleLead() {
        return Math.max(2f * d, 0.08f * 11f * sd);
    }

    /** Заголовок полки с переносом по словам: при 200% не обрезается краем. */
    private ArrayList<String> titleLines(String s, float maxW) {
        ArrayList<String> out = new ArrayList<>();
        if (s == null || s.length() == 0) return out;
        String[] words = s.split(" ");
        StringBuilder cur = new StringBuilder();
        for (int i = 0; i < words.length; i++) {
            String w = words[i];
            if (w.length() == 0) continue;
            String trial = cur.length() == 0 ? w : cur.toString() + " " + w;
            if (cur.length() == 0 || titlePaint.measureText(trial) <= maxW) {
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

    private float headerHFor(Shelf s, float width) {
        float maxW = Math.max(1f, width - pad() * 2);
        ArrayList<String> tl = titleLines(s.title, maxW);
        int n = Math.max(1, tl.size());
        float textH = n * titleLineH() + (n - 1) * titleLead();
        // на обычном шрифте сохраняем прежнюю высоту шапки 34 dp, при крупном — растём
        return Math.max(34 * d, textH + gap() * 2f);
    }

    private float shelfHeight(Shelf s, float width) {
        int cols = colsFor(width);
        int rows = (s.species.size() + cols - 1) / cols;
        if (rows == 0) return 0;
        float c = cellFor(width);
        return headerHFor(s, width) + rows * c + (rows - 1) * gap() + gap();
    }

    private float contentHeight() { return contentHeightFor(getWidth()); }

    private float contentHeightFor(float width) {
        float c = cellFor(width);
        float h = pad();
        for (Shelf s : shelves) {
            int cols = colsFor(width);
            int rows = (s.species.size() + cols - 1) / cols;
            if (rows == 0) continue;
            h += headerHFor(s, width) + rows * c + (rows - 1) * gap() + gap();
        }
        return h + pad();
    }

    @Override
    protected void onMeasure(int wSpec, int hSpec) {
        if (!expand) {
            super.onMeasure(wSpec, hSpec);
            return;
        }
        int w = MeasureSpec.getSize(wSpec);
        int h = (int) Math.ceil(contentHeightFor(w));
        setMeasuredDimension(w, h);
    }

    @Override
    protected void onSizeChanged(int w, int h, int ow, int oh) {
        super.onSizeChanged(w, h, ow, oh);
        cache.clear();
        maxOffset = Math.max(0, contentHeight() - h);
        if (offset > maxOffset) offset = maxOffset;
    }

    private Bitmap thumb(int species) {
        Bitmap b = cache.get(species);
        if (b != null) return b;
        int s = Math.max(64, Math.round(cell() * 0.94f));
        b = Bitmap.createBitmap(s, s, Bitmap.Config.ARGB_8888);
        Canvas cc = new Canvas(b);
        KawaiiPlant.draw(cc, species, 10, s / 2f, s * 0.93f, s * 0.88f, 0f, 0.32f);
        if (cache.size() > 80) cache.clear();
        cache.put(species, b);
        return b;
    }

    @Override
    protected void onDraw(Canvas c) {
        super.onDraw(c);
        float w = getWidth();
        float y = pad() - offset;
        float cellSize = cellFor(w);
        float gp = gap();
        float pd = pad();
        int cols = colsFor(w);

        if (shelves.isEmpty()) {
            // коллекция ещё пустая: не оставляем экран белым пятном
            if (!anyCards) {
                String hint = "Пока пусто — вырасти первый цветок";
                titlePaint.setColor(Theme.FAINT);
                float maxW = Math.max(1f, w - pd * 2);
                ArrayList<String> tl = titleLines(hint, maxW);
                float lh = titleLineH();
                float blockH = tl.size() * lh + (tl.size() - 1) * titleLead();
                float top = getHeight() * 0.28f - blockH / 2f;
                Paint.FontMetrics fm = titlePaint.getFontMetrics();
                for (int i = 0; i < tl.size(); i++) {
                    String line = tl.get(i);
                    float lw = titlePaint.measureText(line);
                    c.drawText(line, (w - lw) / 2f, top - fm.ascent, titlePaint);
                    top += lh + titleLead();
                }
            }
            return;
        }

        Paint.FontMetrics tfm = titlePaint.getFontMetrics();
        float tlh = titleLineH();
        float tlead = titleLead();
        for (Shelf s : shelves) {
            if (y > getHeight()) break;
            float hh = headerHFor(s, w);
            // заголовок полки: «Осень 2026 · 13 цветов», с переносом при крупном шрифте
            if (y + hh > 0) {
                titlePaint.setColor(Theme.ACCENT_SOFT);
                String title = s.title;
                ArrayList<String> tl = titleLines(title, Math.max(1f, w - pd * 2));
                float blockH = tl.size() * tlh + (tl.size() - 1) * tlead;
                float textTop = y + Math.max(0f, (hh - blockH) / 2f);
                for (int li = 0; li < tl.size(); li++) {
                    c.drawText(tl.get(li), pd, textTop - tfm.ascent, titlePaint);
                    textTop += tlh + tlead;
                }
            }
            float gy = y + hh;
            for (int i = 0; i < s.species.size(); i++) {
                int col = i % cols, row = i / cols;
                float x = pd + col * (cellSize + gp);
                float cy = gy + row * (cellSize + gp);
                if (cy + cellSize < 0 || cy > getHeight()) continue;   // не рисуем за экраном

                r.set(x, cy, x + cellSize, cy + cellSize);
                cellPaint.setStyle(Paint.Style.FILL);
                cellPaint.setColor(Theme.SURFACE_HI);
                c.drawRoundRect(r, cellSize * 0.22f, cellSize * 0.22f, cellPaint);

                strokePaint.setColor(Theme.ACCENT_DEEP);
                c.drawRoundRect(r, cellSize * 0.22f, cellSize * 0.22f, strokePaint);

                Bitmap b = thumb(s.species.get(i));
                float inset = cellSize * 0.08f;
                r.set(x + inset, cy + inset, x + cellSize - inset, cy + cellSize - inset);
                c.drawBitmap(b, null, r, imgPaint);
            }
            y += shelfHeight(s, w);
        }
    }

    @Override
    public boolean onTouchEvent(MotionEvent e) {
        switch (e.getActionMasked()) {
            case MotionEvent.ACTION_DOWN:
                dragging = true;
                moved = false;
                lastY = e.getY();
                downX = e.getX();
                downY = e.getY();
                velocity = 0;
                removeCallbacks(fling);
                return true;
            case MotionEvent.ACTION_MOVE:
                if (!dragging) return true;
                if (expand) {
                    if (Math.abs(e.getY() - downY) > 6 * d) moved = true;
                    return true;
                }
                float dy = e.getY() - lastY;
                if (Math.abs(e.getY() - downY) > 6 * d) moved = true;
                offset -= dy;
                offset = Math.max(0, Math.min(maxOffset, offset));
                velocity = -dy;
                lastY = e.getY();
                invalidate();
                return true;
            case MotionEvent.ACTION_UP:
                dragging = false;
                if (!moved) { tap(downX, downY); return true; }
                if (expand) return true;
                if (Math.abs(velocity) > 3 * d) {
                    maxOffset = Math.max(0, contentHeight() - getHeight());
                    post(fling);
                } else if (a11y != null) {
                    a11y.notifyChanged();
                }
                return true;
            case MotionEvent.ACTION_CANCEL:
                dragging = false;
                return true;
        }
        return super.onTouchEvent(e);
    }

    private final Runnable fling = new Runnable() {
        @Override public void run() {
            velocity *= 0.92f;
            if (Math.abs(velocity) < 0.6f * d) {
                if (a11y != null) a11y.notifyChanged();
                return;
            }
            offset = Math.max(0, Math.min(maxOffset, offset + velocity));
            invalidate();
            postDelayed(this, 16);
        }
    };

    private void tap(float x, float y) {
        if (listener == null) return;
        float w = getWidth();
        int cols = colsFor(w);
        float cellSize = cellFor(w), gp = gap(), pd = pad();
        float cy = y + offset;
        float top = pd;
        for (Shelf s : shelves) {
            float h = shelfHeight(s, w);
            if (cy >= top && cy < top + h) {
                float gy = cy - (top + headerHFor(s, w));
                if (gy < 0) return;
                int row = (int) (gy / (cellSize + gp));
                int col = (int) ((x - pd) / (cellSize + gp));
                if (col < 0 || col >= cols || row < 0) return;
                // зазор 8 dp между клетками — не цель касания
                float lx = (x - pd) - col * (cellSize + gp);
                float ly = gy - row * (cellSize + gp);
                if (lx < 0f || lx > cellSize || ly < 0f || ly > cellSize) return;
                int index = row * cols + col;
                if (index < 0 || index >= s.species.size()) return;
                listener.onSpeciesTap(s.species.get(index), true);
                return;
            }
            top += h;
        }
    }

    // ---------------- доступность ----------------

    /** Геометрия клетки в координатах содержимого (без учёта прокрутки). */
    private void cellContentRect(int node, Rect out) {
        out.setEmpty();
        if (node < 0 || node >= flatSpecies.size()) return;
        float w = getWidth();
        if (w <= 0) return;
        int si = flatShelf.get(node);
        int pos = flatPos.get(node);
        int cols = colsFor(w);
        float cellSize = cellFor(w), gp = gap(), pd = pad();
        float top = pd;
        for (int i = 0; i < si; i++) top += shelfHeight(shelves.get(i), w);
        Shelf s = shelves.get(si);
        float gy = top + headerHFor(s, w);
        int col = pos % cols, row = pos / cols;
        float x = pd + col * (cellSize + gp);
        float y = gy + row * (cellSize + gp);
        out.set(Math.round(x), Math.round(y), Math.round(x + cellSize), Math.round(y + cellSize));
    }

    private void cellBounds(int node, Rect out) {
        cellContentRect(node, out);
        out.offset(0, -Math.round(offset));
    }

    private int nodeAt(float x, float y) {
        float w = getWidth();
        if (w <= 0) return -1;
        int cols = colsFor(w);
        float cellSize = cellFor(w), gp = gap(), pd = pad();
        float contentY = y + offset;
        float top = pd;
        int base = 0;
        for (int si = 0; si < shelves.size(); si++) {
            Shelf s = shelves.get(si);
            float h = shelfHeight(s, w);
            if (contentY >= top && contentY < top + h) {
                float gy = contentY - (top + headerHFor(s, w));
                if (gy < 0) return -1;
                int row = (int) (gy / (cellSize + gp));
                int col = (int) ((x - pd) / (cellSize + gp));
                if (col < 0 || col >= cols || row < 0) return -1;
                float lx = (x - pd) - col * (cellSize + gp);
                float ly = gy - row * (cellSize + gp);
                if (lx < 0f || lx > cellSize || ly < 0f || ly > cellSize) return -1;
                int pos = row * cols + col;
                if (pos < 0 || pos >= s.species.size()) return -1;
                return base + pos;
            }
            top += h;
            base += s.species.size();
        }
        return -1;
    }

    private void revealCell(int node) {
        Rect rct = new Rect();
        cellContentRect(node, rct);
        if (rct.isEmpty()) return;
        if (expand) {
            // коллекция растянута по содержимому и лежит внутри ScrollView:
            // просим родителей прокрутить страницу к клетке
            requestRectangleOnScreen(rct, false);
            return;
        }
        float top = rct.top;
        float bottom = rct.bottom;
        float target = offset;
        float visible = getHeight();
        if (top < offset) target = top;
        else if (bottom > offset + visible) target = bottom - visible;
        target = Math.max(0f, Math.min(maxOffset, target));
        if (Math.abs(target - offset) > 0.5f) {
            offset = target;
            invalidate();
        }
    }
}
