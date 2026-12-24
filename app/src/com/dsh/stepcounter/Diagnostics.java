package com.dsh.stepcounter;

import android.app.ActivityManager;
import android.app.AlarmManager;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.app.job.JobScheduler;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.content.SharedPreferences;
import android.content.pm.PackageInfo;
import android.content.pm.PackageManager;
import android.hardware.Sensor;
import android.hardware.SensorEvent;
import android.hardware.SensorEventListener;
import android.hardware.SensorManager;
import android.os.BatteryManager;
import android.os.Build;
import android.os.PowerManager;
import android.os.StatFs;
import android.os.SystemClock;

import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Date;
import java.util.List;
import java.util.Locale;
import java.util.TimeZone;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;

/**
 * Диагностика «почему шаги не считаются».
 *
 * Проверка честная: каждый пункт — это факт, который можно прочитать с телефона
 * (разрешение, датчик, будильник, настройки батареи, журнал замеров), а не догадка.
 * Где факта нет — так и написано, и вместо вывода дана подсказка, что посмотреть
 * глазами (у каждого производителя свои названия пунктов меню).
 *
 * Всё поделено на три части:
 *   РАЗРЕШЕНИЯ      — что системе разрешено приложению;
 *   ОТКРЫТОЕ        — что видно, пока приложение на экране (датчик, учёт, время);
 *   ЗАКРЫТОЕ        — что работает, когда приложение закрыто (будильники, фон, автозапуск).
 */
final class Diagnostics {

    static final int OK = 0;
    static final int WARN = 1;
    static final int BAD = 2;

    /** Пометка в тексте отчёта: [+] / [~] / [!]. */
    static String mark(int level) {
        return level == BAD ? "[!]" : level == WARN ? "[~]" : "[+]";
    }

    static final class Check {
        final int level;
        final String title;
        final String detail;
        /** Что сделать. Пусто, если делать нечего. */
        final String hint;

        Check(int level, String title, String detail, String hint) {
            this.level = level;
            this.title = title;
            this.detail = detail == null ? "" : detail;
            this.hint = hint == null ? "" : hint;
        }
    }

    static final class Report {
        final List<Check> perms = new ArrayList<>();
        final List<Check> open = new ArrayList<>();
        final List<Check> closed = new ArrayList<>();
        final List<String[]> device = new ArrayList<>();
        final List<String> tips = new ArrayList<>();
        long at;

        int bad() { return count(BAD); }
        int warn() { return count(WARN); }

        private int count(int level) {
            int n = 0;
            List<Check>[] all = new List[]{perms, open, closed};
            for (List<Check> list : all) {
                for (Check c : list) if (c.level == level) n++;
            }
            return n;
        }

        /** Самая тяжёлая находка: 0 — всё в порядке. */
        int worst() {
            if (bad() > 0) return BAD;
            if (warn() > 0) return WARN;
            return OK;
        }

        /** Короткий итог для шапки экрана. */
        String status() {
            int b = bad(), w = warn();
            if (b > 0 && w > 0) return "Нашла " + b + " " + Ui.plural(b, "проблему", "проблемы", "проблем")
                    + " и " + w + " " + Ui.plural(w, "замечание", "замечания", "замечаний");
            if (b > 0) return "Нашла " + b + " " + Ui.plural(b, "проблему", "проблемы", "проблем")
                    + " — из-за этого шаги могут теряться";
            if (w > 0) return "Явных поломок нет, но есть " + w + " "
                    + Ui.plural(w, "замечание", "замечания", "замечаний");
            return "Всё в порядке: мешать подсчёту шагов нечему";
        }

        /** Полный отчёт текстом — для буфера обмена и письма разработчику. */
        String toText() {
            SimpleDateFormat f = new SimpleDateFormat("dd.MM.yyyy HH:mm", Locale.US);
            StringBuilder sb = new StringBuilder();
            sb.append("Диагностика ШагоСад · ").append(f.format(new Date(at))).append('\n');
            sb.append(status()).append('\n');

            sb.append("\nТЕЛЕФОН\n");
            for (String[] row : device) sb.append("- ").append(row[0]).append(": ").append(row[1]).append('\n');

            append(sb, "РАЗРЕШЕНИЯ", perms);
            append(sb, "КОГДА ПРИЛОЖЕНИЕ ОТКРЫТО", open);
            append(sb, "КОГДА ПРИЛОЖЕНИЕ ЗАКРЫТО", closed);

            if (!tips.isEmpty()) {
                sb.append("\nПОДСКАЗКИ ДЛЯ ЭТОГО ТЕЛЕФОНА\n");
                for (String t : tips) sb.append("- ").append(t).append('\n');
            }
            sb.append("\nОтчёт сделан приложением: в нём нет личных данных, только настройки телефона.\n");
            return sb.toString();
        }

