package com.dsh.stepcounter;

import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.app.Service;
import android.content.Context;
import android.content.Intent;
import android.content.pm.ServiceInfo;
import android.hardware.Sensor;
import android.hardware.SensorEvent;
import android.hardware.SensorEventListener;
import android.hardware.SensorManager;
import android.os.Build;
import android.os.Handler;
import android.os.IBinder;
import android.os.Looper;
import android.os.PowerManager;
import android.os.SystemClock;
import android.util.Log;

/**
 * Короткая «ночная вахта» — только вокруг полуночи, примерно с 23:55 до 00:10.
 *
 * Зачем: обычный будильник может не разбудить телефон в глубоком сне, и тогда
 * между вечерним и утренним замером остаётся дыра, в которой шаги приходится
 * угадывать. Здесь приложение на четверть часа включает живой слушатель датчика:
 * каждый шаг пишется со своим временем, а в 00:00:00.5 ставится якорь —
 * показание счётчика на самой границе суток. Дальше утренний прирост уже нельзя
 * спутать со вчерашним: он считается от якоря и попадает в сегодняшний день.
 *
 * Постоянной службой это не является: вахта стартует по будильнику в 23:55 и
 * сама завершается в 00:10. Wakelock держится только эти минуты, чтобы таймер
 * границы сработал при погашенном экране; на всё время сеанса — таймаут 20 минут.
 */
public class NightWatchService extends Service implements SensorEventListener {

    private static final String TAG = "NightWatch";
    private static final String CHANNEL_ID = "night_watch";
    private static final int NOTIFICATION_ID = 43;
    /** Сколько длится вахта: старт в 23:55, конец в 00:10. */
    static final long WATCH_MS = 15 * 60 * 1000L;
    private static final String KEY_ANCHOR_WALL = "last_midnight_anchor";
    private static final String KEY_ANCHOR_RAW = "last_midnight_anchor_raw";
    private static final String KEY_ANCHOR_NIGHT = "last_midnight_anchor_night";

    /** Идёт ли сейчас ночная вахта (для диагностики и подсказок). */
    static volatile boolean isRunning = false;

    private SensorManager sensorManager;
    private Sensor stepCounter;
    private Handler handler;
    private PowerManager.WakeLock wakeLock;
    private boolean sensorRegistered = false;
    /** Последнее живое показание счётчика; −1 — датчик ещё не отдал ни одного. */
    private volatile long lastRaw = -1L;
    private long lastSavedElapsedNanos = 0L;

    /** Перед самой полуночью просим хаб отдать всё, что накопилось в буфере. */
    private final Runnable preFlush = new Runnable() {
        @Override public void run() {
            try {
                if (sensorManager != null && sensorRegistered) sensorManager.flush(NightWatchService.this);
            } catch (Exception ignored) { }
        }
    };

    /** Якорь на границе суток: пишем последнее живое показание с отметкой «сейчас». */
    private final Runnable boundaryRecord = new Runnable() {
        @Override public void run() {
            final Context app = getApplicationContext();
            if (!ConsentActivity.agreed(app)) { stopSelf(); return; }
            final long raw = lastRaw;
            if (raw < 0) {
                // Слушатель за 5 минут так и не получил событие — берём замер обычным сеансом.
                Log.w(TAG, "нет живого показания к полуночи — пробую прямой замер");
                new Thread(new Runnable() {
                    @Override public void run() {
                        try {
                            if (!ConsentActivity.agreed(app)) return;
                            SensorSync.Result r = SensorSync.sync(app, 3000L);
                            if (!ConsentActivity.agreed(app)) return;
                            if (r.hasSensor && r.gotReading) saveAnchor(app, System.currentTimeMillis(), r.raw, false);
                        } catch (Exception e) {
                            Log.e(TAG, "прямой замер в полночь не удался: " + e);
                        }
                    }
                }, "night-anchor").start();
                return;
            }
            saveAnchor(app, System.currentTimeMillis(), raw, true);
        }
    };

