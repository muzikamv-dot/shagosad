package com.dsh.stepcounter;

import android.app.Activity;
import android.content.Context;
import android.content.SharedPreferences;
import android.view.View;

/**
 * Палитра приложения.
 *
 * Две темы:
 *  • «Ночной сад» — тёплая тёмно-зелёная, мята в акценте;
 *  • «Обсидиан» — чёрный интерфейс, белое свечение, цвет остаётся только
 *    у живого контента: цветы, открытки, медали, рамки.
 *
 * Значения раньше были final-константами и вкомпилировались в код, поэтому
 * теперь это обычные static-поля: палитра выбирается при старте активности
 * (Theme.load) и применяется к уже создаваемым вью. Переключение темы
 * перезапускает MainActivity, чтобы все элементы пересобрались с новыми цветами.
 */
public final class Theme {

    public static final int T_NIGHT = 0;
    public static final int T_OBSIDIAN = 1;
    public static final int T_LAVENDER = 2;
    public static final int T_KAWAI = 3;
    public static final int T_LIGHT = 4;
    public static final int T_OLED = 5;
    public static final int T_NEWYEAR = 6;
    public static final String[] NAMES = {"Ночной сад", "Обсидиан", "Лаванда", "Нежная",
            "Светлая", "Чёрная (OLED)", "Новогодняя"};
    private static final String PREFS = "ui";
    private static final String KEY = "theme";

    private static int current = T_NIGHT;

    public static int BG_TOP, BG_BOTTOM, SURFACE, SURFACE_HI, STROKE;
    public static int TEXT, DIM, MUTED, FAINT;
    public static int ACCENT, ACCENT_SOFT, ACCENT_DEEP, CYAN, GOLD;
    public static int PINK, PINK_DEEP, LAVENDER, BLUSH;
    public static int CARD, CARD_STROKE, NAV;
    public static int PANEL_TOP, PANEL_BOTTOM, PANEL_BORDER, PANEL_TEXT;
    public static int CHIP, CHIP_BORDER, ACTION_OFF, SOIL_EDGE, GLOW;
    /** Цвет текста на акцентной кнопке: на мяте — тёмный, на белом — почти чёрный. */
    public static int ON_ACCENT;

    // Семантические токены (D-01): роли, по которым строится UI.
    // BACKGROUND — фон экрана (BG_TOP), SURFACE_VARIANT — приподнятая поверхность
    // (SURFACE_HI), TEXT_SECONDARY — второстепенный текст (DIM).
    public static int DANGER, SUCCESS, WARNING;
    public static int BACKGROUND, SURFACE_VARIANT, TEXT_SECONDARY;
    /** Затемнение поверх арта (афиши, подложки) и тёплый текст на афише — не тема, а арт-слой. */
    public static final int SCRIM = 0x99000000;
    public static final int ART_GOLD = 0xFFFFE9B0;

    // Страховка: даже если какая-то Activity обратится к палитре до Theme.load,
    // цвета не останутся нулевыми (иначе получается пустой серый экран).
    static {
        apply(T_NIGHT);
    }

    private Theme() { }

    public static int mode() { return current; }

    public static String name() { return NAMES[current]; }

    public static void load(Context c) {
        SharedPreferences p = c.getSharedPreferences(PREFS, Context.MODE_PRIVATE);
        apply(p.getInt(KEY, T_NIGHT));
    }

    public static void save(Context c, int mode) {
        int m = (mode >= 0 && mode < NAMES.length) ? mode : T_NIGHT;
        c.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().putInt(KEY, m).apply();
        apply(m);
    }

    public static void apply(int mode) {
        current = (mode >= 0 && mode < NAMES.length) ? mode : T_NIGHT;
        switch (current) {
            case T_OBSIDIAN: obsidian(); break;
            case T_LAVENDER: lavender(); break;
            case T_KAWAI: kawai(); break;
            case T_LIGHT: light(); break;
            case T_OLED: oled(); break;
            case T_NEWYEAR: newYear(); break;
            default: nightGarden(); break;
        }
        BACKGROUND = BG_TOP;
        SURFACE_VARIANT = SURFACE_HI;
        TEXT_SECONDARY = DIM;
    }

    /** Светлая ли тема — от этого зависит цвет иконок в системной строке. */
    public static boolean isLight() { return current == T_KAWAI || current == T_LIGHT; }

