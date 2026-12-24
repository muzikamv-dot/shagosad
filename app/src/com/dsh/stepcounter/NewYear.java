package com.dsh.stepcounter;

import android.content.Context;
import android.graphics.drawable.Drawable;

/**
 * Новогодний ивент: адвент-календарь из 31 окошка и ёлка, которую игрок наряжает сам.
 *
 * Окошки открываются по датам: 1 декабря доступно первое, 2 декабря — два и так дальше.
 * Пропущенные дни не сгорают — их можно открыть все сразу, в любом порядке
 * (лимит «одно пропущенное в день» снят 20.12.2026 по слову владельца).
 * Даты не проверяются только в тестовых режимах
 * (`PREF_FORCE_EVENT`, `PREF_MODE = 1`).
 */
public final class NewYear {

    /** Сколько окошек в календаре (1–31 декабря). */
    public static final int DAYS = 31;

    /** Сколько разных украшений в наборе. */
    public static final int ORNAMENTS = 36;

    /** Индекс украшения-макушки (звезда на верхушку). */
    public static final int TOP_ORNAMENT = 4;

    /** Названия украшений — в том же порядке, что и ny_orn_01…ny_orn_36. */
    public static final String[] NAMES = {
            "Красный шар", "Золотой шар", "Синий шар", "Звёздная гирлянда", "Звезда-макушка", "Снегирь",
            "Мандарин", "Конфета", "Колокольчик", "Шишка", "Шар-снежинка", "Пряник",
            "Красный подарок", "Золотой подарок", "Снеговик", "Олень", "Варежка", "Носок",
            "Венок", "Свеча", "Сосулька", "Красный бант", "Фонарь", "Барабан",
            "Сани", "Ангел", "Пуансеттия", "Сердце", "Кристалл", "Мишура",
            "Звезда-печенье", "Ключ", "Домик в снегу", "Ветка с ягодами", "Стеклянный шар", "Скворечник"
    };

    private NewYear() { }

    /** Какое украшение даёт окошко дня (1…31). Порядок фиксирован, чтобы не «прыгало». */
    public static int ornamentForDay(int day) {
        int[] order = {
                0, 6, 8, 11, 4, 1, 17, 34, 14, 25, 2, 21, 10, 5, 12, 26,
                3, 7, 23, 15, 9, 13, 28, 31, 35, 22, 27, 16, 32, 19, 24
        };
        int d = Math.max(1, Math.min(DAYS, day));
        return order[d - 1] % ORNAMENTS;
    }

    /** Открыто ли окошко дня. */
    public static boolean isOpen(GameState game, int day) {
        return (game.nyMask & (1 << (day - 1))) != 0;
    }

    /** Открыть окошко. Возвращает true, если открылось впервые. */
    public static boolean open(GameState game, int day) {
        if (day < 1 || day > DAYS) return false;
        int bit = 1 << (day - 1);
        if ((game.nyMask & bit) != 0) return false;
        game.nyMask |= bit;
        return true;
    }

    /** Сколько окошек уже открыто. */
    public static int openedCount(GameState game) {
        int n = 0;
        for (int i = 0; i < DAYS; i++) {
            if ((game.nyMask & (1 << i)) != 0) n++;
        }
        return n;
    }

    // ---- даты: окошко дня открывается в свой день ----

    /** В тестовом режиме даты не проверяются и открыть можно всё. */
    public static boolean datesIgnored(Context ctx) {
        if (ctx == null) return false;
        if (Steps.prefs(ctx).getBoolean(PREF_FORCE_EVENT, false)) return true;
        return mode(ctx) == 1;
    }

    /** Сколько окошек уже доступно по календарю: 1 декабря — одно, 2 декабря — два и т.д. */
    public static int availableDays() {
        long now = System.currentTimeMillis();
        long st = start();
        if (now < st) return 0;
        long days = (now - st) / 86400000L + 1;
        if (days < 1) return 1;
        return (int) Math.min(DAYS, days);
    }