    private final Runnable stopTask = new Runnable() {
        @Override public void run() { stopSelf(); }
    };

    @Override
    public void onCreate() {
        super.onCreate();
        if (!ConsentActivity.agreed(this)) {
            Log.i(TAG, "согласия нет — ночная вахта не запускается");
            stopSelf();
            return;
        }
        isRunning = true;
        NotificationManager nm = (NotificationManager) getSystemService(Context.NOTIFICATION_SERVICE);
        createChannel(nm);
        if (!startInForeground(buildNotification())) {
            isRunning = false;
            stopSelf();
            return;
        }
        handler = new Handler(Looper.getMainLooper());
        acquireWake();

        sensorManager = (SensorManager) getSystemService(Context.SENSOR_SERVICE);
        stepCounter = sensorManager == null ? null : sensorManager.getDefaultSensor(Sensor.TYPE_STEP_COUNTER);
        if (stepCounter != null && SensorSync.hasActivityPermission(this)) {
            try {
                sensorRegistered = sensorManager.registerListener(this, stepCounter, SensorManager.SENSOR_DELAY_NORMAL);
            } catch (Exception e) {
                sensorRegistered = false;
                Log.e(TAG, "датчик не подключился: " + e);
            }
        }

        // Ближайшая полночь этой ночи: в 23:55 это сегодняшняя граница, в 00:00:0x —
        // только что прошедшая (тогда снимаем запоздалый якорь сразу).
        long now = System.currentTimeMillis();
        long boundaryAt = Steps.endOfDay(now - 12 * 3600_000L) + 500L;
        long age = now - boundaryAt;
        if (age > 10 * 60 * 1000L || boundaryAt - now > WATCH_MS) {
            Log.i(TAG, "вне окна ночной вахты — останавливаюсь");
            handler.postDelayed(stopTask, 500L);
            return;
        }
        if (age >= 0) {
            handler.postDelayed(boundaryRecord, 1200L);
        } else {
            handler.postDelayed(preFlush, Math.max(0L, boundaryAt - 600L - now));
            handler.postDelayed(boundaryRecord, Math.max(0L, boundaryAt - now));
        }
        // Конец вахты — около 00:10, но не дольше 15 минут с момента старта.
        long stopAt = boundaryAt + 10 * 60 * 1000L - 500L;   // ровно 00:10:00
        long stopIn = Math.min(WATCH_MS, Math.max(1000L, stopAt - now));
        handler.postDelayed(stopTask, stopIn);
        Log.i(TAG, "ночная вахта началась, до полуночи " + Math.max(0L, boundaryAt - now) + " мс");
    }

    @Override
    public int onStartCommand(Intent intent, int flags, int startId) {
        if (!ConsentActivity.agreed(this)) {
            stopSelf();
            return START_NOT_STICKY;
        }
        return START_NOT_STICKY;
    }

    @Override
    public IBinder onBind(Intent intent) { return null; }

    @Override
    public void onSensorChanged(SensorEvent event) {
        if (event == null || event.values == null || event.values.length == 0) return;
        if (!ConsentActivity.agreed(this)) { stopSelf(); return; }
        long raw = Math.round(event.values[0]);
        lastRaw = raw;
        long nowWall = System.currentTimeMillis();
        long nowElapsed = SystemClock.elapsedRealtimeNanos();
        long wall = nowWall;
        if (event.timestamp > 0 && event.timestamp <= nowElapsed) {
            wall = nowWall - (nowElapsed - event.timestamp) / 1000000L;
        }
        if (wall <= 0L) wall = nowWall;
        // Датчик тикает на каждый шаг; в журнал пишем не чаще раза в 10 секунд,
        // но с настоящим временем события, а не момента записи.
        if (lastSavedElapsedNanos == 0L || nowElapsed - lastSavedElapsedNanos >= 10_000_000_000L) {
            lastSavedElapsedNanos = nowElapsed;
            Context app = getApplicationContext();
            Steps.add(app, wall, event.timestamp, raw);
            try { Steps.refreshToday(app); } catch (Exception ignored) { }
        }
    }

