package com.dsh.stepcounter;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.RadialGradient;
import android.graphics.Rect;
import android.graphics.RectF;
import android.graphics.Shader;
import android.graphics.Typeface;
import android.os.Bundle;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewParent;
import android.view.accessibility.AccessibilityEvent;
import android.view.accessibility.AccessibilityManager;
import android.view.accessibility.AccessibilityNodeInfo;
import android.view.accessibility.AccessibilityNodeProvider;
import java.util.ArrayList;
import java.util.Locale;

/** Сад: один крупный цветок, стадии роста и букет собранных видов. */
public class GardenView extends View {


    public interface Listener {
        /** Обычное нажатие: полить, срезать, открыть магазин и т. п. */
        void onTap();

        /** Сбор букета: вызывается ТОЛЬКО когда удержание дошло до конца. */
        void onCollected();
    }

    private final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint st = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint tx = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final RectF r = new RectF();
    private final RectF card = new RectF();
    private final RectF buttonRect = new RectF();
    private final RectF waterRect = new RectF();
    private final RectF bouquetRect = new RectF();

    private GameState game;
    private Listener listener;
    private float d;
    private float sd;
    /** D-34: TalkBack-узлы грядки, воды и кнопки действия. */
    private CanvasA11y a11y;
    /** D-15/D-37: прокрутка, если при крупном шрифте содержимое выше экрана. */
    private float scrollY = 0f, maxScroll = 0f;
    private float lastTouchY = 0f;
    private boolean scrolling = false;
    /** Строка букета считается не каждый кадр, а при изменении числа открыток. */
    private String bouquetCache = "";
    private int bouquetCards = -1;
    /** Сколько редких семечек было при прошлом расчёте строки: ключ кэша. */
    private int bouquetMagic = 0;

    public static final String[] SPECIES_NAMES = {"Ромашка", "Пион", "Лаванда", "Мак", "Ирис", "Роза",
            "Тюльпан", "Подсолнух", "Лотос", "Звёздный", "Лунная лилия", "Кристальный"};
    private static final String[] STAGE_NAMES = {"семя", "росток", "проросток", "листья", "бутон",
            "крупный бутон", "раскрывается", "распускается", "почти цветок", "вот-вот", "цветок"};
    private static final int[] PETAL = {0xFFF7C6DA, 0xFFF5A9BE, 0xFFC4B4F5, 0xFFF59480,
            0xFFA8CDF5, 0xFFF07C8E, 0xFFF5B44E, 0xFFF2B01E, 0xFFF6A8CC, 0xFF7FE3FF,
            0xFFC9BCFF, 0xFF8FD9F5};

    public GardenView(Context ctx) {
        super(ctx);
        d = getResources().getDisplayMetrics().density;
        sd = getResources().getDisplayMetrics().scaledDensity;
        st.setStyle(Paint.Style.STROKE);
        a11y = new CanvasA11y(this, new CanvasA11y.Source() {
            @Override public int count() {
                return game == null ? 0 : 4;
            }

            @Override public CharSequence label(int index) {
                if (game == null) return "";
                if (index == 0) return CanvasA11y.plain(plotLabel());
                if (index == 1) return CanvasA11y.plain(waterLabel());
                if (index == 3) return CanvasA11y.plain(bouquetText());
                String action = actionTextForA11y();
                if ("Собрать букет".equals(action)) {
                    return "Собрать букет, удерживай 3 секунды";
                }
                return CanvasA11y.plain(action);
            }

            @Override public void bounds(int index, Rect out) {
                RectF src;
                if (index == 0) src = card;
                else if (index == 1) src = waterRect;
                else if (index == 2) src = buttonRect;
                else src = bouquetRect;
                out.set(Math.round(src.left), Math.round(src.top - scrollY),
                        Math.round(src.right), Math.round(src.bottom - scrollY));
            }

            @Override public boolean clickable(int index) {
                return index == 2 && game != null
                        && !"Собрать букет".equals(actionTextForA11y());
            }

            @Override public boolean longClickable(int index) {
                return index == 2 && game != null
                        && "Собрать букет".equals(actionTextForA11y());
            }

            @Override public int hitTest(float x, float y) {
                float contentY = y + scrollY;
                RectF[] rects = {card, waterRect, buttonRect, bouquetRect};
                for (int i = rects.length - 1; i >= 0; i--) {
                    if (rects[i].contains(x, contentY)) return i;
                }
                return -1;
            }

            @Override public void click(int index) {
                if (index == 2 && listener != null) listener.onTap();
            }

            @Override public void longClick(int index) {
                if (index == 2 && listener != null) {
                    // полное удержание «Собрать букет» приводит к тому же вызову
                    listener.onCollected();
                }
            }

            @Override public void ensureVisible(int index) {
                revealNode(index);
            }
        });
        setContentDescription("Сад");
    }

    // ---- небо живёт: светила двигаются, поэтому сцену обновляем раз в полминуты ----
    private final Runnable skyTick = new Runnable() {
        @Override public void run() {
            if (isShown()) invalidate();
            if (isAttachedToWindow()) postDelayed(this, 30000);
        }
    };

    @Override protected void onAttachedToWindow() {
        super.onAttachedToWindow();
        removeCallbacks(skyTick);
        postDelayed(skyTick, 30000);
    }

    @Override protected void onDetachedFromWindow() {
        removeCallbacks(skyTick);
        super.onDetachedFromWindow();
    }

    @Override protected void onVisibilityChanged(View changed, int visibility) {
        super.onVisibilityChanged(changed, visibility);
        if (visibility == VISIBLE) invalidate();
    }
    public void setGame(GameState g) {
        game = g;
        updateHostDescription();
        invalidate();
        if (a11y != null) a11y.notifyChanged();
    }
    public void setListener(Listener l) { listener = l; }

    // ---- движение: пружинка растения и блёстки при сборе ----

    private float pulse = 1f;
    private android.animation.ValueAnimator pulseAnim;

    private static final class Spark {
        float x, y, vx, vy, size, rot, spin, a;
        int color;
    }
    private final java.util.ArrayList<Spark> sparks = new java.util.ArrayList<>();
    private android.animation.ValueAnimator sparkAnim;

    // ---- анимации инструментов ----
    private float cutAnim = -1f;   // 0..1 — тяпка срезает сорняк
    private int cutSide = 1;       // -1 — левое гнездо, +1 — правое (удар с другой стороны)
    private float digAnim = -1f;   // 0..1 — лопата выкапывает засохший цветок
    private Runnable cutDone, digDone;

    /** Картинка заморозки от художника (`freeze_ice`), грузим один раз. */
    private android.graphics.Bitmap freezeArt;
    private boolean freezeLoaded;

    private static final long CUT_MS = 640L;
    private static final long DIG_MS = 1150L;

    /** Анимация: тяпка срезает сорняк. side — с какой стороны замах. */
    public void cutWeeds(int side, final Runnable done) {
        if (cutAnim >= 0f) return;
        cutSide = side >= 0 ? 1 : -1;
        cutDone = done;
        android.animation.ValueAnimator a = android.animation.ValueAnimator.ofFloat(0f, 1f);
        a.setDuration(CUT_MS);
        a.addUpdateListener(new android.animation.ValueAnimator.AnimatorUpdateListener() {
            @Override public void onAnimationUpdate(android.animation.ValueAnimator v) {
                cutAnim = (Float) v.getAnimatedValue();
                invalidate();
            }
        });
        a.addListener(new android.animation.AnimatorListenerAdapter() {
            @Override public void onAnimationEnd(android.animation.Animator v) {
                cutAnim = -1f;
                invalidate();
                Runnable r = cutDone;
                cutDone = null;
                if (r != null) r.run();
            }
        });
        a.start();
    }

    /** Срезаем последний сорняк: с той стороны, где он растёт. */
    public void cutWeeds(final Runnable done) {
        int idx = game == null ? 0 : Math.max(0, game.weeds - 1);
        cutWeeds(idx % 2 == 0 ? -1 : 1, done);
    }

    /** Анимация: лопата входит в землю, цветок валится и уходит вниз. */
    public void digOut(final Runnable done) {
        if (digAnim >= 0f) return;
        digDone = done;
        android.animation.ValueAnimator a = android.animation.ValueAnimator.ofFloat(0f, 1f);
        a.setDuration(DIG_MS);
        a.addUpdateListener(new android.animation.ValueAnimator.AnimatorUpdateListener() {
            @Override public void onAnimationUpdate(android.animation.ValueAnimator v) {
                digAnim = (Float) v.getAnimatedValue();
                invalidate();
            }
        });
        a.addListener(new android.animation.AnimatorListenerAdapter() {
            @Override public void onAnimationEnd(android.animation.Animator v) {
                digAnim = -1f;
                invalidate();
                Runnable r = digDone;
                digDone = null;
                if (r != null) r.run();
            }
        });
        a.start();
    }