        private void append(StringBuilder sb, String title, List<Check> list) {
            if (list.isEmpty()) return;
            sb.append('\n').append(title).append('\n');
            for (Check c : list) {
                sb.append(mark(c.level)).append(' ').append(c.title);
                if (c.detail.length() > 0) sb.append(" — ").append(c.detail);
                sb.append('\n');
                if (c.hint.length() > 0) sb.append("    что сделать: ").append(c.hint).append('\n');
            }
        }
    }

    private Diagnostics() { }

    // ---------------------------------------------------------------- запуск

    /**
     * Полная проверка. Слушает датчик, поэтому звать НЕ из главного потока:
     * весь опрос занимает около трёх секунд.
     */
    static Report run(Context ctx) {
        Report r = new Report();
        r.at = System.currentTimeMillis();

        SharedPreferences p = Steps.prefs(ctx);
        SensorManager sm = (SensorManager) ctx.getSystemService(Context.SENSOR_SERVICE);
        Sensor counter = sm == null ? null : sm.getDefaultSensor(Sensor.TYPE_STEP_COUNTER);
        Sensor detector = sm == null ? null : sm.getDefaultSensor(Sensor.TYPE_STEP_DETECTOR);
        boolean stepPerm = SensorSync.hasActivityPermission(ctx);

        // один живой замер: датчик слушаем 3 секунды, ничего не записывая в журнал
        long[] pulse = live(ctx, sm, counter, stepPerm, 3000L);

        permissions(ctx, r, stepPerm);
        open(ctx, r, counter, detector, stepPerm, pulse, p);
        closed(ctx, r, p);
        deviceInfo(ctx, r, counter);
        tips(ctx, r);
        return r;
    }

    // ------------------------------------------------------------ разрешения

