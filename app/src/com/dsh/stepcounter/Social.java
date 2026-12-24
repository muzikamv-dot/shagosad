package com.dsh.stepcounter;

import android.content.Context;
import android.content.pm.PackageInfo;
import android.content.pm.PackageManager;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.os.Handler;
import android.os.Looper;
import android.provider.Settings;
import android.util.Base64;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * Связь с сервером ШагоСада: рейтинги и друзья.
 *
 * Сервер — свой, на телефоне (Homedroid → Caddy → /shagosad/), а не облако.
 * Два равноправных адреса к одному серверу: наш домен и Tailscale. Работаем
 * через тот, что жив сейчас; маршрут передаётся полем `r` в теле.
 * Все запросы идут в фоновом потоке, ответ — в главном (чтобы можно было сразу в UI).
 * Без сети ничего не падает: возвращается понятная ошибка.
 */
public final class Social {

    /**
     * Два адреса к одному и тому же серверу на телефоне, равноправные.
     * Перед делом проверяем службу /health у основного; молчит — работаем
     * через резервный. Метка канала рядом с «обновлено N мин назад» говорит,
     * какой дорогой ушёл счёт.
     */
    public static final String[] ENDPOINTS = {
            "https://shagosad.e-langie.ru/shagosad/",        // [ОК] — наш домен
            "https://homedroid.taila642ca.ts.net/shagosad/"  // [РК] — Tailscale
    };
    /** Короткие метки каналов: в интерфейсе пишем в квадратных скобках. */
    private static final String[] LABELS = { "[ОК]", "[РК]" };
    /** Старые метки в сохранении: переименование 13.12.2026 — [КО]→[ОК], [КР]→[РК]. */
    private static final String[] OLD_LABELS = { "[КО]", "[КР]" };
    /** Доступен ли основной адрес: null — ещё не проверяли в этом запуске. */
    private static volatile Boolean mainAlive = null;
    /** Через какой канал ушёл последний удачный запрос: -1 — ни одного. */
    private static volatile int lastChannel = -1;
    private static final Object PROBE = new Object();
    private static boolean probeRunning = false;
    /** Сколько ждём проверку канала перед первой отправкой: ответ быстрый, но не мгновенный. */
    private static final long PROBE_WAIT_MS = 6000L;

    private static final String PREFS = "social";
    private static final String KEY_ID = "garden_id";
    private static final String KEY_SECRET = "garden_secret";
    private static final String KEY_DEVICE = "device_key";
    /** Когда счёт последний раз успешно ушёл (мс). */
    private static final String KEY_PUSH_AT = "push_at";
    /** Отпечаток отправленных чисел: если не изменился, сеть не тревожим. */
    private static final String KEY_PUSH_SIG = "push_sig";
    /** Отпечаток фото, которое уже лежит на сервере. */
    private static final String KEY_PHOTO_HASH = "photo_hash";
    /** Каким каналом счёт уходил последний раз: переживает перезапуск. */
    private static final String KEY_CHANNEL = "last_channel";
    /** После полного сброса следующий /register обязан создать новый сад. */
    private static final String KEY_FORCE_NEW = "force_new";
    /** Очередь старых садов, которые надо удалить с сервера (id|secret). */
    private static final String CLEANUP_PREFS = "social_cleanup";
    private static final String KEY_PENDING_DELETE = "pending_delete";
    /** Сколько помощей соседей уже применено к этому саду (helpSeen сервера). */
    private static final String KEY_HELP_SEEN = "help_seen";
    /** Чаще раза в минуту не отправляем: замеры и так идут раз в 15 минут. */
    private static final long PUSH_MIN_GAP_MS = 60 * 1000L;
    /** Даже без изменений — пульс раз в полчаса, чтобы в рейтинге была свежая отметка. */
    private static final long PUSH_HEARTBEAT_MS = 30 * 60 * 1000L;
    private static final Object ENSURE_LOCK = new Object();
    private static volatile boolean bindTried = false;
    /** Живые HTTP-соединения: отзыв согласия обрывает и уже начатые запросы. */
    private static final java.util.Set<HttpURLConnection> ACTIVE =
            Collections.synchronizedSet(new java.util.HashSet<HttpURLConnection>());
    /** Поколение аккаунта: сброс увеличивает его, старые сетевые ответы не пишут префы. */
    private static final java.util.concurrent.atomic.AtomicLong GENERATION =
            new java.util.concurrent.atomic.AtomicLong();
    /** Сериализует сброс аккаунта и запись id/секрета: проверка поколения и apply — под одним замком. */
    private static final Object ACCOUNT_LOCK = new Object();

    private static final Handler MAIN = new Handler(Looper.getMainLooper());

    /** Друг из облака. */
    public static class Friend {
        public String code = "";
        public String nick = "";
        public int flowers;
        public int steps;
        public String avatar = "";
        public int frame;
        public String photo = "";
        public int value;
        public int today;
        public long updated;
        public String model = "";
        /** Каким каналом сад прислал счёт: «ko» — основной, «kr» — резервный. */
        public String channel = "";
        public boolean anomaly;
        public boolean self;
        /** Сколько сорняков на грядке по данным сервера (0..2). */
        public int weeds;
        /** Публичный номер сада для помощи соседу (не код для друзей). */
        public String pid = "";
    }

    /** Общий ответ: либо данные, либо текст ошибки. */
    public interface Callback {
        void done(boolean ok, String error);
    }

    public interface FriendsCallback {
        void done(List<Friend> rows, String error);
    }

    public interface TopCallback {
        void done(List<Friend> rows, String error);
    }

    /** Ответ на отправку счёта: помощь соседей, которую надо применить к саду. */
    public interface PushCallback {
        void done(int helpApplied, int helpSeen);
    }

    /** Ответ на помощь соседу: ok, сколько сорняков осталось, текст ошибки. */
    public interface HelpCallback {
        void done(boolean ok, int left, String error);
    }

    private Social() { }

    private static boolean allowed(Context c) {
        return c != null && ConsentActivity.agreed(c);
    }

    // ---------------------------------------------------------------- ключи сада

    public static String gardenId(Context c) {
        return c.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getString(KEY_ID, "");
    }

    public static void forget(Context c) {
        synchronized (ACCOUNT_LOCK) {
            GENERATION.incrementAndGet();
            c.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().clear().commit();
            bindTried = false;
        }
    }

    static long accountGeneration() {
        return GENERATION.get();
    }

