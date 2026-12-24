package com.dsh.stepcounter;

import android.app.Activity;
import android.content.ContentValues;
import android.content.Context;
import android.content.Intent;
import android.net.Uri;
import android.os.Build;
import android.provider.DocumentsContract;
import android.provider.MediaStore;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Canvas;
import android.graphics.Matrix;
import android.graphics.Color;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RadialGradient;
import android.graphics.RectF;
import android.graphics.Shader;
import android.graphics.Typeface;
import android.media.MediaScannerConnection;
import android.os.Environment;
import android.widget.Toast;

import java.io.File;
import java.io.FileOutputStream;
import java.io.OutputStream;
import java.util.ArrayList;
import java.util.List;

/** Коллекционная открытка: рисуем и сохраняем в галерею. */
public final class Postcard {

    private static final int W = 1080, H = 1350;
    /** Карточка рисуется в 2× и сохраняется 2160×2700: текст и лепестки остаются резкими. */
    private static final int SCALE = 2;

    private Postcard() { }

    /** Обрезает прозрачные поля вокруг цветка. */
    private static Bitmap cropped(Bitmap full) {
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
        return Bitmap.createBitmap(full, left, top, right - left + 1, bottom - top + 1);
    }

    /**
     * Один размер цветка для всех открыток: редкие, ивентовые и обычные.
     *
     * Карточки одинаковые, поэтому цветок везде занимает одну и ту же высоту (700)
     * и ограничен по ширине — тогда он отчётливо виден и не теснится.
     */
    private static void drawFlower(Canvas c, Bitmap full, Paint p) {
        Bitmap flower = cropped(full);
        if (flower == null) return;
        float fh = 700f;
        float fw = fh * flower.getWidth() / flower.getHeight();
        if (fw > 640f) {
            fw = 640f;
            fh = fw * flower.getHeight() / flower.getWidth();
        }
        float lx = W / 2f - fw / 2f;
        c.drawBitmap(flower, null, new RectF(lx, 900f - fh, lx + fw, 900f), p);
    }

    public static Bitmap render(Context ctx, GameState.Card card) {
        // праздничная открытка идёт по тому же шаблону, что коллекционные
        boolean ev = card != null && card.species == -1;
        boolean magic = card != null && Rare.isRare(card.species);
        // рождественская звезда — редкий цветок, но не из магазина: семечко дают подарком
        boolean gift = card != null && card.species == Rare.STAR;
        Bitmap out = Bitmap.createBitmap(W * SCALE, H * SCALE, Bitmap.Config.ARGB_8888);
        Canvas c = new Canvas(out);
        c.scale(SCALE, SCALE);
        Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);

        float hue = magic ? 42f : KawaiiPlant.hueFor(card.species);
        int gold = Color.HSVToColor(new float[]{45f, 0.55f, 1f});

        int top = Color.HSVToColor(new float[]{hue, 0.42f, 0.26f});
        int bottom = Color.HSVToColor(new float[]{hue, 0.55f, 0.07f});

        p.setShader(new LinearGradient(0, 0, W * 0.4f, H, top, bottom, Shader.TileMode.CLAMP));
        c.drawRect(0, 0, W, H, p);
        p.setShader(null);

        // бумажная фактура: редкие светлые крупинки, почти невидимые по отдельности
        java.util.Random paper = new java.util.Random(card.species * 31L + card.seed);
        for (int i = 0; i < 2600; i++) {
            float x = paper.nextFloat() * W, y = paper.nextFloat() * H;
            float r = 0.6f + paper.nextFloat() * 1.6f;
            p.setColor(0x0EFFFFFF);
            c.drawCircle(x, y, r, p);
        }

        // свет за цветком
        p.setShader(new RadialGradient(W / 2f, 560, 470,
                Color.HSVToColor(new float[]{hue, 0.28f, 0.85f}), Color.TRANSPARENT,
                Shader.TileMode.CLAMP));
        p.setAlpha(90);
        c.drawCircle(W / 2f, 560, 470, p);
        p.setAlpha(255);
        p.setShader(null);

        // рамка двойная
        Paint frame = new Paint(Paint.ANTI_ALIAS_FLAG);
        frame.setStyle(Paint.Style.STROKE);
        frame.setStrokeWidth(2.5f);
        frame.setColor(Color.HSVToColor(new float[]{hue, 0.22f, 0.92f}));
        c.drawRoundRect(new RectF(40, 40, W - 40, H - 40), 30, 30, frame);
        frame.setStrokeWidth(1f);
        frame.setColor(Color.HSVToColor(new float[]{hue, 0.2f, 0.8f}));
        c.drawRoundRect(new RectF(54, 54, W - 54, H - 54), 24, 24, frame);