    private static void permissions(Context ctx, Report r, boolean stepPerm) {
        // 1. главное разрешение: без него счётчик шагов молчит
        if (Build.VERSION.SDK_INT >= 29) {
            if (stepPerm) {
                r.perms.add(ok("Доступ к шагам", "Разрешён: телефон отдаёт приложению данные счётчика шагов."));
            } else {
                r.perms.add(bad("Доступ к шагам", "Закрыт. Пока он закрыт, шаги не считаются вообще.",
                        "Настройки → «Доступ к шагам и уведомления» → разрешить. "
                                + "Или «Настройки телефона → Приложения → ШагоСад → Разрешения → Физическая активность»."));
            }
        } else {
            r.perms.add(ok("Доступ к шагам",
                    "Android " + Build.VERSION.RELEASE + ": разрешение выдаётся при установке, закрывать его не нужно."));
        }

        // 2. уведомления: нужны только для живого уведомления и напоминаний
        boolean postOk = true;
        if (Build.VERSION.SDK_INT >= 33) {
            postOk = ctx.checkSelfPermission("android.permission.POST_NOTIFICATIONS")
                    == PackageManager.PERMISSION_GRANTED;
        }
        boolean shown = true;
        try {
            NotificationManager nm = (NotificationManager) ctx.getSystemService(Context.NOTIFICATION_SERVICE);
            if (nm != null) shown = nm.areNotificationsEnabled();
        } catch (Exception ignored) { }
        if (postOk && shown) {
            r.perms.add(ok("Уведомления", "Разрешены."));
        } else {
            r.perms.add(warn("Уведомления", "Закрыты. На подсчёт шагов это не влияет, "
                            + "но живое уведомление о шагах и напоминания показываться не будут.",
                    "Настройки → «Доступ к шагам и уведомления» → разрешить уведомления."));
        }

        // 3. точные будильники: от них зависит ровная полночь и частые замеры
        if (Build.VERSION.SDK_INT >= 31) {
            if (AlarmScheduler.exactAllowed(ctx)) {
                r.perms.add(ok("Точные будильники", "Разрешены: день закрывается ровно в 00:00, фоновые замеры приходят вовремя."));
            } else {
                r.perms.add(warn("Точные будильники",
                        "Не разрешены. Приложение всё равно работает, но полночь и фоновые замеры "
                                + "система может отложить на час и больше — шаги около полуночи попадут в чужой день.",
                        "Настройки → «Точные будильники» → разрешить. Там же есть кнопка в самом отчёте."));
            }
        } else {
            r.perms.add(ok("Точные будильники", "На этой версии Android отдельное разрешение не нужно."));
        }

        // 4. оптимизация батареи: самая частая причина «шаги в закрытом приложении не идут»
        if (AlarmScheduler.batteryUnrestricted(ctx)) {
            r.perms.add(ok("Экономия заряда", "Телефон не экономит на приложении — будильники и замеры не усыпляются."));
        } else {
            r.perms.add(warn("Экономия заряда",
                    "Телефон экономит заряд на приложении: он может откладывать будильник замера "
                            + "и полночь — шаги тогда обновляются реже, а вечерние могут уехать в следующий день.",
                    "Настройки → «Батарея» или «Энергосбережение» → ШагоСад → «Без ограничений» / «Не ограничивать». "
                            + "Точный путь для твоего телефона — в подсказках внизу."));
        }

        // 5. строгий режим батареи (Android 9+)
        if (Build.VERSION.SDK_INT >= 28) {
            boolean restricted = false;
            try {
                ActivityManager am = (ActivityManager) ctx.getSystemService(Context.ACTIVITY_SERVICE);
                if (am != null) restricted = am.isBackgroundRestricted();
            } catch (Exception ignored) { }
            if (restricted) {
                r.perms.add(bad("Строгий режим батареи",
                        "Система держит приложение в строгом режиме: будильники почти не срабатывают — "
                                + "шаги в закрытом приложении могут не обновляться часами.",
                        "Настройки телефона → Приложения → ШагоСад → Батарея → «Без ограничений»."));
            } else {
                r.perms.add(ok("Строгий режим батареи", "Выключен: система не тормозит приложение."));
            }
        }

        // 6. автозапуск после перезагрузки
        boolean boot = ctx.getPackageManager().checkPermission(
                "android.permission.RECEIVE_BOOT_COMPLETED", ctx.getPackageName())
                == PackageManager.PERMISSION_GRANTED;
        ComponentName bootReceiver = new ComponentName(ctx, BootReceiver.class);
        boolean bootOn = ctx.getPackageManager().getComponentEnabledSetting(bootReceiver)
                != PackageManager.COMPONENT_ENABLED_STATE_DISABLED;
        if (boot && bootOn) {
            r.perms.add(ok("Запуск после перезагрузки", "Разрешён: после включения телефона будильники ставятся заново."));
        } else {
            r.perms.add(warn("Запуск после перезагрузки", "Выключен: после перезагрузки телефона шаги не забираются, пока приложение не откроют.",
                    "Настройки телефона → Приложения → ШагоСад → «Автозапуск»."));
        }

        // 7. геолокация: к шагам не относится, но её тоже спрашивают
        boolean loc = ctx.checkSelfPermission("android.permission.ACCESS_COARSE_LOCATION")
                == PackageManager.PERMISSION_GRANTED;
        r.perms.add(ok("Геолокация (только погода)",
                loc ? "Разрешена: погода в саду по городу."
                    : "Закрыта: погода в саду будет общей. На шаги это не влияет."));
    }

    // -------------------------------------------------- когда приложение открыто