    /** Растение пружинисто встряхивается в ответ на полив. */
    public void pulse() {        if (pulseAnim != null) pulseAnim.cancel();
        pulseAnim = android.animation.ValueAnimator.ofFloat(1f, 1.10f, 1f);
        pulseAnim.setDuration(460L);
        pulseAnim.setInterpolator(new android.view.animation.OvershootInterpolator(2.4f));
        pulseAnim.addUpdateListener(new android.animation.ValueAnimator.AnimatorUpdateListener() {
            @Override public void onAnimationUpdate(android.animation.ValueAnimator a) {
                pulse = (Float) a.getAnimatedValue();
                invalidate();
            }
        });
        pulseAnim.start();
    }

    /** Полив: лейка наклоняется и льёт, а цветок подрастает только после неё. */
    private static final long WATER_MS = 950L;
    private long canStart = 0;
    private boolean canActive = false;
    private int stageBefore = -1;

    public void water() {
        if (game == null) return;
        canStart = System.currentTimeMillis();
        canActive = true;
        // пока льётся вода, растение рисуется в прежней стадии
        stageBefore = Math.max(0, game.stage[0] - 1);
        removeCallbacks(growAfterCan);
        postDelayed(growAfterCan, WATER_MS);
        invalidate();
    }

    private final Runnable growAfterCan = new Runnable() {
        @Override public void run() {
            canActive = false;
            stageBefore = -1;
            pulse();
        }
    };

    /** Лейка: въезжает справа, наклоняется, льёт и уезжает. */
    private void drawCan(Canvas c, float w, float soilY, long now) {
        float t = (now - canStart) / (float) WATER_MS;
        if (t < 0f) t = 0f;
        if (t > 1f) t = 1f;

        float slideIn = Math.min(1f, t / 0.18f);
        float slideOut = t > 0.82f ? (t - 0.82f) / 0.18f : 0f;
        float alpha = slideIn * (1f - slideOut);
        if (alpha <= 0.01f) return;

        // наклон к середине полива; знак минус — носик уходит вниз, к цветку
        float tilt;
        if (t < 0.22f) tilt = -34f * (t / 0.22f);
        else if (t < 0.60f) tilt = -34f;
        else if (t < 0.80f) tilt = -34f * Math.max(0f, 1f - (t - 0.60f) / 0.20f);
        else tilt = 0f;

        float cx = w / 2f + 132f * d + 250f * d * (1f - slideIn) + 300f * d * slideOut;
        float cy = soilY - 168f * d;

        float bodyL = cx - 36f * d, bodyR = cx + 36f * d;
        float bodyT = cy - 26f * d, bodyB = cy + 26f * d;

        c.save();
        c.rotate(tilt, cx, cy);
        int baseAlpha = p.getAlpha();
        p.setAlpha((int) (255 * alpha));
        st.setAlpha((int) (255 * alpha));

        // корпус
        p.setStyle(Paint.Style.FILL);
        p.setColor(Theme.ACCENT);
        r.set(bodyL, bodyT, bodyR, bodyB);
        c.drawRoundRect(r, 14 * d, 14 * d, p);
        st.setColor(Theme.ACCENT_DEEP);
        st.setStrokeWidth(2 * d);
        c.drawRoundRect(r, 14 * d, 14 * d, st);

        // ручка: дуга, примыкающая к корпусу справа
        st.setStrokeWidth(7 * d);
        r.set(cx + 16 * d, bodyT - 24 * d, cx + 62 * d, bodyT + 22 * d);
        c.drawArc(r, -95f, 190f, false, st);

        // крышка
        p.setColor(Theme.ACCENT_SOFT);
        r.set(cx - 20 * d, bodyT - 7 * d, cx + 20 * d, bodyT + 3 * d);
        c.drawRoundRect(r, 5 * d, 5 * d, p);

        // носик: клин от корпуса к носику-розетке
        android.graphics.Path spout = new android.graphics.Path();
        spout.moveTo(bodyL + 3 * d, cy + 20 * d);
        spout.lineTo(cx - 92 * d, cy - 22 * d);
        spout.lineTo(cx - 96 * d, cy - 34 * d);
        spout.lineTo(bodyL + 3 * d, cy - 4 * d);
        spout.close();
        p.setStyle(Paint.Style.FILL);
        p.setColor(Theme.ACCENT);
        c.drawPath(spout, p);
        st.setStrokeWidth(2 * d);
        c.drawPath(spout, st);

        // розетка на конце носика
        st.setStrokeWidth(5 * d);
        c.drawLine(cx - 99 * d, cy - 36 * d, cx - 90 * d, cy - 16 * d, st);

        // блик на корпусе
        p.setColor(Theme.ACCENT_SOFT);
        p.setAlpha((int) (90 * alpha));
        r.set(bodyL + 8 * d, bodyT + 8 * d, bodyL + 24 * d, bodyB - 10 * d);
        c.drawRoundRect(r, 7 * d, 7 * d, p);
        p.setAlpha((int) (255 * alpha));

        // струя: капли летят от носика к основанию растения
        double rad = Math.toRadians(tilt);
        float dx = -95f * d, dy = -26f * d;
        float tipX = cx + (float) (dx * Math.cos(rad) - dy * Math.sin(rad));
        float tipY = cy + (float) (dx * Math.sin(rad) + dy * Math.cos(rad));
        c.restore();

        if (t > 0.20f && t < 0.84f) {
            float span = (t - 0.20f) / 0.64f;
            p.setStyle(Paint.Style.FILL);
            for (int i = 0; i < 13; i++) {
                float ph = (span * 3.2f + i / 13f) % 1f;
                float x = tipX + (w / 2f - tipX) * ph * 0.92f;
                float y = tipY + (soilY - 26 * d - tipY) * ph;
                float rr = 3.1f * d * (0.5f + 0.5f * (1f - ph));
                p.setColor(Theme.CYAN);
                p.setAlpha((int) (215 * alpha * (1f - ph * 0.35f)));
                c.drawCircle(x, y, rr, p);
            }
            p.setAlpha(255);
        }

        p.setAlpha(baseAlpha);
        st.setAlpha(255);
    }

    /** Блёстки-конфетти при сборе цветка. */
    public void celebrate() {
        sparks.clear();
        final int[] cols = {Theme.PINK, Theme.GOLD, Theme.ACCENT, Theme.LAVENDER};
        java.util.Random rnd = new java.util.Random();
        float cx = getWidth() / 2f, cy = getHeight() * 0.52f;
        for (int i = 0; i < 48; i++) {
            Spark s = new Spark();
            s.x = cx + (rnd.nextFloat() - 0.5f) * getWidth() * 0.45f;
            s.y = cy + (rnd.nextFloat() - 0.5f) * getHeight() * 0.22f;
            double ang = rnd.nextDouble() * Math.PI * 2;
            float sp = (0.5f + rnd.nextFloat()) * 26f * d;
            s.vx = (float) Math.cos(ang) * sp;
            s.vy = (float) Math.sin(ang) * sp - 10f * d;
            s.size = (2.4f + rnd.nextFloat() * 3.6f) * d;
            s.rot = rnd.nextFloat() * 360f;
            s.spin = (rnd.nextFloat() - 0.5f) * 14f;
            s.color = cols[rnd.nextInt(cols.length)];
            s.a = 1f;
            sparks.add(s);
        }
        if (sparkAnim != null) sparkAnim.cancel();
        sparkAnim = android.animation.ValueAnimator.ofFloat(0f, 1f);
        sparkAnim.setDuration(1200L);
        sparkAnim.addUpdateListener(new android.animation.ValueAnimator.AnimatorUpdateListener() {
            @Override public void onAnimationUpdate(android.animation.ValueAnimator a) {
                float k = 1f - (Float) a.getAnimatedValue();
                for (Spark s : sparks) {
                    s.x += s.vx * 0.016f;
                    s.y += s.vy * 0.016f;
                    s.vy += 34f * d * 0.016f;
                    s.rot += s.spin;
                    s.a = Math.max(0f, k);
                }
                invalidate();
            }
        });
        sparkAnim.start();
    }

    /** «в букете 13 цветов · в этом сезоне 13»: без потолка «из 365». */
    private String bouquetText() {
        int seeds = game.rareSeedsTotal();
        if (bouquetCards == game.cards.size() && bouquetMagic == seeds
                && bouquetCache.length() > 0) return bouquetCache;
        int now = 0;
        String key = Season.now();
        for (GameState.Card c : game.cards) {
            if (c != null && c.species >= 0 && Season.key(c.date).equals(key)) now++;
        }
        // купленные редкие семечки лежат в сумке и ждут посадки.
        // «в сумке» из строки убрано: с ним строка не влезала в экран,
        // а смысл и так ясен — семечки лежат в сумке.
        String wait = seeds != 0 && !game.growingRare()
                    ? "редких семечек: " + seeds + " · " : "";
        bouquetCache = wait + "в букете " + game.bloomed.size() + " "
                + Ui.plural(game.bloomed.size(), "цветок", "цветка", "цветов")
                + " · в этом сезоне " + now;
        bouquetCards = game.cards.size();
        bouquetMagic = seeds;
        return bouquetCache;
    }

    private void configureTx(float sp, boolean medium) {
        tx.setTextSize(sp * sd);
        tx.setTypeface(Typeface.create(medium ? "sans-serif-medium" : "sans-serif", Typeface.NORMAL));
    }

