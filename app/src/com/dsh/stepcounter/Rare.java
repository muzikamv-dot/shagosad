package com.dsh.stepcounter;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.RectF;
import android.util.SparseArray;

import java.util.Locale;

/**
 * Редкие (необычные) цветы: их нельзя вырастить из обычного семени, только купить
 * в магазине за очки. Рисуются готовыми кадрами по стадиям полива.
 *
 * Раньше в коде была одна «Волшебная ромашка» с номером вида −2. Теперь редких
 * цветов может быть сколько угодно: у каждого свой отрицательный номер, своя цена,
 * своё имя, пожелание и свой набор кадров `prefix_stage_01..10`.
 *
 * Номера: обычные виды 0…364, праздничный −1, редкие −2, −3, −4, −5, −6, −7.
 */
public final class Rare {

    /** Волшебная ромашка — первый редкий цветок. */
    public static final int MAGIC = -2;
    /** Цвятачёк розовой зари — второй редкий цветок (название владельца). */
    public static final int DAWN = -3;
    /** Ледяная роза — третий редкий цветок (19.11.2026). */
    public static final int ICE = -4;
    /**
     * Рождественская звезда — четвёртый редкий цветок (1.12.2026).
     * В магазине не продаётся: семечко приходит подарком под ёлкой 1 января.
     */
    public static final int STAR = -5;
    /**
     * Февральская роза — пятый редкий цветок (18.12.2026).
     * В магазине не продаётся: семечко приходит призом за 10 уровней игры «Танки» к 23 февраля.
     */
    public static final int FEB = -6;
    /**
     * Лилия Жар-птицы — шестой редкий цветок (21.12.2026).
     * Двухмерный рисунок владельца: одиннадцать кадров роста вырезаны из листа,
     * в магазине продаётся за 2000 очков.
     */
    public static final int FIRELILY = -7;

    /** Все редкие виды: порядок — порядок полки «необычные» в коллекции. */
    static final int[] ALL = {MAGIC, DAWN, ICE, STAR, FEB, FIRELILY};

    /**
     * Сколько кадров у вида.
     *
     * Правило: у волшебной ромашки 10 кадров (старая графика), у ВСЕХ новых редких
     * цветов — 11 кадров: у них есть промежуточный кадр между семечком и ростком.
     *
     * Раньше счётчик был общим, и ромашка на последней стадии просила несуществующий
     * magic_stage_11 — цветок исчезал из сада и открытки.
     */
    public static int frames(int species) {
        return species == MAGIC ? 10 : 11;
    }

    private static final SparseArray<Bitmap> CACHE = new SparseArray<>();
    /** Кэш доли высоты растения в кадре. */
    private static final SparseArray<Float> RATIO = new SparseArray<>();

    private Rare() { }

    public static boolean isRare(int species) {
        return species == MAGIC || species == DAWN || species == ICE || species == STAR
                || species == FEB || species == FIRELILY;
    }

    /**
     * Кадры нарисованы на общем холсте: растение стоит на одной земле, кадры не
     * обрезаны по содержимому. Для таких видов не нужно выравнивать долю кадра
     * (иначе семечко раздувается) — рост читается по самим кадрам.
     */
    public static boolean evenCanvas(int species) {
        return species == ICE || species == STAR || species == FEB || species == FIRELILY;
    }

    /**
     * Цена семечка в магазине. 0 — семечко не продаётся, его выдают подарком
     * (так приходит рождественская звезда).
     */
    public static int price(int species) {
        if (species == STAR || species == FEB) return 0;
        if (species == ICE || species == FIRELILY) return 2000;
        return 1000;
    }

    /** Показывать ли семечко на полке магазина. */
    public static boolean onSale(int species) {
        return price(species) > 0;
    }

    public static String name(int species) {
        if (species == FIRELILY) return "Лилия Жар-птицы";
        if (species == FEB) return "Февральская роза";
        if (species == STAR) return "Рождественская звезда";
        if (species == ICE) return "Ледяная роза";
        if (species == DAWN) return "Цвятачёк розовой зари";
        return "Волшебная ромашка";
    }

    public static String wish(int species) {
        if (species == FIRELILY) {
            return "Пусть в твоём саду распускается чудо — яркое, как перо Жар-птицы.";
        }
        if (species == FEB) {
            return "С 23 февраля! Пусть в саду и в жизни будет мир, тепло и много цветов.";
        }
        if (species == STAR) {
            return "Пусть новый год принесёт тепло даже в самые снежные дни.";
        }
        if (species == ICE) {
            return "Пусть даже в самый морозный день в твоём саду распускается чудо.";
        }
        if (species == DAWN) {
            return "Пусть каждый рассвет приносит что-то нежное — как этот цветок.";
        }
        return "Пусть в твоём саду случаются чудеса — маленькие, но настоящие.";
    }

    /** Основа имён файлов: magic / dawn / ice / ny_star / feb / firelily. */
    private static String base(int species) {
        if (species == FIRELILY) return "firelily";
        if (species == FEB) return "feb";
        if (species == STAR) return "ny_star";
        if (species == ICE) return "ice";
        return species == DAWN ? "dawn" : "magic";
    }

    /** Префикс кадров стадий: magic_stage_ / dawn_stage_. */
    private static String prefix(int species) {
        return base(species) + "_stage_";
    }

