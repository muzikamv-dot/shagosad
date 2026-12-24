package com.dsh.stepcounter;

import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.app.Service;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.pm.ServiceInfo;
import android.hardware.Sensor;
import android.hardware.SensorEvent;
import android.hardware.SensorEventListener;
import android.hardware.SensorManager;
import android.os.Build;
import android.os.IBinder;
import android.os.VibrationEffect;
import android.os.Vibrator;
import android.util.Log;

/**
 * Необязательная foreground-служба: живое уведомление и мгновенный виджет.
 * Счёт шагов от неё не зависит — датчик считает сам.
 */
public class StepService extends Service implements SensorEventListener {

    private static final String TAG = "StepService";
    private static final String CHANNEL_ID = "steps_foreground";
    private static final int NOTIFICATION_ID = 42;

    public static final String ACTION_START = "com.dsh.stepcounter.START";
    public static final String ACTION_STOP = "com.dsh.stepcounter.STOP";

    private SensorManager sensorManager;
    private Sensor stepCounter;
    private SharedPreferences prefs;
    private NotificationManager notificationManager;

    // Включение экрана и разблокировку нельзя ловить из манифеста:
    // ACTION_SCREEN_ON система отдаёт только зарегистрированным на ходу.
    // Служба уже живёт в фоне, поэтому регистрируем приёмник здесь.
    private static final long WAKE_GAP_MS = 15 * 1000L;
    private long lastWakeSyncAt = 0L;
    private boolean screenReceiverOn = false;

    private final android.content.BroadcastReceiver screenOn = new android.content.BroadcastReceiver() {
        @Override public void onReceive(Context context, Intent intent) {
            if (intent == null) return;
            String a = intent.getAction();
            if (!Intent.ACTION_SCREEN_ON.equals(a)
                    && !Intent.ACTION_USER_PRESENT.equals(a)) return;
            if (!ConsentActivity.agreed(context)) return;
            long now = System.currentTimeMillis();
            if (now - lastWakeSyncAt < WAKE_GAP_MS) return;   // не чаще раза в 15 секунд
            lastWakeSyncAt = now;
            SyncReceiver.runOnce(getApplicationContext());
        }
    };

    private long lastNotifyAt = 0L;
    /** Выбранная пользователем норма шагов (для уведомления и вибрации). */
    private int goalSteps = Steps.GOAL;
    private long lastGoalReadAt = 0L;
    private long lastSaveAt = 0L;
    private int lastNotifiedSteps = -1;

    @Override
    public void onCreate() {
        super.onCreate();
        if (!ConsentActivity.agreed(this)) {
            Log.i(TAG, "согласия нет — служба не стартует");
            stopSelf();
            return;
        }
        if (!SensorSync.hasActivityPermission(this)) {
            Log.w(TAG, "нет разрешения на активность — служба не стартует");
            stopSelf();
            return;
        }
        refreshGoal();
        prefs = Steps.prefs(this);
        notificationManager = (NotificationManager) getSystemService(Context.NOTIFICATION_SERVICE);
        createChannel();

        sensorManager = (SensorManager) getSystemService(Context.SENSOR_SERVICE);
        stepCounter = sensorManager == null
                ? null : sensorManager.getDefaultSensor(Sensor.TYPE_STEP_COUNTER);

        startInForeground(buildNotification(currentSteps()));
        Steps.isServiceRunning = true;

        try {
            android.content.IntentFilter f = new android.content.IntentFilter();
            f.addAction(Intent.ACTION_SCREEN_ON);
            f.addAction(Intent.ACTION_USER_PRESENT);
            registerReceiver(screenOn, f);
            screenReceiverOn = true;
        } catch (Exception ignored) { }


        if (stepCounter != null) {
            sensorManager.registerListener(this, stepCounter, SensorManager.SENSOR_DELAY_NORMAL);
            Log.i(TAG, "датчик шагов подключён");
        } else {
            Log.w(TAG, "аппаратного счётчика шагов нет");
        }
        // Служба сама ставит себе проверку: если её убьют, AlarmManager разбудит
        // ServiceRestartReceiver, и он попробует поднять её снова.
        AlarmScheduler.scheduleServiceWatchdog(this);
    }

    @Override
    public int onStartCommand(Intent intent, int flags, int startId) {
        if (intent != null && ACTION_STOP.equals(intent.getAction())) {
            stopSelf();
            return START_NOT_STICKY;
        }
        if (!ConsentActivity.agreed(this)) {
            stopSelf();
            return START_NOT_STICKY;
        }
        refreshGoal();
        return START_STICKY;
    }