    private float txH(float sp, boolean medium) {
        configureTx(sp, medium);
        Paint.FontMetrics fm = tx.getFontMetrics();
        return fm.descent - fm.ascent;
    }

    private float txAsc(float sp, boolean medium) {
        configureTx(sp, medium);
        return tx.getFontMetrics().ascent;
    }

    private float txW(String s, float sp, boolean medium) {
        configureTx(sp, medium);
        return tx.measureText(s);
    }

    private float txLead(float sp, boolean medium) {
        return Math.max(2f * d, 0.08f * sp * sd);
    }

    /** Разбивает строку по словам под ширину maxW, не уменьшая шрифт. */
    private ArrayList<String> wrapTx(String s, float sp, boolean medium, float maxW) {
        ArrayList<String> out = new ArrayList<>();
        if (s == null || s.length() == 0) return out;
        configureTx(sp, medium);
        String[] words = s.split(" ");
        StringBuilder cur = new StringBuilder();
        for (int i = 0; i < words.length; i++) {
            String w = words[i];
            if (w.length() == 0) continue;
            String trial = cur.length() == 0 ? w : cur.toString() + " " + w;
            if (cur.length() == 0 || tx.measureText(trial) <= maxW) {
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

    private float blockH(ArrayList<String> lines, float sp, boolean medium) {
        if (lines == null || lines.isEmpty()) return 0f;
        float h = txH(sp, medium);
        float lead = txLead(sp, medium);
        return lines.size() * h + (lines.size() - 1) * lead;
    }

    /** Рисует строку с базовой линией в y; размер в sp. */
    private void label(Canvas c, String s, float x, float y, float sp, int color, Paint.Align align, boolean medium) {
        configureTx(sp, medium);
        tx.setColor(color);
        tx.setTextAlign(align);
        c.drawText(s, x, y, tx);
    }

    /** Текст, центрированный по вертикали: базовая линия считается по метрикам. */
    private void centered(Canvas c, String s, float cx, float cy, float sp, int color, boolean medium) {
        configureTx(sp, medium);
        tx.setColor(color);
        tx.setTextAlign(Paint.Align.CENTER);
        Paint.FontMetrics fm = tx.getFontMetrics();
        c.drawText(s, cx, cy - (fm.ascent + fm.descent) / 2f, tx);
    }

    /** Многострочный текст по центру: верх блока top, возвращает нижний край. */
    private float drawLinesCentered(Canvas c, ArrayList<String> lines, float cx, float top,
                                    float sp, int color, boolean medium) {
        if (lines == null || lines.isEmpty()) return top;
        configureTx(sp, medium);
        tx.setColor(color);
        tx.setTextAlign(Paint.Align.CENTER);
        float h = txH(sp, medium);
        float asc = txAsc(sp, medium);
        float lead = txLead(sp, medium);
        float y = top;
        for (int i = 0; i < lines.size(); i++) {
            c.drawText(lines.get(i), cx, y - asc, tx);
            y += h;
            if (i < lines.size() - 1) y += lead;
        }
        return y;
    }

    // ---------------- доступность (D-34, D-35) ----------------

    private String plotLabel() {
        if (game == null) return "";
        String state;
        if (game.freezeActive()) {
            state = "заморожено до полуночи";
        } else if (game.withered) {
            state = "цветок засох, нужна лопата";
        } else if (game.weeds > 0) {
            state = "сорняков " + game.weeds + ", нужна тяпка";
        } else {
            int species = game.species[0];
            boolean known = (species >= 0 && species < Species.COUNT) || Rare.isRare(species);
            if (!known) species = 0;
            String name = game.growingRare()
                    ? Rare.name(game.growingRareSpecies())
                    : Species.FORM[Species.shape(species) % Species.FORM.length];
            int stage = Math.max(0, Math.min(10, game.stage[0]));
            state = name + ", стадия " + stage + " из 10";
        }
        return "Грядка 1: " + state;
    }

    private String waterLabel() {
        if (game == null) return "";
        int toNext = game.waterToNext();
        String next = game.waterStopped()
                ? "цветок засох, воды нет"
                : "до следующей лейки " + CanvasA11y.num(toNext) + " " + Ui.pluralWord(toNext);
        return "Вода: " + game.water + " "
                + Ui.plural(game.water, "лейка", "лейки", "леек") + ", " + next;
    }

    private String actionTextForA11y() {
        if (game == null) return "";
        if (game.freezeActive()) return "Заморожено до полуночи";
        if (game.withered) {
            return game.shovels > 0 ? "Перекопать лопатой" : "Нужна лопата — посети магазин";
        }
        if (game.weeds > 0) {
            return game.hoes > 0
                    ? (game.weeds == 1 ? "Срезать сорняк тяпкой" : "Срезать сорняки: " + game.weeds)
                    : "Нужна тяпка — посети магазин";
        }
        if (game.stage[0] >= GameState.STAGES) return "Собрать букет";
        return game.water > 0 ? "Полить" : "Нужна вода · пройди " + Ui.steps(game.stepCost());
    }

    private void updateHostDescription() {
        if (game == null) {
            setContentDescription("Сад");
            return;
        }
        setContentDescription("Сад. " + plotLabel() + ". " + actionTextForA11y()
                + ". " + bouquetText());
    }

    private void revealNode(int index) {
        RectF src;
        if (index == 0) src = card;
        else if (index == 1) src = waterRect;
        else if (index == 2) src = buttonRect;
        else src = bouquetRect;
        if (src.isEmpty()) return;
        float visible = getHeight();
        float target = scrollY;
        if (src.top < scrollY) target = src.top;
        else if (src.bottom > scrollY + visible) target = src.bottom - visible;
        target = Math.max(0f, Math.min(maxScroll, target));
        if (Math.abs(target - scrollY) > 0.5f) {
            scrollY = target;
            invalidate();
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
            return scrollByA11y(getHeight() * 0.75f);
        }
        if (action == AccessibilityNodeInfo.ACTION_SCROLL_BACKWARD) {
            return scrollByA11y(-getHeight() * 0.75f);
        }
        return super.performAccessibilityAction(action, args);
    }

    private boolean scrollByA11y(float delta) {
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
    protected void onDraw(Canvas c) {
        super.onDraw(c);
        if (game == null) return;

        float w = getWidth(), h = getHeight();
        float pad = 18 * d;

        // ---- вода: высота карточки считается по строкам в sp (D-15) ----
        String wLabel = "ВОДА";
        String wNum = String.valueOf(game.water);
        String wSuffix = Ui.plural(game.water, "лейка", "лейки", "леек");
        int toNext = game.waterToNext();
        String wRightLabel = game.waterStopped() ? "цветок засох"
                : (game.waterHalved() ? "до лейки · сорняки" : "до лейки");
        String wRightVal = game.waterStopped() ? "нет воды" : Ui.steps(toNext);
        int wRightColor = game.waterStopped() ? Theme.MUTED : Theme.ACCENT_SOFT;
        float wInner = 16 * d;
        float wpL = pad + wInner;
        float wpR = w - pad - wInner;
        float wpW = Math.max(1f, wpR - wpL);
        float hLabel9 = txH(9, false);
        float hNum28 = txH(28, false);
        float hSuffix11 = txH(11, false);
        float hRightLabel = txH(9, false);
        float hRightVal = txH(12, true);
        float gapSmall = 4 * d;
        float leftH = hLabel9 + gapSmall + Math.max(hNum28, hSuffix11);
        float rightH = hRightLabel + gapSmall + hRightVal;
        float leftW = Math.max(txW(wLabel, 9, false),
                txW(wNum, 28, false) + 6 * d + txW(wSuffix, 11, false));
        float rightW = Math.max(txW(wRightLabel, 9, false), txW(wRightVal, 12, true));
        boolean waterSide = leftW + rightW + 16 * d <= wpW;
        float waterPadV = 14 * d;
        float waterH = waterPadV
                + (waterSide ? Math.max(leftH, rightH) : leftH + 8 * d + rightH)
                + waterPadV;
        waterRect.set(pad, pad, w - pad, pad + waterH);

        // ---- большая грядка ----
        float cardTop = pad + waterH + 14 * d;
        float captionMaxW = Math.max(1f, w - 2 * pad - 8 * d);
        int stage = (canActive && stageBefore >= 0) ? stageBefore : game.stage[0];
        // защита от данных из другой версии: неизвестный вид не должен ронять сад
        int species = game.species[0];
        boolean known = (species >= 0 && species < Species.COUNT) || Rare.isRare(species);
        if (!known) species = 0;

        String caption;
        if (game.freezeActive()) {
            caption = "";      // всё уже написано на льду, дублировать не нужно
        } else if (game.withered) {
            caption = "цветок засох · нужна лопата";
        } else if (game.weeds > 0) {
            caption = "сорняков: " + game.weeds + " · нужна тяпка";
        } else {
            String name = game.growingRare()
                    ? Rare.name(game.growingRareSpecies())
                    : Species.FORM[Species.shape(species) % Species.FORM.length];
            caption = name + " · " + STAGE_NAMES[Math.min(10, stage)];
        }
        ArrayList<String> captionLines = wrapTx(caption, 11.5f, false, captionMaxW);
        float captionH = blockH(captionLines, 11.5f, false);

        // ---- кнопка-действие под карточкой ----
        String action;
        boolean ready;
        if (game.freezeActive()) {
            // пока лёд стоит, с цветком нельзя ничего: ни полить, ни собрать
            action = "Заморожено до полуночи";
            ready = false;
        } else if (game.withered) {
            action = game.shovels > 0
                    ? "Перекопать лопатой"
                    : "Нужна лопата — посети магазин";
            ready = game.shovels > 0;
        } else if (game.weeds > 0) {
            action = game.hoes > 0
                    ? (game.weeds == 1 ? "Срезать сорняк тяпкой" : "Срезать сорняки: " + game.weeds)
                    : "Нужна тяпка — посети магазин";
            ready = game.hoes > 0;
        } else if (stage >= GameState.STAGES) {
            action = "Собрать букет";
            ready = true;
        } else {
            action = game.water > 0 ? "Полить" : "Нужна вода · пройди " + Ui.steps(game.stepCost());
            ready = game.water > 0;
        }
        currentAction = action;
        // «Нужна тяпка/лопата» — это призыв сходить в магазин, а не выключенная кнопка
        shopAction = action.startsWith("Нужна тяпка") || action.startsWith("Нужна лопата");
        float btnPadH = 16 * d;
        float btnInnerW = Math.max(1f, w - 2 * pad - 16 * d - 2 * btnPadH);
        ArrayList<String> btnLines = wrapTx(action, 14, true, btnInnerW);
        float btnTextH = blockH(btnLines, 14, true);
        float btnPadV = 14 * d;
        float btnH = Math.max(48 * d, btnTextH + 2 * btnPadV);

        // ---- тихая строка букета ----
        ArrayList<String> bouquetLines = wrapTx(bouquetText(), 13, false,
                Math.max(1f, w - 2 * pad - 6 * d));
        float bouquetH = blockH(bouquetLines, 13, false);

        float gapCardBtn = 16 * d;
        float gapBtnBouquet = 14 * d;
        float bottomPad = 14 * d;
        // плашек букета больше нет: карточка растения занимает всю оставшуюся высоту,
        // ниже неё отдельной кнопкой идёт действие, а под ним — тихий счётчик
        float belowH = gapCardBtn + btnH + gapBtnBouquet + bouquetH + bottomPad;
        float cardH = Math.min(h - cardTop - belowH, 620 * d);
        if (cardH < 140 * d) cardH = 140 * d;
        card.set(pad, cardTop, w - pad, cardTop + cardH);

        // D-15/D-37: если при крупном шрифте всё же не помещается по высоте,
        // сад прокручивается пальцем, а не обрезает нижние подписи
        float contentH = cardTop + cardH + belowH;
        maxScroll = Math.max(0f, contentH - h);
        scrollY = Math.max(0f, Math.min(maxScroll, scrollY));

        c.save();
        c.translate(0f, -scrollY);

        // ---- карточка воды ----
        LinearGradient wg = new LinearGradient(pad, pad, pad, pad + waterH,
                Theme.PANEL_TOP, Theme.PANEL_BOTTOM, Shader.TileMode.CLAMP);
        r.set(waterRect);
        p.setStyle(Paint.Style.FILL);
        p.setShader(wg);
        c.drawRoundRect(r, 26 * d, 26 * d, p);
        p.setShader(null);
        st.setColor(Theme.CARD_STROKE); st.setStrokeWidth(1 * d);
        c.drawRoundRect(r, 26 * d, 26 * d, st);

        float wTop = pad + waterPadV;
        label(c, wLabel, wpL, wTop - txAsc(9, false), 9, Theme.FAINT, Paint.Align.LEFT, false);
        float leftRowTop = wTop + hLabel9 + gapSmall;
        float numBaseline = leftRowTop - txAsc(28, false);
        label(c, wNum, wpL, numBaseline, 28, Theme.TEXT, Paint.Align.LEFT, false);
        label(c, wSuffix, wpL + txW(wNum, 28, false) + 6 * d, numBaseline, 11,
                Theme.MUTED, Paint.Align.LEFT, false);
        if (waterSide) {
            label(c, wRightLabel, wpR, wTop - txAsc(9, false), 9, Theme.FAINT,
                    Paint.Align.RIGHT, false);
            label(c, wRightVal, wpR, wTop + hRightLabel + gapSmall - txAsc(12, true), 12,
                    wRightColor, Paint.Align.RIGHT, true);
        } else {
            float rTop = wTop + leftH + 8 * d;
            label(c, wRightLabel, wpR, rTop - txAsc(9, false), 9, Theme.FAINT,
                    Paint.Align.RIGHT, false);
            label(c, wRightVal, wpR, rTop + hRightLabel + gapSmall - txAsc(12, true), 12,
                    wRightColor, Paint.Align.RIGHT, true);
        }

        r.set(card);
        // Сцена внутри карточки: небо по высоте солнца, светила на своих местах,
        // облака и осадки по реальной погоде. Погода обновляется при запуске
        // приложения, а не в каждом кадре.
        float sceneTime = (System.currentTimeMillis() % 3600000L) / 1000f;
        DayPhase.drawBack(getContext(), c, card, 26 * d, d, sceneTime);
        st.setColor(Theme.PANEL_BORDER); st.setStrokeWidth(1 * d);
        c.drawRoundRect(r, 26 * d, 26 * d, st);

        // тёплый свет за цветком
        p.setShader(new RadialGradient(w / 2f, cardTop + cardH * 0.55f, cardH * 0.55f,
                Theme.GLOW, 0x00000000, Shader.TileMode.CLAMP));
        c.drawCircle(w / 2f, cardTop + cardH * 0.55f, cardH * 0.55f, p);
        p.setShader(null);

        // Кнопка вынесена из карточки: цветок больше не поджимается её полосой,
        // а действие читается как отдельная кнопка, а не как надпись на картинке.
        float plantTop = cardTop + 34 * d;
        float captionTop = 0f;
        float plantBottom;
        if (captionLines.isEmpty()) {
            float labelY = cardTop + cardH - 16 * d;
            plantBottom = labelY - 12 * d;
        } else {
            float captionBottom = cardTop + cardH - 10 * d;
            captionTop = captionBottom - captionH;
            plantBottom = captionTop - 10 * d;
        }
        float fsize = Math.min(Math.max(20 * d, plantBottom - plantTop),
                Math.min((w - pad * 2) * 0.86f, cardH * 0.78f));

        // Параметрический цветок: стебель-кривая, листья на узлах, лепестки кольцами
        // по золотому углу и ветер. Спрайты остаются только для гербария и открыток.
        float time = (System.currentTimeMillis() % 600000L) / 1000f;
        float wind = (float) (Math.sin(time * 0.85f) * 0.62f + Math.sin(time * 2.1f + 1.3f) * 0.38f);
        // если работает лопата — растение уходит в землю и тает
        float sink = digAnim >= 0f ? digAnim * fsize * 0.34f : 0f;
        int plantAlpha = digAnim >= 0f ? (int) (255 * (1f - digAnim)) : 255;

        c.save();
        c.scale(pulse, pulse, w / 2f, plantBottom);
        c.translate(0, sink);
        if (digAnim >= 0f) {
            // при перекопке растение заваливается набок, прежде чем уйти вниз
            float tilt = (float) Math.sin(Math.min(1f, digAnim * 1.6f) * Math.PI * 0.5f) * 14f;
            c.rotate(tilt, w / 2f, plantBottom);
        }
        if (game.withered) {
            drawWithered(c, w / 2f, plantBottom, fsize, time, plantAlpha);
        } else if (game.growingRare()) {
            int rareSpecies = game.growingRareSpecies();
            int rareStage = stage;
            // редкий цветок: готовые кадры стадий вместо параметрического цветка
            // каждая следующая стадия выше предыдущей, даже если нарисована почти такой же
            // кадр растёт по стадиям: 58 % окна на семечке, 100 % у цветка.
            // Компенсацию разной высоты растения включаем только со 3-й стадии
            // и не больше +35 %, иначе семечко раздувается на пол-экрана.
            // ступени заметно разные: разница между 9 и 10 видна глазом
            float[] steps = {0.58f, 0.63f, 0.68f, 0.73f, 0.78f, 0.83f, 0.88f, 0.93f, 0.98f, 1.03f, 1.10f};
            float frac = steps[Math.max(0, Math.min(10, rareStage))];
            if (rareStage >= 3 && !Rare.evenCanvas(rareSpecies)) {
                float ratio = Rare.contentRatio(getContext(), rareSpecies, rareStage);
                frac = Math.min(frac / Math.max(0.55f, ratio), frac * 1.35f);
            }
            float mh = fsize * frac;
            float mw = mh * Rare.aspect();
            r.set(w / 2f - mw / 2f, plantBottom - mh, w / 2f + mw / 2f, plantBottom);
            if (rareStage >= 10) {
                // последняя стадия: у зари поросёнок «болтает» лапками — два кадра туда-обратно;
                // у остальных редких цветов второго такого кадра нет (artAlt вернёт null)
                android.graphics.Bitmap b = Rare.art(getContext(), rareSpecies, rareStage);
                if (((int) (time * 2.4f) & 1) == 1) {
                    android.graphics.Bitmap alt = Rare.artAlt(getContext(), rareSpecies);
                    if (alt != null) b = alt;
                }
                if (b != null) {
                    Paint rp = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.FILTER_BITMAP_FLAG);
                    rp.setAlpha(plantAlpha);
                    c.drawBitmap(b, null, r, rp);
                }
            } else {
                Rare.draw(c, getContext(), rareSpecies, rareStage, r, plantAlpha);
            }
        } else {
            // свет падает с той стороны, где сейчас солнце: лепестки с этой стороны
            // получают блик, противоположные уходят в тень
            KawaiiPlant.draw(c, species, stage, w / 2f, plantBottom, fsize, time, wind,
                    DayPhase.sunSide(getContext()));
        }
        c.restore();
        p.setAlpha(255);

        // сорняки растут у основания, пока их не срежут тяпкой.
        // Начиная с момента удара срезанный уже не рисуем.
        if (!game.withered && game.weeds > 0) {
            int hide = cutAnim >= 0.5f ? (game.weeds - 1) : -1;
            drawWeeds(c, w / 2f, plantBottom, fsize, game.weeds, time, hide);
        }
        if (cutAnim >= 0f) drawHoeStrike(c, w / 2f, plantBottom, fsize);
        if (digAnim >= 0f) drawShovelDig(c, w / 2f, plantBottom, fsize);

        // осадки идут и перед цветком — иначе дождь выглядит как за стеклом
        DayPhase.drawFront(getContext(), c, card, 26 * d, d, sceneTime);

        // стадии: цвет точек и счётчика зависит от освещения (день — тёмные, ночь — светлые)
        float dotsY = cardTop + 24 * d;
        float dayLight = DayPhase.nightNow(getContext());     // 0 день … 1 ночь
        int quiet = dayLight <= 0.45f ? 0xFF33424E : Theme.MUTED;
        int emptyDot = dayLight <= 0.45f ? 0x6633424E : Theme.STROKE;
        if (!game.freezeActive()) {
            for (int i = 0; i < 10; i++) {
                float cx = pad + 22 * d + i * 13 * d;
                p.setStyle(Paint.Style.FILL);
                p.setColor(i < stage ? Theme.ACCENT : emptyDot);
                c.drawCircle(cx, dotsY, 3.4f * d, p);
            }
            centered(c, stage + " / 10", w - pad - 18 * d, dotsY, 9.5f, quiet, false);
        }

        // заморозка садовником: лёд поверх грядки до полуночи
        if (game.freezeActive()) drawFreeze(c, card, d);

        // подпись (с переносом; цвет — от состояния грядки)
        drawLinesCentered(c, captionLines, w / 2f, captionTop, 11.5f,
                game.plotBlocked() ? Theme.GOLD : Theme.MUTED, false);

        if (canActive) drawCan(c, w, plantBottom, System.currentTimeMillis());

        // кнопка-действие под карточкой
        float btnTop = cardTop + cardH + gapCardBtn;
        float btnBottom = btnTop + btnH;
        buttonRect.set(pad + 8 * d, btnTop, w - pad - 8 * d, btnBottom);
        p.setStyle(Paint.Style.FILL);
        p.setColor(shopAction ? Theme.GOLD : (ready ? Theme.ACCENT : Theme.ACTION_OFF));
        c.drawRoundRect(buttonRect, 26 * d, 26 * d, p);
        String btnText = action;
        if (holding && "Собрать букет".equals(action)) {
            long left = Math.max(0, (HOLD_MS - (System.currentTimeMillis() - holdStart) + 999) / 1000);
            btnText = "Держи… " + left + " с";
        }
        ArrayList<String> curBtnLines = btnText.equals(action)
                ? btnLines : wrapTx(btnText, 14, true, btnInnerW);
        float curBtnH = blockH(curBtnLines, 14, true);
        int btnTextColor = shopAction
                ? (Theme.isLight() ? android.graphics.Color.WHITE : Theme.ON_ACCENT)
                : (ready ? Theme.ON_ACCENT : Theme.MUTED);
        drawLinesCentered(c, curBtnLines, w / 2f, btnTop + (btnH - curBtnH) / 2f, 14,
                btnTextColor, true);

        // удержание «Собрать букет»: полоса обегает КРАЙ КАРТОЧКИ с цветком —
        // за три секунды ровно один круг
        if (holding && "Собрать букет".equals(action)) {
            float prog = Math.min(1f, (System.currentTimeMillis() - holdStart) / (float) HOLD_MS);
            float inset = 2.5f * d;
            android.graphics.RectF ring = new android.graphics.RectF(
                    card.left + inset, card.top + inset, card.right - inset, card.bottom - inset);
            float radius = 26 * d;
            android.graphics.Path edge = new android.graphics.Path();
            edge.addRoundRect(ring, radius, radius, android.graphics.Path.Direction.CW);
            android.graphics.PathMeasure pm = new android.graphics.PathMeasure(edge, false);
            float len = pm.getLength();

            // лёгкая подсветка по всему контуру — видно, куда «бежит» полоса
            p.setStyle(Paint.Style.STROKE);
            p.setStrokeWidth(2f * d);
            p.setStrokeCap(Paint.Cap.ROUND);
            p.setColor(Theme.GOLD);
            p.setAlpha(60);
            c.drawPath(edge, p);

            if (prog > 0.001f) {
                android.graphics.Path seg = new android.graphics.Path();
                pm.getSegment(0, len * prog, seg, true);
                p.setStyle(Paint.Style.STROKE);
                p.setStrokeWidth(4.5f * d);
                p.setStrokeCap(Paint.Cap.ROUND);
                p.setColor(Theme.GOLD);
                p.setAlpha(255);
                c.drawPath(seg, p);

                float[] pos = new float[2];
                pm.getPosTan(len * prog, pos, null);
                p.setStyle(Paint.Style.FILL);
                p.setColor(0xFFFFFFFF);
                p.setAlpha(240);
                c.drawCircle(pos[0], pos[1], 5f * d, p);
                p.setAlpha(255);
            }
            // сбор запускает holdTick, здесь только рисуем прогресс
        }

        // ---- счётчик букета ----
        // Раньше здесь была сетка из 12 плашек с точками: они выглядели нажимаемыми,
        // показывали 12 из 365 и ничего не объясняли. Осталась одна тихая строка.
        float bouquetTop = btnBottom + gapBtnBouquet;
        bouquetRect.set(pad, bouquetTop, w - pad, bouquetTop + Math.max(1f, bouquetH));
        drawLinesCentered(c, bouquetLines, w / 2f, bouquetTop, 13,
                Theme.FAINT, false);

        // блёстки поверх всего
        if (!sparks.isEmpty()) {
            p.setStyle(Paint.Style.FILL);
            for (Spark s : sparks) {
                if (s.a <= 0.01f) continue;
                p.setColor(s.color);
                p.setAlpha((int) (255 * s.a));
                c.save();
                c.rotate(s.rot, s.x, s.y);
                c.drawRoundRect(s.x - s.size, s.y - s.size * 0.45f,
                        s.x + s.size, s.y + s.size * 0.45f,
                        s.size * 0.45f, s.size * 0.45f, p);
                c.restore();
            }
            p.setAlpha(255);
        }

        c.restore();

        // ветер: перерисовываем ~30 кадров/с, только пока сад реально на экране
        if (isShown() && hasWindowFocus()) postInvalidateDelayed(33);
    }

    // Полив срабатывает только по настоящему нажатию. Раньше действие
    // запускалось на ACTION_DOWN, поэтому любой свайп по саду считался
    // нажатием и выкидывал «Нужна вода» — теперь ждём ACTION_UP и проверяем,
    // что палец не уехал дальше порога.
    private float downX, downY;
    private boolean pressed;

    // «Собрать букет» подтверждается удержанием: 3 секунды, по краю кнопки бежит полоса
    private static final long HOLD_MS = 3000L;
    private long holdStart = 0;
    private boolean holding = false;
    private boolean holdDone = false;
    private String currentAction = "";
    /** Кнопка ведёт в магазин за инструментом: должна выглядеть активной. */
    private boolean shopAction = false;

    /**
     * Пока палец держат — каждые 50 мс перерисовываем и проверяем прогресс.
     * Раньше сбор запускался из onDraw, и при частых тапах кадры «склеивались» —
     * букет собирался без удержания.
     */
    private final Runnable holdTick = new Runnable() {
        @Override public void run() {
            if (!holding) return;
            long elapsed = System.currentTimeMillis() - holdStart;
            invalidate();
            if (elapsed >= HOLD_MS) {
                holding = false;
                holdDone = true;
                invalidate();
                if (listener != null) listener.onCollected();
                return;
            }
            postDelayed(this, 50L);
        }
    };

    @Override
    public boolean onTouchEvent(MotionEvent e) {
        float slop = 14 * d;
        switch (e.getActionMasked()) {
            case MotionEvent.ACTION_DOWN:
                downX = e.getX();
                downY = e.getY();
                lastTouchY = downY;
                scrolling = false;
                // координаты содержимого: при прокрутке палец касается сдвинутой сцены
                float contentY = downY + scrollY;
                // кнопка и полоса под карточкой: нажимается и кнопка, и чуть вокруг,
                // чтобы палец не промахивался между карточкой и подписью
                boolean lower = contentY >= card.top + card.height() - 8 * d
                        && contentY <= buttonRect.bottom + 24 * d;
                pressed = card.contains(downX, contentY)
                        || buttonRect.contains(downX, contentY) || lower;
                boolean collectZone = buttonRect.contains(downX, contentY)
                        || card.contains(downX, contentY);
                // Только сама кнопка действия забирает жест себе: иначе лёгкое
                // дрожание пальца при поливе переключало вкладку. По остальной
                // странице сада свайп должен работать как раньше.
                boolean onButton = downX >= buttonRect.left - 8 * d
                        && downX <= buttonRect.right + 8 * d
                        && contentY >= buttonRect.top - 8 * d
                        && contentY <= buttonRect.bottom + 8 * d;
                if (onButton) {
                    android.view.ViewParent par = getParent();
                    if (par != null) par.requestDisallowInterceptTouchEvent(true);
                }
                if (collectZone && "Собрать букет".equals(currentAction)) {
                    // сбор букета требует удержания 3 секунды
                    holding = true;
                    holdDone = false;
                    holdStart = System.currentTimeMillis();
                    removeCallbacks(holdTick);
                    post(holdTick);
                    invalidate();
                    return true;
                }
                return pressed || maxScroll > 0f;
            case MotionEvent.ACTION_MOVE:
                if (holding) {
                    if (Math.abs(e.getX() - downX) > slop || Math.abs(e.getY() - downY) > slop) {
                        holding = false;      // увёл палец — сбор отменяется
                        removeCallbacks(holdTick);
                        pressed = false;
                        invalidate();
                    }
                    return true;
                }
                float mx = Math.abs(e.getX() - downX);
                float my = Math.abs(e.getY() - downY);
                if (pressed && (mx > slop || my > slop)) {
                    pressed = false;   // это свайп или прокрутка, а не нажатие
                }
                if (maxScroll > 0f) {
                    if (!scrolling && my > slop && my > mx) scrolling = true;
                    if (scrolling) {
                        float dy = lastTouchY - e.getY();
                        lastTouchY = e.getY();
                        scrollY = Math.max(0f, Math.min(maxScroll, scrollY + dy));
                        invalidate();
                    }
                }
                return true;
            case MotionEvent.ACTION_UP:
                {
                    android.view.ViewParent par = getParent();
                    if (par != null) par.requestDisallowInterceptTouchEvent(false);
                }
                if (holding || holdDone) {
                    holding = false;
                    holdDone = false;
                    pressed = false;
                    removeCallbacks(holdTick);   // отпустил раньше времени — прогресс сброшен
                    invalidate();
                    return true;
                }
                if (scrolling) {
                    scrolling = false;
                    pressed = false;
                    if (a11y != null) a11y.notifyChanged();
                    return true;
                }
                if ("Собрать букет".equals(currentAction)) {
                    // на готовом цветке одиночные тапы не собирают вообще:
                    // только удержание, иначе букет улетал от частых нажатий
                    pressed = false;
                    return true;
                }
                boolean tap = pressed
                        && Math.abs(e.getX() - downX) <= slop
                        && Math.abs(e.getY() - downY) <= slop;
                pressed = false;
                if (tap && listener != null) listener.onTap();
                return true;
            case MotionEvent.ACTION_CANCEL:
                {
                    android.view.ViewParent par = getParent();
                    if (par != null) par.requestDisallowInterceptTouchEvent(false);
                }
                holding = false;
                holdDone = false;
                pressed = false;       // родитель перехватил жест под свайп
                scrolling = false;
                removeCallbacks(holdTick);
                return true;
        }
        return super.onTouchEvent(e);
    }

    // ---------------- сорняки и засохший цветок ----------------

    /** Засохший цветок: поникший стебель и опавшие листья. */
    private void drawWithered(Canvas c, float cx, float baseY, float size, float time, int alpha) {
        Paint q = new Paint(Paint.ANTI_ALIAS_FLAG);
        q.setStrokeCap(Paint.Cap.ROUND);
        q.setAlpha(alpha);

        q.setStyle(Paint.Style.STROKE);
        q.setStrokeWidth(6 * d);
        q.setColor(0xFF8A6B4A);
        float topX = cx + size * 0.08f;
        float topY = baseY - size * 0.46f;
        android.graphics.Path stem = new android.graphics.Path();
        stem.moveTo(cx, baseY);
        stem.cubicTo(cx - size * 0.04f, baseY - size * 0.20f,
                topX + size * 0.10f, baseY - size * 0.30f, topX, topY);
        c.drawPath(stem, q);

        // поникшая головка
        q.setStyle(Paint.Style.FILL);
        q.setColor(0xFF6B5138);
        c.drawCircle(topX, topY, size * 0.06f, q);

        // опавшие листья у земли
        q.setColor(0xFF7A5C3E);
        for (int i = 0; i < 3; i++) {
            float ly = baseY - size * (0.10f + i * 0.12f);
            float dir = (i % 2 == 0) ? 1 : -1;
            android.graphics.Path leaf = new android.graphics.Path();
            leaf.moveTo(cx, ly);
            leaf.quadTo(cx + dir * size * 0.14f, ly + size * 0.03f,
                    cx + dir * size * 0.19f, ly + size * 0.14f);
            leaf.quadTo(cx + dir * size * 0.07f, ly + size * 0.09f, cx, ly);
            c.drawPath(leaf, q);
        }
    }

    /** Сорняки: пучки жёстких травинок по сторонам от цветка. hide — срезанный. */
    private void drawWeeds(Canvas c, float cx, float baseY, float size, int count,
                           float time, int hide) {
        Paint q = new Paint(Paint.ANTI_ALIAS_FLAG);
        q.setStyle(Paint.Style.STROKE);
        q.setStrokeCap(Paint.Cap.ROUND);
        q.setStrokeWidth(3.5f * d);
        q.setColor(0xFF4E7A46);

        for (int i = 0; i < count; i++) {
            if (i == hide) continue;
            float side = (i % 2 == 0) ? -1 : 1;
            float bx = cx + side * size * (0.26f + 0.10f * (i / 2));
            float h = size * (0.24f + 0.06f * i);
            float sway = (float) Math.sin(time * 1.6f + i * 1.7f) * size * 0.02f;
            for (int b = -1; b <= 1; b++) {
                android.graphics.Path blade = new android.graphics.Path();
                float x = bx + b * 5 * d;
                blade.moveTo(x, baseY);
                blade.quadTo(x + b * 6 * d + sway, baseY - h * 0.55f,
                        x + b * 13 * d + sway * 2f, baseY - h);
                c.drawPath(blade, q);
            }
            // мелкий жёлтый цветок сорняка
            q.setStyle(Paint.Style.FILL);
            q.setColor(0xFFD9C36A);
            c.drawCircle(bx + sway * 2f, baseY - h - 2 * d, 3 * d, q);
            q.setStyle(Paint.Style.STROKE);
            q.setColor(0xFF4E7A46);
        }
    }

    // ---------------- инструменты в действии ----------------

    /**
     * Экран заморозки: лёд поверх грядки до полуночи.
     *
     * Если художник дал картинку `freeze_ice` (квадратная, под область цветка) —
     * рисуем её по большей стороне с обрезкой по карточке. Иначе рисуем лёд кодом:
     * холодный градиент, трещины и снежинки.
     */
    private void drawFreeze(Canvas c, RectF area, float d) {
        c.save();
        android.graphics.Path clip = new android.graphics.Path();
        clip.addRoundRect(new RectF(area.left, area.top, area.right, area.bottom),
                26 * d, 26 * d, android.graphics.Path.Direction.CW);
        c.clipPath(clip);

        String title = "ЗАМОРОЖЕНО";
        String sub = "до полуночи · завтра шаги ×2";

        android.graphics.Bitmap art = freezeArt();
        if (art != null) {
            float side = Math.max(area.width(), area.height());
            float left = area.centerX() - side / 2f;
            float top = area.centerY() - side / 2f;
            RectF dst = new RectF(left, top, left + side, top + side);
            Paint ap = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.FILTER_BITMAP_FLAG);
            c.drawBitmap(art, null, dst, ap);

            // подпись внизу на полупрозрачной плашке: на картинке там лёд и сапоги,
            // а лицо садовника под текстом закрывать нельзя.
            // D-15: размеры в sp, подпись переносится, плашка растёт по строкам.
            float maxW = Math.max(1f, (area.right - area.left) - 28 * d - 24 * d);
            ArrayList<String> titleLines = wrapTx(title, 13, true, maxW);
            ArrayList<String> subLines = wrapTx(sub, 10, false, maxW);
            float titleH = blockH(titleLines, 13, true);
            float subH = blockH(subLines, 10, false);
            float gapT = 6 * d;
            float padV = 8 * d;
            float plateH = padV + titleH + gapT + subH + padV;
            float plateTop = area.bottom - plateH - 16 * d;
            RectF plate = new RectF(area.left + 14 * d, plateTop,
                    area.right - 14 * d, plateTop + plateH);
            Paint pp = new Paint(Paint.ANTI_ALIAS_FLAG);
            pp.setColor(0xB30B2233);
            c.drawRoundRect(plate, 16 * d, 16 * d, pp);

            float textTop = plateTop + padV;
            drawLinesCentered(c, titleLines, plate.centerX(), textTop, 13,
                    0xFFEAF7FF, true);
            textTop += titleH + gapT;
            drawLinesCentered(c, subLines, plate.centerX(), textTop, 10,
                    0xFFBEE3F6, false);
            c.restore();
            return;
        }

        {
            Paint ice = new Paint(Paint.ANTI_ALIAS_FLAG);
            ice.setShader(new LinearGradient(area.left, area.top, area.right, area.bottom,
                    new int[]{0xE6BFE9FF, 0xE68FD4F5, 0xE67FC4EC, 0xE6A9E2FF},
                    new float[]{0f, 0.35f, 0.7f, 1f}, Shader.TileMode.CLAMP));
            c.drawRect(area, ice);
            ice.setShader(null);
            Paint crack = new Paint(Paint.ANTI_ALIAS_FLAG);
            crack.setStyle(Paint.Style.STROKE);
            crack.setStrokeWidth(1.6f * d);
            crack.setColor(0xCCFFFFFF);
            float cx = area.centerX(), cy = area.centerY();
            for (int i = 0; i < 9; i++) {
                double a = i * 0.7 + 0.3;
                float len = area.height() * (0.22f + (i % 3) * 0.08f);
                c.drawLine(cx, cy,
                        cx + (float) Math.cos(a) * len, cy + (float) Math.sin(a) * len, crack);
            }
            Paint flake = new Paint(Paint.ANTI_ALIAS_FLAG);
            flake.setColor(0xEEFFFFFF);
            for (int i = 0; i < 26; i++) {
                float fx = area.left + area.width() * ((i * 37 % 100) / 100f);
                float fy = area.top + area.height() * ((i * 61 % 100) / 100f);
                c.drawCircle(fx, fy, (1.4f + (i % 3)) * d, flake);
            }
        }

        float maxW = Math.max(1f, (area.right - area.left) - 28 * d);
        ArrayList<String> titleLines = wrapTx(title, 13, true, maxW);
        ArrayList<String> subLines = wrapTx(sub, 10.5f, false, maxW);
        float titleH = blockH(titleLines, 13, true);
        float gapT = 6 * d;
        float subH = blockH(subLines, 10.5f, false);
        float textTop = area.centerY() - (titleH + gapT + subH) / 2f;
        drawLinesCentered(c, titleLines, area.centerX(), textTop, 13,
                0xFF123A52, true);
        drawLinesCentered(c, subLines, area.centerX(), textTop + titleH + gapT, 10.5f,
                0xDD15485F, false);
        c.restore();
    }

    /** Картинка заморозки из ресурсов, если художник её прислал. */
    private android.graphics.Bitmap freezeArt() {
        if (freezeLoaded) return freezeArt;
        freezeLoaded = true;
        try {
            int res = getResources().getIdentifier("freeze_ice", "drawable",
                    getContext().getPackageName());
            if (res != 0) freezeArt = android.graphics.BitmapFactory.decodeResource(
                    getResources(), res);
        } catch (Exception ignored) { }
        return freezeArt;
    }

    /** Удар тяпкой: лезвие входит в землю у сорняка, травинки разлетаются. */
    private void drawHoeStrike(Canvas c, float cx, float baseY, float size) {
        float t = cutAnim;
        float groundY = baseY - size * 0.02f;
        // срезаем последний сорняк — он на стороне (count-1)%2
        float weedX = cx + cutSide * size * 0.30f;

        // фаза удара и короткий отскок после
        float strike;
        if (t < 0.55f) strike = (float) Math.pow(t / 0.55f, 1.6f);          // разгон вниз
        else strike = 1f - 0.22f * (float) Math.sin((t - 0.55f) / 0.45f * Math.PI); // отскок

        float angle = -62f + 74f * strike;

        Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
        p.setStrokeCap(Paint.Cap.ROUND);
        p.setStrokeJoin(Paint.Join.ROUND);

        c.save();
        c.translate(weedX, groundY);
        // для левого сорняка зеркалим саму картинку, а не угол:
        // иначе черенок разворачивался вниз и тяпка выглядела перевёрнутой
        if (cutSide < 0) c.scale(-1f, 1f);
        c.rotate(angle);

        // черенок уходит вверх-вправо от лезвия
        p.setStyle(Paint.Style.STROKE);
        p.setStrokeWidth(size * 0.055f);
        p.setColor(0xFFA6743F);
        c.drawLine(size * 0.04f, -size * 0.02f, size * 0.46f, -size * 0.34f, p);
        p.setStrokeWidth(size * 0.018f);
        p.setColor(0x55FFFFFF);
        c.drawLine(size * 0.08f, -size * 0.05f, size * 0.43f, -size * 0.32f, p);

        // лезвие-лопатка
        android.graphics.Path blade = new android.graphics.Path();
        blade.moveTo(-size * 0.10f, -size * 0.02f);
        blade.lineTo(size * 0.10f, -size * 0.10f);
        blade.lineTo(size * 0.16f, size * 0.03f);
        blade.lineTo(-size * 0.04f, size * 0.09f);
        blade.close();
        p.setStyle(Paint.Style.FILL);
        p.setColor(0xFFC7D2DA);
        c.drawPath(blade, p);
        p.setStyle(Paint.Style.STROKE);
        p.setStrokeWidth(size * 0.016f);
        p.setColor(0xFF7E8C97);
        c.drawPath(blade, p);
        c.restore();

        // трава, улетающая от удара
        if (t > 0.5f) {
            float k = (t - 0.5f) / 0.5f;
            Paint g = new Paint(Paint.ANTI_ALIAS_FLAG);
            g.setStyle(Paint.Style.STROKE);
            g.setStrokeWidth(3 * d);
            g.setStrokeCap(Paint.Cap.ROUND);
            g.setColor(0xFF4E7A46);
            g.setAlpha((int) (255 * Math.max(0f, 1f - k * 1.1f)));
            for (int i = 0; i < 7; i++) {
                float dir = (i - 3) / 3f;
                float dx = dir * size * 0.30f * k;
                float dy = -(size * 0.34f * k - size * 0.55f * k * k) - size * 0.04f * i;
                float bx = weedX + dx, by = groundY + dy;
                c.drawLine(bx, by, bx + dir * size * 0.03f, by - size * 0.05f, g);
            }
        }
    }

    /** Лопата: входит в землю, выгребает растение, земля летит комьями. */
    private void drawShovelDig(Canvas c, float cx, float baseY, float size) {
        float t = digAnim;
        // фазы: 0..0.35 вход, 0.35..0.72 выгребание, 0.72..1 уход
        float enter = Math.min(1f, t / 0.35f);
        float scoop = t < 0.35f ? 0f : Math.min(1f, (t - 0.35f) / 0.37f);
        float leave = t < 0.72f ? 0f : (t - 0.72f) / 0.28f;

        float px = cx + size * (0.34f - 0.16f * scoop + 0.10f * leave);
        float py = baseY - size * (0.02f + 0.30f * enter)
                - size * 0.16f * scoop + size * 0.5f * leave;
        float angle = -12f - 26f * enter + 62f * scoop + 30f * leave;

        c.save();
        c.translate(px, py);
        c.rotate(angle);
        // если художник дал картинку лопаты — в анимации рисуем её, иначе код
        android.graphics.Bitmap shovelArt = ToolIcon.art(getContext(), ToolIcon.SHOVEL);
        if (shovelArt != null) {
            float s = size * 0.52f;
            android.graphics.RectF dst = new android.graphics.RectF(-s / 2f, -s / 2f, s / 2f, s / 2f);
            Paint ap = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.FILTER_BITMAP_FLAG);
            c.drawBitmap(shovelArt, null, dst, ap);
        } else {
            ToolIcon.drawShovel(c, 0, 0, size * 0.52f);
        }
        c.restore();

        // земля, вылетающая при выгребании
        if (scoop > 0.05f && leave < 0.6f) {
            float k = scoop;
            Paint g = new Paint(Paint.ANTI_ALIAS_FLAG);
            g.setStyle(Paint.Style.FILL);
            for (int i = 0; i < 9; i++) {
                float dir = (i - 4) / 4f;
                float dx = dir * size * 0.34f * k;
                float dy = -(size * 0.40f * k - size * 0.62f * k * k) - size * 0.03f * (i % 3);
                g.setColor(i % 2 == 0 ? 0xFF6B4E32 : 0xFF8A6B4A);
                g.setAlpha((int) (255 * Math.max(0f, 1f - k)));
                c.drawCircle(cx + dx, baseY + dy, (2.2f + 1.4f * (i % 3)) * d, g);
            }
        }
    }
}

/**
 * Доступность Canvas-экранов (D-34, D-35) на платформенных средствах.
 *
 * AndroidX в проекте нет, поэтому ExploreByTouchHelper недоступен: вместо него
 * маленький собственный помощник на View.AccessibilityNodeProvider,
 * createAccessibilityNodeInfo и performAction. Каждый нарисованный элемент
 * (грядка, задание, день календаря, клетка коллекции, столбик графика) —
 * виртуальный узел с именем, границами, состоянием и действием. Класс живёт
 * в этом файле, чтобы не заводить новый файл вне зоны задачи.
 */
final class CanvasA11y {