    /** Номер сегодняшнего окошка (1–31) в декабре; 0 — сегодняшнего окна нет (январь/до старта). */
    public static int todayWindow() {
        java.util.Calendar c = java.util.Calendar.getInstance();
        if (c.get(java.util.Calendar.MONTH) != java.util.Calendar.DECEMBER) return 0;
        int d = c.get(java.util.Calendar.DAY_OF_MONTH);
        return Math.max(1, Math.min(DAYS, d));
    }

    /** Убрать старую отметку догона (осталась с версий до 11.182; вместе со сбросом события). */
    public static void clearOpenedToday(Context ctx) {
        if (ctx == null) return;
        Steps.prefs(ctx).edit().remove("nyAdventOpenedDay").apply();
    }

    /** Есть ли сейчас окошко, которое можно открыть. */
    public static boolean hasOpenable(Context ctx, GameState game) {
        if (datesIgnored(ctx)) return openedCount(game) < DAYS;
        int avail = availableDays();
        for (int day = 1; day <= avail; day++) {
            if (!isOpen(game, day)) return true;
        }
        return false;
    }

    /** Есть ли пропущенные неоткрытые окошки (для подсказок). */
    public static boolean hasMissed(Context ctx, GameState game) {
        if (datesIgnored(ctx)) return false;
        int avail = availableDays();
        int today = todayWindow();
        for (int day = 1; day <= avail; day++) {
            if (day != today && !isOpen(game, day)) return true;
        }
        return false;
    }

    /**
     * Можно ли сейчас открыть окошко. Доступны все окошки, чья дата уже пришла;
     * пропущенные открываются сразу и в любом порядке (лимит снят 20.12.2026).
     */
    public static boolean isAvailable(Context ctx, int day) {
        if (day < 1 || day > DAYS) return false;
        if (datesIgnored(ctx)) return true;
        return day <= availableDays();
    }

    private static final String[] MONTHS = {
            "января", "февраля", "марта", "апреля", "мая", "июня",
            "июля", "августа", "сентября", "октября", "ноября", "декабря"
    };

    /** Дата окошка дня: «5 декабря». */
    public static String dayLabel(int day) {
        return day + " декабря";
    }

    /** Сегодняшняя дата по часам телефона: «1 декабря». */
    public static String todayLabel() {
        java.util.Calendar c = java.util.Calendar.getInstance();
        return c.get(java.util.Calendar.DAY_OF_MONTH) + " "
                + MONTHS[c.get(java.util.Calendar.MONTH)];
    }

    /** Открыто ли украшение хоть каким-то окошком. */
    public static boolean hasOrnament(GameState game, int ornament) {
        for (int day = 1; day <= DAYS; day++) {
            if (isOpen(game, day) && ornamentForDay(day) == ornament) return true;
        }
        return false;
    }

    /** Идентификатор ресурса украшения (ny_orn_01 … ny_orn_36). */
    public static int ornamentRes(Context ctx, int index) {
        String name = String.format("ny_orn_%02d", index + 1);
        return ctx.getResources().getIdentifier(name, "drawable", ctx.getPackageName());
    }

    public static Drawable ornamentDrawable(Context ctx, int index) {
        int id = ornamentRes(ctx, index);
        return id == 0 ? null : ctx.getResources().getDrawable(id, ctx.getTheme());
    }

    public static int res(Context ctx, String name) {
        return ctx.getResources().getIdentifier(name, "drawable", ctx.getPackageName());
    }

    // ---- подарки под ёлкой: 1–8 января, по одному в день ----

    /** Сколько подарков под ёлкой. */
    public static final int GIFTS = 8;

    /** Забран ли подарок дня (1…8). */
    public static boolean giftOpen(GameState game, int day) {
        if (day < 1 || day > GIFTS) return false;
        return (game.nyGifts & (1 << (day - 1))) != 0;
    }

