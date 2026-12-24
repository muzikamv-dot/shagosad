package com.dsh.stepcounter;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.os.Build;
import android.util.Log;

import java.util.Calendar;

/**
 * Будильник в 23:55: включает короткую ночную вахту — живой слушатель датчика
 * на время около полуночи. Постоянной службы нет: в 00:10 вахта сама уходит.
 */
public class NightWatchReceiver extends BroadcastReceiver {

    private static final String TAG = "NightWatchReceiver";

    @Override
    public void onReceive(Context context, Intent intent) {
        Context app = context.getApplicationContext();
        if (!ConsentActivity.agreed(app)) return;
        // Следующая ночь ставится сразу, даже если сейчас что-то пойдёт не так.
        AlarmScheduler.schedule(app);

        if (!SensorSync.hasActivityPermission(app)) {
            Log.i(TAG, "нет разрешения на активность — ночная вахта не запускается");
            return;
        }
        Calendar c = Calendar.getInstance();
        int minutes = c.get(Calendar.HOUR_OF_DAY) * 60 + c.get(Calendar.MINUTE);
        // Окно с запасом: 23:50–00:10. Запоздавший на часы будильник не будим зря.
        boolean window = minutes >= 23 * 60 + 50 || minutes <= 10;
        if (!window) {
            Log.i(TAG, "будильник ночной вахты пришёл вне окна — пропускаю");
            return;
        }
        try {
            Intent svc = new Intent(app, NightWatchService.class);
            if (Build.VERSION.SDK_INT >= 26) {
                app.startForegroundService(svc);
            } else {
                app.startService(svc);
            }
            Log.i(TAG, "ночная вахта запущена");
        } catch (Exception e) {
            // Не смогли поднять foreground-службу — остаются основной и страховочные замеры.
            Log.e(TAG, "не удалось запустить ночную вахту: " + e);
        }
    }
}