    /** Что нужно знать помощнику о содержимом конкретного экрана. */
    static abstract class Source {
        abstract int count();
        abstract CharSequence label(int index);
        /** Границы узла в координатах view. */
        abstract void bounds(int index, Rect out);

        boolean clickable(int index) { return false; }
        boolean longClickable(int index) { return false; }
        boolean selected(int index) { return false; }

        int hitTest(float x, float y) {
            Rect r = new Rect();
            for (int i = count() - 1; i >= 0; i--) {
                bounds(i, r);
                if (r.contains((int) x, (int) y)) return i;
            }
            return -1;
        }

        void click(int index) { }
        void longClick(int index) { }
        /** Прокрутить view, чтобы узел попал в видимую область. */
        void ensureVisible(int index) { }
    }

    private final View host;
    private final Source source;
    private final String pkg;
    private int focusedId = -1;
    private int hoveredId = -1;
    private final AccessibilityNodeProvider provider;

    CanvasA11y(View host, Source source) {
        this.host = host;
        this.source = source;
        this.pkg = host.getContext().getPackageName();
        this.provider = new AccessibilityNodeProvider() {
            @Override public AccessibilityNodeInfo createAccessibilityNodeInfo(int virtualViewId) {
                if (virtualViewId == AccessibilityNodeProvider.HOST_VIEW_ID) {
                    return createHostNode();
                }
                if (virtualViewId < 0 || virtualViewId >= CanvasA11y.this.source.count()) return null;
                return createChildNode(virtualViewId);
            }

            @Override public boolean performAction(int virtualViewId, int action, Bundle args) {
                if (virtualViewId == AccessibilityNodeProvider.HOST_VIEW_ID) {
                    return host.performAccessibilityAction(action, args);
                }
                if (virtualViewId < 0 || virtualViewId >= CanvasA11y.this.source.count()) return false;
                return performNodeAction(virtualViewId, action);
            }
        };
    }