    private static void enqueuePendingDelete(Context c, String id, String secret) {
        if (id == null || id.isEmpty() || secret == null || secret.isEmpty()) return;
        android.content.SharedPreferences q =
                c.getSharedPreferences(CLEANUP_PREFS, Context.MODE_PRIVATE);
        java.util.Set<String> old = new java.util.HashSet<>(
                q.getStringSet(KEY_PENDING_DELETE, new java.util.HashSet<String>()));
        old.add(id + "|" + secret);
        q.edit().putStringSet(KEY_PENDING_DELETE, old).commit();
    }

    /** Обрыв всех сетевых запросов при отзыве согласия. */
    public static void abortNetwork() {
        java.util.List<HttpURLConnection> copy;
        synchronized (ACTIVE) { copy = new ArrayList<>(ACTIVE); }
        for (HttpURLConnection c : copy) {
            try { c.disconnect(); } catch (Exception ignored) { }
        }
    }

    /**
     * Полный сброс: отцепляем старый облачный сад и запоминаем его для удаления.
     * Новый сад создаётся с forceNew, иначе сервер вернул бы старую запись.
     */
    public static void resetForNewGarden(Context c) {
        synchronized (ACCOUNT_LOCK) {
            android.content.SharedPreferences p =
                    c.getSharedPreferences(PREFS, Context.MODE_PRIVATE);
            String id = p.getString(KEY_ID, "");
            String secret = p.getString(KEY_SECRET, "");
            enqueuePendingDelete(c, id, secret);
            // Поколение и очистка — одной критической секцией с записью ответов сети.
            GENERATION.incrementAndGet();
            p.edit().clear().putBoolean(KEY_FORCE_NEW, true).commit();
            bindTried = false;
        }
        clearTopCache(c);
        retryPendingDeletions(c);
    }

    /** Удалить с сервера старые сады после сброса (повторяем, пока не получится). */
    private static void retryPendingDeletions(final Context c) {
        if (!allowed(c)) return;
        final android.content.SharedPreferences q =
                c.getSharedPreferences(CLEANUP_PREFS, Context.MODE_PRIVATE);
        final java.util.Set<String> pending = new java.util.HashSet<>(
                q.getStringSet(KEY_PENDING_DELETE, new java.util.HashSet<String>()));
        if (pending.isEmpty()) return;
        background(new Runnable() {
            @Override public void run() {
                java.util.Set<String> done = new java.util.HashSet<>();
                for (String item : pending) {
                    if (!allowed(c)) return;
                    String[] parts = item.split("\\|", 2);
                    if (parts.length != 2) { done.add(item); continue; }
                    try {
                        JSONObject body = new JSONObject();
                        body.put("r", "garden/delete");
                        body.put("id", parts[0]);
                        body.put("secret", parts[1]);
                        JSONObject res = post(c, body);
                        if (res != null && (!res.has("error")
                                || "not_found".equals(res.optString("error")))) {
                            done.add(item);
                        }
                    } catch (Exception ignored) { }
                }
                if (done.isEmpty()) return;
                java.util.Set<String> left = new java.util.HashSet<>(
                        q.getStringSet(KEY_PENDING_DELETE, new java.util.HashSet<String>()));
                left.removeAll(done);
                q.edit().putStringSet(KEY_PENDING_DELETE, left).apply();
            }
        });
    }

    /** Имя набора настроек. В резервную копию секреты сада больше не попадают. */
    static String prefsName() {
        return PREFS;
    }

    private static String sha256(String s) {
        try {
            MessageDigest md = MessageDigest.getInstance("SHA-256");
            byte[] d = md.digest(s.getBytes(StandardCharsets.UTF_8));
            StringBuilder sb = new StringBuilder(d.length * 2);
            for (byte b : d) sb.append(String.format("%02x", b & 0xff));
            return sb.toString();
        } catch (Exception e) {
            return "";
        }
    }

    /**
     * Стабильный хеш телефона: ANDROID_ID + подпись APK + package.
     * На Android 8+ ANDROID_ID не меняется при переустановке с той же подписью,
     * поэтому сервер находит прежний сад, а не регистрирует новый.
     * Наружу уходит только SHA-256, без самого ANDROID_ID.
     */
    static String deviceKey(Context c) {
        android.content.SharedPreferences p =
                c.getSharedPreferences(PREFS, Context.MODE_PRIVATE);
        String saved = p.getString(KEY_DEVICE, "");
        if (saved != null && !saved.isEmpty()) return saved;
        String androidId = "";
        try {
            androidId = Settings.Secure.getString(c.getContentResolver(), Settings.Secure.ANDROID_ID);
        } catch (Exception ignored) { }
        String cert = "";
        try {
            PackageInfo pi = c.getPackageManager().getPackageInfo(
                    c.getPackageName(), PackageManager.GET_SIGNATURES);
            if (pi != null && pi.signatures != null && pi.signatures.length > 0
                    && pi.signatures[0] != null) {
                cert = sha256(new String(pi.signatures[0].toByteArray(), StandardCharsets.ISO_8859_1));
            }
        } catch (Exception ignored) { }
        String key = sha256((androidId == null ? "" : androidId) + "|" + cert + "|"
                + c.getPackageName() + "|shagosad-device-v1");
        p.edit().putString(KEY_DEVICE, key).apply();
        return key;
    }

    /**
     * Модель телефона для сводки игрока: «HONOR PTP-N49 · Android 14».
     * В карточку попадают только бренд, модель и версия системы — это
     * не ANDROID_ID и не отпечаток устройства.
     */
    public static String deviceName() {
        String maker = android.os.Build.MANUFACTURER == null
                ? "" : android.os.Build.MANUFACTURER.trim();
        String model = android.os.Build.MODEL == null ? "" : android.os.Build.MODEL.trim();
        String rel = android.os.Build.VERSION.RELEASE == null
                ? "" : android.os.Build.VERSION.RELEASE.trim();
        String name = model;
        if (!maker.isEmpty() && !model.toLowerCase(java.util.Locale.ROOT)
                .startsWith(maker.toLowerCase(java.util.Locale.ROOT))) {
            name = (maker + " " + model).trim();
        }
        if (!rel.isEmpty()) name = (name + " · Android " + rel).trim();
        return name.length() > 40 ? name.substring(0, 40).trim() : name;
    }