    private static void open(Context ctx, Report r, Sensor counter, Sensor detector,
                             boolean stepPerm, long[] pulse, SharedPreferences p) {
        // 1. аппаратный датчик
        if (counter == null) {
            r.open.add(bad("Датчик шагов", "В телефоне нет системного счётчика шагов (TYPE_STEP_COUNTER). "
                            + "Приложению неоткуда брать шаги — их можно только вносить вручную.",
                    "Проверь телефон в фирменном приложении здоровья: если и оно шагов не видит — счётчика в телефоне действительно нет."));
        } else {
            String extra = "";
            if (detector == null) extra = " Определитель шагов (TYPE_STEP_DETECTOR) в телефоне отсутствует — это нормально.";
            r.open.add(ok("Датчик шагов", counter.getName() + " · " + counter.getVendor() + "." + extra));
        }

        // журнал читаем один раз: из него и «когда был последний замер»,
        // и сравнение с шагами в игре
        List<long[]> entries = Steps.load(ctx);
        long lastSample = 0L;
        for (long[] e : entries) {
            if (e == null || e.length == 0) continue;
            if (e[0] > lastSample) lastSample = e[0];
        }
        long sampleAge = lastSample == 0L ? -1L : System.currentTimeMillis() - lastSample;

        // 2. отдаёт ли датчик показания.
        // Счётчик шагов присылает число только при ходьбе, поэтому «три секунды тишины»
        // — это норма на лежащем телефоне. Смотрим ещё и журнал: если замеры были
        // недавно, датчик точно живой.
        if (counter != null) {
            if (!stepPerm && Build.VERSION.SDK_INT >= 29) {
                r.open.add(bad("Датчик отдаёт показания",
                        "Проверить нельзя: без доступа к шагам телефон не отдаёт их приложению.",
                        "Сначала разреши доступ к шагам (раздел «Разрешения»)."));
            } else if (pulse[1] >= 0) {
                r.open.add(ok("Датчик отдаёт показания", "Счётчик сейчас: " + Shop.money((int) pulse[1])
                        + " шагов с момента включения телефона."));
            } else if (sampleAge >= 0 && sampleAge < 30 * 60000L) {
                r.open.add(ok("Датчик отдаёт показания", "Телефон стоит, поэтому новых значений нет — "
                        + "это нормально: счётчик присылает число, когда человек идёт. "
                        + "Последний замер был " + ago(sampleAge) + " назад, датчик работает."));
            } else {
                r.open.add(warn("Датчик отдаёт показания", "За три секунды новых значений не было"
                                + (sampleAge >= 0 ? ", последний замер — " + ago(sampleAge) + " назад" : "")
                                + ". Если сейчас не ходили — это нормально.",
                        "Пройдись десяток шагов и нажми «Проверить ещё раз». Если замеры так и не появятся — "
                                + "счётчик шагов в телефоне не работает."));
            }
        }

        // 3. сходится ли то, что насчитал датчик, с тем, что в игре
        int shown = Steps.cachedToday(ctx);
        long delta = sensorTodayDelta(entries);
        if (delta < 0) {
            r.open.add(ok("Учёт шагов", "В игре сегодня " + Shop.money(shown) + " "
                    + Ui.plural(shown, "шаг", "шага", "шагов") + ". Сравнить с датчиком пока нельзя — "
                    + "за сегодня слишком мало замеров."));
        } else if (delta == 0) {
            // счётчик ещё не прибавлял внутри сегодняшнего дня: шаги, пришедшие
            // ровно на границе суток, считаются по вчерашней точке и сюда не попадают
            r.open.add(ok("Учёт шагов", "В игре сегодня " + Shop.money(shown) + " "
                    + Ui.plural(shown, "шаг", "шага", "шагов") + ". Прибавки счётчика внутри сегодняшнего "
                    + "дня ещё нет — сравнивать нечего, а пропажи нет."));
        } else if (delta - shown > 300) {
            r.open.add(warn("Учёт шагов", "Датчик с начала суток дал " + Shop.money((int) delta)
                            + " шагов, а в игре " + Shop.money(shown) + ". Разница большая — часть шагов не попала в игру.",
                    "Вернись на главный экран — приложение заберёт накопленное у датчика, — "
                            + "и проверь ещё раз. Если разница осталась, закрой приложение из «Недавних» и повтори."));
        } else {
            r.open.add(ok("Учёт шагов", "Счётчик прибавил " + Shop.money((int) delta)
                    + " шагов с начала суток · в игре: " + Shop.money(shown) + "."));
        }

        // 4. время и дата: скачок времени ломает деление шагов по дням
        String clock = Steps.clockNote(ctx);
        if (clock.length() == 0) {
            r.open.add(ok("Дата и время телефона", "Скачков времени не замечено."));
        } else {
            r.open.add(warn("Дата и время телефона", "Замечен скачок: " + clock + ". "
                            + "Шаги за такие дни могли перемешаться между датами.",
                    "Включи автоматическую дату и время: Настройки → Система → Дата и время."));
        }

        // 5. журнал замеров: есть ли из чего вообще считать
        long lastSync = p.getLong("last_step_sync", 0L);
        String lastBg = lastSync == 0 ? "ещё не было" : ago(System.currentTimeMillis() - lastSync);
        int count = entries.size();
        r.open.add(ok("Журнал замеров", count == 0
                ? "Записей пока нет — приложение ещё не забрало ни одного замера."
                : count + " " + Ui.plural(count, "запись", "записи", "записей")
                        + " · последний замер: " + lastBg + "."));
    }

    // -------------------------------------------------- когда приложение закрыто

