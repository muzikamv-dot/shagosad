package com.dsh.stepcounter;

import android.app.AlarmManager;
import android.app.PendingIntent;
import android.content.Context;
import android.content.Intent;
import android.os.Build;
import android.os.PowerManager;

import java.util.Calendar;

/**
 * Будильники приложения: граница суток, короткая ночная вахта и частый замер шагов.
 *
 * Надёжный замер полуночи состоит из трёх слоёв:
 *  1) ночная вахта — живой слушатель датчика с 23:55 до 00:10 (NightWatchService);
 *  2) основной будильник 00:00:05 через setAlarmClock — его система не откладывает
 *     ради экономии заряда, как обычные напоминания;
 *  3) страховочные замеры 00:01, 00:05 и 00:15 — на случай, если основной не дошёл.
 */
final class AlarmScheduler {

    /** Как часто забирать показания счётчика в фоне. */
    // Точные будильники в Doze разрешены примерно раз в 9–15 минут.
    // 15 минут — без постоянной foreground-службы и без уведомления.
    static final long SYNC_EVERY_MS = 15 * 60 * 1000L;

    /** Главный замер границы суток. */
    static final int MIDNIGHT_HOUR = 0;
    static final int MIDNIGHT_MINUTE = 0;
    static final int MIDNIGHT_SECOND = 5;
    /** Страховочные замеры после полуночи: час, минута, секунда. */
    static final int[][] MIDNIGHT_BACKUPS = {{0, 1, 0}, {0, 5, 0}, {0, 15, 0}};
    static final int RC_MIDNIGHT = 0;
    static final int[] RC_MIDNIGHT_BACKUPS = {11, 12, 13};
    static final int RC_NIGHT_WATCH = 14;
    /** Начало короткой ночной вахты. */
    static final int NIGHT_START_HOUR = 23;
    static final int NIGHT_START_MINUTE = 55;
    private static final int RC_SHOW_ALARM = 305;

    private AlarmScheduler() { }

    /** Можно ли ставить точный будильник: без него полночь «плывёт» на час. */
    static boolean exactAllowed(Context ctx) {
        if (Build.VERSION.SDK_INT < 31) return true;
        AlarmManager am = (AlarmManager) ctx.getSystemService(Context.ALARM_SERVICE);
        return am != null && am.canScheduleExactAlarms();
    }

    /** Приложение выведено из оптимизации батареи — иначе OEM может усыпить будильник. */
    static boolean batteryUnrestricted(Context ctx) {
        PowerManager pm = (PowerManager) ctx.getSystemService(Context.POWER_SERVICE);
        return pm != null && pm.isIgnoringBatteryOptimizations(ctx.getPackageName());
    }

    /**
     * Поставить все ночные будильники: основной и страховочные замеры полуночи,
     * а также старт короткой ночной вахты в 23:55.
     */
    static void schedule(Context ctx) {
        if (ctx == null || !ConsentActivity.agreed(ctx)) return;
        AlarmManager am = (AlarmManager) ctx.getSystemService(Context.ALARM_SERVICE);
        if (am == null) return;

        // Ночи и замеры после полуночи: каждый будильник сам переставляет себя на
        // следующую ночь, поэтому цепочка не рвётся, даже если один не дошёл.
        Intent mainIntent = new Intent(ctx, MidnightReceiver.class);
        PendingIntent mainPi = PendingIntent.getBroadcast(ctx, RC_MIDNIGHT, mainIntent,
                PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);
        long mainAt = nextAt(MIDNIGHT_HOUR, MIDNIGHT_MINUTE, MIDNIGHT_SECOND);
        boolean clocked = false;
        try {
            if (exactAllowed(ctx)) {
                // Главный будильник — как будильник-часы: Doze его не откладывает.
                Intent show = new Intent(ctx, MainActivity.class);
                show.setFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TOP);
                PendingIntent showPi = PendingIntent.getActivity(ctx, RC_SHOW_ALARM, show,
                        PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);
                am.setAlarmClock(new AlarmManager.AlarmClockInfo(mainAt, showPi), mainPi);
                clocked = true;
            }
        } catch (Exception e) {
            clocked = false;
        }
        if (!clocked) setExactOrIdle(am, mainAt, mainPi, ctx);

        for (int i = 0; i < MIDNIGHT_BACKUPS.length; i++) {
            int[] t = MIDNIGHT_BACKUPS[i];
            long at = nextAt(t[0], t[1], t[2]);
            Intent bi = new Intent(ctx, MidnightReceiver.class);
            bi.putExtra(MidnightReceiver.EXTRA_SLOT, i + 1);
            PendingIntent pi = PendingIntent.getBroadcast(ctx, RC_MIDNIGHT_BACKUPS[i], bi,
                    PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);
            setExactOrIdle(am, at, pi, ctx);
        }