    /** Отдельный квадратный значок семечка, если нарисован (`<вид>_seed_icon`). */
    public static int seedIcon(Context ctx, int species) {
        if (ctx == null || !isRare(species)) return 0;
        return ctx.getResources().getIdentifier(
                base(species) + "_seed_icon", "drawable", ctx.getPackageName());
    }
    /** Кадр стадии: 0 — только семечко, 10 — раскрытый цветок. */
    public static Bitmap art(Context ctx, int species, int stage) {
        if (ctx == null || !isRare(species)) return null;
        int last = frames(species);
        int index = Math.max(1, Math.min(last, stage + 1));   // 0 → первый кадр
        int key = species * 100 + index;
        Bitmap b = CACHE.get(key);
        if (b != null) return b;

        // если кадра нет — отступаем назад, но цветок всё равно показываем
        int at = index;
        int res = 0;
        while (at >= 1 && res == 0) {
            res = ctx.getResources().getIdentifier(
                    String.format(Locale.US, prefix(species) + "%02d", at),
                    "drawable", ctx.getPackageName());
            if (res == 0) at--;
        }
        if (res == 0) return null;
        b = BitmapFactory.decodeResource(ctx.getResources(), res);
        if (b != null) CACHE.put(key, b);
        return b;
    }

    /**
     * Второй вариант последнего кадра для «болтания» лапок поросёнка.
     * Две фазы одного рисунка есть только у Цвятачка розовой зари
     * (dawn_stage_11 / dawn_stage_11b). Кадр feb_stage_11b — самостоятельный
     * рисунок с сиянием, а не фаза движения: переключать его с основным каждые
     * 0,4 с нельзя, иначе цветок мигает и скачет по размеру.
     */
    public static Bitmap artAlt(Context ctx, int species) {
        if (ctx == null || species != DAWN) return null;
        int key = species * 1000 + 111;
        Bitmap b = CACHE.get(key);
        if (b != null) return b;
        int res = ctx.getResources().getIdentifier(
                String.format(Locale.US, prefix(species) + "%02db", frames(species)),
                "drawable", ctx.getPackageName());
        if (res == 0) return null;
        b = BitmapFactory.decodeResource(ctx.getResources(), res);
        if (b != null) CACHE.put(key, b);
        return b;
    }

    private static final SparseArray<Bitmap> CROP = new SparseArray<>();

    /**
     * Кадр, обрезанный по самому цветку.
     *
     * В исходных кадрах много прозрачных полей — на открытке и в коллекции из-за них
     * цветок выглядел крошечным. Здесь обрезаем по содержимому, чтобы его можно было
     * растянуть на всю высоту карточки.
     */
    public static Bitmap artCropped(Context ctx, int species, int stage) {
        int key = species * 100 + Math.max(0, Math.min(frames(species), stage + 1));
        Bitmap cached = CROP.get(key);
        if (cached != null) return cached;

        Bitmap full = art(ctx, species, stage);
        if (full == null) return null;

        int w = full.getWidth(), h = full.getHeight();
        int[] row = new int[w];
        int top = h, bottom = 0, left = w, right = 0;
        for (int y = 0; y < h; y++) {
            full.getPixels(row, 0, w, 0, y, w, 1);
            for (int x = 0; x < w; x++) {
                if ((row[x] >>> 24) > 24) {
                    if (y < top) top = y;
                    if (y > bottom) bottom = y;
                    if (x < left) left = x;
                    if (x > right) right = x;
                }
            }
        }
        if (bottom <= top || right <= left) return full;

        int pad = 4;
        left = Math.max(0, left - pad);
        top = Math.max(0, top - pad);
        right = Math.min(w - 1, right + pad);
        bottom = Math.min(h - 1, bottom + pad);

        Bitmap cropped = Bitmap.createBitmap(full, left, top,
                right - left + 1, bottom - top + 1);
        CROP.put(key, cropped);
        return cropped;
    }

    /**
     * Какая доля кадра занята самим растением по высоте (от верхушки до земли).
     * Нужна, чтобы растение росло РАВНОМЕРНО: кадры нарисованы с разной высотой,
     * и без этой поправки поздние стадии выглядят ниже предыдущих.
     */
    public static float contentRatio(Context ctx, int species, int stage) {
        int key = species * 100 + Math.max(0, Math.min(frames(species), stage));
        Float cached = RATIO.get(key);
        if (cached != null) return cached;
        Bitmap b = art(ctx, species, stage);
        if (b == null) return 1f;
        int w = b.getWidth(), h = b.getHeight();
        int[] row = new int[w];
        int top = 0;
        for (int y = 0; y < h; y++) {
            b.getPixels(row, 0, w, 0, y, w, 1);
            boolean found = false;
            for (int x = 0; x < w; x++) {
                if ((row[x] >>> 24) > 20) { found = true; break; }
            }
            if (found) { top = y; break; }
        }
        float ratio = (h - top) / (float) h;
        if (ratio <= 0.05f) ratio = 1f;
        RATIO.put(key, ratio);
        return ratio;
    }
    /** Рисует стадию в прямоугольник: растение стоит на его нижней линии. */
    public static void draw(Canvas c, Context ctx, int species, int stage, RectF dst) {
        draw(c, ctx, species, stage, dst, 255);
    }

    /** То же, но с прозрачностью: нужно для анимации перекопки и увядания. */
    public static void draw(Canvas c, Context ctx, int species, int stage, RectF dst, int alpha) {
        Bitmap b = art(ctx, species, stage);
        if (b == null || dst.width() <= 1 || dst.height() <= 1) return;
        Paint p = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.FILTER_BITMAP_FLAG);
        p.setAlpha(Math.max(0, Math.min(255, alpha)));
        c.drawBitmap(b, null, dst, p);
    }

    /** Пропорции кадра: нужны, чтобы вписать растение в окно без искажений. */
    public static float aspect() { return 512f / 640f; }
}