    private static void closed(Context ctx, Report r, SharedPreferences p) {
        // 1. будильник замера
        if (pending(ctx, 1, SyncReceiver.class)) {
            r.closed.add(ok("Будильник замера",
                    "Стоит: примерно раз в 15 минут приложение забирает шаги, даже когда телефон спит."));
        } else {
            r.closed.add(bad("Будильник замера",
                    "Не стоит: пока приложение закрыто, шаги забирать нечем — они придут только при открытии.",
                    "Открой приложение заново — будильник ставится при каждом запуске. Если не помогло, "
                            + "проверь ограничения батареи выше."));
        }

        // 2. будильники полуночи: основной (будильник-часы) и страховочные замеры
        boolean midnightMain = pending(ctx, AlarmScheduler.RC_MIDNIGHT, MidnightReceiver.class);
        boolean midnightBackups = true;
        for (int rc : AlarmScheduler.RC_MIDNIGHT_BACKUPS) {
            if (!pending(ctx, rc, MidnightReceiver.class)) midnightBackups = false;
        }
        if (midnightMain && midnightBackups) {
            r.closed.add(ok("Будильник полуночи", "Стоят: основной замер в 00:00:05 (будильник-часы, "
                    + "сон телефона его не откладывает) и страховочные в 00:01, 00:05 и 00:15."));
        } else if (midnightMain) {
            r.closed.add(warn("Будильник полуночи", "Основной замер в 00:00:05 стоит, но не все страховочные "
                            + "(00:01, 00:05, 00:15) на месте.",
                    "Открой приложение заново — будильники ставятся при каждом запуске."));
        } else {
            r.closed.add(warn("Будильник полуночи", "Основной замер не стоит: день закроется не ровно в полночь, "
                            + "и первые шаги нового дня могут попасть во вчерашний.",
                    "Открой приложение заново и проверь снова."));
        }

        // 2а. короткая ночная вахта: живой слушатель датчика с 23:55 до 00:10
        if (pending(ctx, AlarmScheduler.RC_NIGHT_WATCH, NightWatchReceiver.class)) {
            r.closed.add(ok("Ночной слушатель", "Запланирован с 23:55 до 00:10: в это время шаги пишутся "
                    + "со своим временем, а в полночь ставится якорь. "
                    + (NightWatchService.isRunning ? "Сейчас вахта идёт."
                            : "Постоянной службой это не является — остальное время приложение не висит в фоне.")));
        } else {
            r.closed.add(warn("Ночной слушатель", "Не запланирован на 23:55: остаются основной и страховочные "
                            + "замеры, но живого слушателя у полуночи не будет.",
                    "Открой приложение заново — ночная вахта ставится при каждом запуске."));
        }

        // 3. периодическая задача JobScheduler
        boolean job = false;
        try {
            JobScheduler js = (JobScheduler) ctx.getSystemService(Context.JOB_SCHEDULER_SERVICE);
            if (js != null) job = js.getPendingJob(SyncJobService.JOB_ID) != null;
        } catch (Exception ignored) { }
        r.closed.add(job
                ? ok("Периодическая задача", "Задача замера в очереди — второй канал замеров работает.")
                : warn("Периодическая задача", "Задачи замера нет в очереди. Сам по себе это не страшно: "
                        + "работает будильник выше, но запаса нет.",
                        "Открой приложение заново — задача ставится при каждом запуске."));

        // 4. как давно приходил замер по будильнику
        long lastSync = p.getLong("last_step_sync", 0L);
        if (lastSync == 0L) {
            r.closed.add(ok("Последний замер", "Ещё ни разу. Первый придёт примерно через 15 минут "
                    + "после запуска приложения."));
        } else {
            long age = System.currentTimeMillis() - lastSync;
            if (age < 45 * 60000L) {
                r.closed.add(ok("Последний замер", "Был " + ago(age) + " назад — замеры идут по расписанию."));
            } else if (age < 6 * 3600000L) {
                r.closed.add(warn("Последний замер", "Был " + ago(age) + " назад. Похоже, "
                                + "телефон стал реже будить приложение.",
                        "Проверь «Экономию заряда» и «Строгий режим батареи» в разделе «Разрешения»."));
            } else {
                r.closed.add(bad("Последний замер", "Был " + ago(age) + " назад. "
                                + "Столько телефон не будил приложение — шаги в закрытом приложении не считались.",
                        "Скорее всего телефон усыпляет приложение: сними ограничения в настройках батареи "
                                + "и включи автозапуск (подсказки внизу). Если телефон был выключен — это нормально."));
            }
        }

        // 5. живое уведомление (служба) — необязательный режим
        boolean serviceOn = Steps.serviceEnabled(ctx);
        if (serviceOn) {
            r.closed.add(Steps.isServiceRunning
                    ? ok("Живое уведомление", "Включено, служба работает: шаги обновляются на экране без задержки.")
                    : warn("Живое уведомление", "Включено, но служба сейчас не работает — телефон мог её остановить.",
                            "Открой приложение: служба поднимется сама. Если повторяется — проверь «Экономию заряда»."));
        } else {
            r.closed.add(ok("Живое уведомление", "Выключено — так задумано: приложению не нужно висеть уведомлением, "
                    + "шаги оно забирает по будильникам."));
        }

        // 6. сервер: без согласия не работают рейтинги, друзья и копия
        boolean agreed = ConsentActivity.agreed(ctx);
        r.closed.add(agreed
                ? ok("Сервер (рейтинги, друзья)", "Согласие на обработку данных есть — рейтинги и друзья работают.")
                : warn("Сервер (рейтинги, друзья)", "Согласия на обработку данных нет: рейтинги, друзья и резервная копия "
                        + "не работают. На подсчёт шагов это не влияет.",
                        "Настройки → «Политика конфиденциальности» → согласие."));
    }

