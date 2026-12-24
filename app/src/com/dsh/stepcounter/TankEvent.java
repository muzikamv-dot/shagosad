package com.dsh.stepcounter;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.Context;
import android.content.DialogInterface;
import android.content.Intent;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.view.ViewGroup;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.Toast;

import java.util.Calendar;

/**
 * Праздничный ивент «Танки» к 23 февраля 2027.
 *
 * Афиша на вкладке «События» — за два дня до старта, с 21 февраля 2027;
 * игра — с 23 по 28 февраля 2027.
 * Приз за все 10 уровней — открытка к 23 февраля (tank_postcard) и семечко
 * редкого цветка «Февральская роза» (вид −6).
 */
public final class TankEvent {

    public static final String ID = "tanki2027";
    public static final String NAME = "Танки";
    public static final String WHEN = "23–28 февраля";
    /** Сколько уровней в игре. */
    public static final int LEVELS = 10;

    /** Тестовый режим: 0 — по датам, 1 — идёт, 2 — закончился, 3 — афиша. */
    public static final String PREF_MODE = "tank_mode";
    public static final String PREF_FORCE_PROMO = "tankForcePromo";

    private TankEvent() { }

    private static long at(int month, int day, int hour, int minute, int second, int millis) {
        Calendar c = Calendar.getInstance();
        c.set(Calendar.YEAR, 2027);
        c.set(Calendar.MONTH, month);
        c.set(Calendar.DAY_OF_MONTH, day);
        c.set(Calendar.HOUR_OF_DAY, hour);
        c.set(Calendar.MINUTE, minute);
        c.set(Calendar.SECOND, second);
        c.set(Calendar.MILLISECOND, millis);
        return c.getTimeInMillis();
    }

    /** Афиша: за два дня до старта, с 21 февраля 2027, 00:00:00.000. */
    public static long promoStart() { return at(Calendar.FEBRUARY, 21, 0, 0, 0, 0); }

    /** Старт игры: 23 февраля 2027, 00:00:00.000. */
    public static long start() { return at(Calendar.FEBRUARY, 23, 0, 0, 0, 0); }

    /** Конец: 28 февраля 2027, 23:59:59.999. */
    public static long end() { return at(Calendar.FEBRUARY, 28, 23, 59, 59, 999); }

    public static int mode(Context ctx) {
        return Steps.prefs(ctx).getInt(PREF_MODE, 0);
    }

    /** Ивент идёт прямо сейчас. */
    public static boolean active(Context ctx) {
        int m = mode(ctx);
        if (m == 1) return true;
        if (m == 2 || m == 3) return false;
        long now = System.currentTimeMillis();
        return now >= start() && now <= end();
    }

    /** Пора показывать афишу: с 21 февраля до старта игры, ровно два дня. */
    public static boolean promoActive(Context ctx) {
        int m = mode(ctx);
        if (m == 3) return true;
        if (m == 1 || m == 2) return false;
        if (Steps.prefs(ctx).getBoolean(PREF_FORCE_PROMO, false)) return true;
        long now = System.currentTimeMillis();
        return now >= promoStart() && now < start();
    }

    /** Ивент уже закончился. */
    public static boolean finished(Context ctx) {
        int m = mode(ctx);
        if (m == 2) return true;
        if (m == 1 || m == 3) return false;
        return System.currentTimeMillis() > end();
    }

    /** Сколько дней осталось до старта игры (0 — уже стартовала). */
    public static long daysToStart() {
        long ms = start() - System.currentTimeMillis();
        if (ms <= 0) return 0;
        return (ms + 86399999L) / 86400000L;
    }

    /** Склонённый остаток: «26 дней», «1 день», «2 дня». */
    public static String promoCaption() {
        long d = daysToStart();
        if (d <= 0) return "уже идёт";
        long last = d % 10;
        long last2 = d % 100;
        String word;
        if (last2 >= 11 && last2 <= 14) word = "дней";
        else if (last == 1) word = "день";
        else if (last >= 2 && last <= 4) word = "дня";
        else word = "дней";
        return d + " " + word;
    }

    /** Склонение слова «победа»: «1 победа», «2 победы», «9 побед». */
    public static String winsWord(int n) {
        int last = Math.abs(n) % 10;
        int last2 = Math.abs(n) % 100;
        if (last2 >= 11 && last2 <= 14) return "побед";
        if (last == 1) return "победа";
        if (last >= 2 && last <= 4) return "победы";
        return "побед";
    }

    /** Открытка к 23 февраля (готовая картинка tank_postcard). */
    public static Bitmap postcard(Context ctx) {
        if (ctx == null) return null;
        int id = ctx.getResources().getIdentifier(
                "tank_postcard", "drawable", ctx.getPackageName());
        if (id == 0) return null;
        try {
            return BitmapFactory.decodeResource(ctx.getResources(), id);
        } catch (Exception e) {
            return null;
        }
    }

    /** Открыть окно идущего ивента «Танки» (вкладка «События»). */
    public static void openEventWindow(Context ctx) {
        if (ctx == null) return;
        Intent i = new Intent(ctx, MainActivity.class);
        i.addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP | Intent.FLAG_ACTIVITY_SINGLE_TOP);
        i.putExtra(MainActivity.EXTRA_OPEN_TANK_EVENT, true);
        ctx.startActivity(i);
    }

    /** Показать открытку к 23 февраля с сохранением в галерею телефона. */
    public static void showPostcardDialog(final Context ctx) {
        showPostcardDialog(ctx, null);
    }

    /** То же, но после закрытия диалога вызывается after (например, возврат к ивенту). */
    public static void showPostcardDialog(final Context ctx, final Runnable after) {
        if (!(ctx instanceof Activity)) return;
        final Bitmap bmp = postcard(ctx);
        if (bmp == null) {
            Toast.makeText(ctx, "Открытка не найдена", Toast.LENGTH_SHORT).show();
            if (after != null) after.run();
            return;
        }
        LinearLayout box = new LinearLayout(ctx);
        box.setOrientation(LinearLayout.VERTICAL);
        ImageView iv = new ImageView(ctx);
        iv.setImageBitmap(bmp);
        iv.setScaleType(ImageView.ScaleType.FIT_CENTER);
        iv.setContentDescription("Открытка к 23 февраля");
        int h = (int) (ctx.getResources().getDisplayMetrics().heightPixels * 0.55f);
        box.addView(iv, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, h));
        Ui.dialog(ctx)
                .setTitle("Открытка к 23 февраля")
                .setView(box)
                .setPositiveButton("В галерею", new DialogInterface.OnClickListener() {
                    @Override public void onClick(DialogInterface d, int w) {
                        Postcard.saveToGalleryWithToast((Activity) ctx, bmp, "ШагоСад-23февраля");
                    }
                })
                .setNegativeButton("Закрыть", null)
                .setOnDismissListener(new DialogInterface.OnDismissListener() {
                    @Override public void onDismiss(DialogInterface d) {
                        if (after != null) after.run();
                    }
                })
                .show();
    }
}