        // Ночная вахта: старт в 23:55, дальше служба сама остановится около 00:10.
        long watchAt = nextAt(NIGHT_START_HOUR, NIGHT_START_MINUTE, 0);
        PendingIntent watchPi = PendingIntent.getBroadcast(ctx, RC_NIGHT_WATCH,
                new Intent(ctx, NightWatchReceiver.class),
                PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);
        setExactOrIdle(am, watchAt, watchPi, ctx);
    }

    /** Ближайшее наступление времени суток; если сегодня оно уже прошло — завтра. */
    static long nextAt(int hour, int minute, int second) {
        Calendar c = Calendar.getInstance();
        c.set(Calendar.HOUR_OF_DAY, hour);
        c.set(Calendar.MINUTE, minute);
        c.set(Calendar.SECOND, second);
        c.set(Calendar.MILLISECOND, 0);
        long now = System.currentTimeMillis();
        if (c.getTimeInMillis() <= now) c.add(Calendar.DAY_OF_YEAR, 1);
        return c.getTimeInMillis();
    }

    private static void setExactOrIdle(AlarmManager am, long at, PendingIntent pi, Context ctx) {
        try {
            if (exactAllowed(ctx)) {
                am.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, at, pi);
            } else {
                am.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, at, pi);
            }
        } catch (SecurityException e) {
            try { am.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, at, pi); } catch (Exception ignored) { }
        } catch (Exception ignored) { }
    }

    /**
     * Частый замер шагов. Задача JobScheduler в глубоком сне откладывается
     * на часы, а setExactAndAllowWhileIdle пробивается раз в 15 минут — иначе
     * между замерами образуется дыра, и шаги за неё делятся между днями
     * «по времени», теряя сегодняшние.
     */
    static void scheduleSync(Context ctx) {
        scheduleSyncIn(ctx, SYNC_EVERY_MS);
    }

    static void scheduleSyncIn(Context ctx, long delayMs) {
        if (ctx == null || !ConsentActivity.agreed(ctx)) return;
        AlarmManager am = (AlarmManager) ctx.getSystemService(Context.ALARM_SERVICE);
        if (am == null) return;

        Intent i = new Intent(ctx, SyncReceiver.class);
        PendingIntent pi = PendingIntent.getBroadcast(ctx, 1, i,
                PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);

        long at = System.currentTimeMillis() + Math.max(60_000L, delayMs);
        try {
            if (exactAllowed(ctx)) {
                // Ровный замер без foreground-службы и без уведомления.
                am.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, at, pi);
            } else {
                am.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, at, pi);
            }
        } catch (Exception ignored) { }
    }

    /** Сторож службы: раз в 15 минут. */
    static void scheduleServiceWatchdog(Context ctx) {
        scheduleServiceCheckIn(ctx, 15 * 60 * 1000L);
    }

    /** После свайпа из «Недавних» — быстрый перезапуск. */
    static void scheduleServiceRestart(Context ctx) {
        scheduleServiceCheckIn(ctx, 5000L);
    }

    static void scheduleServiceCheckIn(Context ctx, long delayMs) {
        if (ctx == null || !ConsentActivity.agreed(ctx)) return;
        AlarmManager am = (AlarmManager) ctx.getSystemService(Context.ALARM_SERVICE);
        if (am == null) return;

        Intent i = new Intent(ctx, ServiceRestartReceiver.class);
        PendingIntent pi = PendingIntent.getBroadcast(ctx, 3, i,
                PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);

        long at = System.currentTimeMillis() + Math.max(3000L, delayMs);
        try {
            if (exactAllowed(ctx)) {
                am.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, at, pi);
            } else {
                am.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, at, pi);
            }
        } catch (Exception ignored) { }
    }

    /** Отменить все будильники сбора, ночи, синхронизации и сторожа службы. */
    static void cancelAll(Context ctx) {
        AlarmManager am = (AlarmManager) ctx.getSystemService(Context.ALARM_SERVICE);
        if (am == null) return;
        cancel(am, ctx, RC_MIDNIGHT, MidnightReceiver.class);
        for (int rc : RC_MIDNIGHT_BACKUPS) cancel(am, ctx, rc, MidnightReceiver.class);
        cancel(am, ctx, RC_NIGHT_WATCH, NightWatchReceiver.class);
        cancel(am, ctx, 1, SyncReceiver.class);
        cancel(am, ctx, 3, ServiceRestartReceiver.class);
    }

    private static void cancel(AlarmManager am, Context ctx, int rc, Class<?> receiver) {
        try {
            PendingIntent pi = PendingIntent.getBroadcast(ctx, rc, new Intent(ctx, receiver),
                    PendingIntent.FLAG_NO_CREATE | PendingIntent.FLAG_IMMUTABLE);
            if (pi != null) {
                am.cancel(pi);
                pi.cancel();
            }
        } catch (Exception ignored) { }
    }
}