    /** Пометить подарок забранным. true — забрали впервые. */
    public static boolean openGift(GameState game, int day) {
        if (day < 1 || day > GIFTS) return false;
        int bit = 1 << (day - 1);
        if ((game.nyGifts & bit) != 0) return false;
        game.nyGifts |= bit;
        return true;
    }

    /** Сколько подарков уже забрано. */
    public static int giftsOpened(GameState game) {
        int n = 0;
        for (int i = 0; i < GIFTS; i++) {
            if ((game.nyGifts & (1 << i)) != 0) n++;
        }
        return n;
    }

    /** Когда подарочная неделя началась: 1 января. */
    public static long giftStart() {
        return at(seasonYear() + 1, java.util.Calendar.JANUARY, 1, 0, 0, 0);
    }

    /**
     * Сколько подарков уже по календарю доступно: 1 января — один, 2 января — два,
     * с 8 января — все восемь. Пропущенные не сгорают, как и окошки адвента.
     */
    public static int giftDaysCame() {
        long now = System.currentTimeMillis();
        java.util.Calendar c = java.util.Calendar.getInstance();
        c.setTimeInMillis(giftStart());
        int came = 0;
        for (int i = 0; i < GIFTS; i++) {
            if (c.getTimeInMillis() > now) break;
            came++;
            c.add(java.util.Calendar.DAY_OF_MONTH, 1);
        }
        return came;
    }

    /** Можно ли сейчас забрать подарок дня. */
    public static boolean isGiftAvailable(Context ctx, int day) {
        if (day < 1 || day > GIFTS) return false;
        if (datesIgnored(ctx)) return true;
        return day <= giftDaysCame();
    }

    /** Есть ли под ёлкой подарок, который ещё не забрали. */
    public static boolean giftPending(Context ctx, GameState game) {
        for (int day = 1; day <= GIFTS; day++) {
            if (!giftOpen(game, day) && isGiftAvailable(ctx, day)) return true;
        }
        return false;
    }

    /** Дата подарка: «5 января». */
    public static String giftLabel(int day) {
        return day + " января";
    }

    // ---- что лежит в подарках ----

    public static final int GIFT_SEED = 0;
    public static final int GIFT_HOE = 1;
    public static final int GIFT_SHOVEL = 2;
    public static final int GIFT_GARDENER = 3;
    public static final int GIFT_POINTS = 4;
    public static final int GIFT_FRAME = 5;

    /** День → что лежит в коробке. Порядок фиксирован, чтобы подарки не «прыгали». */
    private static final int[] GIFT_KIND = {
            GIFT_SEED, GIFT_HOE, GIFT_POINTS, GIFT_SHOVEL,
            GIFT_POINTS, GIFT_GARDENER, GIFT_POINTS, GIFT_FRAME
    };
    /** День → сколько штук или очков (для семечка и рамки — 0). */
    private static final int[] GIFT_VALUE = {0, 1, 150, 1, 200, 1, 300, 0};

    public static int giftKind(int day) {
        int d = Math.max(1, Math.min(GIFTS, day));
        return GIFT_KIND[d - 1];
    }

    public static int giftValue(int day) {
        int d = Math.max(1, Math.min(GIFTS, day));
        return GIFT_VALUE[d - 1];
    }

    /** Название подарка — крупная строка в окне. */
    public static String giftTitle(int day) {
        switch (giftKind(day)) {
            case GIFT_SEED: return Rare.name(Rare.STAR);
            case GIFT_HOE: return "Тяпка";
            case GIFT_SHOVEL: return "Лопата";
            case GIFT_GARDENER: return "Садовник";
            case GIFT_FRAME: return Shop.FRAME_NAMES[Shop.GIFT_FRAME];
            default: return "+" + giftValue(day) + " очков";
        }
    }