    /**
     * Стиль окна активности. В светлой теме берём Material.Light, иначе системные
     * диалоги (сброс прогресса, ввод нормы, выбор аватара) остаются тёмными
     * поверх светлого экрана.
     */
    public static int styleRes() {
        return isLight()
                ? android.R.style.Theme_Material_Light_NoActionBar
                : android.R.style.Theme_Material_NoActionBar;
    }

    // ---------------- ночной сад ----------------

    private static void nightGarden() {
        BG_TOP = 0xFF12211C;
        BG_BOTTOM = 0xFF1B3028;
        SURFACE = 0xFF1A2C25;
        SURFACE_HI = 0xFF243A31;
        STROKE = 0xFF2E4A3E;

        TEXT = 0xFFF6FBF8;
        DIM = 0xFFCBDCD5;
        MUTED = 0xFFA8C4B9;
        FAINT = 0xFF93AEA3;
        DANGER = 0xFFFF9A8A;
        SUCCESS = 0xFF6FE7B7;
        WARNING = 0xFFFFD98E;

        ACCENT = 0xFF6FE7B7;
        ACCENT_SOFT = 0xFF8FF0C6;
        ACCENT_DEEP = 0xFF2AA98A;
        CYAN = 0xFF7FD6F0;
        GOLD = 0xFFFFD98E;

        PINK = 0xFFFFA6C9;
        PINK_DEEP = 0xFFE8749F;
        LAVENDER = 0xFFC6B4FF;
        BLUSH = 0x33FF9EC4;

        CARD = 0xFF1A2C25;
        CARD_STROKE = 0xFF2E4A3E;
        NAV = 0xFF12211C;

        PANEL_TOP = 0xFF254236;
        PANEL_BOTTOM = 0xFF15251E;
        PANEL_BORDER = 0xFF35604D;
        PANEL_TEXT = 0xFFF6FBF8;
        CHIP = 0xFF21362C;
        CHIP_BORDER = 0xFF2B453A;
        ACTION_OFF = 0xFF23382E;
        SOIL_EDGE = 0xFF2A1A0C;
        GLOW = 0x33FFE6A8;
        ON_ACCENT = 0xFF123326;
    }

    // ---------------- обсидиан ----------------

    private static void obsidian() {
        BG_TOP = 0xFF070709;
        BG_BOTTOM = 0xFF15151A;
        SURFACE = 0xFF13131A;
        SURFACE_HI = 0xFF1E1E27;
        STROKE = 0xFF2A2A35;

        TEXT = 0xFFFDFDFF;
        DIM = 0xFFDCDCE4;
        MUTED = 0xFFA6A6B2;
        FAINT = 0xFF8F8F9C;
        DANGER = 0xFFFF9A9A;
        SUCCESS = 0xFFF4F4F7;
        WARNING = 0xFFF1E6C9;

        // всё, что должно светиться — белое
        ACCENT = 0xFFF4F4F7;
        ACCENT_SOFT = 0xFFFFFFFF;
        ACCENT_DEEP = 0xFF8C8C97;
        CYAN = 0xFFDCE9F2;
        GOLD = 0xFFF1E6C9;

        PINK = 0xFFE9DFEE;
        PINK_DEEP = 0xFFC6B6D2;
        LAVENDER = 0xFFCFC9DD;
        BLUSH = 0x33FFFFFF;

        CARD = 0xFF13131A;
        CARD_STROKE = 0xFF2A2A35;
        NAV = 0xFF070709;

        PANEL_TOP = 0xFF1C1C24;
        PANEL_BOTTOM = 0xFF0C0C11;
        PANEL_BORDER = 0xFF33333F;
        PANEL_TEXT = 0xFFFDFDFF;
        CHIP = 0xFF1A1A22;
        CHIP_BORDER = 0xFF292933;
        ACTION_OFF = 0xFF1D1D25;
        SOIL_EDGE = 0xFF16120E;
        GLOW = 0x44FFFFFF;
        ON_ACCENT = 0xFF0A0A0C;
    }

    // ---------------- лаванда ----------------