    AccessibilityNodeProvider provider() {
        return provider;
    }

    private AccessibilityNodeInfo createHostNode() {
        AccessibilityNodeInfo info = AccessibilityNodeInfo.obtain(host);
        host.onInitializeAccessibilityNodeInfo(info);
        info.setSource(host);
        info.setPackageName(pkg);
        int n = source.count();
        for (int i = 0; i < n; i++) info.addChild(host, i);
        return info;
    }

    private AccessibilityNodeInfo createChildNode(int id) {
        AccessibilityNodeInfo info = AccessibilityNodeInfo.obtain();
        info.setSource(host, id);
        info.setParent(host);
        info.setPackageName(pkg);
        info.setClassName(View.class.getName());
        info.setContentDescription(source.label(id));
        info.setEnabled(host.isEnabled());
        info.setFocusable(true);
        info.setVisibleToUser(host.isShown());
        boolean click = source.clickable(id);
        boolean longClick = source.longClickable(id);
        info.setClickable(click);
        info.setLongClickable(longClick);
        info.setSelected(source.selected(id));
        if (click) info.addAction(AccessibilityNodeInfo.ACTION_CLICK);
        if (longClick) info.addAction(AccessibilityNodeInfo.ACTION_LONG_CLICK);
        if (focusedId == id) {
            info.setAccessibilityFocused(true);
            info.addAction(AccessibilityNodeInfo.ACTION_CLEAR_ACCESSIBILITY_FOCUS);
        } else {
            info.addAction(AccessibilityNodeInfo.ACTION_ACCESSIBILITY_FOCUS);
        }
        Rect bounds = new Rect();
        source.bounds(id, bounds);
        info.setBoundsInParent(bounds);
        int[] loc = new int[2];
        host.getLocationOnScreen(loc);
        Rect screen = new Rect(bounds);
        screen.offset(loc[0], loc[1]);
        info.setBoundsInScreen(screen);
        return info;
    }