    /** Пояснение — мелкая строка в окне. */
    public static String giftText(int day) {
        switch (giftKind(day)) {
            case GIFT_SEED:
                return "Семечко ляжет в сумку: посади его на грядку и полей десять раз — "
                        + "вырастет рождественская звезда.";
            case GIFT_HOE:
                return "Садовый инструмент: убирает сорняки с грядки.";
            case GIFT_SHOVEL:
                return "Садовый инструмент: выкапывает засохший цветок и освобождает грядку.";
            case GIFT_GARDENER:
                return "Садовник поливает грядку сам, пока копится вода.";
            case GIFT_FRAME:
                return "Новая рамка аватара. В продаже её нет: надень её в магазине, "
                        + "на вкладке «Украшения», и она останется навсегда.";
            default:
                return "Очки начисляются сразу — можно тратить на рамки и инструменты.";
        }
    }

    /** Картинка подарка; null — вместо неё показываем крупное число очков. */
    public static String giftIcon(int day) {
        switch (giftKind(day)) {
            case GIFT_SEED: return "ny_star_seed_icon";
            case GIFT_HOE: return "tool_hoe";
            case GIFT_SHOVEL: return "tool_shovel";
            case GIFT_GARDENER: return "tool_gardener";
            case GIFT_FRAME: return "ny_frame_4";
            default: return null;
        }
    }

    /**
     * Забрать подарок: выдаёт награду и помечает день. false — уже забирали.
     * Сохранять состояние — вызывающей стороне (game.save).
     */
    public static boolean claimGift(GameState game, int day) {
        if (!openGift(game, day)) return false;
        switch (giftKind(day)) {
            case GIFT_SEED:
                game.buyRareSeed(Rare.STAR);
                break;
            case GIFT_HOE:
                game.hoes += giftValue(day);
                break;
            case GIFT_SHOVEL:
                game.shovels += giftValue(day);
                break;
            case GIFT_GARDENER:
                game.gardeners += giftValue(day);
                break;
            case GIFT_FRAME:
                if (!game.ownedFrames.contains(Shop.GIFT_FRAME)) {
                    game.ownedFrames.add(Shop.GIFT_FRAME);
                }
                break;
            default:
                game.earn(giftValue(day));
                break;
        }
        return true;
    }

    // ---- итоги года: отдельная кнопка с 1 января до конца ивента ----

    /**
     * Показывать ли «Итоги года». Кнопка живёт только в январе — с 1 января и до конца
     * ивента (12 января), как просил владелец. В тестовом режиме даты не проверяются.
     */
    public static boolean summaryAvailable(Context ctx) {
        if (!active(ctx)) return false;
        if (datesIgnored(ctx)) return true;
        java.util.Calendar c = java.util.Calendar.getInstance();
        return c.get(java.util.Calendar.MONTH) == java.util.Calendar.JANUARY;
    }

    /** Итоги календарного года, которым закончился сезон (в январе — прошедший год). */
    public static final class Summary {
        public int year;
        public int steps;
        public int activeDays;
        public int best;
        /** Лучший день ключом «2026-10-14»; пусто, если шагов не было. */
        public String bestDay = "";
        public double km;
    }

    /**
     * Шаги за год, километры и лучший день. Считаем по сохранённым дневным итогам
     * и журналу — то, что отдаёт mergedDays (ключи вида «2026-10-14»).
     */
    public static Summary summary(Context ctx) {
        Summary s = new Summary();
        s.year = seasonYear();
        String prefix = s.year + "-";
        java.util.LinkedHashMap<String, Integer> days = Steps.mergedDays(ctx);
        for (java.util.Map.Entry<String, Integer> en : days.entrySet()) {
            String key = en.getKey();
            if (key == null || !key.startsWith(prefix)) continue;
            int v = Math.max(0, en.getValue());
            s.steps += v;
            if (v > 0) s.activeDays++;
            if (v > s.best) {
                s.best = v;
                s.bestDay = key;
            }
        }
        s.km = s.steps * Steps.strideMeters(ctx) / 1000.0;
        return s;
    }