    /**
     * Регистрирует сад, если кода ещё нет. synchronized: два одновременных
     * вызова не должны создать два сада (именно так 23.11.2026 появились
     * два «Садовника» в одну секунду).
     */
    public static String ensure(Context c, String nick) {
        if (!allowed(c)) return null;
        synchronized (ENSURE_LOCK) {
            final long generation;
            final String id;
            synchronized (ACCOUNT_LOCK) {
                generation = GENERATION.get();
                id = gardenId(c);
            }
            if (id != null && !id.isEmpty()) return id;
            try {
                JSONObject body = new JSONObject();
                body.put("r", "register");
                body.put("device", deviceKey(c));
                android.content.SharedPreferences p =
                        c.getSharedPreferences(PREFS, Context.MODE_PRIVATE);
                boolean forceNew = p.getBoolean(KEY_FORCE_NEW, false);
                if (forceNew) body.put("forceNew", true);
                String n = (nick == null || nick.trim().isEmpty())
                        ? ("Садовник #" + (1000 + new java.util.Random().nextInt(9000)))
                        : nick.trim();
                body.put("nick", n);
                JSONObject res = post(c, body);
                if (res == null) return null;
                String newId = res.optString("id", "");
                String secret = res.optString("secret", "");
                if (newId.isEmpty() || secret.isEmpty()) return null;
                boolean saved = false;
                synchronized (ACCOUNT_LOCK) {
                    if (generation == GENERATION.get() && allowed(c)) {
                        android.content.SharedPreferences.Editor ed = p.edit()
                                .putString(KEY_ID, newId)
                                .putString(KEY_SECRET, secret);
                        if (forceNew) ed.remove(KEY_FORCE_NEW);
                        // commit, а не apply: точка линеаризации с resetForNewGarden
                        saved = ed.commit();
                    }
                }
                if (!saved) {
                    // Пока шёл запрос, был сброс/отзыв/ошибка записи: старый id в новые
                    // настройки не пишем, а созданный на сервере сад ставим в очередь удаления.
                    enqueuePendingDelete(c, newId, secret);
                    retryPendingDeletions(c);
                    return null;
                }
                return newId;
            } catch (Exception e) {
                return null;
            }
        }
    }

    /**
     * Привязывает существующий сад к телефону. Если сервер говорит
     * not_found — сад удалён: забываем старый id/secret (deviceKey остаётся),
     * регистрируем новый сад и продолжаем без ошибки на экране.
     */
    private static void bindExisting(final Context c, final String nick, final Runnable after) {
        if (bindTried) {
            if (after != null) MAIN.post(after);
            return;
        }
        bindTried = true;
        final long generation;
        final String id;
        final String secret;
        synchronized (ACCOUNT_LOCK) {
            generation = GENERATION.get();
            id = gardenId(c);
            secret = c.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
                    .getString(KEY_SECRET, "");
        }
        if (id == null || id.isEmpty() || secret == null || secret.isEmpty()) {
            if (after != null) MAIN.post(after);
            return;
        }
        background(new Runnable() {
            @Override public void run() {
                boolean retry = false;
                try {
                    JSONObject body = new JSONObject();
                    body.put("r", "bind");
                    body.put("id", id);
                    body.put("secret", secret);
                    body.put("device", deviceKey(c));
                    JSONObject res = post(c, body);
                    boolean same = generation == GENERATION.get() && allowed(c);
                    if (res == null) {
                        retry = same;                  // сеть, не трогаем сад
                    } else if ("not_found".equals(res.optString("error", ""))) {
                        // Сада на сервере больше нет — регистрируем новый.
                        boolean removed = false;
                        synchronized (ACCOUNT_LOCK) {
                            if (generation == GENERATION.get() && allowed(c)) {
                                removed = c.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit()
                                        .remove(KEY_ID).remove(KEY_SECRET).commit();
                            }
                        }
                        if (!removed) return;      // уже сброшен/новый сад — не трогаем
                        if (ensure(c, nick) == null) {
                            retry = generation == GENERATION.get() && allowed(c);
                        }
                    } else if (res.has("error")) {
                        retry = same;                  // auth/route — не плодим сады
                    }
                } catch (Exception e) {
                    retry = true;
                } finally {
                    if (retry) bindTried = false;
                    if (after != null && generation == GENERATION.get()) MAIN.post(after);
                }
            }
        });
    }

    // ---------------------------------------------------------------- отправка счёта

    /** Регистрация сада в фоне: сеть нельзя трогать в главном потоке. */
    public static void ensureAsync(final Context c, final String nick, final Runnable after) {
        if (!allowed(c)) return;
        retryPendingDeletions(c);
        String id = gardenId(c);
        if (id != null && !id.isEmpty()) {
            bindExisting(c, nick, after);
            return;
        }
        background(new Runnable() {
            @Override public void run() {
                ensure(c, nick);
                if (after != null) MAIN.post(after);
            }
        });
    }

    /** Отправляет свой счёт (в фоне). Ничего не ломает, если сети нет. */
    public static void pushScore(final Context app, final GameState game) {
        pushScore(app, game, false, null, null);
    }

    /**
     * То же, но с ручным запуском: force обходит троттлинг (кнопка/свайп
     * «обновить» в рейтинге), after вызывается в UI-потоке по завершении
     * попытки — успешной или нет, чтобы экран мог перезапросить топ.
     */
    public static void pushScore(final Context app, final GameState game,
                                 final boolean force, final Runnable after) {
        pushScore(app, game, force, after, null);
    }

