package com.dsh.stepcounter;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.os.SystemClock;
import android.util.Log;

/**
 * Замер на границе суток: основной в 00:00:05 (будильник-часы) и страховочные
 * в 00:01, 00:05 и 00:15. Каждый удачный замер пишется в журнал как якорь —
 * даже если счётчик не вырос, — чтобы утренние шаги считались уже от полуночи.
 */
public class MidnightReceiver extends BroadcastReceiver {

    private static final String TAG = "Midnight";
    /** 0 — основной замер; 1, 2, 3 — страховочные (их время задаёт AlarmScheduler). */
    public static final String EXTRA_SLOT = "slot";

    @Override
    public void onReceive(final Context context, Intent intent) {
        final Context app = context.getApplicationContext();
        if (!ConsentActivity.agreed(app)) return;
        final int slot = intent == null ? 0 : intent.getIntExtra(EXTRA_SLOT, 0);
        // Следующую ночь ставим сразу, не дожидаясь замера: цепочка не прервётся,
        // даже если этот сеанс почему-то не сможет достучаться до датчика.
        AlarmScheduler.schedule(app);

        // goAsync держит процесс живым, пока датчик отдаёт показание:
        // без него Android может убить receiver сразу после return.
        final PendingResult pending = goAsync();
        new Thread(new Runnable() {
            @Override public void run() {
                try {
                    if (!ConsentActivity.agreed(app)) return;
                    Steps.prefs(app).edit()
                            .putLong("last_midnight_attempt", System.currentTimeMillis())
                            .apply();
                    // Ждём датчик дольше обычного: в полночь нужен именно замер на
                    // границе суток, а не «когда-нибудь утром». SensorSync на время
                    // ожидания держит процессор в бодрствующем состоянии.
                    SensorSync.Result r = SensorSync.sync(app, slot == 0 ? 3000L : 2500L);
                    if (!ConsentActivity.agreed(app)) return;
                    if (r.hasSensor && r.gotReading) {
                        long wall = System.currentTimeMillis();
                        long elapsed = SystemClock.elapsedRealtimeNanos();
                        boolean ok = Steps.addAnchor(app, wall, elapsed, r.raw);
                        if (ok) {
                            android.content.SharedPreferences.Editor e = Steps.prefs(app).edit()
                                    .putLong("last_midnight_anchor_raw", r.raw);
                            if (slot == 0) {
                                e.putLong("last_midnight_sync", wall);
                            } else {
                                e.putLong("last_midnight_backup_" + slot, wall);
                            }
                            e.apply();
                            Steps.refreshToday(app);
                            Log.i(TAG, "якорь полуночи записан: слот=" + slot + ", raw=" + r.raw);
                        }
                    } else {
                        Log.w(TAG, "замер полуночи не получил показание: слот=" + slot);
                    }
                    if (!ConsentActivity.agreed(app)) return;
                    GameState g = GameState.load(app);
                    if (g.checkMissedDays(app)) g.save(app);
                } catch (Exception e) {
                    Log.e(TAG, "ошибка замера полуночи: " + e);
                } finally {
                    try { pending.finish(); } catch (Exception ignored) { }
                }
            }
        }, "midnight-sync").start();
    }
}