    /** Ключ дня → «14 октября». */
    public static String dayLabelShort(String key) {
        try {
            String[] p = key.split("-");
            int day = Integer.parseInt(p[2]);
            int month = Integer.parseInt(p[1]);
            return day + " " + MONTHS[Math.max(0, Math.min(11, month - 1))];
        } catch (Exception e) {
            return "";
        }
    }

    // ---- окно ивента: 1 декабря … 31 января ----

    public static final String PREF_MODE = "ny_mode";        // 0 по датам, 1 включён, 2 выключен
    public static final String PREF_FORCE_PROMO = "nyForcePromo";
    public static final String PREF_FORCE_EVENT = "nyForceEvent";

    public static int mode(Context ctx) {
        return Steps.prefs(ctx).getInt(PREF_MODE, 0);
    }

    public static void setMode(Context ctx, int mode) {
        Steps.prefs(ctx).edit().putInt(PREF_MODE, mode).apply();
    }

    /** Год «сезона»: декабрь текущего года (в январе — предыдущий). */
    public static int seasonYear() {
        java.util.Calendar c = java.util.Calendar.getInstance();
        int year = c.get(java.util.Calendar.YEAR);
        int month = c.get(java.util.Calendar.MONTH);   // 0..11
        if (month == java.util.Calendar.JANUARY) return year - 1;
        return year;
    }

    private static long at(int year, int month, int day, int hour, int minute, int second) {
        java.util.Calendar c = java.util.Calendar.getInstance();
        c.set(java.util.Calendar.YEAR, year);
        c.set(java.util.Calendar.MONTH, month);
        c.set(java.util.Calendar.DAY_OF_MONTH, day);
        c.set(java.util.Calendar.HOUR_OF_DAY, hour);
        c.set(java.util.Calendar.MINUTE, minute);
        c.set(java.util.Calendar.SECOND, second);
        c.set(java.util.Calendar.MILLISECOND, second == 59 ? 999 : 0);
        return c.getTimeInMillis();
    }

    /** Начало: 1 декабря 00:00:00. */
    public static long start() {
        return at(seasonYear(), java.util.Calendar.DECEMBER, 1, 0, 0, 0);
    }

    /** Конец: 12 января следующего года, 23:59:59.999. */
    public static long end() {
        return at(seasonYear() + 1, java.util.Calendar.JANUARY, 12, 23, 59, 59);
    }

    /** Идёт ли ивент сейчас. */
    public static boolean active(Context ctx) {
        if (Steps.prefs(ctx).getBoolean(PREF_FORCE_EVENT, false)) return true;
        int m = mode(ctx);
        if (m == 1) return true;
        if (m == 2) return false;
        long now = System.currentTimeMillis();
        return now >= start() && now <= end();
    }

    /** Сколько дней осталось до старта ивента (0 — уже начался). */
    public static long daysToStart() {
        long ms = start() - System.currentTimeMillis();
        if (ms <= 0) return 0;
        return (ms + 86399999L) / 86400000L;
    }

    /** Пора показывать афишу: за 20 дней до старта и до самого старта. */
    public static boolean inPromoWindow(Context ctx) {
        if (mode(ctx) == 2) return false;
        long now = System.currentTimeMillis();
        if (now >= start() || now > end()) return false;
        return start() - now <= 20L * 86400000L;
    }

    /** Надо ли показывать афишу (с учётом тестовой кнопки). */
    public static boolean promoActive(Context ctx) {
        if (active(ctx)) return false;
        if (Steps.prefs(ctx).getBoolean(PREF_FORCE_PROMO, false)) return true;
        return inPromoWindow(ctx);
    }

    /** Только число и слово: «26 дней» — плашка в афише уже подписана. */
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
}