    /**
     * То же с ответом сервера: cb.done(helpApplied, helpSeen) вызывается в UI-потоке
     * после успешного принятия счёта. helpApplied — сколько сорняков срезали соседи
     * (применить к своему саду и только потом сохранить helpSeen), helpSeen — сколько
     * помощей уже учтено на сервере. Без cb помощь ждёт следующего возврата на главный
     * экран, чтобы не менять копию сада из фонового экрана.
     */
    public static void pushScore(final Context app, final GameState game,
                                 final boolean force, final Runnable after,
                                 final PushCallback cb) {
        if (app == null || game == null) { finishPush(after); finishPushCb(cb, 0, -1); return; }
        if (!allowed(app)) { finishPush(after); finishPushCb(cb, 0, -1); return; }
        final long generation;
        final String id;
        final String secret;
        synchronized (ACCOUNT_LOCK) {
            generation = GENERATION.get();
            id = gardenId(app);
            secret = app.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
                    .getString(KEY_SECRET, "");
        }
        if (id == null || id.isEmpty()) { finishPush(after); finishPushCb(cb, 0, -1); return; }
        if (secret == null || secret.isEmpty()) {
            finishPush(after); finishPushCb(cb, 0, -1); return;
        }

        background(new Runnable() {
            @Override public void run() {
                int resHelpApplied = 0;
                int resHelpSeen = -1;
                try {
                    if (!allowed(app) || generation != GENERATION.get()) return;
                    android.content.SharedPreferences p =
                            app.getSharedPreferences(PREFS, Context.MODE_PRIVATE);
                    long now = System.currentTimeMillis();
                    long last = p.getLong(KEY_PUSH_AT, 0);
                    if (!force && now - last < PUSH_MIN_GAP_MS) return;   // только что отправляли

                    // История по дням: сервер сам считает из неё сегодня, неделю и
                    // месяц. Поэтому после долгого молчания рейтинг догоняет, а не
                    // висит со старой суммой, посчитанной в момент отправки.
                    LinkedHashMap<String, Integer> days = Steps.mergedDays(app);
                    String sig = scoreSignature(app, game, days);
                    if (!force && sig.equals(p.getString(KEY_PUSH_SIG, ""))
                            && now - last < PUSH_HEARTBEAT_MS) {
                        return;                       // числа те же — сеть не тревожим
                    }

                    game.resetFlowerPeriods();
                    int flowers = totalFlowers(game);
                    // неделя — с понедельника, месяц — с 1-го числа (как в статистике)
                    int week = Steps.stepsThisWeek(app);
                    int month = Steps.stepsThisMonth(app);
                    JSONObject body = new JSONObject();
                    body.put("r", "score");
                    body.put("id", id);
                    body.put("secret", secret);
                    body.put("nick", game.nick);
                    body.put("flowers", flowers);
                    body.put("flowersWeek", Math.max(0, game.flowersWeek));
                    body.put("flowersMonth", Math.max(0, game.flowersMonth));
                    body.put("steps", week);
                    body.put("stepsWeek", week);
                    body.put("stepsMonth", month);
                    body.put("stepsAll", Math.max(game.totalSteps, month));
                    body.put("flowersAll", flowers);
                    body.put("localDate", Steps.today());
                    JSONObject daysJson = new JSONObject();
                    for (Map.Entry<String, Integer> e : days.entrySet()) {
                        Integer v = e.getValue();
                        if (v != null) daysJson.put(e.getKey(), Math.max(0, v));
                    }
                    body.put("days", daysJson);
                    int portrait = game.avatarImage >= 0 ? game.avatarImage : game.avatarLastArt;
                    body.put("portrait", portrait);
                    body.put("avatar", game.avatarImage >= 0
                            ? String.valueOf(game.avatarImage)
                            : (hasPhoto(app) ? "photo" : ""));
                    body.put("frame", game.avatarFrame);
                    // модель телефона: показывается в сводке игрока в рейтинге
                    body.put("model", deviceName());
                    // сорняки на грядке и сколько помощей соседей уже применено:
                    // по ним сервер отдаёт helpApplied для ещё не применённых помощей
                    body.put("weeds", Math.max(0, Math.min(2, game.weeds)));
                    body.put("helpSeen", helpSeen(app));
                    // номер попытки и время отправки: если тот же счёт придёт
                    // вторым каналом (ответ не дошёл), сервер отвергнет повтор
                    // и отдаст тот же результат — дважды запись не обновится
                    body.put("rid", UUID.randomUUID().toString());
                    body.put("sentAt", now);

                    // фото — 12 КБ: шлём только когда оно правда новое,
                    // иначе частые отправки выросли бы в трафик
                    String photoHash = "";
                    boolean photoCleared = false;
                    if (hasPhoto(app)) {
                        String current = id + ":" + photoFingerprint(app);
                        if (!current.equals(p.getString(KEY_PHOTO_HASH, ""))) {
                            String photo = photoBase64(app);
                            if (!photo.isEmpty()) {
                                body.put("photo", photo);
                                // запомним, только если правда отправили:
                                // иначе неудачная кодировка «запомнится» навсегда
                                photoHash = current;
                            }
                        }
                    } else {
                        // Фото удалили локально — явно сообщаем серверу очистить его.
                        body.put("photo", "");
                        photoCleared = !p.getString(KEY_PHOTO_HASH, "").isEmpty();
                    }

                    if (!allowed(app) || generation != GENERATION.get()) return;
                    JSONObject res = post(app, body);
                    if (res == null || res.has("error")) return;   // повторим на замере
                    boolean saved = false;
                    synchronized (ACCOUNT_LOCK) {
                        if (generation == GENERATION.get() && allowed(app)) {
                            android.content.SharedPreferences.Editor e = p.edit()
                                    .putLong(KEY_PUSH_AT, now)
                                    .putString(KEY_PUSH_SIG, sig);
                            if (!photoHash.isEmpty()) e.putString(KEY_PHOTO_HASH, photoHash);
                            if (photoCleared) e.remove(KEY_PHOTO_HASH);
                            saved = e.commit();
                        }
                    }
                    if (!saved) return;      // аккаунт сброшен, пока шёл запрос
                    resHelpApplied = res.optInt("helpApplied", 0);
                    resHelpSeen = res.optInt("helpSeen", -1);
                } catch (Exception ignored) { }
                finally {
                    final int ha = resHelpApplied;
                    final int hs = resHelpSeen;
                    if (generation == GENERATION.get()) MAIN.post(new Runnable() {
                        @Override public void run() {
                            finishPushCb(cb, ha, hs);
                            if (after != null) after.run();
                        }
                    });
                }
            }
        });
    }

    /** Сколько помощей соседей уже применено к этому саду (helpSeen сервера). */
    static int helpSeen(Context c) {
        return c.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getInt(KEY_HELP_SEEN, 0);
    }

    /** Запомнить helpSeen только после того, как помощь применена к саду. */
    public static void saveHelpSeen(Context c, int n) {
        c.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit()
                .putInt(KEY_HELP_SEEN, Math.max(0, n)).apply();
    }

    /** Сообщаем экрану, что попытка отправки закончилась (в UI-потоке). */
    private static void finishPush(final Runnable after) {
        if (after != null) MAIN.post(after);
    }

    private static void finishPushCb(final PushCallback cb, final int helpApplied,
                                     final int helpSeen) {
        if (cb == null) return;
        MAIN.post(new Runnable() {
            @Override public void run() { cb.done(helpApplied, helpSeen); }
        });
    }