    // -------------------------------------------------------------- сведения о телефоне

    private static void deviceInfo(Context ctx, Report r, Sensor counter) {
        r.device.add(new String[]{"Телефон", Build.MANUFACTURER + " " + Build.MODEL + " (" + Build.DEVICE + ")"});
        r.device.add(new String[]{"Система", "Android " + Build.VERSION.RELEASE + " · API " + Build.VERSION.SDK_INT});
        r.device.add(new String[]{"Процессор", abi()});

        String app = "—";
        try {
            PackageInfo pi = ctx.getPackageManager().getPackageInfo(ctx.getPackageName(), 0);
            String vn = pi.versionName == null ? "?" : pi.versionName;
            int vc = pi.versionCode;
            app = vn + " (" + vc + ")" + (AppFlavor.STORE ? " · из RuStore" : " · для GitHub");
        } catch (Exception ignored) { }
        r.device.add(new String[]{"Приложение", app});

        if (counter != null) {
            String fifo = counter.getFifoMaxEventCount() > 0
                    ? " · буфер " + counter.getFifoMaxEventCount() : " · буфера нет";
            r.device.add(new String[]{"Датчик шагов", counter.getName() + " / " + counter.getVendor() + fifo});
        } else {
            r.device.add(new String[]{"Датчик шагов", "нет в системе"});
        }

        try {
            int w = ctx.getResources().getDisplayMetrics().widthPixels;
            int h = ctx.getResources().getDisplayMetrics().heightPixels;
            float d = ctx.getResources().getDisplayMetrics().density;
            r.device.add(new String[]{"Экран", w + "×" + h + " · плотность " + String.format(Locale.US, "%.2f", d)});
        } catch (Exception ignored) { }

        r.device.add(new String[]{"Батарея", battery(ctx)});

        try {
            ActivityManager am = (ActivityManager) ctx.getSystemService(Context.ACTIVITY_SERVICE);
            if (am != null) {
                ActivityManager.MemoryInfo mi = new ActivityManager.MemoryInfo();
                am.getMemoryInfo(mi);
                r.device.add(new String[]{"Память", mb(mi.availMem) + " свободно из " + mb(mi.totalMem)});
            }
        } catch (Exception ignored) { }

        try {
            StatFs st = new StatFs(ctx.getFilesDir().getAbsolutePath());
            r.device.add(new String[]{"Хранилище", mb(st.getAvailableBytes()) + " свободно"});
        } catch (Exception ignored) { }

        r.device.add(new String[]{"Хранилище приложения", journalSize(ctx)});

        SimpleDateFormat f = new SimpleDateFormat("dd.MM.yyyy HH:mm", Locale.US);
        TimeZone tz = TimeZone.getDefault();
        int off = tz.getOffset(System.currentTimeMillis()) / 60000;
        r.device.add(new String[]{"Часы телефона", f.format(new Date()) + " · " + tz.getID()
                + " (" + (off >= 0 ? "+" : "") + off + " мин)"});
        r.device.add(new String[]{"Без перезагрузки", uptime()});
    }