    private static void lavender() {
        BG_TOP = 0xFF151024;
        BG_BOTTOM = 0xFF201A38;
        SURFACE = 0xFF1C1733;
        SURFACE_HI = 0xFF2B2449;
        STROKE = 0xFF3B3263;

        TEXT = 0xFFF6F2FF;
        DIM = 0xFFD6CEF2;
        MUTED = 0xFFB3A6D9;
        FAINT = 0xFFA092CE;
        DANGER = 0xFFFF9A9A;
        SUCCESS = 0xFFC3A8FF;
        WARNING = 0xFFF0DCA8;

        ACCENT = 0xFFC3A8FF;
        ACCENT_SOFT = 0xFFDCCBFF;
        ACCENT_DEEP = 0xFFA68CEB;
        CYAN = 0xFFA9C8FF;
        GOLD = 0xFFF0DCA8;

        PINK = 0xFFF0A8D0;
        PINK_DEEP = 0xFFC86BA8;
        LAVENDER = 0xFFC3A8FF;
        BLUSH = 0x33E0A8FF;

        CARD = 0xFF1C1733;
        CARD_STROKE = 0xFF3B3263;
        NAV = 0xFF151024;

        PANEL_TOP = 0xFF302854;
        PANEL_BOTTOM = 0xFF171233;
        PANEL_BORDER = 0xFF483D78;
        PANEL_TEXT = 0xFFF6F2FF;
        CHIP = 0xFF241C40;
        CHIP_BORDER = 0xFF342B58;
        ACTION_OFF = 0xFF271F46;
        SOIL_EDGE = 0xFF2A1A0C;
        GLOW = 0x33DCCBFF;
        ON_ACCENT = 0xFF241A3D;
    }

    // ---------------- кавай (светлая) ----------------

    private static void kawai() {
        BG_TOP = 0xFFFFF4F8;
        BG_BOTTOM = 0xFFFFE7F0;
        SURFACE = 0xFFFFFFFF;
        SURFACE_HI = 0xFFFFE3EE;
        STROKE = 0xFFF5CADB;

        TEXT = 0xFF3A1E2A;
        DIM = 0xFF5E3C4A;
        MUTED = 0xFF745060;
        FAINT = 0xFF7E5667;
        DANGER = 0xFFB3261E;
        SUCCESS = 0xFF1B6E3C;
        WARNING = 0xFF8A5A00;

        ACCENT = 0xFFFF7FA8;
        // на светлом фоне подписи должны быть тёмными, иначе не читаются
        ACCENT_SOFT = 0xFFC2185B;
        ACCENT_DEEP = 0xFFEA5E8F;
        CYAN = 0xFF9A4A12;
        GOLD = 0xFF8A5A00;

        PINK = 0xFFA61B4D;
        PINK_DEEP = 0xFF8A1140;
        LAVENDER = 0xFF6D3FB0;
        BLUSH = 0x33FF7FA8;

        CARD = 0xFFFFFFFF;
        CARD_STROKE = 0xFFF5CADB;
        NAV = 0xFFFFF4F8;

        PANEL_TOP = 0xFFFFDCE9;
        PANEL_BOTTOM = 0xFFFFF1F6;
        PANEL_BORDER = 0xFFF6C4D7;
        PANEL_TEXT = 0xFF3A1E2A;
        CHIP = 0xFFFFE7F0;
        CHIP_BORDER = 0xFFF6C8DA;
        ACTION_OFF = 0xFFFBE2EC;
        SOIL_EDGE = 0xFFE2C3A0;
        GLOW = 0x33FF8FB5;
        ON_ACCENT = 0xFF4A0E24;
    }

    // ---------------- светлая (стандартная) ----------------

    private static void light() {
        BG_TOP = 0xFFF7F8FA;
        BG_BOTTOM = 0xFFEDEFF3;
        SURFACE = 0xFFFFFFFF;
        SURFACE_HI = 0xFFF1F3F7;
        STROKE = 0xFFE1E5EB;

        TEXT = 0xFF1B1F24;
        DIM = 0xFF3F454D;
        MUTED = 0xFF5D6470;
        FAINT = 0xFF646C79;
        DANGER = 0xFFB3261E;
        SUCCESS = 0xFF1B6E3C;
        WARNING = 0xFF7A5200;

        // спокойный синий: привычно и не спорит с цветами на экране
        ACCENT = 0xFF2459C8;
        ACCENT_SOFT = 0xFF1D4ED8;
        ACCENT_DEEP = 0xFF1E40AF;
        CYAN = 0xFF0E7490;
        GOLD = 0xFF9A4508;

        PINK = 0xFFBE185D;
        PINK_DEEP = 0xFF9D174D;
        LAVENDER = 0xFF6D28D9;
        BLUSH = 0x22E11D48;

        CARD = 0xFFFFFFFF;
        CARD_STROKE = 0xFFE1E5EB;
        NAV = 0xFFF7F8FA;

        PANEL_TOP = 0xFFEAF0F7;
        PANEL_BOTTOM = 0xFFFFFFFF;
        PANEL_BORDER = 0xFFD8DEE8;
        PANEL_TEXT = 0xFF1B1F24;
        CHIP = 0xFFEDF1F6;
        CHIP_BORDER = 0xFFDCE2EA;
        ACTION_OFF = 0xFFE8ECF2;
        SOIL_EDGE = 0xFFC9AE8C;
        GLOW = 0x1A2E6BE6;
        ON_ACCENT = 0xFFFFFFFF;
    }