    @Override
    public void onAccuracyChanged(Sensor sensor, int accuracy) { }

    private static void saveAnchor(Context app, long wall, long raw, boolean live) {
        if (!ConsentActivity.agreed(app)) return;
        long elapsed = SystemClock.elapsedRealtimeNanos();
        boolean ok = Steps.addAnchor(app, wall, elapsed, raw);
        if (!ok || !ConsentActivity.agreed(app)) return;
        try {
            Steps.prefs(app).edit()
                    .putLong(KEY_ANCHOR_WALL, wall)
                    .putLong(KEY_ANCHOR_RAW, raw)
                    .putBoolean(KEY_ANCHOR_NIGHT, live)
                    .apply();
            Steps.refreshToday(app);
        } catch (Exception ignored) { }
        Log.i(TAG, "якорь полуночи: raw=" + raw + ", записан=" + ok);
    }

    private void acquireWake() {
        try {
            PowerManager pm = (PowerManager) getSystemService(Context.POWER_SERVICE);
            if (pm == null) return;
            wakeLock = pm.newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "shagosad:night-watch");
            wakeLock.setReferenceCounted(false);
            wakeLock.acquire(20 * 60 * 1000L);
        } catch (Exception e) {
            wakeLock = null;
            Log.e(TAG, "wakelock не взят: " + e);
        }
    }

    private void createChannel(NotificationManager nm) {
        if (nm == null || Build.VERSION.SDK_INT < 26) return;
        NotificationChannel ch = nm.getNotificationChannel(CHANNEL_ID);
        if (ch != null) return;
        ch = new NotificationChannel(CHANNEL_ID, "Ночной замер шагов", NotificationManager.IMPORTANCE_LOW);
        ch.setDescription("Короткая проверка шагов около полуночи");
        ch.setShowBadge(false);
        ch.setSound(null, null);
        ch.enableVibration(false);
        nm.createNotificationChannel(ch);
    }

    private Notification buildNotification() {
        Intent open = new Intent(this, MainActivity.class);
        open.setFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TOP);
        PendingIntent pi = PendingIntent.getActivity(this, 201, open,
                PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);
        return new Notification.Builder(this, CHANNEL_ID)
                .setContentTitle("Ночной замер шагов")
                .setContentText("ШагоСад бережно считает шаги у полуночи — ещё несколько минут")
                .setSmallIcon(R.drawable.ic_notify)
                .setContentIntent(pi)
                .setOngoing(true)
                .setOnlyAlertOnce(true)
                .setCategory(Notification.CATEGORY_SERVICE)
                .build();
    }

    private boolean startInForeground(Notification n) {
        try {
            if (Build.VERSION.SDK_INT >= 29) {
                startForeground(NOTIFICATION_ID, n, ServiceInfo.FOREGROUND_SERVICE_TYPE_HEALTH);
            } else {
                startForeground(NOTIFICATION_ID, n);
            }
            return true;
        } catch (Exception e) {
            Log.e(TAG, "не удалось выйти в foreground: " + e);
            return false;
        }
    }

    @Override
    public void onDestroy() {
        isRunning = false;
        try { if (handler != null) handler.removeCallbacksAndMessages(null); } catch (Exception ignored) { }
        try {
            if (sensorManager != null && sensorRegistered) sensorManager.unregisterListener(this);
        } catch (Exception ignored) { }
        sensorRegistered = false;
        try { if (wakeLock != null && wakeLock.isHeld()) wakeLock.release(); } catch (Exception ignored) { }
        wakeLock = null;
        Log.i(TAG, "ночная вахта завершена");
        super.onDestroy();
    }
}