    private static String abi() {
        try {
            if (Build.SUPPORTED_ABIS != null && Build.SUPPORTED_ABIS.length > 0) return Build.SUPPORTED_ABIS[0];
        } catch (Exception ignored) { }
        return "—";
    }

    private static String battery(Context ctx) {
        try {
            PowerManager pm = (PowerManager) ctx.getSystemService(Context.POWER_SERVICE);
            boolean save = pm != null && pm.isPowerSaveMode();
            Intent b = ctx.registerReceiver(null, new IntentFilter(Intent.ACTION_BATTERY_CHANGED));
            int level = b == null ? -1 : b.getIntExtra(BatteryManager.EXTRA_LEVEL, -1);
            int scale = b == null ? -1 : b.getIntExtra(BatteryManager.EXTRA_SCALE, -1);
            int status = b == null ? -1 : b.getIntExtra(BatteryManager.EXTRA_STATUS, -1);
            boolean charging = status == BatteryManager.BATTERY_STATUS_CHARGING
                    || status == BatteryManager.BATTERY_STATUS_FULL;
            int pct = (level < 0 || scale <= 0) ? -1 : Math.round(100f * level / scale);
            return (pct >= 0 ? pct + "%" : "уровень неизвестен")
                    + (charging ? " · заряжается" : " · от батареи")
                    + (save ? " · экономия энергии включена" : " · экономия энергии выключена");
        } catch (Exception e) {
            return "не удалось прочитать";
        }
    }

    private static String uptime() {
        long ms = SystemClock.elapsedRealtime();
        long h = ms / 3600000L;
        long m = (ms % 3600000L) / 60000L;
        if (h <= 0) return m + " мин";
        return h + " ч " + m + " мин";
    }

    private static String journalSize(Context ctx) {
        try {
            java.io.File f = new java.io.File(ctx.getFilesDir(), "journal.txt");
            if (!f.exists()) return "журнала замеров пока нет";
            return "журнал замеров " + Math.max(1, Math.round(f.length() / 1024f)) + " КБ";
        } catch (Exception e) {
            return "—";
        }
    }

    // ---------------------------------------------------------------- подсказки

    /**
     * У производителей свои названия для автозапуска и «без ограничений» —
     * без подсказки человек просто не найдёт эти пункты.
     */
    private static void tips(Context ctx, Report r) {
        String m = "";
        try {
            m = (Build.MANUFACTURER == null ? "" : Build.MANUFACTURER).toLowerCase(Locale.US);
        } catch (Exception ignored) { }

        if (m.contains("honor") || m.contains("huawei")) {
            r.tips.add("HONOR/Huawei: Настройки → Батарея → Запуск приложений → ШагоСад → "
                    + "«Управлять вручную»: включи три переключателя.");
            r.tips.add("Это разрешения телефона будить приложение, а не уведомление ШагоСада: "
                    + "постоянное уведомление приложению не нужно.");
        } else if (m.contains("xiaomi") || m.contains("redmi") || m.contains("poco")) {
            r.tips.add("Xiaomi/Redmi/POCO: Настройки → Приложения → ШагоСад → Автозапуск — включить.");
            r.tips.add("Батарея → «Без ограничений»; и закрепи приложение в «Недавних» (долгое нажатие → замок).");
        } else if (m.contains("samsung")) {
            r.tips.add("Samsung: Настройки → Уход за устройством → Батарея → Ограничения → "
                    + "убери ШагоСад из «Спящих приложений» и «Приложений в глубоком сне».");
        } else if (m.contains("oppo") || m.contains("realme") || m.contains("oneplus")) {
            r.tips.add("OPPO/realme/OnePlus: Настройки → Батарея → ШагоСад → «Разрешить фоновую активность»; "
                    + "плюс «Диспетчер приложений» → Автозапуск.");
        } else if (m.contains("vivo") || m.contains("iqoo")) {
            r.tips.add("vivo/iQOO: Настройки → Батарея → «Высокая фоновая активность» для ШагоСада; "
                    + "iManager → Автозапуск.");
        } else if (m.contains("meizu")) {
            r.tips.add("Meizu: Настройки → Энергосбережение → «Фоновая работа приложений» → ШагоСад — разрешить.");
        } else if (m.contains("tecno") || m.contains("infinix") || m.contains("itel")) {
            r.tips.add("TECNO/Infinix: Phone Master → Автозапуск → включить ШагоСаду; "
                    + "Батарея → «Без ограничений».");
        } else if (m.contains("motorola") || m.contains("nokia") || m.contains("sony") || m.contains("google")) {
            r.tips.add("Чистый Android: Настройки → Приложения → ШагоСад → Батарея → «Без ограничений». "
                    + "Больше ничего настраивать не нужно.");
        } else {
            r.tips.add("Настройки телефона → Приложения → ШагоСад → Батарея: выбери «Без ограничений» "
                    + "(название зависит от телефона: «Не ограничивать»).");
        }

        r.tips.add("Если телефон «чистили» ускорителем или антивирусом — проверь, не стоит ли ШагоСад "
                + "в списке приложений, которые «останавливаются» при очистке.");
    }