    private void refreshGoal() {
        lastGoalReadAt = System.currentTimeMillis();
        try { goalSteps = Math.max(1000, GameState.load(this).goal); }
        catch (Exception ignored) { goalSteps = Steps.GOAL; }
    }

    @Override
    public void onTaskRemoved(Intent rootIntent) {
        // Свайп из «Недавних» не должен выключать счётчик на весь день.
        if (ConsentActivity.agreed(this) && Steps.serviceEnabled(this)) {
            AlarmScheduler.scheduleServiceRestart(this);
        }
        super.onTaskRemoved(rootIntent);
    }

    @Override
    public void onDestroy() {
        if (screenReceiverOn) {
            try { unregisterReceiver(screenOn); } catch (Exception ignored) { }
            screenReceiverOn = false;
        }

        Steps.isServiceRunning = false;
        if (sensorManager != null) sensorManager.unregisterListener(this);
        super.onDestroy();
    }

    @Override
    public IBinder onBind(Intent intent) { return null; }

    @Override
    public void onSensorChanged(SensorEvent event) {
        if (event == null || event.values == null || event.values.length == 0) return;
        if (!ConsentActivity.agreed(this)) { stopSelf(); return; }

        long raw = Math.round(event.values[0]);
        long nowMs = System.currentTimeMillis();

        // пишем в журнал не чаще раза в 10 секунд — датчик тикает на каждый шаг
        if (nowMs - lastSaveAt > 10000L) {
            lastSaveAt = nowMs;
            Steps.add(this, nowMs, event.timestamp, raw);
        }
        int steps = Steps.refreshToday(this);

        if (nowMs - lastGoalReadAt > 30000L) refreshGoal();

        String today = Steps.today();
        if (steps >= goalSteps && !today.equals(prefs.getString(Steps.KEY_GOAL_DAY, ""))) {
            prefs.edit().putString(Steps.KEY_GOAL_DAY, today).apply();
            vibrateOnce();
        }

        long now = System.currentTimeMillis();
        if (now - lastNotifyAt > 5000L && Math.abs(steps - lastNotifiedSteps) >= 25) {
            lastNotifyAt = now;
            lastNotifiedSteps = steps;
            notificationManager.notify(NOTIFICATION_ID, buildNotification(steps));
        }
    }

    @Override
    public void onAccuracyChanged(Sensor sensor, int accuracy) { }

    private int currentSteps() {
        return Steps.cachedToday(this);
    }

    private void createChannel() {
        NotificationChannel ch = new NotificationChannel(
                CHANNEL_ID, "ШагоСад", NotificationManager.IMPORTANCE_LOW);
        ch.setDescription("Постоянный счётчик шагов");
        ch.setShowBadge(false);
        ch.setSound(null, null);
        notificationManager.createNotificationChannel(ch);
    }

    private Notification buildNotification(int steps) {
        Intent open = new Intent(this, MainActivity.class);
        open.setFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TOP);
        PendingIntent pi = PendingIntent.getActivity(this, 0, open,
                PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);

        String title = steps >= goalSteps
                ? "Цель достигнута: " + Ui.steps(steps)
                : Ui.steps(steps) + " сегодня";
        String text = steps >= goalSteps ? "Отличная работа!" : "ШагоСад работает в фоне";

        return new Notification.Builder(this, CHANNEL_ID)
                .setContentTitle(title)
                .setContentText(text)
                .setSmallIcon(R.drawable.ic_notify)
                .setContentIntent(pi)
                .setOngoing(true)
                .setOnlyAlertOnce(true)
                .setCategory(Notification.CATEGORY_SERVICE)
                .build();
    }

    private void startInForeground(Notification n) {
        try {
            if (Build.VERSION.SDK_INT >= 29) {
                startForeground(NOTIFICATION_ID, n, ServiceInfo.FOREGROUND_SERVICE_TYPE_HEALTH);
            } else {
                startForeground(NOTIFICATION_ID, n);
            }
        } catch (Exception e) {
            Log.e(TAG, "не удалось выйти в foreground: " + e);
            // На Android 14+ startForeground без типа для health-службы тоже
            // падает. Лучше остановиться, чем уронить процесс.
            stopSelf();
        }
    }

    private void vibrateOnce() {
        try {
            Vibrator v = (Vibrator) getSystemService(Context.VIBRATOR_SERVICE);
            if (v == null || !v.hasVibrator()) return;
            if (Build.VERSION.SDK_INT >= 26) {
                v.vibrate(VibrationEffect.createOneShot(220, VibrationEffect.DEFAULT_AMPLITUDE));
            } else {
                v.vibrate(220);
            }
        } catch (Exception ignored) { }
    }
}