    private boolean performNodeAction(int id, int action) {
        switch (action) {
            case AccessibilityNodeInfo.ACTION_CLICK:
                if (!source.clickable(id)) return false;
                source.click(id);
                sendEvent(id, AccessibilityEvent.TYPE_VIEW_CLICKED);
                return true;
            case AccessibilityNodeInfo.ACTION_LONG_CLICK:
                if (!source.longClickable(id)) return false;
                source.longClick(id);
                sendEvent(id, AccessibilityEvent.TYPE_VIEW_LONG_CLICKED);
                return true;
            case AccessibilityNodeInfo.ACTION_ACCESSIBILITY_FOCUS:
                if (focusedId == id) return true;
                if (focusedId >= 0) {
                    sendEvent(focusedId, AccessibilityEvent.TYPE_VIEW_ACCESSIBILITY_FOCUS_CLEARED);
                }
                source.ensureVisible(id);
                focusedId = id;
                host.invalidate();
                sendEvent(id, AccessibilityEvent.TYPE_VIEW_ACCESSIBILITY_FOCUSED);
                return true;
            case AccessibilityNodeInfo.ACTION_CLEAR_ACCESSIBILITY_FOCUS:
                if (focusedId != id) return false;
                focusedId = -1;
                host.invalidate();
                sendEvent(id, AccessibilityEvent.TYPE_VIEW_ACCESSIBILITY_FOCUS_CLEARED);
                return true;
            default:
                return false;
        }
    }