    // ------------------------------------------------------------ мелкие помощники

    private static Check ok(String title, String detail) {
        return new Check(OK, title, detail, "");
    }

    private static Check warn(String title, String detail, String hint) {
        return new Check(WARN, title, detail, hint);
    }

    private static Check bad(String title, String detail, String hint) {
        return new Check(BAD, title, detail, hint);
    }

    /** Стоит ли будильник приложения (не создавая его). */
    private static boolean pending(Context ctx, int requestCode, Class<?> receiver) {
        try {
            Intent i = new Intent(ctx, receiver);
            PendingIntent pi = PendingIntent.getBroadcast(ctx, requestCode, i,
                    PendingIntent.FLAG_NO_CREATE | PendingIntent.FLAG_IMMUTABLE);
            return pi != null;
        } catch (Exception e) {
            return false;
        }
    }

    /**
     * Живой замер датчика без записи в журнал: сколько событий пришло за ms
     * и последнее значение. Возвращает {событий, raw} или {0, -1}.
     */
    private static long[] live(Context ctx, SensorManager sm, Sensor sensor, boolean perm, long ms) {
        if (sm == null || sensor == null || !perm) return new long[]{0, -1};
        final List<long[]> got = new ArrayList<>();
        final CountDownLatch done = new CountDownLatch(1);
        SensorEventListener l = new SensorEventListener() {
            @Override public void onSensorChanged(SensorEvent e) {
                if (e == null || e.values == null || e.values.length == 0) return;
                synchronized (got) { got.add(new long[]{Math.round(e.values[0])}); }
            }
            @Override public void onAccuracyChanged(Sensor s, int a) { }
        };
        boolean registered = false;
        try {
            registered = sm.registerListener(l, sensor, SensorManager.SENSOR_DELAY_NORMAL);
            done.await(ms, TimeUnit.MILLISECONDS);
        } catch (Exception ignored) {
        } finally {
            if (registered) {
                try { sm.unregisterListener(l); } catch (Exception ignored) { }
            }
        }
        synchronized (got) {
            if (got.isEmpty()) return new long[]{0, -1};
            return new long[]{got.size(), got.get(got.size() - 1)[0]};
        }
    }

    /**
     * Сколько шагов датчик отдал с начала сегодняшнего дня: разница между
     * самым ранним и самым свежим значением в журнале. −1 — сравнивать не с чем.
     */
    private static long sensorTodayDelta(List<long[]> entries) {
        if (entries == null || entries.isEmpty()) return -1;
        String day = Steps.today();
        long min = Long.MAX_VALUE, max = Long.MIN_VALUE;
        int n = 0;
        for (long[] e : entries) {
            if (e == null || e.length < 3) continue;
            if (!day.equals(Steps.dayOf(e[0]))) continue;
            min = Math.min(min, e[2]);
            max = Math.max(max, e[2]);
            n++;
        }
        if (n < 2) return -1;
        return Math.max(0, max - min);
    }

    /** «5 минут», «3 часа», «2 дня». */
    private static String ago(long ms) {
        if (ms < 0) ms = 0;
        long min = ms / 60000L;
        if (min < 1) return "меньше минуты";
        if (min < 60) return min + " " + Ui.plural((int) min, "минуту", "минуты", "минут");
        long h = min / 60;
        if (h < 24) return h + " " + Ui.plural((int) h, "час", "часа", "часов");
        long d = h / 24;
        return d + " " + Ui.plural((int) d, "день", "дня", "дней");
    }

    private static String mb(long bytes) {
        if (bytes <= 0) return "0 МБ";
        long mb = bytes / (1024L * 1024L);
        if (mb >= 1024) return String.format(Locale.US, "%.1f ГБ", bytes / (1024.0 * 1024.0 * 1024.0));
        return mb + " МБ";
    }
}