    /** Отпечаток чисел, которые уходят на сервер: по нему видно, менять ли что-то. */
    private static String scoreSignature(Context app, GameState game,
                                         LinkedHashMap<String, Integer> days) {
        StringBuilder sb = new StringBuilder();
        sb.append(totalFlowers(game)).append('|')
                .append(game.flowersWeek).append('|')
                .append(game.flowersMonth).append('|')
                .append(game.totalSteps).append('|')
                .append(game.avatarImage).append('|')
                .append(game.avatarFrame).append('|')
                .append(game.avatarLastArt).append('|')
                .append(game.weeds).append('|');
        sb.append(game.nick).append('|');
        for (Map.Entry<String, Integer> e : days.entrySet()) {
            sb.append(e.getKey()).append('=').append(e.getValue()).append(',');
        }
        // модель в отпечатке: после обновления приложения счёт уйдёт сразу,
        // а не через полчаса пульса — иначе карточка осталась бы без модели
        sb.append('|').append(deviceName());
        sb.append('|').append(photoFingerprint(app));
        return sha256(sb.toString());
    }

    /** Хеш файла фото: позволяет понять, новое ли оно, не кодируя его в base64. */
    private static String photoFingerprint(Context c) {
        File f = new File(c.getFilesDir(), "avatar.png");
        if (!f.exists()) return "";
        InputStream in = null;
        try {
            MessageDigest md = MessageDigest.getInstance("SHA-256");
            in = new java.io.FileInputStream(f);
            byte[] buf = new byte[8192];
            int n;
            while ((n = in.read(buf)) > 0) md.update(buf, 0, n);
            byte[] d = md.digest();
            StringBuilder sb = new StringBuilder(d.length * 2);
            for (byte b : d) sb.append(String.format("%02x", b & 0xff));
            return sb.toString();
        } catch (Exception e) {
            return "";
        } finally {
            try { if (in != null) in.close(); } catch (Exception ignored) { }
        }
    }

    /** Сколько цветов выращено всего — то, что показываем в рейтинге. */
    static int totalFlowers(GameState g) {
        // у старых садов счётчик мог остаться нулевым, а открытые виды есть —
        // поэтому берём большее из двух
        int collected = Math.max(0, g.flowersCollected);
        int species = 0;
        try { species = g.collection().size(); } catch (Throwable ignored) { }
        return Math.max(collected, species);
    }

    // ---------------------------------------------------------------- запросы

    /**
     * Кэш рейтинга на телефоне: одна минута. Сервер свой, топ собирается из
     * нескольких десятков JSON, поэтому можно не бояться частых запросов.
     * Раньше был час: после смены ника или появления нового игрока вкладка
     * могла сутки показывать старое.
     */
    private static final long TOP_TTL_MS = 60 * 1000L;
    private static final String CACHE_PREFS = "social_cache";
    /** Версия ключей: старые записи (v1, v2, v3) просто перестают читаться. */
    // v5: в строках рейтинга появились сорняки (weeds) и pid для помощи соседу
    private static final String CACHE_V = "v5:";

    /**
     * Ключ кэша с привязкой к текущему периоду: неделя — номер недели, месяц — год-месяц,
     * «всё время» — без отметки. Иначе после смены суток, недели или месяца вкладка
     * отдавала бы цифры прошлого периода, пока не истечёт срок кэша.
     */
    private static String cacheKey(String kind, String period, boolean friendsOnly) {
        return CACHE_V + "top:" + kind + ":" + period + ":" + periodStamp(period)
                + ":" + (friendsOnly ? "friends" : "all");
    }

    /** Метка периода: дата для «сегодня», «2026-11», «2026-W47» или пусто для «всё время». */
    private static String periodStamp(String period) {
        java.util.Calendar c = java.util.Calendar.getInstance();
        if ("today".equals(period)) {
            return String.format(java.util.Locale.US, "%d-%02d-%02d",
                    c.get(java.util.Calendar.YEAR), c.get(java.util.Calendar.MONTH) + 1,
                    c.get(java.util.Calendar.DAY_OF_MONTH));
        }
        if ("week".equals(period)) {
            return String.format(java.util.Locale.US, "%d-W%02d",
                    c.get(java.util.Calendar.YEAR), c.get(java.util.Calendar.WEEK_OF_YEAR));
        }
        if ("month".equals(period)) {
            return String.format(java.util.Locale.US, "%d-%02d",
                    c.get(java.util.Calendar.YEAR), c.get(java.util.Calendar.MONTH) + 1);
        }
        return "all";
    }


    /** Сбрасываем кэш рейтинга, когда меняется список друзей. */
    public static void clearTopCache(Context c) {
        c.getSharedPreferences(CACHE_PREFS, Context.MODE_PRIVATE).edit().clear().apply();
    }

    public static void top(final Context app, final String kind, final String period,
                           final boolean friendsOnly, final TopCallback cb) {
        top(app, kind, period, friendsOnly, false, cb);
    }