    /** Обход пальцем при включённом TalkBack: фокус на элемент под пальцем. */
    boolean dispatchHoverEvent(MotionEvent event) {
        AccessibilityManager am = (AccessibilityManager) host.getContext()
                .getSystemService(Context.ACCESSIBILITY_SERVICE);
        if (am == null || !am.isEnabled() || !am.isTouchExplorationEnabled()) return false;
        int action = event.getActionMasked();
        if (action == MotionEvent.ACTION_HOVER_ENTER || action == MotionEvent.ACTION_HOVER_MOVE) {
            int id = source.hitTest(event.getX(), event.getY());
            updateHovered(id);
            return id != -1;
        }
        if (action == MotionEvent.ACTION_HOVER_EXIT) {
            if (hoveredId != -1) {
                updateHovered(-1);
                return true;
            }
        }
        return false;
    }

    private void updateHovered(int id) {
        if (hoveredId == id) return;
        int old = hoveredId;
        hoveredId = id;
        if (id >= 0) sendEvent(id, AccessibilityEvent.TYPE_VIEW_HOVER_ENTER);
        if (old >= 0) sendEvent(old, AccessibilityEvent.TYPE_VIEW_HOVER_EXIT);
    }

    private void sendEvent(int id, int type) {
        if (id < 0) return;
        ViewParent parent = host.getParent();
        if (parent == null) return;
        AccessibilityEvent ev = AccessibilityEvent.obtain(type);
        ev.setPackageName(pkg);
        ev.setClassName(View.class.getName());
        ev.setContentDescription(source.label(id));
        ev.setEnabled(host.isEnabled());
        ev.setSource(host, id);
        parent.requestSendAccessibilityEvent(host, ev);
    }

    /** Сообщить TalkBack, что содержимое экрана пересчитано. */
    void notifyChanged() {
        AccessibilityManager am = (AccessibilityManager) host.getContext()
                .getSystemService(Context.ACCESSIBILITY_SERVICE);
        if (am == null || !am.isEnabled()) return;
        ViewParent parent = host.getParent();
        if (parent == null) return;
        AccessibilityEvent ev = AccessibilityEvent.obtain(
                AccessibilityEvent.TYPE_WINDOW_CONTENT_CHANGED);
        ev.setContentChangeTypes(AccessibilityEvent.CONTENT_CHANGE_TYPE_SUBTREE);
        ev.setPackageName(pkg);
        ev.setClassName(host.getClass().getName());
        ev.setSource(host);
        parent.requestSendAccessibilityEvent(host, ev);
    }

    /** Число с обычными пробелами между разрядами: TalkBack читает его как число. */
    static String num(int value) {
        return String.format(Locale.US, "%,d", value).replace(',', ' ');
    }

    /** Тонкие пробелы Ui.num заменяем обычными: так TalkBack читает фразу ровнее. */
    static String plain(String s) {
        return s == null ? "" : s.replace('\u2009', ' ');
    }
}