        // внутренняя тень по краю рамки: даёт «утопленность» карточки
        Paint inner = new Paint(Paint.ANTI_ALIAS_FLAG);
        inner.setStyle(Paint.Style.STROKE);
        inner.setStrokeWidth(16f);
        inner.setColor(0x55000000);
        inner.setMaskFilter(new android.graphics.BlurMaskFilter(12f,
                android.graphics.BlurMaskFilter.Blur.NORMAL));
        c.drawRoundRect(new RectF(58, 58, W - 58, H - 58), 24, 24, inner);

        // уголки
        Paint tick = new Paint(Paint.ANTI_ALIAS_FLAG);
        tick.setStrokeWidth(4f);
        tick.setColor(Color.HSVToColor(new float[]{hue, 0.3f, 0.95f}));
        float m = 74, len = 34;
        float[][] corners = {{m, m, 1, 1}, {W - m, m, -1, 1}, {m, H - m, 1, -1}, {W - m, H - m, -1, -1}};
        for (float[] co : corners) {
            c.drawLine(co[0], co[1], co[0] + len * co[2], co[1], tick);
            c.drawLine(co[0], co[1], co[0], co[1] + len * co[3], tick);
        }

        // шапка
        Paint t = new Paint(Paint.ANTI_ALIAS_FLAG);
        t.setColor(Color.HSVToColor(new float[]{hue, 0.16f, 0.95f}));
        t.setTextSize(26);
        t.setLetterSpacing(0.35f);
        t.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
        t.setTextAlign(Paint.Align.LEFT);
        c.drawText(ev ? "ПРАЗДНИЧНАЯ КОЛЛЕКЦИЯ" : magic ? "НЕОБЫЧНЫЙ ЦВЕТОК" : "ГЕРБАРИЙ", 96, 108, t);

        // номер — золотом, как на коллекционной карточке
        t.setTextAlign(Paint.Align.RIGHT);
        t.setTextSize(26);
        t.setLetterSpacing(0.18f);
        t.setColor(gold);
        c.drawText(ev ? Event.WHEN.toUpperCase()
                : gift ? "ПОДАРОК ПОД ЁЛКОЙ"
                : magic ? "ИЗ МАГАЗИНА" : "№ " + card.seed, W - 96, 108, t);

        Paint line = new Paint(Paint.ANTI_ALIAS_FLAG);
        line.setStrokeWidth(1f);
        line.setColor(Color.HSVToColor(new float[]{hue, 0.18f, 0.7f}));
        c.drawLine(96, 128, W - 96, 128, line);

        // золотая линия под шапкой
        Paint goldLine = new Paint(Paint.ANTI_ALIAS_FLAG);
        goldLine.setStrokeWidth(2f);
        goldLine.setColor((gold & 0x00FFFFFF) | 0x66000000);
        c.drawLine(W - 96 - 88, 120, W - 96, 120, goldLine);

        // цветок — та же параметрическая модель, что и в саду,
        // иначе сад и гербарий показывали бы разные растения
        if (ev) {
            // лента-триколор над цветком
            try {
                Bitmap ribbon = BitmapFactory.decodeResource(ctx.getResources(), R.drawable.event_ribbon);
                if (ribbon != null) {
                    // лента стоит над цветком: сам цветок не уменьшаем, поднимаем ленту
                    // и чуть ужимаем её, чтобы верхние лепестки были видны целиком
                    float rw = 520f;
                    float rh = rw * ribbon.getHeight() / ribbon.getWidth();
                    float lx = W / 2f - rw / 2f;
                    float ry = 132f;
                    c.drawBitmap(ribbon, null, new RectF(lx, ry, lx + rw, ry + rh), p);
                }
            } catch (Exception ignored) { }
            // сам праздничный цветок
            try {
                Bitmap flower = BitmapFactory.decodeResource(ctx.getResources(), R.drawable.event_stage_20);
                drawFlower(c, flower, p);
            } catch (Exception ignored) { }
        } else if (magic) {
            // редкий цветок: берём кадр, обрезанный по самому цветку, и растягиваем
            // на всю высоту карточки — иначе он тонет в прозрачных полях
            Bitmap flower = Rare.art(ctx, card.species, Rare.frames(card.species));
            drawFlower(c, flower, p);
        } else {
            KawaiiPlant.draw(c, card.species, 10, W / 2f, 900, 700, 0f, 0.35f);
        }