    /** force — не брать кэш: ручное обновление должно сходить на сервер. */
    public static void top(final Context app, final String kind, final String period,
                           final boolean friendsOnly, final boolean force,
                           final TopCallback cb) {
        if (!allowed(app)) { finishTop(cb, null, "нет согласия"); return; }
        final String id = app == null ? "" : gardenId(app);
        final String secret = app == null ? ""
                : app.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
                        .getString(KEY_SECRET, "");
        // «Сегодня» сервер отдельным периодом не умеет: берём недельный топ
        // (до 100 игроков) и сортируем по полю today на телефоне. Пока садов
        // меньше 100, это точный топ-50 за сегодня.
        final String serverPeriod = "today".equals(period) ? "week" : period;
        final int serverLimit = "today".equals(period) ? 100 : 50;
        if (app != null && !force) {
            String key = cacheKey(kind, period, friendsOnly);
            android.content.SharedPreferences cache =
                    app.getSharedPreferences(CACHE_PREFS, Context.MODE_PRIVATE);
            long savedAt = cache.getLong(key + ":at", 0);
            String savedJson = cache.getString(key, null);
            long age = System.currentTimeMillis() - savedAt;
            // возраст не может быть отрицательным: если часы прыгнули назад,
            // кэш с «временем из будущего» надо считать устаревшим
            if (savedJson != null && age >= 0 && age < TOP_TTL_MS) {
                try {
                    JSONObject cached = new JSONObject(savedJson);
                    List<Friend> rows = prepareRows(
                            parseRows(cached.optJSONArray("rows")), period, friendsOnly);
                    finishTop(cb, rows, null);
                    return;                       // в сеть не идём
                } catch (Exception ignored) { }
            }
        }
        background(new Runnable() {
            @Override public void run() {
                try {
                    if (!allowed(app)) { finishTop(cb, null, "нет согласия"); return; }
                    JSONObject body = new JSONObject();
                    body.put("r", "top");
                    body.put("kind", kind);
                    body.put("period", serverPeriod);
                    body.put("limit", serverLimit);
                    body.put("scope", friendsOnly ? "friends" : "all");
                    body.put("localDate", Steps.today());
                    if (friendsOnly) {
                        body.put("id", id);
                        body.put("secret", secret);
                    }
                    JSONObject res = post(app, body);
                    if (res == null) {
                        if (!allowed(app)) { finishTop(cb, null, "нет согласия"); return; }
                        // связи нет — отдаём старый кэш, если он есть, вместо ошибки
                        if (app != null) {
                            String key = cacheKey(kind, period, friendsOnly);
                            String stale = app.getSharedPreferences(CACHE_PREFS,
                                    Context.MODE_PRIVATE).getString(key, null);
                            if (stale != null) {
                                try {
                                    JSONObject cached = new JSONObject(stale);
                                    finishTop(cb, prepareRows(parseRows(
                                            cached.optJSONArray("rows")), period, friendsOnly),
                                            null);
                                    return;
                                } catch (Exception ignored) { }
                            }
                        }
                        finishTop(cb, null, "нет связи");
                        return;
                    }
                    if (res.has("error")) {
                        finishTop(cb, null, errorText(res));
                        return;
                    }
                    if (app != null) {
                        String key = cacheKey(kind, period, friendsOnly);
                        app.getSharedPreferences(CACHE_PREFS, Context.MODE_PRIVATE).edit()
                                .putString(key, res.toString())
                                .putLong(key + ":at", System.currentTimeMillis())
                                .apply();
                    }
                    List<Friend> rows = prepareRows(
                            parseRows(res.optJSONArray("rows")), period, friendsOnly);
                    finishTop(cb, rows, null);
                } catch (Exception e) {
                    finishTop(cb, null, "нет связи");
                }
            }
        });
    }

    public static void friends(final Context app, final FriendsCallback cb) {
        if (!allowed(app)) { finishFriends(cb, null, "нет согласия"); return; }
        final String id = gardenId(app);
        final String secret = app.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
                .getString(KEY_SECRET, "");
        if (id == null || id.isEmpty() || secret == null || secret.isEmpty()) {
            finishFriends(cb, null, "нет кода сада");
            return;
        }
        background(new Runnable() {
            @Override public void run() {
                try {
                    if (!allowed(app)) { finishFriends(cb, null, "нет согласия"); return; }
                    JSONObject body = new JSONObject();
                    body.put("r", "friends");
                    body.put("id", id);
                    body.put("secret", secret);
                    body.put("localDate", Steps.today());
                    JSONObject res = post(app, body);
                    if (res == null) { finishFriends(cb, null, "нет связи"); return; }
                    if (res.has("error")) { finishFriends(cb, null, errorText(res)); return; }
                    finishFriends(cb, parseRows(res.optJSONArray("rows")), null);
                } catch (Exception e) {
                    finishFriends(cb, null, "нет связи");
                }
            }
        });
    }

    public static void addFriend(final Context app, final String code, final Callback cb) {
        if (!allowed(app)) { finish(cb, false, "нет согласия"); return; }
        final String id = gardenId(app);
        final String secret = app.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
                .getString(KEY_SECRET, "");
        background(new Runnable() {
            @Override public void run() {
                try {
                    if (!allowed(app)) { finish(cb, false, "нет согласия"); return; }
                    JSONObject body = new JSONObject();
                    body.put("r", "friend/add");
                    body.put("id", id);
                    body.put("secret", secret);
                    body.put("code", code);
                    JSONObject res = post(app, body);
                    boolean ok = res != null && !res.has("error");
                    String err = ok ? null : (res == null ? "нет связи" : errorText(res));
                    if (ok) clearTopCache(app);     // друг появится сразу, а не через час
                    finish(cb, ok, err);
                } catch (Exception e) {
                    finish(cb, false, "нет связи");
                }
            }
        });
    }

    public static void removeFriend(final Context app, final String code, final Callback cb) {
        if (!allowed(app)) { finish(cb, false, "нет согласия"); return; }
        clearTopCache(app);
        final String id = gardenId(app);
        final String secret = app.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
                .getString(KEY_SECRET, "");
        background(new Runnable() {
            @Override public void run() {
                try {
                    if (!allowed(app)) { finish(cb, false, "нет согласия"); return; }
                    JSONObject body = new JSONObject();
                    body.put("r", "friend/remove");
                    body.put("id", id);
                    body.put("secret", secret);
                    body.put("code", code);
                    JSONObject res = post(app, body);
                    boolean ok = res != null && !res.has("error");
                    finish(cb, ok, ok ? null : "нет связи");
                } catch (Exception e) {
                    finish(cb, false, "нет связи");
                }
            }
        });
    }

    /**
     * Помочь соседу выполоть сорняк. Сервер проверяет, что сорняк ещё есть,
     * срезает один и запоминает помощь для телефона соседа; повтор того же
     * запроса (rid) не срезает второй. Награду помощнику (тяпка -> лейка)
     * начисляет RankingActivity после успешного ответа.
     */
    public static void help(final Context app, final String pid, final HelpCallback cb) {
        if (!allowed(app)) { finishHelp(cb, false, 0, "нет согласия"); return; }
        final String id = gardenId(app);
        final String secret = app.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
                .getString(KEY_SECRET, "");
        if (id == null || id.isEmpty() || secret == null || secret.isEmpty()) {
            finishHelp(cb, false, 0, "нет кода сада");
            return;
        }
        if (pid == null || pid.isEmpty()) {
            finishHelp(cb, false, 0, "pid");
            return;
        }
        background(new Runnable() {
            @Override public void run() {
                try {
                    if (!allowed(app)) { finishHelp(cb, false, 0, "нет согласия"); return; }
                    JSONObject body = new JSONObject();
                    body.put("r", "friend/help");
                    body.put("id", id);
                    body.put("secret", secret);
                    body.put("pid", pid);
                    body.put("rid", UUID.randomUUID().toString());
                    body.put("sentAt", System.currentTimeMillis());
                    JSONObject res = post(app, body);
                    if (res == null) {
                        finishHelp(cb, false, 0, "нет связи");
                        return;
                    }
                    if (res.has("error")) {
                        finishHelp(cb, false, res.optInt("weeds", 0), errorText(res));
                        return;
                    }
                    clearTopCache(app);
                    finishHelp(cb, true, res.optInt("left", 0), null);
                } catch (Exception e) {
                    finishHelp(cb, false, 0, "нет связи");
                }
            }
        });
    }