    // ---------------- OLED: настоящий чёрный ----------------

    private static void oled() {
        // Фон ровно #000000: на OLED такие пиксели физически выключены.
        // Поверхности почти чёрные — их отделяют тонкие обводки, а не заливка.
        BG_TOP = 0xFF000000;
        BG_BOTTOM = 0xFF000000;
        SURFACE = 0xFF070707;
        SURFACE_HI = 0xFF101010;
        STROKE = 0xFF1A1A1A;

        TEXT = 0xFFEDEDED;
        DIM = 0xFFB9B9B9;
        MUTED = 0xFFA0A0A0;
        FAINT = 0xFF828282;
        DANGER = 0xFFFF8A7A;
        SUCCESS = 0xFF5AD0A8;
        WARNING = 0xFFC9A15E;

        // акцент приглушённый: яркая кнопка на весь экран — это лишний свет
        ACCENT = 0xFF178F6B;
        ACCENT_SOFT = 0xFF5AD0A8;
        ACCENT_DEEP = 0xFF1BA57D;
        CYAN = 0xFF8FBFCF;
        GOLD = 0xFFC9A15E;

        PINK = 0xFFCC8FA4;
        PINK_DEEP = 0xFF9E6478;
        LAVENDER = 0xFFA093D0;
        BLUSH = 0x22D08FA4;

        CARD = 0xFF070707;
        CARD_STROKE = 0xFF1A1A1A;
        NAV = 0xFF000000;

        PANEL_TOP = 0xFF080808;
        PANEL_BOTTOM = 0xFF000000;
        PANEL_BORDER = 0xFF1E1E1E;
        PANEL_TEXT = 0xFFEDEDED;
        CHIP = 0xFF0D0D0D;
        CHIP_BORDER = 0xFF262626;
        ACTION_OFF = 0xFF111111;
        SOIL_EDGE = 0xFF0A0705;
        GLOW = 0x00000000;   // свечения нет: каждый светлый пиксель — расход
        ON_ACCENT = 0xFF04120D;
    }
    /** «Новогодняя»: золото на ночном небе — тёплый акцент, глубокий синий фон. */
    private static void newYear() {
        BG_TOP = 0xFF0B1730;
        BG_BOTTOM = 0xFF050B18;
        SURFACE = 0xFF12203A;
        SURFACE_HI = 0xFF1A2B4A;
        STROKE = 0xFF2B4468;

        TEXT = 0xFFF2F7FF;
        DIM = 0xFFC8D8F0;
        MUTED = 0xFF9DB3D0;
        FAINT = 0xFF849AB8;
        DANGER = 0xFFFF9A8A;
        SUCCESS = 0xFF8FD8FF;
        WARNING = 0xFFF6D48A;

        ACCENT = 0xFFF6D48A;
        ACCENT_SOFT = 0xFFFFE9B0;
        ACCENT_DEEP = 0xFFC9A24A;
        CYAN = 0xFF8FD8FF;
        GOLD = 0xFFF6D48A;

        PINK = 0xFFE0A0A8;
        PINK_DEEP = 0xFFB87A84;
        LAVENDER = 0xFFA9B8E0;
        BLUSH = 0x22F6D48A;

        CARD = 0xFF12203A;
        CARD_STROKE = 0xFF2B4468;
        NAV = 0xFF0A1428;

        PANEL_TOP = 0xFF142238;
        PANEL_BOTTOM = 0xFF0A1526;
        PANEL_BORDER = 0xFF33507A;
        PANEL_TEXT = 0xFFF2F7FF;
        CHIP = 0xFF16263F;
        CHIP_BORDER = 0xFF33507A;
        ACTION_OFF = 0xFF16263F;
        SOIL_EDGE = 0xFF08131F;
        GLOW = 0x33FFD772;   // тёплое свечение вокруг акцента
        ON_ACCENT = 0xFF0C1220;
    }
    public static void bars(Activity a) {
        View d = a.getWindow().getDecorView();
        int flags = d.getSystemUiVisibility();
        if (isLight()) flags |= View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR;
        else flags &= ~View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR;
        d.setSystemUiVisibility(flags);
    }
}