        // орнамент
        float oy = 940;
        line.setStrokeWidth(1.2f);
        line.setColor(Color.HSVToColor(new float[]{hue, 0.22f, 0.85f}));
        c.drawLine(W / 2f - 190, oy, W / 2f - 26, oy, line);
        c.drawLine(W / 2f + 26, oy, W / 2f + 190, oy, line);
        Path diamond = new Path();
        diamond.moveTo(W / 2f, oy - 9);
        diamond.lineTo(W / 2f + 9, oy);
        diamond.lineTo(W / 2f, oy + 9);
        diamond.lineTo(W / 2f - 9, oy);
        diamond.close();
        Paint fill = new Paint(Paint.ANTI_ALIAS_FLAG);
        fill.setColor(Color.HSVToColor(new float[]{hue, 0.3f, 0.95f}));
        c.drawPath(diamond, fill);

        // имя: подбираем кегль так, чтобы влезло в рамку
        t.setTypeface(Typeface.create("serif", Typeface.NORMAL));
        t.setTextAlign(Paint.Align.CENTER);
        t.setLetterSpacing(0f);
        t.setColor(Color.parseColor("#FBF6E8"));

        float nameSize = 52;
        t.setTextSize(nameSize);
        while (t.measureText(card.name) > 840 && nameSize > 30) {
            nameSize -= 2;
            t.setTextSize(nameSize);
        }
        List<String> nameLines = wrap(card.name, 840, nameSize, "serif", 0f);

        float y = 1016;
        for (String ln : nameLines) {
            c.drawText(ln, W / 2f, y, t);
            y += nameSize + 12;
        }

        // дата
        t.setTypeface(Typeface.create("sans-serif", Typeface.NORMAL));
        t.setTextSize(24);
        t.setLetterSpacing(0.2f);
        t.setColor(Color.HSVToColor(new float[]{hue, 0.14f, 0.88f}));
        c.drawText(humanDate(card.date).toUpperCase(), W / 2f, y + 16, t);

        // пожелание
        t.setLetterSpacing(0f);
        t.setTypeface(Typeface.create("serif", Typeface.NORMAL));
        t.setTextSize(31);
        t.setColor(Color.parseColor("#DCE8E1"));
        float wy = y + 86;
        for (String ln : wrap(card.wish, 800, 31, "serif", 0f)) {
            c.drawText(ln, W / 2f, wy, t);
            wy += 42;
        }

        // подпись
        t.setTypeface(Typeface.create("sans-serif", Typeface.NORMAL));
        t.setTextSize(20);
        t.setLetterSpacing(0.15f);
        t.setColor(Color.HSVToColor(new float[]{hue, 0.12f, 0.68f}));
        c.drawText(ev ? "ШАГОСАД · ПРАЗДНИЧНЫЙ ИВЕНТ"
                        : magic ? "ШАГОСАД · ВОЛШЕБНЫЙ ЦВЕТОК"
                        : "ШАГОСАД · " + card.seed + " ЦВЕТОК",
                W / 2f, H - 88, t);