    private static void finishHelp(final HelpCallback cb, final boolean ok,
                                   final int left, final String err) {
        if (cb == null) return;
        MAIN.post(new Runnable() {
            @Override public void run() { cb.done(ok, left, err); }
        });
    }


    // ---------------------------------------------------------------- внутреннее

    private static List<Friend> parseRows(JSONArray arr) {
        List<Friend> out = new ArrayList<>();
        if (arr == null) return out;
        for (int i = 0; i < arr.length(); i++) {
            JSONObject o = arr.optJSONObject(i);
            if (o == null) continue;
            Friend f = new Friend();
            f.code = o.optString("code", "");
            f.nick = o.optString("nick", "сад");
            f.flowers = o.optInt("flowers", 0);
            f.steps = o.optInt("steps", 0);
            f.value = o.optInt("value", 0);
            f.avatar = o.optString("avatar", "");
            f.frame = o.optInt("frame", 0);
            f.photo = o.optString("photo", "");
            f.today = o.optInt("today", 0);
            f.updated = o.optLong("updated", 0);
            f.model = o.optString("model", "");
            f.channel = o.optString("channel", "");
            f.anomaly = o.optBoolean("anomaly", false);
            f.self = o.optBoolean("self", false);
            f.weeds = o.optInt("weeds", 0);
            f.pid = o.optString("pid", "");
            out.add(f);
        }
        return out;
    }

    /**
     * «Сегодня»: сервер отдаёт поле today у каждой строки недельного топа.
     * Оставляем тех, у кого сегодня есть шаги (себя в друзьях — всегда), берём
     * значение today вместо недельного, сортируем по убыванию и отдаём 50.
     */
    private static List<Friend> prepareRows(List<Friend> rows, String period,
                                            boolean friendsOnly) {
        if (!"today".equals(period)) return rows;
        List<Friend> out = new ArrayList<>();
        for (Friend f : rows) {
            if (f == null) continue;
            if (f.today > 0 || (friendsOnly && f.self)) {
                f.value = f.today;
                f.steps = f.today;
                out.add(f);
            }
        }
        Collections.sort(out, new Comparator<Friend>() {
            @Override public int compare(Friend a, Friend b) {
                return Integer.compare(b.today, a.today);
            }
        });
        if (out.size() > 50) return new ArrayList<>(out.subList(0, 50));
        return out;
    }

    private static String errorText(JSONObject res) {
        String e = res.optString("error", "");
        if ("auth".equals(e)) return "код для друзей не подошёл";
        if ("not_found".equals(e)) return "такого сада нет";
        if ("code".equals(e)) return "нужен код друга";
        if ("no_weeds".equals(e)) return "сорняк уже срезан";
        if ("self".equals(e)) return "себе помочь нельзя";
        if ("pid".equals(e)) return "не удалось открыть сад соседа";
        return e.isEmpty() ? "ошибка" : e;
    }

    /**
     * Ранняя проверка каналов. Вызывается при открытии приложения, чтобы
     * к первой отправке уже было известно, жив ли наш домен: проверка идёт
     * в фоне, пока человек смотрит на сад.
     */
    public static void probeChannels(final Context app) {
        if (!allowed(app)) return;
        synchronized (PROBE) {
            if (probeRunning) return;
            probeRunning = true;
        }
        background(new Runnable() {
            @Override public void run() {
                try {
                    if (!allowed(app)) return;
                    boolean ok = ping(app, 0);
                    mainAlive = ok;
                    // метку помним, чтобы после перезапуска строка не была пустой
                    if (allowed(app)) {
                        if (ok) remember(app, 0);
                        else if (ping(app, 1)) remember(app, 1);
                    }
                } finally {
                    synchronized (PROBE) {
                        probeRunning = false;
                        PROBE.notifyAll();
                    }
                }
            }
        });
    }

    /** Ждём раннюю проверку канала, но не дольше PROBE_WAIT_MS. */
    private static void awaitProbe() {
        long deadline = System.currentTimeMillis() + PROBE_WAIT_MS;
        synchronized (PROBE) {
            while (probeRunning) {
                long left = deadline - System.currentTimeMillis();
                if (left <= 0) return;
                try { PROBE.wait(left); } catch (InterruptedException e) { return; }
            }
        }
    }

    /** Быстрая проверка канала: GET /health, короткие таймауты. */
    private static boolean ping(Context app, int idx) {
        HttpURLConnection c = null;
        if (!allowed(app)) return false;
        try {
            c = (HttpURLConnection) new URL(ENDPOINTS[idx] + "health").openConnection();
            ACTIVE.add(c);
            c.setConnectTimeout(3000);
            c.setReadTimeout(3500);
            c.setRequestMethod("GET");
            c.setRequestProperty("Accept", "application/json");
            if (!allowed(app)) return false;
            if (c.getResponseCode() != 200) return false;
            InputStream is = c.getInputStream();
            ByteArrayOutputStream buf = new ByteArrayOutputStream();
            byte[] b = new byte[512];
            int n;
            while ((n = is.read(b)) > 0) buf.write(b, 0, n);
            is.close();
            return buf.toString("UTF-8").contains("\"ok\"");
        } catch (Exception e) {
            return false;
        } finally {
            if (c != null) { ACTIVE.remove(c); c.disconnect(); }
        }
    }

    private static void remember(Context app, int idx) {
        if (app == null) return;
        try {
            app.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit()
                    .putString(KEY_CHANNEL, LABELS[idx]).apply();
        } catch (Exception ignored) { }
    }

    /** Метка канала для интерфейса: «[ОК]», «[РК]» или пусто, если ещё не знаем. */
    public static String channelMark(Context c) {
        int ch = lastChannel;
        if (ch >= 0) return LABELS[ch];
        if (c == null) return "";
        String saved = c.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
                .getString(KEY_CHANNEL, "");
        if (saved == null) return "";
        // сохранение со старыми метками: показываем новые, сами данные не трогаем
        if (OLD_LABELS[0].equals(saved)) return LABELS[0];
        if (OLD_LABELS[1].equals(saved)) return LABELS[1];
        return saved;
    }

    /** Расшифровка метки словами — для сводки игрока. */
    public static String channelName(Context c) {
        String m = channelMark(c);
        if (LABELS[0].equals(m)) return "основной канал";
        if (LABELS[1].equals(m)) return "резервный канал";
        return "";
    }

    /**
     * Метка чужого канала: приходит с сервера полем channel. У других
     * телефонов своей метки нет — её знает только сервер, и он же её отдаёт.
     */
    public static String channelMarkOf(String ch) {
        if ("ko".equals(ch)) return LABELS[0];
        if ("kr".equals(ch)) return LABELS[1];
        return "";
    }

    /** Расшифровка чужого канала словами. */
    public static String channelNameOf(String ch) {
        if ("ko".equals(ch)) return "основной канал";
        if ("kr".equals(ch)) return "резервный канал";
        return "";
    }

    /**
     * Отправка по живым адресам: сначала тот, что ответил при проверке,
     * затем второй. Ошибка одного канала — не «нет связи»: адресов к серверу два.
     */
    private static JSONObject post(Context app, JSONObject body) {
        if (!allowed(app)) return null;
        awaitProbe();
        if (!allowed(app)) return null;
        int first = (mainAlive != null && mainAlive) ? 0 : 1;
        for (int i = 0; i < 2; i++) {
            if (!allowed(app)) return null;
            int idx = i == 0 ? first : 1 - first;
            // каким каналом идём прямо сейчас: сервер запишет это в сад и
            // покажет в рейтинге — у всех, а не только у себя
            try { body.put("ch", idx == 0 ? "ko" : "kr"); } catch (Exception ignored) { }
            JSONObject res = postOnce(app, body, ENDPOINTS[idx]);
            if (res != null) {
                lastChannel = idx;
                return res;
            }
            if (idx == 0) mainAlive = false;   // домен молчит — до конца запуска туда не ходим
        }
        return null;
    }

    private static JSONObject postOnce(Context app, JSONObject body, String base) {
        HttpURLConnection c = null;
        if (!allowed(app)) return null;
        try {
            URL url = new URL(base);
            c = (HttpURLConnection) url.openConnection();
            ACTIVE.add(c);
            c.setConnectTimeout(8000);
            c.setReadTimeout(12000);
            c.setRequestMethod("POST");
            c.setRequestProperty("Content-Type", "application/json; charset=utf-8");
            // без keep-alive: соединение из пула может быть уже закрыто краем,
            // и повторное использование даёт зависание вместо ошибки
            c.setRequestProperty("Connection", "close");
            c.setDoOutput(true);
            if (!allowed(app)) return null;
            OutputStream os = c.getOutputStream();
            os.write(body.toString().getBytes("UTF-8"));
            os.close();
            int code = c.getResponseCode();
            InputStream is = code >= 400 ? c.getErrorStream() : c.getInputStream();
            if (is == null) return null;
            ByteArrayOutputStream buf = new ByteArrayOutputStream();
            byte[] b = new byte[4096];
            int n;
            while ((n = is.read(b)) > 0) buf.write(b, 0, n);
            is.close();
            String raw = buf.toString("UTF-8");
            return raw.isEmpty() ? null : new JSONObject(raw);
        } catch (Exception e) {
            return null;
        } finally {
            if (c != null) { ACTIVE.remove(c); c.disconnect(); }
        }
    }

    private static void background(Runnable r) {
        Thread t = new Thread(r, "shagosad-net");
        t.setDaemon(true);
        t.start();
    }

    private static void finish(final Callback cb, final boolean ok, final String err) {
        if (cb == null) return;
        MAIN.post(new Runnable() {
            @Override public void run() { cb.done(ok, err); }
        });
    }

    private static void finishFriends(final FriendsCallback cb, final List<Friend> rows,
                                      final String err) {
        if (cb == null) return;
        MAIN.post(new Runnable() {
            @Override public void run() { cb.done(rows, err); }
        });
    }

    private static void finishTop(final TopCallback cb, final List<Friend> rows, final String err) {
        if (cb == null) return;
        MAIN.post(new Runnable() {
            @Override public void run() { cb.done(rows, err); }
        });
    }

    // ---------------------------------------------------------------- фото

    static boolean hasPhoto(Context c) {
        return new File(c.getFilesDir(), "avatar.png").exists();
    }

    /** Миниатюра 96×96 в base64 — маленькая, чтобы не забивать облако. */
    static String photoBase64(Context c) {
        try {
            File f = new File(c.getFilesDir(), "avatar.png");
            if (!f.exists()) return "";
            BitmapFactory.Options o = new BitmapFactory.Options();
            o.inJustDecodeBounds = true;
            BitmapFactory.decodeFile(f.getAbsolutePath(), o);
            int scale = 1;
            int min = Math.min(o.outWidth, o.outHeight);
            while (min / scale > 192) scale *= 2;

            BitmapFactory.Options o2 = new BitmapFactory.Options();
            o2.inSampleSize = scale;
            Bitmap src = BitmapFactory.decodeFile(f.getAbsolutePath(), o2);
            if (src == null) return "";
            int side = Math.min(src.getWidth(), src.getHeight());
            Bitmap sq = Bitmap.createBitmap(src,
                    (src.getWidth() - side) / 2, (src.getHeight() - side) / 2, side, side);
            Bitmap small = Bitmap.createScaledBitmap(sq, 96, 96, true);
            ByteArrayOutputStream out = new ByteArrayOutputStream();
            small.compress(Bitmap.CompressFormat.JPEG, 70, out);
            if (sq != src) sq.recycle();
            src.recycle();
            small.recycle();
            return Base64.encodeToString(out.toByteArray(), Base64.NO_WRAP);
        } catch (Throwable t) {
            return "";
        }
    }

    /** Разбирает миниатюру друга обратно в картинку. */
    public static Bitmap decodePhoto(String base64) {
        if (base64 == null || base64.isEmpty()) return null;
        try {
            byte[] b = Base64.decode(base64, Base64.NO_WRAP);
            return BitmapFactory.decodeByteArray(b, 0, b.length);
        } catch (Throwable t) {
            return null;
        }
    }
}