        return out;
    }

    private static List<String> wrap(String text, float maxWidth, float size, String family,
                                     float spacing) {
        List<String> out = new ArrayList<>();
        Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
        p.setTextSize(size);
        p.setLetterSpacing(spacing);
        p.setTypeface(Typeface.create(family, Typeface.NORMAL));
        String[] words = text.split(" ");
        StringBuilder line = new StringBuilder();
        for (String w : words) {
            String test = line.length() == 0 ? w : line + " " + w;
            if (p.measureText(test) > maxWidth && line.length() > 0) {
                out.add(line.toString());
                line = new StringBuilder(w);
            } else {
                line = new StringBuilder(test);
            }
        }
        if (line.length() > 0) out.add(line.toString());
        return out;
    }

    private static String humanDate(String iso) {
        try {
            String[] p = iso.split("-");
            String[] m = {"января", "февраля", "марта", "апреля", "мая", "июня",
                    "июля", "августа", "сентября", "октября", "ноября", "декабря"};
            return Integer.parseInt(p[2]) + " " + m[Integer.parseInt(p[1]) - 1] + " " + p[0];
        } catch (Exception e) {
            return iso;
        }
    }

    public static Bitmap flowerTinted(Context ctx, int species, int seed) {
        // миниатюра гербария — тем же рендером, что и в саду
        int s = 256;
        Bitmap b = Bitmap.createBitmap(s, s, Bitmap.Config.ARGB_8888);
        Canvas c = new Canvas(b);
        KawaiiPlant.draw(c, species, 10, s / 2f, s * 0.94f, s * 0.86f, 0f, 0f);
        return b;
    }

    private static String safeName(String name) {
        String safe = name == null ? "" : name.replaceAll("[^\\p{L}\\p{Nd} _-]", "").trim();
        if (safe.length() > 60) safe = safe.substring(0, 60);
        if (safe.isEmpty()) safe = "Цветок";
        return safe;
    }

    /** Код запроса системного выбора места сохранения открытки. */
    public static final int REQ_SAVE_AS = 4601;

    /** Сохранить открытку сразу в галерею (Pictures/Сад), как открытки с цветами. */
    public static boolean saveToGalleryWithToast(Context ctx, Bitmap bmp, String name) {
        if (ctx == null || bmp == null) return false;
        boolean ok = saveToGallery(ctx, bmp, name);
        Toast.makeText(ctx, ok ? ("Сохранено: Pictures/Сад/" + safeName(name) + ".png")
                : "Не удалось сохранить", Toast.LENGTH_LONG).show();
        return ok;
    }

    /** Раньше здесь принимался результат системного «Сохранить как»; теперь сохранение прямое. */
    public static boolean onSaveResult(Activity a, int req, int res, Intent data) {
        return false;
    }

    public static File save(Context ctx, Bitmap bmp, String name) {
        String safe = safeName(name);

        // Android 10+: через MediaStore — без разрешений и сразу в галерее
        if (Build.VERSION.SDK_INT >= 29) {
            try {
                ContentValues v = new ContentValues();
                v.put(MediaStore.Images.Media.DISPLAY_NAME, safe + ".png");
                v.put(MediaStore.Images.Media.MIME_TYPE, "image/png");
                v.put(MediaStore.Images.Media.RELATIVE_PATH,
                        Environment.DIRECTORY_PICTURES + "/Сад");
                v.put(MediaStore.Images.Media.IS_PENDING, 1);

                Uri uri = ctx.getContentResolver().insert(
                        MediaStore.Images.Media.EXTERNAL_CONTENT_URI, v);
                if (uri == null) return null;

                OutputStream os = ctx.getContentResolver().openOutputStream(uri);
                bmp.compress(Bitmap.CompressFormat.PNG, 96, os);
                if (os != null) os.close();

                ContentValues done = new ContentValues();
                done.put(MediaStore.Images.Media.IS_PENDING, 0);
                ctx.getContentResolver().update(uri, done, null, null);

                return new File(uri.toString());
            } catch (Exception e) {
                return null;
            }
        }

        // Android 8–9: обычный файл + сканер
        File dir = new File(Environment.getExternalStoragePublicDirectory(
                Environment.DIRECTORY_PICTURES), "Сад");
        if (!dir.exists()) dir.mkdirs();

        File f = new File(dir, safe + ".png");
        int n = 1;
        while (f.exists()) {
            f = new File(dir, safe + " (" + (++n) + ").png");
        }
        try {
            FileOutputStream out = new FileOutputStream(f);
            bmp.compress(Bitmap.CompressFormat.PNG, 96, out);
            out.close();
            MediaScannerConnection.scanFile(ctx, new String[]{f.getAbsolutePath()},
                    new String[]{"image/png"}, null);
            return f;
        } catch (Exception e) {
            return null;
        }
    }

    /** Сохранить готовую открытку в галерею телефона. true — получилось. */
    public static boolean saveToGallery(Context ctx, Bitmap bmp, String name) {
        if (bmp == null) return false;
        return save(ctx, bmp, name) != null;

    }

    // ================= новогодняя открытка «Ёлка-2026» =================

    /** Рисует поздравительную открытку: ёлка игрока, «С Новым годом» и пожелание. */
    public static Bitmap renderTree(Context ctx, String placed, int opened) {
        final int W = 1080, H = 1920;
        Bitmap out = Bitmap.createBitmap(W, H, Bitmap.Config.ARGB_8888);
        Canvas c = new Canvas(out);
        Paint p = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.FILTER_BITMAP_FLAG);

        Bitmap bg = load(ctx, "ny_bg");
        Bitmap drift = load(ctx, "ny_drift");
        Bitmap tree = load(ctx, "ny_tree");
        Bitmap garland = load(ctx, "ny_garland");

        if (bg != null) {
            float k = Math.max(W / (float) bg.getWidth(), H / (float) bg.getHeight());
            float dw = bg.getWidth() * k, dh = bg.getHeight() * k;
            c.drawBitmap(bg, null, new RectF((W - dw) / 2f, (H - dh) / 2f,
                    (W + dw) / 2f, (H + dh) / 2f), p);
        } else {
            c.drawColor(0xFF0B1020);
        }

        Paint top = new Paint();
        top.setShader(new LinearGradient(0, 0, 0, H * 0.25f,
                new int[]{0xB3080D1C, 0x00080D1C}, new float[]{0f, 1f}, Shader.TileMode.CLAMP));
        c.drawRect(0, 0, W, H * 0.25f, top);

        // сугроб прижат к самому низу
        RectF dr = null;
        if (drift != null) {
            float dw = W * 1.02f;
            float dh = dw * drift.getHeight() / (float) drift.getWidth();
            float bottom = H - H * 0.004f;
            dr = new RectF((W - dw) / 2f, bottom - dh, (W + dw) / 2f, bottom);
        }

        // ёлка высокая, ствол уходит в сугроб
        RectF tr = null;
        if (tree != null) {
            float th = H * 0.70f;
            float tw = th * tree.getWidth() / (float) tree.getHeight();
            float bottom = (dr != null ? dr.bottom - dr.height() * 0.45f : H - H * 0.08f);
            float treeTop = bottom - th;
            tr = new RectF((W - tw) / 2f, treeTop, (W + tw) / 2f, bottom);
        }

        if (dr != null) c.drawBitmap(drift, null, dr, p);

        if (tr != null) {
            Paint shadow = new Paint(Paint.ANTI_ALIAS_FLAG);
            shadow.setColor(0x66000000);
            float sw = tr.width() * 0.24f, sh = H * 0.008f;
            c.drawOval(new RectF(tr.centerX() - sw, tr.bottom - sh / 2f,
                    tr.centerX() + sw, tr.bottom + sh / 2f), shadow);
            c.drawBitmap(tree, null, tr, p);
        }

        if (garland != null && tr != null) {
            float[] fracs = {0.33f, 0.55f, 0.75f};
            float[] wfr = {0.52f, 0.70f, 0.88f};
            for (int i = 0; i < fracs.length; i++) {
                float y = tr.top + tr.height() * fracs[i];
                float segW = tr.width() * wfr[i];
                float segH = garland.getHeight() * segW / (float) garland.getWidth();
                Matrix m = new Matrix();
                m.postRotate(i % 2 == 0 ? -3.5f : 3.5f, tr.centerX(), y);
                c.save();
                c.concat(m);
                c.drawBitmap(garland, null, new RectF(tr.centerX() - segW / 2f, y - segH / 2f,
                        tr.centerX() + segW / 2f, y + segH / 2f), p);
                c.restore();
            }
        }

        // украшения — ровно там же, где на экране ёлки: переносим их положение
        // через ту же самую геометрию сцены, а не «на глазок»
        if (placed != null && tr != null) {
            drawOrnaments(c, p, ctx, placed, tr, tree, drift);
        }

        // ---- заголовок ----
        int nyYear = NewYear.seasonYear() + 1;
        Paint big = new Paint(Paint.ANTI_ALIAS_FLAG);
        big.setColor(0xFFFFFFFF);
        big.setTextAlign(Paint.Align.CENTER);
        big.setTypeface(Typeface.create("sans-serif-black", Typeface.NORMAL));
        big.setShadowLayer(18f, 0f, 6f, 0xCC000000);
        big.setTextSize(74);
        c.drawText("С НОВЫМ", W / 2f, 128f, big);

        Paint year = new Paint(Paint.ANTI_ALIAS_FLAG);
        year.setColor(0xFFFFD772);
        year.setTextAlign(Paint.Align.CENTER);
        year.setTypeface(Typeface.create("sans-serif-black", Typeface.NORMAL));
        year.setShadowLayer(20f, 0f, 6f, 0xCC000000);
        year.setTextSize(100);
        c.drawText(String.valueOf(nyYear), W / 2f, 228f, year);

        Paint yearTail = new Paint(Paint.ANTI_ALIAS_FLAG);
        yearTail.setColor(0xFFFFFFFF);
        yearTail.setTextAlign(Paint.Align.CENTER);
        yearTail.setTypeface(Typeface.create("sans-serif-black", Typeface.NORMAL));
        yearTail.setLetterSpacing(0.10f);
        yearTail.setShadowLayer(18f, 0f, 5f, 0xCC000000);
        yearTail.setTextSize(56);
        c.drawText("ГОДОМ!", W / 2f, 292f, yearTail);

        // ---- поздравление: лёгкая плашка, сквозь неё видно сугроб и ствол ----
        float plateTop = H - 250f;
        float plateBottom = H - 34f;
        Paint plate = new Paint(Paint.ANTI_ALIAS_FLAG);
        plate.setColor(0x5A0A1424);
        RectF plateR = new RectF(W * 0.05f, plateTop, W * 0.95f, plateBottom);
        c.drawRoundRect(plateR, 38f, 38f, plate);
        Paint plateStroke = new Paint(Paint.ANTI_ALIAS_FLAG);
        plateStroke.setStyle(Paint.Style.STROKE);
        plateStroke.setStrokeWidth(3f);
        plateStroke.setColor(0x88FFD772);
        c.drawRoundRect(plateR, 38f, 38f, plateStroke);

        Paint wish = new Paint(Paint.ANTI_ALIAS_FLAG);
        wish.setColor(0xFFFFFFFF);
        wish.setTextAlign(Paint.Align.CENTER);
        wish.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
        wish.setShadowLayer(14f, 0f, 3f, 0xFF000000);
        wish.setTextSize(40);
        float baseY = plateTop + 72f;
        c.drawText("Пусть год принесёт больше прогулок,", W / 2f, baseY, wish);
        c.drawText("тёплых дней и цветущих садов.", W / 2f, baseY + 52f, wish);

        Paint wish2 = new Paint(Paint.ANTI_ALIAS_FLAG);
        wish2.setColor(0xFFFFD772);
        wish2.setTextAlign(Paint.Align.CENTER);
        wish2.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
        wish2.setShadowLayer(14f, 0f, 3f, 0xFF000000);
        wish2.setTextSize(38);
        c.drawText("Спасибо, что гуляли вместе с нами!", W / 2f, baseY + 112f, wish2);

        return out;
    }

    /**
     * Рамка ёлки на игровом экране — повторяет SceneView.treeRect(): сугроб шириной
     * 1.12 экрана у самого низа, ёлка 0.62 высоты экрана, её низ — на 0.55 высоты
     * сугроба. Без этого открытка и миниатюра «додумывают» геометрию и игрушки
     * оказываются не там, где их повесили.
     */
    private static RectF sceneTree(Context ctx, Bitmap tree, Bitmap drift) {
        float wS = ctx.getResources().getDisplayMetrics().widthPixels;
        float hS = ctx.getResources().getDisplayMetrics().heightPixels;
        float dw = wS * 1.12f;
        float dh = drift == null ? hS * 0.14f : dw * drift.getHeight() / (float) drift.getWidth();
        float driftBottom = hS - hS * 0.005f;
        float th = hS * 0.62f;
        float tw = tree == null ? wS * 0.6f : th * tree.getWidth() / (float) tree.getHeight();
        float bottom = driftBottom - dh * 0.55f;
        return new RectF((wS - tw) / 2f, bottom - th, (wS + tw) / 2f, bottom);
    }

    /**
     * Игрушки на любой перерисовке ёлки (открытка, миниатюра): каждая переезжает
     * вместе с ёлкой — её место считается в долях рамки ёлки на экране, а размер
     * остаётся той же долей ширины ёлки, что и на экране (SceneView.ornSizeFor).
     */
    private static void drawOrnaments(Canvas c, Paint p, Context ctx, String placed,
                                      RectF tr, Bitmap tree, Bitmap drift) {
        if (placed == null || tr == null || tr.width() <= 0f) return;
        float wS = ctx.getResources().getDisplayMetrics().widthPixels;
        float hS = ctx.getResources().getDisplayMetrics().heightPixels;
        RectF scene = sceneTree(ctx, tree, drift);
        float sw = Math.max(1f, scene.width());
        float sh = Math.max(1f, scene.height());
        // на экране игрушка — 0.115 ширины экрана; в долях ширины ёлки это:
        float rel = (wS * 0.115f) / sw;

        for (String part : placed.split(";")) {
            if (part.trim().isEmpty()) continue;
            String[] kv = part.split(":");
            if (kv.length != 2) continue;
            String[] xy = kv[1].split(",");
            if (xy.length != 2) continue;
            int id;
            float nx, ny;
            try {
                id = Integer.parseInt(kv[0]);
                nx = Float.parseFloat(xy[0]);
                ny = Float.parseFloat(xy[1]);
            } catch (NumberFormatException e) {
                continue;
            }
            Bitmap b = load(ctx, String.format("ny_orn_%02d", id + 1));
            if (b == null) continue;
            boolean topper = id == NewYear.TOP_ORNAMENT;
            float size = tr.width() * rel * (topper ? 1.85f : 1f);
            float k = size / Math.max(b.getWidth(), b.getHeight());
            float bw = b.getWidth() * k;
            float bh = b.getHeight() * k;

            // где игрушка стоит внутри ёлки на экране (0 — верх, 1 — низ)
            float relX = (nx * wS - scene.left) / sw;
            float relY = (ny * hS - scene.top) / sh;
            float cx0 = tr.left + relX * tr.width();
            float cy0 = tr.top + relY * tr.height();
            c.drawBitmap(b, null, new RectF(cx0 - bw / 2f, cy0 - bh / 2f,
                    cx0 + bw / 2f, cy0 + bh / 2f), p);
        }
    }

    /**
     * Открытка «Итоги года»: зимняя сцена, заголовок открыточным шрифтом и три
     * числа — шаги за год, километры и лучший день. 1080×1920, как большая открытка.
     */
    public static Bitmap renderSummary(Context ctx, NewYear.Summary s) {
        int W = 1080, H = 1920;
        Bitmap out = Bitmap.createBitmap(W, H, Bitmap.Config.ARGB_8888);
        Canvas c = new Canvas(out);
        Paint p = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.FILTER_BITMAP_FLAG);

        Bitmap bg = load(ctx, "ny_bg");
        if (bg != null) {
            float k = Math.max(W / (float) bg.getWidth(), H / (float) bg.getHeight());
            float dw = bg.getWidth() * k, dh = bg.getHeight() * k;
            c.drawBitmap(bg, null, new RectF((W - dw) / 2f, (H - dh) / 2f,
                    (W + dw) / 2f, (H + dh) / 2f), p);
        } else {
            c.drawColor(0xFF0B1020);
        }

        // верхнее затемнение — под заголовок, нижнее — под числа
        Paint top = new Paint();
        top.setShader(new LinearGradient(0, 0, 0, H * 0.44f,
                new int[]{0xC0080D1C, 0x00080D1C}, new float[]{0f, 1f}, Shader.TileMode.CLAMP));
        c.drawRect(0, 0, W, H * 0.44f, top);
        Paint bottom = new Paint();
        bottom.setShader(new LinearGradient(0, H * 0.62f, 0, H,
                new int[]{0x00080D1C, 0xB8080D1C}, new float[]{0f, 1f}, Shader.TileMode.CLAMP));
        c.drawRect(0, H * 0.62f, W, H, bottom);

        Typeface serif = ctx.getResources().getFont(R.font.yeseva_one);
        if (serif == null) serif = Typeface.create("serif", Typeface.NORMAL);

        Paint title = new Paint(Paint.ANTI_ALIAS_FLAG);
        title.setTypeface(serif);
        title.setColor(0xFFF7EBD2);
        title.setTextSize(176);
        title.setShadowLayer(30f, 0f, 10f, 0xB3000000);
        c.drawText("ИТОГИ", 76f, 330f, title);
        c.drawText("ГОДА", 76f, 500f, title);

        Paint sub = new Paint(Paint.ANTI_ALIAS_FLAG);
        sub.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
        sub.setColor(0xE6DCE6F5);
        sub.setTextSize(42);
        sub.setLetterSpacing(0.10f);
        sub.setShadowLayer(16f, 0f, 4f, 0x99000000);
        c.drawText("ШагоСад · " + s.year, 80f, 580f, sub);

        String[] caps = {"ШАГИ ЗА ГОД", "КИЛОМЕТРЫ", "ЛУЧШИЙ ДЕНЬ"};
        String[] bigs = {num(s.steps), kmText(s.km), num(s.best)};
        String[] subs = {
                s.activeDays > 0 ? "≈ " + num(Math.round(s.steps / (float) s.activeDays)) + " в день"
                        : "пока нет шагов",
                s.activeDays > 0 ? "≈ " + kmText(s.km / s.activeDays) + " км в день"
                        : "≈ 0 км в день",
                s.bestDay.isEmpty() ? "—" : NewYear.dayLabelShort(s.bestDay)
        };

        float pad = 54f, gap = 26f;
        float tw = (W - pad * 2 - gap * 2) / 3f;
        float th = 320f;
        float ty = H - 70f - th;

        for (int i = 0; i < 3; i++) {
            float left = pad + i * (tw + gap);
            RectF r = new RectF(left, ty, left + tw, ty + th);

            Paint fill = new Paint(Paint.ANTI_ALIAS_FLAG);
            fill.setShader(new LinearGradient(0, ty, 0, ty + th,
                    new int[]{0xE61C2A46, 0xE60C1424}, null, Shader.TileMode.CLAMP));
            c.drawRoundRect(r, 46f, 46f, fill);

            Paint stroke = new Paint(Paint.ANTI_ALIAS_FLAG);
            stroke.setStyle(Paint.Style.STROKE);
            stroke.setStrokeWidth(3f);
            stroke.setColor(0x88E8C27A);
            c.drawRoundRect(r, 46f, 46f, stroke);

            Paint shine = new Paint(Paint.ANTI_ALIAS_FLAG);
            shine.setShader(new LinearGradient(left + tw * 0.20f, 0, left + tw * 0.80f, 0,
                    new int[]{0x00FFD772, 0xCCFFD772, 0x00FFD772},
                    new float[]{0f, 0.5f, 1f}, Shader.TileMode.CLAMP));
            c.drawRoundRect(new RectF(left + tw * 0.20f, ty + 12f, left + tw * 0.80f, ty + 18f),
                    3f, 3f, shine);

            Paint capPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
            capPaint.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
            capPaint.setColor(0xCCDCE6F5);
            capPaint.setTextAlign(Paint.Align.CENTER);
            capPaint.setTextSize(26);
            capPaint.setLetterSpacing(0.06f);
            c.drawText(caps[i], r.centerX(), ty + 66f, capPaint);

            Paint numPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
            numPaint.setTypeface(Typeface.create("sans-serif-medium", Typeface.BOLD));
            numPaint.setColor(0xFFF7EBD2);
            numPaint.setTextAlign(Paint.Align.CENTER);
            float size = 62f;
            numPaint.setTextSize(size);
            while (size > 28 && numPaint.measureText(bigs[i]) > tw - 36f) {
                size -= 3f;
                numPaint.setTextSize(size);
            }
            numPaint.setShadowLayer(14f, 0f, 4f, 0x99000000);
            c.drawText(bigs[i], r.centerX(), ty + 168f, numPaint);

            Paint subPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
            subPaint.setTypeface(Typeface.create("sans-serif", Typeface.NORMAL));
            subPaint.setColor(0x99DCE6F5);
            subPaint.setTextAlign(Paint.Align.CENTER);
            subPaint.setTextSize(27);
            c.drawText(subs[i], r.centerX(), ty + 232f, subPaint);
        }

        return out;
    }

    /** Число с пробелами между тысячами: 1842360 → «1 842 360». */
    private static String num(int v) {
        return String.format(java.util.Locale.US, "%,d", v).replace(',', ' ');
    }

    /** Километры с одним знаком и запятой: «1 345,2». */
    private static String kmText(double km) {
        long whole = (long) Math.floor(km);
        int frac = (int) Math.round((km - whole) * 10);
        if (frac >= 10) { whole += 1; frac = 0; }
        return num((int) whole) + "," + frac;
    }

    /** Маленькое превью наряженной ёлки для коллекции: фон, ёлка, гирлянда, игрушки, звезда. */
    public static Bitmap renderTreeThumb(Context ctx, String placed) {
        final int W = 240, H = 300;
        Bitmap out = Bitmap.createBitmap(W, H, Bitmap.Config.ARGB_8888);
        Canvas c = new Canvas(out);
        Paint p = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.FILTER_BITMAP_FLAG);

        // ночное небо
        Paint sky = new Paint();
        sky.setShader(new LinearGradient(0, 0, 0, H,
                new int[]{0xFF16264A, 0xFF0A1428}, new float[]{0f, 1f}, Shader.TileMode.CLAMP));
        c.drawRect(0, 0, W, H, sky);

        Bitmap tree = load(ctx, "ny_tree");
        Bitmap garland = load(ctx, "ny_garland");
        Bitmap drift = load(ctx, "ny_drift");

        // сугроб прижат к самому низу картинки, без зазора
        float driftH = 0f;
        if (drift != null) {
            float dw = W * 1.04f;
            driftH = dw * drift.getHeight() / (float) drift.getWidth();
            c.drawBitmap(drift, null, new RectF((W - dw) / 2f, H - driftH, (W + dw) / 2f, H), p);
        }

        RectF tr = null;
        if (tree != null) {
            // ёлка крупная, как и была, но сдвинута вниз: над верхушкой остаётся место
            // звезде (она висит чуть выше дерева), а ствол уходит в сугроб
            float th = H * 0.80f;
            float tw = th * tree.getWidth() / (float) tree.getHeight();
            float bottom = H - driftH * 0.22f;
            tr = new RectF((W - tw) / 2f, bottom - th, (W + tw) / 2f, bottom);
            c.drawBitmap(tree, null, tr, p);
        }

        // гирлянды
        if (garland != null && tr != null) {
            float[] fracs = {0.33f, 0.55f, 0.75f};
            float[] wfr = {0.52f, 0.70f, 0.88f};
            for (int i = 0; i < fracs.length; i++) {
                float y = tr.top + tr.height() * fracs[i];
                float segW = tr.width() * wfr[i];
                float segH = garland.getHeight() * segW / (float) garland.getWidth();
                Matrix m = new Matrix();
                m.postRotate(i % 2 == 0 ? -3.5f : 3.5f, tr.centerX(), y);
                c.save();
                c.concat(m);
                c.drawBitmap(garland, null, new RectF(tr.centerX() - segW / 2f, y - segH / 2f,
                        tr.centerX() + segW / 2f, y + segH / 2f), p);
                c.restore();
            }
        }

        // игрушки — в тех же местах, что на ёлке
        if (placed != null && tr != null) {
            drawOrnaments(c, p, ctx, placed, tr, tree, drift);
        }
        return out;
    }
    private static Bitmap load(Context ctx, String name) {
        int id = ctx.getResources().getIdentifier(name, "drawable", ctx.getPackageName());
        return id == 0 ? null : BitmapFactory.decodeResource(ctx.getResources(), id);
    }
}
