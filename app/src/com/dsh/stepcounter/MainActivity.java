package com.dsh.stepcounter;

import android.animation.ValueAnimator;
import android.app.Activity;
import android.app.AlarmManager;
import android.app.AlertDialog;
import android.content.DialogInterface;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.pm.PackageManager;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.media.AudioAttributes;
import android.media.SoundPool;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.os.PowerManager;
import android.provider.Settings;
import android.os.Handler;
import android.os.Looper;
import android.text.InputType;
import android.text.SpannableStringBuilder;
import android.text.Spanned;
import android.text.style.ForegroundColorSpan;
import android.text.style.RelativeSizeSpan;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.view.animation.DecelerateInterpolator;
import android.view.animation.OvershootInterpolator;
import android.view.ViewGroup;
import android.view.WindowInsets;
import android.widget.Button;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.Toast;
import android.widget.TextView;

import java.io.File;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Date;
import java.util.List;
import java.util.Locale;

public class MainActivity extends Activity {



    private static final int REQ_PERMS = 100;
    /** Пришёл запрос открыть окно идущего ивента «Танки» (после награды). */
    public static final String EXTRA_OPEN_TANK_EVENT = "open_tank_event";

    private TextView headerTitle;
    private SwipeFrameLayout container;
    private View stepsPage;
    private GardenView garden;
    private QuestsView quests;
    private ScrollView profilePage;
    private AvatarView avatar;
    private TextView nickView, rankView, profSub, profAch;
    private TextView statP, statS, statW, statT, statStepsStreak, statNormDays;
    private TextView dBest, dAvg, dTotal, dDays, dFlowers, dSpecies;
    private Button goalButton;
    private Button shopButton, herbButton, bagButton, achButton;

    private TextView headerSub;
    private ScrollView eventPage;
    private LinearLayout eventBox;
    private final android.os.Handler clockHandler =
            new android.os.Handler(android.os.Looper.getMainLooper());
    private final Runnable clockTick = new Runnable() {
        @Override public void run() {
            updateClock();
            clockHandler.postDelayed(this, 20000);
        }
    };
    private Bitmap avatarBitmap;
    private ScrollView achPage;

    private TextView stepsView;
    private TextView goalView;
    /** Строка «≈ 5,0 км · 62 мин» внутри кольца. */
    private TextView subView;
    /** Диапазон графика: 7, 30 или 90 дней. */
    private int histRange = 7;
    private final java.util.ArrayList<TextView> rangeTabs = new java.util.ArrayList<>();
    private TextView pill;
    private TextView diagView;
    private RingView ring;

    private FrameLayout ringBox;          // шайба шагов целиком (кольцо + цифры)
    private RingBubble numbersBox;        // цифры с рамкой в стиле кольца
    private float ringZoom = 0f;          // 0 — на месте, 1 — выдвинута к глазам
    private ValueAnimator ringZoomAnim;
    private HistoryView history;
    private TextView historyHint;
    private Button serviceButton;
    private Button batteryButton;
    private Button manualButton;
    private TextView cardWater, cardStreak, nextLeek;
    private LinearLayout nextLeekRow;
    private CountUp waterCount, pointsCount;

    private LinearLayout nav;
    private final List<LinearLayout> navItems = new ArrayList<>();
    private final List<TabIcon> navIcons = new ArrayList<>();
    private final List<TextView> navLabels = new ArrayList<>();

    private GameState game;
    private View lastPage;
    private LinearLayout pageDots;
    /** R-06: пятая вкладка «События» видна только с анонса (сезон, афиша или живое событие). */
    private boolean eventTabVisible;
    private int tab = 0;
    private final String[] TITLES = {"ШагоСад", "Сад", "Задания", "Профиль", "События"};

    private final Handler ui = new Handler(Looper.getMainLooper());
    private volatile boolean syncing = false;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        Theme.load(this);
        setTheme(Theme.styleRes());
        super.onCreate(savedInstanceState);
        Theme.bars(this);
        getWindow().setStatusBarColor(Color.TRANSPARENT);
        getWindow().setNavigationBarColor(Color.TRANSPARENT);
        // без согласия на обработку данных игра не запускается ни при каком входе
        if (!ConsentActivity.agreed(this)) {
            startActivity(new android.content.Intent(this, ConsentActivity.class));
            finish();
            return;
        }
        // проверка каналов — раньше первой отправки счёта: пока человек
        // смотрит на сад, приложение уже знает, жив ли основной адрес
        Social.probeChannels(getApplicationContext());
        game = GameState.load(this);
        normalizeTankProgress();
        clearOldTankTabOverrides();
        game.ensureIdentity();
        game.repairMidnightSteps(this);
        // счётчик цветов появился позже коллекции: подхватываем уже открытые виды,
        // чтобы человек не оказался с нулём в рейтинге
        if (game.flowersCollected == 0 && !game.collection().isEmpty()) {
            game.flowersCollected = game.collection().size();
            game.save(this);
        }

        loadAvatar();
        if (game.recoveredFromBackup) {
            Toast.makeText(this, "Сад восстановлен из последней резервной копии",
                    Toast.LENGTH_LONG).show();
        } else if (game.recoveryFailed) {
            Toast.makeText(this, "Файл сада повреждён — повреждённая копия сохранена отдельно. "
                    + "Прогресс из неё прочитать не удалось.", Toast.LENGTH_LONG).show();
        }
        if (game.wasReset) {
            getSharedPreferences(Steps.PREFS, MODE_PRIVATE).edit()
                    .putInt("manual_steps", 0).putString("manual_day", Steps.today()).apply();
            Toast.makeText(this, "Новая версия экономики: прогресс начат заново",
                    Toast.LENGTH_LONG).show();
        }
        game.save(this);
        // фон и украшения уходят под интерфейс: ветки — подложка, а не поверх кнопок
        View content = buildUi();
        android.graphics.drawable.Drawable pageBg = content.getBackground();
        content.setBackground(null);
        android.widget.FrameLayout holder = new android.widget.FrameLayout(this);
        if (pageBg != null) holder.setBackground(pageBg);
        SnowBackdrop.attach(this, holder);   // статичные снежинки для новогодней темы
        NewYearDecor.attach(this, holder);
        holder.addView(content, new android.widget.FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
        setContentView(holder);
        // Награды: всё, что получено и ещё ни разу не показывалось, проигрываем
        // по очереди полноэкранно. После обновления сюда попадут и старые медали.
        final java.util.List<Achievements.Ach> toShow = Achievements.unshown(game, this);
        if (!toShow.isEmpty()) {
            getWindow().getDecorView().post(new Runnable() {
                @Override public void run() {
                    AchievementActivity.showQueue(MainActivity.this, toShow);
                }
            });
        }
        AlarmScheduler.schedule(this);
        SyncJobService.schedule(this);   // замер шагов в фоне: точная разбивка по дням
        AlarmScheduler.scheduleSync(this);   // и будильник: он пробивается через сон
        askFirstRunPermissions();
        ensureMidnightPermissions();
        // погода для сцены: один запрос на запуск приложения, дальше живёт кэш
        Weather.refreshOnStart(this);

        SharedPreferences sp = getSharedPreferences(Steps.PREFS, MODE_PRIVATE);
        if (!sp.getBoolean("onboarding_off", false)) {
            startActivity(new Intent(this, OnboardingActivity.class));
        }
        showTab(0);
        handleOpenTankEvent(getIntent());
}

    @Override
    protected void onNewIntent(Intent intent) {
        super.onNewIntent(intent);
        setIntent(intent);
        handleOpenTankEvent(intent);
    }

    /** Убираем тестовые переключатели старой вкладки «Танки»: ивенты идут по датам. */
    private void clearOldTankTabOverrides() {
        SharedPreferences sp = getSharedPreferences(Steps.PREFS, MODE_PRIVATE);
        if (sp.getBoolean("tank_tab_removed", false)) return;
        sp.edit()
                .putBoolean("tank_tab_removed", true)
                .putInt(TankEvent.PREF_MODE, 0)
                .remove(TankEvent.PREF_FORCE_PROMO)
                .putInt(NewYear.PREF_MODE, 0)
                .remove(NewYear.PREF_FORCE_EVENT)
                .remove(NewYear.PREF_FORCE_PROMO)
                .apply();
    }

    /** После полного прохождения «Танков» прогресс для нового захода начинается с 1 уровня. */
    private void normalizeTankProgress() {
        if (game != null && game.tankLevel >= TankEvent.LEVELS) {
            // 10 уровней пройдены — награда точно выдана; прогресс для нового захода с 1-го
            if (!game.tankCard) game.awardTank();
            game.tankLevel = 0;
            game.save(this);
        }
    }

    /** Открыть вкладку «События» с окном идущего ивента «Танки». */
    private void handleOpenTankEvent(Intent intent) {
        if (intent == null || !intent.getBooleanExtra(EXTRA_OPEN_TANK_EVENT, false)) return;
        intent.removeExtra(EXTRA_OPEN_TANK_EVENT);
        rebuildEvents();
        updateEventTabVisibility();
        if (eventTabVisible) {
            showTab(4);
        }
    }

    @Override
    protected void onResume() {
        super.onResume();
        // после возврата из системных настроек переставляем полуночный будильник
        AlarmScheduler.schedule(this);
        ensureMidnightPermissions();
        // настройки могли изменить состояние игры — перечитываем файл
        game = GameState.load(this);
        normalizeTankProgress();
        if (garden != null) garden.setGame(game);
        if (quests != null) quests.setGame(game);
        resumed = true;
        loadAvatar();
        // пропущенные дни проверяем при каждом возврате: сорняки и засыхание
        if (game.checkMissedDays(this)) game.save(this);
        refreshAll();
        rebuildEvents();   // вкладка событий зависит от даты и тестового флага
        updateEventTabVisibility();
        runSync();
        // Перерегистрируем живой слушатель на каждом возврате: после выдачи
        // разрешения старый объект датчика мог остаться, но слушатель — нет.
        stopLiveSteps();
        startLiveSteps();   // живой счётчик: цифра меняется, как только сделан шаг
        ui.removeCallbacks(ticker);
        ui.post(ticker);
        // часы в шапке: обновляем время, дату и город
        updateClock();
        clockHandler.removeCallbacks(clockTick);
        clockHandler.postDelayed(clockTick, 20000);
    }

    @Override
    protected void onPause() {
        resumed = false;
        stopLiveSteps();
        clockHandler.removeCallbacks(clockTick);
        ui.removeCallbacks(ticker);
        super.onPause();
    }

    // ---------------- размеры/шрифты ----------------

    private int dp(int v) {
        return Math.round(TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_DIP, v,
                getResources().getDisplayMetrics()));
    }

    private GradientDrawable rounded(int color, int radiusDp) {
        GradientDrawable d = new GradientDrawable();
        d.setColor(color);
        d.setCornerRadius(dp(radiusDp));
        return d;
    }

    // ---------------- каркас ----------------

    private View buildUi() {
        final int pad = dp(Ui.SCREEN_PAD);

        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        // Страницы вкладок не должны рисоваться поверх шапки и уходить под
        // системную строку: содержимое прокручиваемого профиля/событий режется
        // по области контейнера под шапкой (владелец, 15.12.2026).
        root.setClipChildren(true);
        root.setBackgroundColor(Theme.BG_TOP);

        root.setOnApplyWindowInsetsListener(new View.OnApplyWindowInsetsListener() {
            @Override public WindowInsets onApplyWindowInsets(View v, WindowInsets insets) {
                v.setPadding(0, insets.getSystemWindowInsetTop(), 0, insets.getSystemWindowInsetBottom());
                return insets;
            }
        });

        // шапка: при крупном системном шрифте дата уходит на вторую строку,
        // чтобы название профиля/настроек не ломалось посреди слова.
        boolean bigFont = getResources().getConfiguration().fontScale >= 1.5f;
        LinearLayout header = new LinearLayout(this);
        header.setOrientation(bigFont ? LinearLayout.VERTICAL : LinearLayout.HORIZONTAL);
        header.setGravity(bigFont ? Gravity.START : Gravity.CENTER_VERTICAL);
        header.setPadding(pad, dp(14), pad, dp(6));

        headerTitle = new TextView(this);
        headerTitle.setText(TITLES[0]);
        headerTitle.setTextColor(Theme.TEXT);
        headerTitle.setTextSize(Ui.T_TITLE);
        headerTitle.setTypeface(Ui.medium());
        // D-14: длинные названия переносятся по словам, без автоужатия до 11 sp.
        headerTitle.setMaxLines(2);

        GearView gear = new GearView(this);
        View gearBtn = Ui.iconButton(this, gear, 24, "Настройки",
                new View.OnClickListener() {
                    @Override public void onClick(View v) {
                        startActivity(new Intent(MainActivity.this, SettingsActivity.class));
                    }
                });
        LinearLayout.LayoutParams glp = new LinearLayout.LayoutParams(dp(Ui.TOUCH), dp(Ui.TOUCH));
        glp.leftMargin = dp(Ui.S2);

        // Шапка справа: дата и город (время уже есть в системной строке — D-25).
        headerSub = new TextView(this);
        headerSub.setTextColor(Theme.MUTED);
        headerSub.setTextSize(Ui.T_CAPTION);
        headerSub.setGravity(bigFont ? Gravity.START : Gravity.END);
        headerSub.setMaxLines(2);

        if (bigFont) {
            LinearLayout top = new LinearLayout(this);
            top.setOrientation(LinearLayout.HORIZONTAL);
            top.setGravity(Gravity.CENTER_VERTICAL);
            top.addView(headerTitle, new LinearLayout.LayoutParams(0,
                    ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
            top.addView(gearBtn, glp);
            header.addView(top, new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
            LinearLayout.LayoutParams hsp = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            hsp.topMargin = dp(4);
            header.addView(headerSub, hsp);
        } else {
            header.addView(headerTitle, new LinearLayout.LayoutParams(0,
                    ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
            header.addView(headerSub);
            header.addView(gearBtn, glp);
        }
        updateClock();
        root.addView(header);

        root.addView(Ui.divider(this));

        container = new SwipeFrameLayout(this);
        container.setClipChildren(false);
        ((SwipeFrameLayout) container).setListener(new SwipeFrameLayout.Listener() {
            @Override public void onSwipe(int direction) {
                int next = tab + (direction < 0 ? 1 : -1);
                if (next < 0 || next >= TITLES.length) return;
                if (next == 4 && !eventTabVisible) return;
                showTab(next, direction);
            }
        });
        root.addView(container, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f));

        // D-28: на 320 dp и при крупном шрифте главная прокручивается,
        // а на обычном экране fillViewport сохраняет распорку и нижнюю карточку.
        ScrollView stepsScroll = new ScrollView(this);
        stepsScroll.setFillViewport(true);
        stepsScroll.addView(buildStepsPage(), new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        stepsPage = stepsScroll;
        garden = new GardenView(this);
        garden.setGame(game);
        garden.setListener(new GardenView.Listener() {
            @Override public void onTap() {
                boolean collected = false;
                if (game.withered) {
                    // сначала перекопать: цветок засох, рост не идёт
                    if (game.shovels <= 0) {
                        openShopTools();
                        return;
                    }
                    garden.digOut(new Runnable() {
                        @Override public void run() {
                            game.digUp();
                            Haptics.tap(MainActivity.this);
                            Toast.makeText(MainActivity.this,
                                    "Земля перекопана — сажаем то же семя", Toast.LENGTH_SHORT).show();
                            afterGardenAction();
                        }
                    });
                    return;
                } else if (game.weeds > 0) {
                    // сорняки глушат цветок, пока их не срежут
                    if (game.hoes <= 0) {
                        openShopTools();
                        return;
                    }
                    garden.cutWeeds(new Runnable() {
                        @Override public void run() {
                            game.cutWeed();
                            Haptics.tap(MainActivity.this);
                            Toast.makeText(MainActivity.this,
                                    game.weeds > 0 ? "Срезан один сорняк, осталось " + game.weeds
                                            : "Сорняки срезаны — можно поливать",
                                    Toast.LENGTH_SHORT).show();
                            afterGardenAction();
                        }
                    });
                    return;
                } else if (game.stage[0] >= GameState.STAGES) {
                    // цветок готов: одиночный тап НЕ собирает, только удержание
                    return;
                } else if (game.waterPlot(0, Steps.today())) {
                    garden.water();
                    Haptics.tap(MainActivity.this);
                } else {
                    Toast.makeText(MainActivity.this,
                            "Нужна вода: " + Ui.steps(game.stepCost()) + " = 1 лейка", Toast.LENGTH_SHORT).show();
                }
                game.save(MainActivity.this);
                garden.setGame(game);
                quests.setGame(game);
                refreshWaterCard();
                refreshProfile();
                checkAchievements();
                // сначала блёстки, потом открытка: иначе диалог закрывает конфетти
                if (collected) {
                    garden.postDelayed(new Runnable() {
                        @Override public void run() { showNewCard(); }
                    }, 800);
                }
            }

            @Override public void onCollected() {
                if (game.stage[0] < GameState.STAGES) return;
                game.collect();
                cardFlowActive = true;       // уведомление о достижении ждёт закрытия открытки
                garden.celebrate();
                Haptics.bloom(MainActivity.this);
                game.save(MainActivity.this);
                garden.setGame(game);
                quests.setGame(game);
                refreshWaterCard();
                refreshProfile();
                checkAchievements();
                garden.postDelayed(new Runnable() {
                    @Override public void run() { showNewCard(); }
                }, 800);
            }
        });

        quests = new QuestsView(this);
        quests.setGame(game);

        container.addView(stepsPage, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
        container.addView(garden, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
        container.addView(quests, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
        profilePage = buildProfilePage();
        container.addView(profilePage, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));

        // Пятая вкладка — «Ивенты». Достижения переехали в профиль кнопкой,
        // чтобы освободить место под праздничные события.
        achPage = buildEventsPage();
        container.addView(achPage, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));

        // D-25: ряд точек над меню убран — он дублировал подсветку вкладок.
        root.addView(Ui.divider(this));
        nav = buildNav();
        root.addView(nav, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        return root;
    }

    /** Время, дата и город в шапке. Город берём из погоды, если он уже известен. */
    private void updateClock() {
        if (headerSub == null) return;
        Date now = new Date();
        String date = new SimpleDateFormat("d MMMM", new Locale("ru")).format(now);
        String city = Weather.city(this);
        headerSub.setText(city.isEmpty() ? date : date + " · " + city);
    }

    /** Открыть магазин сразу на вкладке «Инструменты». */
    private void openShopTools() {
        Intent i = new Intent(this, ShopActivity.class);
        i.putExtra("tab", 1);
        startActivity(i);
    }

    /** Сохранить состояние и обновить экраны после действия в саду. */
    private void afterGardenAction() {
        game.save(this);
        if (garden != null) garden.setGame(game);
        if (quests != null) quests.setGame(game);
        refreshWaterCard();
        refreshProfile();
        checkAchievements();
    }

    private LinearLayout buildNav() {
        LinearLayout bar = new LinearLayout(this);
        bar.setOrientation(LinearLayout.HORIZONTAL);
        bar.setBackgroundColor(Theme.NAV);
        // D-28: на 320 dp пять подписей 14 sp помещаются, только если
        // не тратить ширину на боковые поля панели.
        bar.setPadding(0, dp(8), 0, dp(8));

        String[] names = {"Шаги", "Сад", "Задания", "Профиль", "События"};
        for (int i = 0; i < names.length; i++) {
            final int index = i;
            LinearLayout item = new LinearLayout(this);
            item.setOrientation(LinearLayout.VERTICAL);
            item.setGravity(Gravity.CENTER);
            item.setPadding(dp(2), dp(4), dp(2), dp(4));
            // D-16: границы округляются вниз на доли dp — подстраховываем 48 dp.
            item.setMinimumHeight(dp(Ui.TOUCH));
            item.setOnClickListener(new View.OnClickListener() {
                @Override public void onClick(View v) { showTab(index); }
            });

            TabIcon icon = new TabIcon(this);
            icon.setType(i);
            LinearLayout.LayoutParams ilp = new LinearLayout.LayoutParams(dp(20), dp(20));
            ilp.bottomMargin = dp(3);
            item.addView(icon, ilp);

            // D-13, D-14: подпись 14 sp без автоужимания до 8 sp.
            item.setContentDescription(names[i]);
            TextView label = new TextView(this);
            label.setText(names[i]);
            label.setTextSize(Ui.T_CAPTION);
            // без этого TextView добавляет шрифтовые поля сверху и снизу,
            // и подпись визуально «висит» ниже иконки
            label.setIncludeFontPadding(false);
            label.setGravity(Gravity.CENTER);
            // D-37: при 200% подпись переносится на две строки, а не обрезается.
            label.setSingleLine(false);
            label.setMaxLines(2);
            label.setEllipsize(null);
            label.setTextColor(Theme.FAINT);
            // на всю ширину колонки: тогда текст центрируется ровно в ней,
            // а не гуляет на пиксель из-за wrap_content
            item.addView(label, new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

            bar.addView(item, new LinearLayout.LayoutParams(0,
                    ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

            navItems.add(item);
            navIcons.add(icon);
            navLabels.add(label);
        }
        eventTabVisible = shouldShowEventsTab();
        navItems.get(4).setVisibility(eventTabVisible ? View.VISIBLE : View.GONE);
        return bar;
    }

    /** R-06: «События» показываем с анонса — афиша, сезон или идущее событие. */
    private boolean shouldShowEventsTab() {
        // Между праздниками здесь «Стражи сезонов», а после февральского ивента — постоянно.
        return SeasonMatchEvent.available(this) || NewYear.active(this) || NewYear.promoActive(this)
                || Event.active(this) || TankEvent.active(this) || TankEvent.promoActive(this);
    }

    private void updateEventTabVisibility() {
        boolean show = shouldShowEventsTab();
        if (show == eventTabVisible) return;
        eventTabVisible = show;
        if (navItems.size() > 4) {
            navItems.get(4).setVisibility(show ? View.VISIBLE : View.GONE);
        }
        if (!show && tab == 4) showTab(0);
    }

    private void showTab(int index) { showTab(index, 0); }

    private void showTab(int index, int dir) {
        // R-06: скрытую вкладку «События» нельзя открыть ни тапом, ни свайпом.
        if (index == 4 && !eventTabVisible) return;
        if (tab != index) Haptics.tap(this);
        tab = index;
        stepsPage.setVisibility(index == 0 ? View.VISIBLE : View.GONE);
        garden.setVisibility(index == 1 ? View.VISIBLE : View.GONE);
        quests.setVisibility(index == 2 ? View.VISIBLE : View.GONE);
        profilePage.setVisibility(index == 3 ? View.VISIBLE : View.GONE);
        achPage.setVisibility(index == 4 ? View.VISIBLE : View.GONE);
        headerTitle.setText(TITLES[index]);
        if (index == 4) rebuildEvents();

        for (int i = 0; i < navItems.size(); i++) {
            boolean on = i == index;
            GradientDrawable dg = new GradientDrawable();
            dg.setCornerRadius(dp(18));
            // у невыбранной вкладки фон должен совпадать с полосой меню,
            // иначе тёмные плашки висят под всеми пятью пунктами
            dg.setColor(on ? Theme.SURFACE : Theme.BG_TOP);
            navItems.get(i).setBackground(dg);
            navItems.get(i).setSelected(on);
            // D-35, D-36: состояние вкладки читается словами и для TalkBack,
            // а не только цветом.
            navItems.get(i).setContentDescription(on
                    ? navLabels.get(i).getText() + ", выбрано"
                    : String.valueOf(navLabels.get(i).getText()));
            navIcons.get(i).setActive(on);
            navLabels.get(i).setTextColor(on ? Theme.ACCENT_SOFT : Theme.MUTED);
        }

        if (index == 0) refreshWaterCard();
        if (index == 1) garden.setGame(game);
        if (index == 2) quests.setGame(game);
        if (index == 3) refreshProfile();

        View page = index == 0 ? stepsPage : index == 1 ? garden
                : index == 2 ? quests : index == 3 ? profilePage : achPage;
        if (page == null) return;

        float w = container.getWidth();
        if (dir != 0 && w > 0) {
            final View old = lastPage;

            page.setTranslationX(-dir * w);
            page.setAlpha(0.55f);
            page.setScaleX(0.97f);
            page.setScaleY(0.97f);
            page.animate()
                    .translationX(0f)
                    .alpha(1f)
                    .scaleX(1f)
                    .scaleY(1f)
                    .setDuration(340)
                    // пружинка: страница чуть «перелетает» и возвращается
                    .setInterpolator(new OvershootInterpolator(1.05f))
                    .start();

            if (old != null && old != page) {
                old.animate()
                        .translationX(dir * w * 0.6f)
                        .alpha(0f)
                        .setDuration(220)
                        .setInterpolator(new DecelerateInterpolator(1.4f))
                        .withEndAction(new Runnable() {
                            @Override public void run() {
                                old.setTranslationX(0f);
                                old.setAlpha(1f);
                            }
                        })
                        .start();
            }


        } else {
            page.setTranslationX(0f);
            page.setAlpha(1f);
        }
        lastPage = page;

    }

    // ---------------- вкладка шагов ----------------

    private LinearLayout buildStepsPage() {
        LinearLayout page = new LinearLayout(this);
        page.setOrientation(LinearLayout.VERTICAL);
        page.setPadding(dp(16), 0, dp(16), dp(8));

        page.addView(new View(this), new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f));

        FrameLayout ringBox = new FrameLayout(this);
        this.ringBox = ringBox;
        // при приближении кольцо рисуется крупнее габаритов вью — не обрезаем его
        ringBox.setClipChildren(false);
        page.setClipChildren(false);
        // кольцо крупнее: под ним умещаются и пяти-, и шестизначные шаги без мельчения
        LinearLayout.LayoutParams rlp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, dp(250));
        rlp.gravity = Gravity.CENTER_HORIZONTAL;
        rlp.topMargin = dp(6);
        page.addView(ringBox, rlp);

        // тап по шайбе: она выдвигается к глазам (всё внутри крупнее), второй тап — назад
        ringBox.setClickable(true);
        ringBox.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { toggleRingZoom(); }
        });

        // как рисовать кольцо — из настроек: плоское, объём или текстура из Blender
        ring = new RingView(this);
        ring.setMode(RingMode.get(this));
        ringBox.addView(ring, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));

        RingBubble numbers = new RingBubble(this);
        this.numbersBox = numbers;
        numbers.setOrientation(LinearLayout.VERTICAL);
        numbers.setGravity(Gravity.CENTER);
        // отступ, чтобы линия рамки не липла к цифрам при приближении
        numbers.setPadding(dp(26), dp(30), dp(26), dp(30));
        // три строки внутри кольца чуть выше центра, иначе нижняя лежит на дуге
        numbers.setTranslationY(-dp(7));
        FrameLayout.LayoutParams nlp = new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        nlp.gravity = Gravity.CENTER;
        ringBox.addView(numbers, nlp);

        stepsView = new TextView(this);
        stepsView.setText("0");
        stepsView.setTextColor(Theme.TEXT);
        stepsView.setTextSize(52);
        stepsView.setIncludeFontPadding(false);
        // D-11: тонкое начертание убрано, цифры кольца — medium.
        stepsView.setTypeface(Ui.medium());
        stepsView.setGravity(Gravity.CENTER);
        stepsView.setTextAlignment(TextView.TEXT_ALIGNMENT_CENTER);
        // десятки тысяч шагов не должны вылезать за круг: размер подбирается сам,
        // а боковые отступы держат текст внутри дуги
        stepsView.setSingleLine(true);
        // ширина ровно по внутреннему кругу: иначе пять цифр вылезают за дугу
        stepsView.setAutoSizeTextTypeUniformWithConfiguration(18, 52, 1, TypedValue.COMPLEX_UNIT_SP);
        LinearLayout.LayoutParams sl = new LinearLayout.LayoutParams(
                dp(150), ViewGroup.LayoutParams.WRAP_CONTENT);
        sl.gravity = Gravity.CENTER_HORIZONTAL;
        numbers.addView(stepsView, sl);

        goalView = new TextView(this);
        goalView.setText("из 10 000 шагов");
        goalView.setTextColor(Theme.MUTED);
        goalView.setTextSize(Ui.T_CAPTION);
        goalView.setGravity(Gravity.CENTER);
        goalView.setTextAlignment(TextView.TEXT_ALIGNMENT_CENTER);
        // ширина по тексту: иначе в приближении строка «из … · ×2» переносится,
        // потому что её держит ширина крупных цифр
        LinearLayout.LayoutParams glp2 = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        glp2.gravity = Gravity.CENTER_HORIZONTAL;
        numbers.addView(goalView, glp2);

        // расстояние и время в движении — одной мелкой строкой внутри кольца:
        // тем, кто пришёл за шагомером, это нужно сразу, а места почти не занимает
        subView = new TextView(this);
        subView.setTextColor(Theme.FAINT);
        subView.setTextSize(Ui.T_CAPTION);
        // строка может вырасти до «км · мин · ккал» — подбираем размер сами
        subView.setSingleLine(false);
        subView.setGravity(Gravity.CENTER);
        subView.setTextAlignment(TextView.TEXT_ALIGNMENT_CENTER);
        LinearLayout.LayoutParams svlp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        svlp.gravity = Gravity.CENTER_HORIZONTAL;
        svlp.topMargin = dp(2);
        numbers.addView(subView, svlp);

        pill = new TextView(this);
        pill.setTextSize(Ui.T_CAPTION);
        pill.setTypeface(Ui.medium());
        pill.setTextColor(Theme.ACCENT_SOFT);
        pill.setGravity(Gravity.CENTER);
        pill.setPadding(dp(16), dp(8), dp(16), dp(8));
        LinearLayout.LayoutParams plp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        plp.gravity = Gravity.CENTER_HORIZONTAL;
        plp.topMargin = dp(10);
        page.addView(pill, plp);

        // D-28/D-37: на узком экране (320 dp) и при крупном шрифте заголовок
        // и переключатель диапазона — в два ряда, иначе слово «График» ломается.
        // На обычном экране остаётся прежняя строка в одну линию.
        final boolean bigFont = getResources().getConfiguration().fontScale >= 1.5f;
        final boolean stackHead = bigFont
                || getResources().getConfiguration().screenWidthDp < 340;
        LinearLayout chartHead = new LinearLayout(this);
        chartHead.setOrientation(stackHead ? LinearLayout.VERTICAL : LinearLayout.HORIZONTAL);
        chartHead.setGravity(stackHead ? Gravity.START : Gravity.CENTER_VERTICAL);
        LinearLayout.LayoutParams chl = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        chl.topMargin = dp(12);
        page.addView(chartHead, chl);

        TextView weekTitle = new TextView(this);
        weekTitle.setText("График");
        weekTitle.setTextColor(Theme.FAINT);
        weekTitle.setTextSize(Ui.T_CAPS);
        if (stackHead) {
            chartHead.addView(weekTitle, new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        } else {
            chartHead.addView(weekTitle, new LinearLayout.LayoutParams(0,
                    ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        }

        LinearLayout rangeRow = new LinearLayout(this);
        // D-37: при 200% три диапазона не помещаются в строку — столбиком.
        rangeRow.setOrientation(bigFont ? LinearLayout.VERTICAL : LinearLayout.HORIZONTAL);
        rangeRow.setGravity(bigFont ? Gravity.START : (Gravity.END | Gravity.CENTER_VERTICAL));
        LinearLayout.LayoutParams rrow;
        if (stackHead) {
            rrow = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            rrow.topMargin = dp(Ui.S2);
        } else {
            rrow = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        }
        chartHead.addView(rangeRow, rrow);

        final int[] ranges = {7, 30, 90};
        final String[] rangeNames = {"7 дней", "30 дней", "90 дней"};
        rangeTabs.clear();
        for (int i = 0; i < ranges.length; i++) {
            final int days = ranges[i];
            TextView tab = new TextView(this);
            tab.setText(rangeNames[i]);
            tab.setTextSize(Ui.T_CAPTION);
            tab.setTypeface(Ui.medium());
            tab.setGravity(Gravity.CENTER);
            tab.setPadding(dp(12), dp(10), dp(12), dp(10));
            // D-16: цель касания не меньше 48 dp, зазор 8 dp.
            tab.setMinHeight(dp(Ui.TOUCH));
            tab.setMinimumHeight(dp(Ui.TOUCH));
            tab.setMinWidth(dp(Ui.TOUCH));
            tab.setMinimumWidth(dp(Ui.TOUCH));
            tab.setContentDescription(rangeNames[i]);
            GradientDrawable tbg = new GradientDrawable();
            tbg.setCornerRadius(dp(Ui.R_LARGE));
            tbg.setColor(Theme.SURFACE_HI);
            tab.setBackground(tbg);
            LinearLayout.LayoutParams tlp;
            if (bigFont) {
                tlp = new LinearLayout.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
                if (i > 0) tlp.topMargin = dp(Ui.GAP);
            } else {
                tlp = new LinearLayout.LayoutParams(
                        ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
                if (i > 0) tlp.leftMargin = dp(Ui.GAP);
            }
            tab.setOnClickListener(new View.OnClickListener() {
                @Override public void onClick(View v) {
                    if (histRange == days) return;
                    histRange = days;
                    styleRangeTabs();
                    updateHistory(totalSteps());
                }
            });
            rangeRow.addView(tab, tlp);
            rangeTabs.add(tab);
        }
        histRange = 7;
        styleRangeTabs();

        history = new HistoryView(this);
        LinearLayout.LayoutParams hlp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, dp(118));
        hlp.topMargin = dp(6);
        page.addView(history, hlp);

        historyHint = new TextView(this);
        historyHint.setText("График появится, когда наберётся пара дней.");
        historyHint.setTextColor(Theme.FAINT);
        historyHint.setTextSize(Ui.T_CAPTION);
        historyHint.setGravity(Gravity.CENTER);
        historyHint.setTextAlignment(TextView.TEXT_ALIGNMENT_CENTER);
        page.addView(historyHint, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        // «до лейки» раньше жило только в саду — теперь видно и здесь.
        // Это настоящая строка-кнопка: высота 48 dp, скруглённая подложка и
        // шеврон, чтобы переход в сад читался и глазами, и под пальцем.
        nextLeekRow = new LinearLayout(this);
        nextLeekRow.setOrientation(LinearLayout.HORIZONTAL);
        nextLeekRow.setGravity(Gravity.CENTER_VERTICAL);
        nextLeekRow.setMinimumHeight(dp(Ui.TOUCH));
        nextLeekRow.setClickable(true);
        nextLeekRow.setFocusable(true);
        GradientDrawable nlb = new GradientDrawable();
        nlb.setColor(Theme.SURFACE);
        nlb.setCornerRadius(dp(Ui.R_LARGE));
        nlb.setStroke(dp(1), Theme.STROKE);
        nextLeekRow.setBackground(nlb);
        nextLeekRow.setPadding(dp(Ui.S3), 0, dp(Ui.S2), 0);
        nextLeek = new TextView(this);
        nextLeek.setTextColor(Theme.TEXT);
        nextLeek.setTextSize(Ui.T_CAPTION);
        nextLeek.setGravity(Gravity.CENTER_VERTICAL);
        nextLeekRow.addView(nextLeek, new LinearLayout.LayoutParams(0,
                ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        nextLeekRow.addView(Ui.chevron(this, Theme.MUTED));
        LinearLayout.LayoutParams nll = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        nll.topMargin = dp(8);
        nextLeekRow.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { showTab(1); }
        });
        page.addView(nextLeekRow, nll);

        // распорка: карточка воды держится у нижнего края, а не висит посередине
        page.addView(new View(this), new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f));

        LinearLayout gardenCard = new LinearLayout(this);
        gardenCard.setOrientation(LinearLayout.HORIZONTAL);
        gardenCard.setGravity(Gravity.CENTER_VERTICAL);
        GradientDrawable gc = new GradientDrawable();
        gc.setColor(Theme.SURFACE);
        gc.setCornerRadius(dp(Ui.R_LARGE));
        gc.setStroke(dp(1), Theme.STROKE);
        gardenCard.setBackground(gc);
        gardenCard.setPadding(dp(16), dp(12), dp(16), dp(12));
        gardenCard.setContentDescription("Вода и поливы подряд. Открыть сад");
        gardenCard.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { showTab(1); }
        });
        LinearLayout.LayoutParams gclp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        gclp.topMargin = dp(10);
        page.addView(gardenCard, gclp);

        LinearLayout col1 = new LinearLayout(this);
        col1.setOrientation(LinearLayout.VERTICAL);
        TextView l1 = new TextView(this);
        l1.setText("Вода");
        l1.setTextColor(Theme.FAINT);
        l1.setTextSize(Ui.T_CAPS);
        cardWater = new TextView(this);
        cardWater.setText(Ui.leeks(0));
        cardWater.setTextColor(Theme.TEXT);
        cardWater.setTextSize(Ui.T_VALUE);
        waterCount = new CountUp(cardWater, new CountUp.Fmt() {
            @Override public String at(int v) { return Ui.leeks(v); }
        });
        col1.addView(l1);
        col1.addView(cardWater);
        gardenCard.addView(col1, new LinearLayout.LayoutParams(0,
                ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

        LinearLayout col2 = new LinearLayout(this);
        col2.setOrientation(LinearLayout.VERTICAL);
        TextView l2 = new TextView(this);
        l2.setText("Поливы подряд");
        l2.setTextColor(Theme.FAINT);
        l2.setTextSize(Ui.T_CAPS);
        cardStreak = new TextView(this);
        cardStreak.setText("0 дн.");
        // D-10: золото — только для главного акцента, число читается обычным текстом.
        cardStreak.setTextColor(Theme.TEXT);
        cardStreak.setTextSize(Ui.T_VALUE);
        col2.addView(l2);
        col2.addView(cardStreak);
        gardenCard.addView(col2);

        // D-19: без текстового глифа «›» — подпись и рисованный шеврон.
        LinearLayout goGarden = new LinearLayout(this);
        goGarden.setOrientation(LinearLayout.HORIZONTAL);
        goGarden.setGravity(Gravity.CENTER_VERTICAL);
        goGarden.setPadding(dp(8), 0, 0, 0);
        TextView arrow = new TextView(this);
        arrow.setText("В сад");
        arrow.setTextColor(Theme.ACCENT_SOFT);
        arrow.setTextSize(Ui.T_CAPTION);
        goGarden.addView(arrow);
        goGarden.addView(Ui.chevron(this, Theme.MUTED));
        gardenCard.addView(goGarden);

        syncLine = new TextView(this);
        syncLine.setTextSize(Ui.T_CAPTION);
        syncLine.setTextColor(Theme.FAINT);
        syncLine.setGravity(Gravity.CENTER);
        // D-16: кликабельная строка «обновлено» — цель не меньше 48 dp.
        syncLine.setMinHeight(dp(Ui.TOUCH));
        syncLine.setMinimumHeight(dp(Ui.TOUCH));
        syncLine.setContentDescription("Обновить данные");
        // строка не выглядит кнопкой, но по ней можно обновить вручную,
        // если датчик почему-то отстал
        syncLine.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { runSync(); }
        });
        LinearLayout.LayoutParams blp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        blp.topMargin = dp(10);
        page.addView(syncLine, blp);
        updateSyncLine();

        return page;
    }

    private Button outlined(String text) {
        return Ui.secondary(this, text);
    }

    // ---------------- шайба шагов: приближение по тапу ----------------

    /** Тап по шайбе: выдвигаем её к глазам, второй тап — возвращаем на место. */
    private void toggleRingZoom() {
        final boolean zoomIn = ringZoom < 0.5f;
        final float to = zoomIn ? 1f : 0f;
        if (ringZoomAnim != null) ringZoomAnim.cancel();
        ringZoomAnim = ValueAnimator.ofFloat(ringZoom, to);
        ringZoomAnim.setDuration(zoomIn ? 380L : 260L);
        ringZoomAnim.setInterpolator(zoomIn
                ? new android.view.animation.OvershootInterpolator(1.15f)
                : new android.view.animation.DecelerateInterpolator());
        ringZoomAnim.addUpdateListener(new ValueAnimator.AnimatorUpdateListener() {
            @Override public void onAnimationUpdate(ValueAnimator a) {
                applyRingZoom((Float) a.getAnimatedValue());
            }
        });
        ringZoomAnim.start();
        Haptics.tap(this);
    }

    /** k: 0 — на месте, 1 — ближе к глазам. Кольцо перерисовывается крупнее, текст — другим кеглем. */
    private void applyRingZoom(float k) {
        ringZoom = k;
        if (ringBox == null) return;
        // ближе к глазам — чуть приподнимаем над экраном
        ringBox.setTranslationY(-dp(6) * k);
        if (ring != null) {
            // кольцо в приближении уходит, вместо него — прямоугольная рамка
            ring.setDepth(k);
            ring.setAlpha(1f - Math.min(1f, k * 1.6f));
        }
        if (numbersBox != null) numbersBox.setGlow(k);
        // цифры: не тянем картинку, а задаём другой размер шрифта — так чётко.
        // Крупнее, чем растёт кольцо: внутри остаётся место, потому что обводка
        // утолщается медленнее диаметра.
        float z = 1f + 0.70f * k;
        if (stepsView != null) {
            ViewGroup.LayoutParams lp = stepsView.getLayoutParams();
            int wantW = Math.round(dp(150) * z);
            if (lp != null && lp.width != wantW) {
                lp.width = wantW;
                stepsView.setLayoutParams(lp);
            }
            stepsView.setAutoSizeTextTypeUniformWithConfiguration(
                    18, Math.round(52 * z), 1, TypedValue.COMPLEX_UNIT_SP);
        }
        if (goalView != null) goalView.setTextSize(Ui.T_CAPTION * (1f + 0.30f * k));
        if (subView != null) subView.setTextSize(Ui.T_CAPTION * (1f + 0.30f * k));
        // объём: мягкая тень под цифрами появляется вместе с приближением
        float sh = 5f * k;
        ringTextShadow(stepsView, sh);
        ringTextShadow(goalView, sh * 0.7f);
        ringTextShadow(subView, sh * 0.6f);
    }

    /** Тень у текста внутри шайбы: при k = 0 её нет вовсе. */
    private void ringTextShadow(TextView v, float radiusDp) {
        if (v == null) return;
        if (radiusDp <= 0.15f) {
            v.setShadowLayer(0.01f, 0f, 0f, 0);
            return;
        }
        v.setShadowLayer(radiusDp, 0f, radiusDp * 0.45f, Theme.SCRIM);
    }

    // ---------------- данные ----------------

    private int sensorSteps() {
        // только за сегодня: иначе после полуночи в счёт идёт вчерашнее число
        // и вода начисляется второй раз (см. Steps.cachedToday)
        return Steps.cachedToday(this);
    }

    private int manualSteps() {
        SharedPreferences p = getSharedPreferences(Steps.PREFS, MODE_PRIVATE);
        if (!Steps.today().equals(p.getString("manual_day", ""))) {
            p.edit().putString("manual_day", Steps.today()).putInt("manual_steps", 0).apply();
        }
        return p.getInt("manual_steps", 0);
    }

    private int totalSteps() {
        return sensorSteps() + manualSteps();
    }

    // ---------------- шаги на экране ----------------

    private int shownSteps = -1;
    private ValueAnimator stepsAnim;

    /** Цифры шагов «набегают» к новому значению, а не прыгают мгновенно. */
    /** Размер цифр под число: до пяти знаков — 52 sp, дальше меньше. */
    private void setStepsText(int value) {
        String s = String.valueOf(value);
        // максимум, что бывает, — 99 000 (пять знаков): он влезает в 52 sp
        float sp = s.length() <= 5 ? 52f : 40f;
        stepsView.setTextSize(sp);
        stepsView.setText(s);
    }
    private void animateSteps(final int target) {
        if (shownSteps < 0 || Math.abs(target - shownSteps) > 20000) {
            shownSteps = target;
            setStepsText(target);
            return;
        }
        if (shownSteps == target) return;
        if (stepsAnim != null) stepsAnim.cancel();
        stepsAnim = ValueAnimator.ofInt(shownSteps, target);
        stepsAnim.setDuration(520L);
        stepsAnim.setInterpolator(new DecelerateInterpolator(1.8f));
        stepsAnim.addUpdateListener(new ValueAnimator.AnimatorUpdateListener() {
            @Override public void onAnimationUpdate(ValueAnimator a) {
                shownSteps = (Integer) a.getAnimatedValue();
                setStepsText(shownSteps);
            }
        });
        stepsAnim.start();
    }

    /** Карточка воды и строка «до лейки» — общие для сада и вкладки шагов. */
    private void refreshWaterCard() {
        if (waterCount != null) waterCount.set(game.water);
        if (cardStreak != null) cardStreak.setText(game.streak + " дн.");
        if (nextLeek == null || nextLeekRow == null) return;
        if (game.waterStopped()) {
            // Засохший цветок: про «ещё 0 шагов» писать нечего, нужна одна понятная строка.
            nextLeek.setText("Цветок засох: вода не копится. Нажми, чтобы открыть сад.");
            nextLeek.setTextColor(Theme.GOLD);
            nextLeekRow.setContentDescription("Цветок засох: вода не копится. Открыть сад");
            return;
        }
        String main = "ещё " + Ui.steps(game.waterToNext()) + " — и новая лейка";
        nextLeek.setTextColor(Theme.TEXT);
        if (game.waterHalved()) {
            // Предупреждение о сорняке не прячем: оно режет накопление воды прямо сейчас.
            String hint = "сорняк на грядке: замедляет накопление воды. Нажми, чтобы открыть сад.";
            SpannableStringBuilder sb = new SpannableStringBuilder(main + "\n" + hint);
            sb.setSpan(new RelativeSizeSpan(1f), main.length() + 1, sb.length(),
                    Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
            sb.setSpan(new ForegroundColorSpan(Theme.GOLD), main.length() + 1, sb.length(),
                    Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
            sb.setSpan(new android.text.style.StyleSpan(Typeface.BOLD), main.length() + 1,
                    sb.length(), Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
            nextLeek.setText(sb);
            nextLeekRow.setContentDescription("Сорняк на грядке замедляет накопление воды. "
                    + main + ". Открыть сад");
        } else {
            nextLeek.setText(main);
            nextLeekRow.setContentDescription(main + ". Открыть сад");
        }
    }

    private static long lastPushAt = 0;
    /**
     * Не чаще раза в 30 секунд: force идёт на каждое открытие приложения,
     * но не на каждый переход между экранами (иначе каждый возврат в главный
     * экран давал бы запись на сервер — лишний трафик без пользы).
     */
    private static final long FORCE_MIN_GAP_MS = 30 * 1000L;

    /** Отправляем свой счёт принудительно при каждом открытии (слово владельца, 12.12.2026). */
    private void pushScoreToCloud() {
        long now = System.currentTimeMillis();
        if (now - lastPushAt < FORCE_MIN_GAP_MS) return;
        lastPushAt = now;
        final long accountEpoch = Social.accountGeneration();
        // ensure может сходить в сеть (регистрация/привязка). Раньше он вызывался
        // прямо в UI-потоке; на новом телефоне это могло дать NetworkOnMainThread.
        // Теперь регистрация/привязка идут в фоне, отправка счёта — после неё.
        Social.ensureAsync(this, game.nick, new Runnable() {
            @Override public void run() {
                if (accountEpoch != Social.accountGeneration()) return;
                final GameState fresh = GameState.load(MainActivity.this);
                if (!fresh.isCurrent()) return;
                // force: не ждём ни минуты, ни получаса — человек открыл приложение,
                // значит рейтинг должен показать свежие шаги сразу
                Social.pushScore(getApplicationContext(), fresh, true, null,
                        new Social.PushCallback() {
                    @Override public void done(int helpApplied, int helpSeen) {
                        if (isFinishing() || accountEpoch != Social.accountGeneration()) return;
                        if (!fresh.isCurrent()) return;
                        // Сначала применяем помощь к своему саду, и только потом
                        // запоминаем helpSeen: если приложение закроют между
                        // ответами, сервер отдаст помощь заново, а не потеряет её.
                        int cut = 0;
                        if (helpApplied > 0) {
                            cut = fresh.applyHelp(helpApplied);
                            if (cut > 0) fresh.save(MainActivity.this);
                        }
                        if (helpSeen >= 0) Social.saveHelpSeen(MainActivity.this, helpSeen);
                        if (cut > 0) {
                            android.widget.Toast.makeText(MainActivity.this,
                                    cut == 1 ? "Сосед помог выполоть сорняк — грядка чище!"
                                            : "Сосед помог выполоть сорняки: " + cut,
                                    android.widget.Toast.LENGTH_SHORT).show();
                            game = fresh;
                            refreshAll();
                        }
                    }
                });
            }
        });
    }

    private void refreshAll() {
        int steps = totalSteps();
        animateSteps(steps);
        // В день после заморозки кольцо закрывается вдвое быстрее: сама цифра
        // шагов остаётся настоящей, бонус касается только закрытия нормы.
        int goalSteps = game.stepsForGoal(steps);
        // тестовый режим: посмотреть кольцо без прогресса
        boolean ringZero = getSharedPreferences(Steps.PREFS, MODE_PRIVATE)
                .getBoolean("ring_test_zero", false);
        if (ring != null) ring.setProgress(ringZero ? 0 : goalSteps, ringZero ? 100 : game.goal);
        pushScoreToCloud();

        if (numbersBox != null) {
            numbersBox.setProgress(game.goal <= 0 ? 0f
                    : Math.min(1f, goalSteps / (float) game.goal));
        }

        double pctRaw = goalSteps * 100.0 / Math.max(1, game.goal);
        String pctText = pctRaw < 1.0
                ? String.format(Locale.US, "%.1f", pctRaw).replace('.', ',')
                : String.valueOf((int) Math.min(100, pctRaw));
        goalView.setText("из " + fmt(game.goal) + " · " + pctText + "%"
                + (game.bonusToday() ? " · ×2" : ""));

        if (subView != null) {
            double km = steps * Steps.strideMeters(this) / 1000.0;
            boolean[] est = new boolean[1];
            int minutes = Steps.minutesShown(this, steps, est);
            String kmText = String.format(Locale.US, "%.1f", km).replace('.', ',');
            String line = kmText + " км · " + (est[0] ? "≈ " : "") + Ui.duration(minutes);
            if (Steps.showCalories(this)) {
                line += "\n≈ " + fmt(Steps.calories(this, steps)) + " ккал";
            }
            subView.setText(line);
        }

        game.syncSteps(this, Steps.today(), steps);
        game.save(this);

        // Надпись обновляем только здесь: раньше её перетирала эта же строка и
        // пропадали пояснения «сорняки» и «цветок засох».
        refreshWaterCard();
        updateHistory(steps);
        updatePill(steps);

        garden.setGame(game);
        quests.setGame(game);
        refreshProfile();
        if (waterCount != null) waterCount.set(game.water);
        cardStreak.setText(game.streak + " дн.");

        checkAchievements();
    }

    // Достижение за собранный цветок иначе всплывает поверх диалога с открыткой
    // и закрывает его кнопки — придерживаем его до закрытия диалога.
    private boolean cardFlowActive;
    private String pendingAch;

    /** Подсветить выбранный диапазон графика. */
    private void styleRangeTabs() {
        int i = 0;
        for (TextView t : rangeTabs) {
            int days = i == 0 ? 7 : (i == 1 ? 30 : 90);
            boolean on = days == histRange;
            t.setTextColor(on ? Theme.BG_TOP : Theme.MUTED);
            t.setSelected(on);
            t.setContentDescription(t.getText() + (on ? ", выбрано" : ""));
            GradientDrawable bg = new GradientDrawable();
            bg.setCornerRadius(dp(Ui.R_LARGE));
            bg.setColor(on ? Theme.ACCENT : Theme.SURFACE_HI);
            t.setBackground(bg);
            i++;
        }
    }

    private void updateHistory(int steps) {
        int n = histRange;
        int[] v = Steps.lastDays(this, n);
        if (v.length == 0) return;
        // сегодня уточняем текущим значением: кэш может быть свежее журнала
        v[v.length - 1] = Math.max(v[v.length - 1], steps);

        String[] l = new String[n];
        java.text.SimpleDateFormat fmt = new java.text.SimpleDateFormat("yyyy-MM-dd", Locale.US);
        java.util.Calendar cal = java.util.Calendar.getInstance();
        cal.set(java.util.Calendar.HOUR_OF_DAY, 12);
        cal.add(java.util.Calendar.DAY_OF_YEAR, -(n - 1));

        int sum = 0;
        for (int i = 0; i < n; i++) {
            String key = fmt.format(cal.getTime());
            if (n <= 7) {
                l[i] = key.substring(8, 10);                 // дни недели: 03 04 05 …
            } else if (n == 30 && i % 5 == 4) {
                l[i] = key.substring(8, 10);                 // каждый пятый день месяца
            } else {
                l[i] = "";
            }
            sum += v[i];
            cal.add(java.util.Calendar.DAY_OF_YEAR, 1);
        }

        // тап по графику: на неделе — сразу карточка этого дня, на 30/90 — просто статистика
        history.setOnDayTap(new HistoryView.OnDayTap() {
            @Override public void onDay(int index) {
                int n = histRange;
                java.util.Calendar cal = java.util.Calendar.getInstance();
                cal.set(java.util.Calendar.HOUR_OF_DAY, 12);
                cal.add(java.util.Calendar.DAY_OF_YEAR, -(n - 1 - index));
                android.content.Intent go = new android.content.Intent(MainActivity.this, StatsActivity.class);
                if (n <= 7) {
                    go.putExtra("day_y", cal.get(java.util.Calendar.YEAR));
                    go.putExtra("day_m", cal.get(java.util.Calendar.MONTH));
                    go.putExtra("day_d", cal.get(java.util.Calendar.DAY_OF_MONTH));
                }
                startActivity(go);
            }
        });

        history.setShowValues(n <= 7);   // цифры читаются только на недельном графике
        history.setData(v, l, game.goal);
        history.setVisibility(View.VISIBLE);
        historyHint.setVisibility(sum == 0 ? View.VISIBLE : View.GONE);
    }

    private void updatePill(int steps) {
        boolean sensorOk = hasStepPermission();
        // плашка берёт цвета из темы: в «Обсидиане» акцент белый, а не мята
        int bg = Theme.SURFACE_HI;
        if (!Steps.hasSensor(getApplicationContext())) pill("Нет счётчика шагов", Theme.DANGER, bg);
        else if (!sensorOk) pill("Нужно разрешение", Theme.DANGER, bg);
        else if (steps >= game.goal) pill("Цель достигнута", Theme.SUCCESS, bg);
        else if (game.streak > 0) pill("Поливы " + game.streak + " дн. · вода " + game.water, Theme.ACCENT_SOFT, bg);
        else pill.setVisibility(View.GONE);      // нечего сказать — плашку не показываем
    }

    private void pill(String s, int fg, int bg) {
        pill.setVisibility(View.VISIBLE);
        pill.setText(s);
        pill.setTextColor(fg);
        pill.setBackground(rounded(bg, Ui.R_LARGE));
    }



    // ---------------- профиль ----------------

    private TextView statCard(LinearLayout row, String label, boolean first) {
        LinearLayout col = new LinearLayout(this);
        col.setOrientation(LinearLayout.VERTICAL);
        GradientDrawable bg = new GradientDrawable();
        bg.setColor(Theme.SURFACE);
        bg.setCornerRadius(dp(Ui.R_MEDIUM));
        bg.setStroke(dp(1), Theme.STROKE);
        col.setBackground(bg);
        col.setPadding(dp(16), dp(12), dp(16), dp(12));

        TextView l = new TextView(this);
        l.setText(label);
        l.setTextColor(Theme.MUTED);
        l.setTextSize(Ui.T_CAPTION);
        col.addView(l);

        TextView v = new TextView(this);
        v.setText("0");
        v.setTextColor(Theme.TEXT);
        v.setTextSize(Ui.T_VALUE);
        col.addView(v);

        LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(0,
                ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        // отступ только у левой карточки: если дать обеим, пара уезжает влево
        p.rightMargin = first ? dp(8) : 0;
        row.addView(col, p);
        return v;
    }



    private ScrollView buildEventsPage() {
        eventPage = new ScrollView(this);
        eventPage.setFillViewport(true);
        eventBox = new LinearLayout(this);
        eventBox.setOrientation(LinearLayout.VERTICAL);
        eventBox.setGravity(Gravity.CENTER_HORIZONTAL);
        eventBox.setPadding(dp(18), dp(8), dp(18), dp(12));
        eventPage.addView(eventBox, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        rebuildEvents();
        return eventPage;
    }

    /** Перерисовать вкладку «Ивенты» под текущее состояние: заглушка, анонс или живой ивент. */
    /** Карточка новогоднего ивента на вкладке «Ивенты». */
    /** Афиша ивента за 20 дней до старта: картинка и обратный отсчёт на табличке. */
    /** Афиша ивента: картинка на весь экран вкладки и обратный отсчёт на табличке. */
    private void buildPromoCard() {
        final String caption = NewYear.promoCaption();
        eventBox.setPadding(0, 0, 0, 0);

        final FrameLayout card = new FrameLayout(this);
        card.setBackgroundColor(Theme.BG_TOP);
        card.setClipToOutline(true);
        card.setContentDescription("Афиша новогоднего события");
        card.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) {
                Toast.makeText(MainActivity.this,
                        "Новогоднее событие начнётся 1 декабря", Toast.LENGTH_SHORT).show();
            }
        });

        ImageView promo = new ImageView(this);
        int pid = getResources().getIdentifier("ny_promo", "drawable", getPackageName());
        if (pid != 0) promo.setImageResource(pid);
        promo.setScaleType(ImageView.ScaleType.FIT_XY);
        card.addView(promo, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));

        // отсчёт пишем прямо на деревянной табличке афиши
        final TextView counter = new TextView(this);
        counter.setText(caption);
        counter.setTextSize(30);
        counter.setTextColor(Theme.ART_GOLD);
        counter.setTypeface(Ui.medium());
        counter.setShadowLayer(12f, 0f, 3f, Theme.SCRIM);
        counter.setGravity(Gravity.CENTER);
        FrameLayout.LayoutParams clp = new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        clp.gravity = Gravity.TOP;
        clp.leftMargin = dp(46);
        clp.rightMargin = dp(46);
        card.addView(counter, clp);
        card.addOnLayoutChangeListener(new View.OnLayoutChangeListener() {
            @Override public void onLayoutChange(View v, int l, int top, int r, int bottom,
                                                 int ol, int ot, int or, int ob) {
                int h = bottom - top;
                if (h <= 0) return;
                FrameLayout.LayoutParams lp = (FrameLayout.LayoutParams) counter.getLayoutParams();
                // центр таблички в афише — 62,3 % высоты картинки
                int want = (int) (h * 0.6235f) - counter.getHeight() / 2;
                if (lp.topMargin != want) {
                    lp.topMargin = want;
                    counter.setLayoutParams(lp);
                }
            }
        });

        final LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, 0);
        eventBox.addView(card, lp);

        // картинка занимает всю видимую область вкладки
        eventPage.post(new Runnable() {
            @Override public void run() {
                int h = eventPage.getHeight();
                if (h <= 0) h = getResources().getDisplayMetrics().heightPixels * 3 / 4;
                lp.height = h;
                card.setLayoutParams(lp);
            }
        });
    }

    /** Большая праздничная карточка новогоднего ивента на вкладке «Ивенты». */
    private void buildNewYearCard() {
        eventBox.setGravity(Gravity.CENTER);
        final int nyYear = NewYear.seasonYear() + 1;
        // Вертикальная карточка: сверху афиша с ёлкой, под ней — текстовый блок.
        // Раньше блок лежал поверх картинки и закрывал нижние ветки ёлки.
        LinearLayout card = new LinearLayout(this);
        card.setOrientation(LinearLayout.VERTICAL);
        GradientDrawable cardBg = new GradientDrawable();
        cardBg.setCornerRadius(dp(Ui.R_LARGE));
        cardBg.setColor(Theme.SURFACE);
        cardBg.setStroke(dp(1), Theme.STROKE);
        card.setBackground(cardBg);
        card.setClipToOutline(true);
        // Карточка не кликабельна целиком: единственное действие — кнопка
        // «Открыть ёлку» ниже. Иначе TalkBack видел два одинаковых пункта.

        // Афиша: зимний лес, ёлка и снежинки в отдельной верхней области.
        // Высота 244 dp — ёлка (206 dp) и снежинки помещаются целиком,
        // а текстовый блок больше их не перекрывает.
        FrameLayout art = new FrameLayout(this);
        ImageView nyBg = new ImageView(this);
        int bgId = getResources().getIdentifier("ny_bg", "drawable", getPackageName());
        if (bgId != 0) nyBg.setImageResource(bgId);
        nyBg.setScaleType(ImageView.ScaleType.CENTER_CROP);
        art.addView(nyBg, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));

        // D-09: вместо градиентного затемнения снизу — плотная тональная панель
        // из темы, поэтому текст читается и в светлых темах.

        // ёлка с гирляндой и звездой
        FrameLayout treeBox = new FrameLayout(this);
        FrameLayout.LayoutParams tlp = new FrameLayout.LayoutParams(dp(188), dp(206));
        tlp.gravity = Gravity.TOP | Gravity.CENTER_HORIZONTAL;
        tlp.topMargin = dp(12);

        ImageView nyTree = new ImageView(this);
        int treeId = getResources().getIdentifier("ny_tree", "drawable", getPackageName());
        if (treeId != 0) nyTree.setImageResource(treeId);
        nyTree.setScaleType(ImageView.ScaleType.FIT_CENTER);
        FrameLayout.LayoutParams trLp = new FrameLayout.LayoutParams(dp(176), dp(200));
        trLp.gravity = Gravity.BOTTOM | Gravity.CENTER_HORIZONTAL;
        treeBox.addView(nyTree, trLp);

        ImageView nyStar = new ImageView(this);
        int starId = getResources().getIdentifier("ny_star", "drawable", getPackageName());
        if (starId != 0) nyStar.setImageResource(starId);
        FrameLayout.LayoutParams stLp = new FrameLayout.LayoutParams(dp(46), dp(46));
        stLp.gravity = Gravity.TOP | Gravity.CENTER_HORIZONTAL;
        treeBox.addView(nyStar, stLp);

        // снежинки по краям
        int[] flakeIds = new int[3];
        for (int i = 0; i < 3; i++) flakeIds[i] = getResources().getIdentifier("ny_flake_" + (i + 1), "drawable", getPackageName());
        int[][] flakePos = {{26, 30, 34}, {28, 210, 22}, {250, 44, 28}, {246, 168, 20}, {96, 96, 16}};
        for (int i = 0; i < flakePos.length; i++) {
            ImageView fl = new ImageView(this);
            int fid = flakeIds[i % 3];
            if (fid != 0) fl.setImageResource(fid);
            FrameLayout.LayoutParams flp = new FrameLayout.LayoutParams(dp(flakePos[i][2]), dp(flakePos[i][2]));
            flp.leftMargin = dp(flakePos[i][0]);
            flp.topMargin = dp(flakePos[i][1]);
            art.addView(fl, flp);
        }

        art.addView(treeBox, tlp);
        card.addView(art, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, dp(244)));

        // текстовый блок снизу
        LinearLayout info = new LinearLayout(this);
        info.setOrientation(LinearLayout.VERTICAL);
        info.setBackgroundColor(Theme.SURFACE);
        info.setPadding(dp(16), dp(12), dp(16), dp(16));

        TextView title = new TextView(this);
        title.setText("Новогодняя ёлка · " + nyYear);
        title.setTextSize(22);
        title.setTextColor(Theme.TEXT);
        title.setTypeface(Ui.medium());
        info.addView(title);

        int opened = NewYear.openedCount(game);
        boolean openable = NewYear.hasOpenable(this, game);
        int gifts = NewYear.giftsOpened(game);
        String subText;
        if (gifts > 0 || NewYear.giftPending(this, game)) {
            subText = "Под ёлкой " + gifts + " из " + NewYear.GIFTS + " подарков"
                    + (NewYear.giftPending(this, game) ? " · сегодня есть новый" : " · все забраны");
        } else if (opened == 0) {
            subText = "Открой первое окошко адвента и наряди ёлку";
        } else if (openable) {
            subText = "Открыто " + opened + " из " + NewYear.DAYS + " · можно открыть ещё";
        } else if (opened < NewYear.DAYS) {
            subText = "Открыто " + opened + " из " + NewYear.DAYS + " · следующее окошко завтра";
        } else {
            subText = "Открыты все " + NewYear.DAYS + " окошек · подарки под ёлкой с 1 января";
        }
        TextView sub = new TextView(this);
        sub.setText(subText);
        sub.setTextSize(Ui.T_CAPTION);
        sub.setTextColor(Theme.MUTED);
        sub.setPadding(0, dp(4), 0, dp(10));
        info.addView(sub);

        // полоска прогресса
        FrameLayout barBox = new FrameLayout(this);
        GradientDrawable barBg = new GradientDrawable();
        barBg.setCornerRadius(dp(4));
        barBg.setColor(Theme.STROKE);
        barBox.setBackground(barBg);
        LinearLayout.LayoutParams bblp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, dp(6));
        bblp.bottomMargin = dp(12);
        info.addView(barBox, bblp);

        View barFill = new View(this);
        GradientDrawable fillBg = new GradientDrawable();
        fillBg.setCornerRadius(dp(4));
        fillBg.setColor(Theme.ACCENT);
        barFill.setBackground(fillBg);
        barBox.addView(barFill, new FrameLayout.LayoutParams(0, dp(6)));
        // D-04: заливка считается от реальной ширины трека после разметки,
        // а не от половины ширины экрана.
        final float progress = Math.max(0, Math.min(1, opened / (float) NewYear.DAYS));
        barBox.addOnLayoutChangeListener(new View.OnLayoutChangeListener() {
            @Override public void onLayoutChange(View v, int l, int t, int r, int b,
                                                 int ol, int ot, int or, int ob) {
                int track = Math.max(0, r - l);
                int fillW = Math.round(track * progress);
                if (fillW < dp(4) && progress > 0) fillW = Math.min(dp(4), track);
                FrameLayout.LayoutParams lp = (FrameLayout.LayoutParams) barFill.getLayoutParams();
                if (lp.width != fillW) {
                    lp.width = fillW;
                    barFill.setLayoutParams(lp);
                }
            }
        });

        TextView btn = new TextView(this);
        btn.setText("Открыть ёлку");
        btn.setTextSize(Ui.T_BODY);
        btn.setTextColor(Theme.ON_ACCENT);
        btn.setGravity(Gravity.CENTER);
        btn.setPadding(dp(20), dp(12), dp(20), dp(12));
        btn.setMinHeight(dp(Ui.TOUCH));
        btn.setMinimumHeight(dp(Ui.TOUCH));
        btn.setTypeface(Ui.medium());
        GradientDrawable btnBg = new GradientDrawable();
        btnBg.setCornerRadius(dp(Ui.R_LARGE));
        btnBg.setColor(Theme.ACCENT);
        btn.setBackground(btnBg);
        btn.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) {
                startActivity(new Intent(MainActivity.this, NewYearActivity.class));
            }
        });
        info.addView(btn);

        card.addView(info, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        LinearLayout.LayoutParams nylp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        nylp.bottomMargin = dp(18);
        eventBox.addView(card, nylp);

    }


    /** Афиша «Танков» на вкладке «События»: за два дня до старта, с 21 февраля. */
    private void buildTankPromoCard() {
        eventBox.setPadding(0, 0, 0, 0);

        LinearLayout card = new LinearLayout(this);
        card.setOrientation(LinearLayout.VERTICAL);
        card.setBackgroundColor(Theme.SURFACE);
        card.setContentDescription("Афиша испытания к 23 февраля");

        // Афиша целиком (FIT_CENTER) в оставшейся высоте, текст — внизу;
        // вся карточка ровно на видимую область вкладки — без прокрутки.
        ImageView promo = new ImageView(this);
        int pid = getResources().getIdentifier("tank_promo", "drawable", getPackageName());
        if (pid != 0) promo.setImageResource(pid);
        promo.setAdjustViewBounds(false);
        promo.setScaleType(ImageView.ScaleType.FIT_CENTER);
        card.addView(promo, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f));

        LinearLayout info = new LinearLayout(this);
        info.setOrientation(LinearLayout.VERTICAL);
        info.setGravity(Gravity.CENTER_HORIZONTAL);
        info.setPadding(dp(20), dp(10), dp(20), dp(14));
        info.addView(centered("Испытание 23 февраля", 22, Theme.TEXT, true, 0));
        info.addView(centered("Десять рубежей, одна награда — и праздничный сюрприз в ШагоСаде.",
                14, Theme.MUTED, false, 4));
        info.addView(centered("Что это — узнаешь 23 февраля.",
                14, Theme.MUTED, false, 4));
        info.addView(centered("До старта — " + TankEvent.promoCaption(),
                16, Theme.ACCENT_SOFT, true, 6));
        card.addView(info, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        final LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, 0);
        eventBox.addView(card, lp);

        eventPage.post(new Runnable() {
            @Override public void run() {
                int h = eventPage.getHeight();
                if (h <= 0) h = getResources().getDisplayMetrics().heightPixels * 3 / 4;
                lp.height = h;
                card.setLayoutParams(lp);
            }
        });
    }

    /** Карточка идущего события «Танки»: прогресс, запуск игры и награда. */
    private void buildTankEventCard() {
        final int passed = Math.max(0, Math.min(TankEvent.LEVELS, game.tankLevel));

        eventBox.setPadding(dp(18), dp(4), dp(18), dp(4));
        // окно события по центру между верхней и нижней полосами активного экрана
        eventBox.setGravity(Gravity.CENTER);

        LinearLayout card = new LinearLayout(this);
        card.setOrientation(LinearLayout.VERTICAL);
        GradientDrawable bg = new GradientDrawable();
        bg.setColor(Theme.SURFACE);
        bg.setCornerRadius(dp(Ui.R_LARGE));
        bg.setStroke(dp(1), Theme.STROKE);
        card.setBackground(bg);
        card.setClipToOutline(true);
        // рамка карточки обрамляет и картинку, и текст: все содержимое внутри с полем
        card.setPadding(dp(8), dp(8), dp(8), dp(8));

        ImageView art = new ImageView(this);
        int pid = getResources().getIdentifier("tank_event", "drawable", getPackageName());
        if (pid != 0) art.setImageResource(pid);
        art.setAdjustViewBounds(true);
        art.setScaleType(ImageView.ScaleType.FIT_CENTER);
        art.setContentDescription("Танки к 23 февраля");
        GradientDrawable artBg = new GradientDrawable();
        artBg.setColor(Color.BLACK);
        artBg.setCornerRadius(dp(Ui.R_MEDIUM));
        artBg.setStroke(dp(1), Theme.STROKE);
        art.setBackground(artBg);
        art.setClipToOutline(true);
        card.addView(art, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        LinearLayout info = new LinearLayout(this);
        info.setOrientation(LinearLayout.VERTICAL);
        info.setGravity(Gravity.CENTER_HORIZONTAL);
        info.setPadding(dp(14), dp(10), dp(14), dp(6));

        info.addView(centered(TankEvent.NAME, 22, Theme.TEXT, true, 0));
        info.addView(centered(TankEvent.WHEN, 14, Theme.MUTED, false, 4));
        info.addView(centered("Классика в мини-игре: 10 уровней. Пройди все — получишь "
                + "открытку к 23 февраля и семечко «Февральской розы».", 14, Theme.MUTED, false, 8));

        FrameLayout barBox = new FrameLayout(this);
        GradientDrawable barBg = new GradientDrawable();
        barBg.setCornerRadius(dp(4));
        barBg.setColor(Theme.STROKE);
        barBox.setBackground(barBg);
        LinearLayout.LayoutParams bblp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, dp(6));
        bblp.topMargin = dp(4);
        bblp.bottomMargin = 0;
        info.addView(barBox, bblp);

        View barFill = new View(this);
        GradientDrawable fillBg = new GradientDrawable();
        fillBg.setCornerRadius(dp(4));
        fillBg.setColor(Theme.ACCENT);
        barFill.setBackground(fillBg);
        barBox.addView(barFill, new FrameLayout.LayoutParams(0, dp(6)));
        final float progress = Math.max(0f, Math.min(1f, passed / (float) TankEvent.LEVELS));
        barBox.addOnLayoutChangeListener(new View.OnLayoutChangeListener() {
            @Override public void onLayoutChange(View v, int l, int t, int r, int b,
                                                 int ol, int ot, int or, int ob) {
                int track = Math.max(0, r - l);
                int fillW = Math.round(track * progress);
                if (fillW < dp(4) && progress > 0) fillW = Math.min(dp(4), track);
                FrameLayout.LayoutParams lp = (FrameLayout.LayoutParams) barFill.getLayoutParams();
                if (lp.width != fillW) {
                    lp.width = fillW;
                    barFill.setLayoutParams(lp);
                }
            }
        });

        String winText;
        if (game.tankCard) {
            winText = passed <= 0 ? "Приз получен — можно пройти заново"
                    : "Пройдено " + passed + " из " + TankEvent.LEVELS;
        } else if (passed <= 0) {
            winText = "До приза — " + TankEvent.LEVELS + " побед";
        } else {
            int left = TankEvent.LEVELS - passed;
            winText = "Ещё " + left + " " + TankEvent.winsWord(left) + " до приза";
        }
        // подпись по центру между полосой прогресса и кнопкой: поля сверху и снизу равные
        TextView winView = centered(winText, 14, Theme.MUTED, false, 8);
        LinearLayout.LayoutParams wlp = (LinearLayout.LayoutParams) winView.getLayoutParams();
        wlp.bottomMargin = dp(8);
        winView.setLayoutParams(wlp);
        info.addView(winView);

        TextView btn = new TextView(this);
        btn.setText(game.tankCard
                ? (passed > 0 ? "Продолжить · уровень " + (passed + 1) : "Играть · уровень 1")
                : (passed > 0 ? "Продолжить · уровень " + (passed + 1) : "Играть"));
        btn.setTextSize(Ui.T_BODY);
        btn.setTextColor(Theme.ON_ACCENT);
        btn.setGravity(Gravity.CENTER);
        btn.setPadding(dp(20), dp(12), dp(20), dp(12));
        btn.setMinHeight(dp(Ui.TOUCH));
        btn.setMinimumHeight(dp(Ui.TOUCH));
        btn.setTypeface(Ui.medium());
        GradientDrawable btnBg = new GradientDrawable();
        btnBg.setCornerRadius(dp(Ui.R_LARGE));
        btnBg.setColor(Theme.ACCENT);
        btn.setBackground(btnBg);
        btn.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) {
                startActivity(new Intent(MainActivity.this, TankActivity.class));
            }
        });
        info.addView(btn, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        if (game.tankCard) {
            TextView cardBtn = new TextView(this);
            cardBtn.setText("Открытка к 23 февраля");
            cardBtn.setTextSize(Ui.T_BODY);
            cardBtn.setTextColor(Theme.TEXT);
            cardBtn.setGravity(Gravity.CENTER);
            cardBtn.setPadding(dp(20), dp(12), dp(20), dp(12));
            cardBtn.setMinHeight(dp(Ui.TOUCH));
            cardBtn.setMinimumHeight(dp(Ui.TOUCH));
            cardBtn.setTypeface(Ui.medium());
            GradientDrawable cardBg = new GradientDrawable();
            cardBg.setCornerRadius(dp(Ui.R_LARGE));
            cardBg.setColor(Theme.SURFACE_HI);
            cardBg.setStroke(dp(1), Theme.STROKE);
            cardBtn.setBackground(cardBg);
            cardBtn.setOnClickListener(new View.OnClickListener() {
                @Override public void onClick(View v) {
                    TankEvent.showPostcardDialog(MainActivity.this);
                }
            });
            LinearLayout.LayoutParams cbp = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            cbp.topMargin = dp(8);
            info.addView(cardBtn, cbp);

            info.addView(centered("Семечко «Февральской розы» уже в сумке.",
                    14, Theme.MUTED, false, 8));
        }

        card.addView(info, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        LinearLayout.LayoutParams clp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        clp.topMargin = dp(4);
        clp.bottomMargin = dp(4);
        eventBox.addView(card, clp);
    }

    /**
     * Карточка «Стражей сезонов» вместо заглушки между ивентами и навсегда после февраля.
     * Показывает настоящий аватар и ник владельца из профиля; игра открывается встроенным экраном.
     */
    private void buildSeasonMatchCard() {
        eventBox.setPadding(dp(18), dp(8), dp(18), dp(12));
        eventBox.setGravity(Gravity.CENTER_HORIZONTAL);

        LinearLayout card = new LinearLayout(this);
        card.setOrientation(LinearLayout.VERTICAL);
        GradientDrawable bg = new GradientDrawable();
        bg.setColor(Theme.SURFACE);
        bg.setCornerRadius(dp(Ui.R_LARGE));
        bg.setStroke(dp(1), Theme.STROKE);
        card.setBackground(bg);
        card.setClipToOutline(true);
        card.setPadding(dp(18), dp(18), dp(18), dp(18));

        LinearLayout hero = new LinearLayout(this);
        hero.setOrientation(LinearLayout.HORIZONTAL);
        hero.setGravity(Gravity.CENTER_VERTICAL);
        ImageView portrait = new ImageView(this);
        Bitmap face = SeasonMatchEvent.renderPlayerAvatar(this, game);
        if (face != null) {
            portrait.setImageBitmap(face);
        } else {
            portrait.setVisibility(View.GONE);
        }
        portrait.setContentDescription("Аватар игрока " + SeasonMatchEvent.playerNick(game));
        hero.addView(portrait, new LinearLayout.LayoutParams(dp(96), dp(96)));

        LinearLayout about = new LinearLayout(this);
        about.setOrientation(LinearLayout.VERTICAL);
        about.setPadding(dp(10), 0, 0, 0);
        TextView heading = new TextView(this);
        heading.setText(SeasonMatchEvent.NAME);
        heading.setTextSize(24);
        heading.setTextColor(Theme.TEXT);
        heading.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
        about.addView(heading, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        TextView nick = new TextView(this);
        nick.setText(SeasonMatchEvent.playerNick(game));
        nick.setTextSize(17);
        nick.setTextColor(Theme.ACCENT_SOFT);
        nick.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
        nick.setMaxLines(2);
        LinearLayout.LayoutParams nlp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        nlp.topMargin = dp(4);
        about.addView(nick, nlp);
        hero.addView(about, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        card.addView(hero, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        TextView story = centered("Собирай линии самоцветов, побеждай стражей и открывай подарки. "
                + "Четыре сезона, пятнадцать обычных врагов и двенадцать элит в каждом.",
                15, Theme.MUTED, false, 16);
        card.addView(story);

        TextView play = new TextView(this);
        play.setText("Играть");
        play.setTextSize(Ui.T_BODY);
        play.setTextColor(Theme.ON_ACCENT);
        play.setGravity(Gravity.CENTER);
        play.setPadding(dp(20), dp(12), dp(20), dp(12));
        play.setMinHeight(dp(Ui.TOUCH));
        play.setMinimumHeight(dp(Ui.TOUCH));
        play.setTypeface(Ui.medium());
        GradientDrawable playBg = new GradientDrawable();
        playBg.setCornerRadius(dp(Ui.R_LARGE));
        playBg.setColor(Theme.ACCENT);
        play.setBackground(playBg);
        play.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) {
                Haptics.tap(MainActivity.this);
                SeasonMatchEvent.open(MainActivity.this);
            }
        });
        LinearLayout.LayoutParams plp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        plp.topMargin = dp(16);
        card.addView(play, plp);

        eventBox.addView(card, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
    }

    private void rebuildEvents() {
        if (eventBox == null) return;
        eventBox.removeAllViews();
        eventBox.setGravity(Gravity.CENTER_HORIZONTAL);
        // 1 декабря — 12 января ивент; за 20 дней до старта — афиша с отсчётом.
        if (NewYear.active(this)) {
            buildNewYearCard();
            return;
        }
        if (NewYear.promoActive(this)) {
            buildPromoCard();
            return;
        }
        // Танки к 23 февраля: афиша за два дня, с 21 февраля, игра с 23 по 28 февраля.
        if (TankEvent.active(this)) {
            buildTankEventCard();
            return;
        }
        if (TankEvent.promoActive(this)) {
            buildTankPromoCard();
            return;
        }


        if (Event.finished(this)) {
            // Раньше здесь была заглушка «Сейчас событий нет». Теперь между ивентами
            // и после февраля 2027 постоянно доступны «Стражи сезонов».
            buildSeasonMatchCard();
            return;
        }

        if (Event.active(this)) {
            buildActiveEvent();
            return;
        }

        buildEventAnnounce();
    }

    /** Лента-триколор из референса. */
    private View eventRibbon() {
        FlagRibbon ribbon = new FlagRibbon(this);
        int rw = Math.min(dp(238), getResources().getDisplayMetrics().widthPixels - dp(48));
        int rh = Math.round(rw / FlagRibbon.aspect());
        LinearLayout.LayoutParams rlp = new LinearLayout.LayoutParams(rw, rh);
        rlp.gravity = Gravity.CENTER_HORIZONTAL;
        ribbon.setLayoutParams(rlp);
        return ribbon;
    }

    /** До ивента: анонс. */
    private void buildEventAnnounce() {
        eventBox.addView(eventRibbon());
        eventBox.addView(centered(Event.NAME, 22, Theme.TEXT, true, 10));
        eventBox.addView(eventBadge());
        eventBox.addView(eventAnnounceCard());
    }

    /** Ивент идёт: заголовок, окно выращивания, полив. */
    private void buildActiveEvent() {
        eventBox.addView(eventRibbon());
        eventBox.addView(centered(Event.NAME, 22, Theme.TEXT, true, 6));
        eventBox.addView(eventBadge());

        // открытка уже собрана: до конца ивента — благодарность с салютом
        if (game.eventCard) {
            LinearLayout thanks = new LinearLayout(this);
            thanks.setOrientation(LinearLayout.VERTICAL);
            thanks.setGravity(Gravity.CENTER_HORIZONTAL);
            GradientDrawable tbg = new GradientDrawable();
            tbg.setColor(Theme.SURFACE);
            tbg.setCornerRadius(dp(Ui.R_LARGE));
            tbg.setStroke(dp(1), Theme.STROKE);
            thanks.setBackground(tbg);
            thanks.setPadding(dp(16), dp(10), dp(16), dp(14));

            AchievementActivity.Fireworks fw = new AchievementActivity.Fireworks(this, Theme.GOLD);
            thanks.addView(fw, new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, dp(210)));

            thanks.addView(centered("Спасибо за участие!", 22, Theme.TEXT, true, 4));
            thanks.addView(centered("Праздничный цветок уже в коллекции — раздел «Из событий».\n"
                    + "Салют в твою честь!", 14, Theme.MUTED, false, 8));

            LinearLayout.LayoutParams tlp = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            tlp.topMargin = dp(14);
            eventBox.addView(thanks, tlp);
            return;
        }

        // карточка-окно выращивания
        LinearLayout card = new LinearLayout(this);
        card.setOrientation(LinearLayout.VERTICAL);
        card.setGravity(Gravity.CENTER_HORIZONTAL);
        GradientDrawable bg = new GradientDrawable();
        bg.setColor(Theme.SURFACE);
        bg.setCornerRadius(dp(Ui.R_LARGE));
        bg.setStroke(dp(1), Theme.STROKE);
        card.setBackground(bg);
        card.setPadding(dp(16), dp(12), dp(16), dp(14));

        int stage = Math.max(0, Math.min(Event.STAGES, game.eventStage));
        // до первого полива — первый кадр (семечко), каждый полив сдвигает картинку на один
        int art = Math.max(1, Math.min(Event.STAGES, stage + 1));

        if (!game.eventSeed) {
            // Семечка ещё нет — в окне только небольшая горка земли, без растения.
            // Высота та же, что у окна растения, чтобы карточка не «прыгала».
            FrameLayout holder = new FrameLayout(this);
            ImageView mound = new ImageView(this);
            int mid = getResources().getIdentifier("event_mound", "drawable", getPackageName());
            if (mid != 0) mound.setImageResource(mid);
            mound.setScaleType(ImageView.ScaleType.FIT_CENTER);
            holder.addView(mound, new FrameLayout.LayoutParams(dp(104), dp(52),
                    Gravity.BOTTOM | Gravity.CENTER_HORIZONTAL));
            card.addView(holder, new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, dp(320)));
        } else {
            ImageView plant = new ImageView(this);
            try {
                int rid = getResources().getIdentifier(
                        String.format(Locale.US, "event_stage_%02d", art),
                        "drawable", getPackageName());
                if (rid != 0) plant.setImageResource(rid);
            } catch (Exception ignored) { }
            plant.setAdjustViewBounds(false);
            // FIT_CENTER без отступов: кадр занимает всё окно, растение прижато к низу
            // (кадры обрезаны по нижней линии), поэтому семечко стоит на земле,
            // а выросший цветок упирается в верхнюю кромку окна
            plant.setScaleType(ImageView.ScaleType.FIT_CENTER);
            card.addView(plant, new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, dp(320)));
        }

        // точки стадий: 20 штук
        LinearLayout dots = new LinearLayout(this);
        dots.setOrientation(LinearLayout.HORIZONTAL);
        dots.setGravity(Gravity.CENTER);
        LinearLayout.LayoutParams dlp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        dlp.topMargin = dp(8);
        for (int i = 0; i < Event.STAGES; i++) {
            View dot = new View(this);
            GradientDrawable dg = new GradientDrawable();
            dg.setShape(GradientDrawable.OVAL);
            dg.setColor(i < stage ? Theme.ACCENT : Theme.STROKE);
            dot.setBackground(dg);
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(dp(6), dp(6));
            lp.rightMargin = dp(4);
            dots.addView(dot, lp);
        }
        card.addView(dots, dlp);

        // без семечка подпись не нужна: то же написано на кнопке
        if (game.eventSeed) {
            TextView status = centered(stage >= Event.STAGES ? "Цветок расцвёл"
                            : "Поливов: " + stage + " из " + Event.STAGES,
                    14f, Theme.MUTED, false, 10);
            card.addView(status);
        }

        // кнопка: получить семечко → полить → собрать
        Button action = new Button(this);
        action.setAllCaps(false);
        action.setTextSize(Ui.T_BODY);
        action.setTypeface(Ui.medium());
        GradientDrawable abg = new GradientDrawable();
        abg.setCornerRadius(dp(24));
        action.setBackground(abg);

        if (stage >= Event.STAGES) {
            action.setText("Собрать открытку");
            // D-10: главная кнопка — акцент темы, а не золото.
            abg.setColor(Theme.ACCENT);
            action.setTextColor(Theme.ON_ACCENT);
            action.setOnClickListener(new View.OnClickListener() {
                @Override public void onClick(View v) { collectEventCard(); }
            });
            action.setEnabled(true);
        } else if (!game.eventSeed) {
            // D-32: недоступное действие объяснено и ведёт к следующему шагу.
            action.setText("Семечко в магазине");
            abg.setColor(Theme.SURFACE_HI);
            action.setTextColor(Theme.TEXT);
            action.setOnClickListener(new View.OnClickListener() {
                @Override public void onClick(View v) {
                    startActivity(new Intent(MainActivity.this, ShopActivity.class));
                }
            });
            action.setEnabled(true);
        } else {
            boolean can = game.water > 0;
            action.setText(can ? "Полить · лейка (" + game.water + ")"
                    : "Нужна вода · пройди " + Ui.steps(game.waterToNext()));
            abg.setColor(can ? Theme.ACCENT : Theme.SURFACE);
            action.setTextColor(can ? Theme.ON_ACCENT : Theme.MUTED);
            action.setEnabled(can);
            action.setOnClickListener(new View.OnClickListener() {
                @Override public void onClick(View v) { waterEventPlant(); }
            });
        }
        LinearLayout.LayoutParams alp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, dp(48));
        alp.topMargin = dp(10);
        card.addView(action, alp);

        LinearLayout.LayoutParams clp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        clp.topMargin = dp(10);
        eventBox.addView(card, clp);

        TextView hint = centered("Полив тратит обычную лейку — ту же, что и для цветка в саду.\n"
                + "Выбирай, что полить.", 14f, Theme.FAINT, false, 8);
        eventBox.addView(hint);
    }

    /** Золотой бейдж с датой ивента. */
    private TextView eventBadge() {
        TextView badge = new TextView(this);
        badge.setText(Event.WHEN);
        badge.setTextColor(Theme.MUTED);
        badge.setTextSize(Ui.T_CAPTION);
        badge.setGravity(Gravity.CENTER);
        badge.setIncludeFontPadding(false);
        GradientDrawable pill = new GradientDrawable();
        pill.setColor(Theme.SURFACE);
        pill.setCornerRadius(dp(Ui.R_LARGE));
        pill.setStroke(dp(1), Theme.STROKE);
        badge.setBackground(pill);
        badge.setPadding(dp(16), dp(9), dp(16), dp(9));
        LinearLayout.LayoutParams blp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        blp.topMargin = dp(8);
        badge.setLayoutParams(blp);
        return badge;
    }

    /** Анонс до начала ивента (прежний текст). */
    private View eventAnnounceCard() {
        LinearLayout card = new LinearLayout(this);
        card.setOrientation(LinearLayout.VERTICAL);
        card.setGravity(Gravity.CENTER_HORIZONTAL);
        GradientDrawable bg = new GradientDrawable();
        bg.setColor(Theme.SURFACE);
        bg.setCornerRadius(dp(Ui.R_LARGE));
        bg.setStroke(dp(1), Theme.STROKE);
        card.setBackground(bg);
        card.setPadding(dp(16), dp(14), dp(16), dp(14));

        card.addView(centered("День народного единства — 4–8 ноября", 20, Theme.TEXT, true, 0));
        card.addView(centered("В праздничные дни в магазине появится бесплатное семечко, "
                + "из которого вырастет уникальный цветок.", 16, Theme.MUTED, false, 11));
        card.addView(centered("4 ноября событие начнётся в ШагоСаде.", 14,
                Theme.MUTED, false, 10));

        LinearLayout.LayoutParams clp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        clp.topMargin = dp(10);
        card.setLayoutParams(clp);
        return card;
    }

    /** Полить ивентовое растение: тратит одну обычную лейку. */
    private void waterEventPlant() {
        // через общий метод: тратит лейку, даёт очки и серию, как обычный полив
        if (!game.waterEvent(Steps.today())) return;
        game.save(this);
        rebuildEvents();
        refreshAll();
        if (game.eventStage >= Event.STAGES) {
            Toast.makeText(this, "Праздничный цветок расцвёл!", Toast.LENGTH_SHORT).show();
        }
    }

    /** Собрать праздничную открытку: она уходит в коллекцию, окно закрывается. */
    private void collectEventCard() {
        game.eventCard = true;
        game.eventStage = 0;
        game.eventSeed = false;
        game.save(this);
        rebuildEvents();
        refreshAll();

        // превью открытки — как в коллекции: картинка, подпись, «Сохранить в галерею»
        final GameState.Card card = GameState.holidayCard();
        new Thread(new Runnable() {
            @Override public void run() {
                final Bitmap bmp = Postcard.render(MainActivity.this, card);
                runOnUiThread(new Runnable() {
                    @Override public void run() { showEventCard(card, bmp); }
                });
            }
        }).start();
    }

    /** Диалог с превью праздничной открытки: тот же вид, что у обычной карточки. */
    private void showEventCard(final GameState.Card card, final Bitmap bmp) {
        if (bmp == null || isFinishing()) return;

        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setPadding(dp(12), dp(12), dp(12), dp(4));

        ImageView iv = new ImageView(this);
        iv.setImageBitmap(bmp);
        iv.setScaleType(ImageView.ScaleType.FIT_CENTER);
        int h = (int) (getResources().getDisplayMetrics().heightPixels * 0.55f);
        box.addView(iv, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, h));

        TextView caption = new TextView(this);
        caption.setText("Праздничная открытка · уже в коллекции");
        caption.setTextColor(Theme.TEXT);
        caption.setTextSize(Ui.T_CAPTION);
        caption.setGravity(Gravity.CENTER);
        caption.setPadding(0, dp(8), 0, 0);
        box.addView(caption);

        Ui.dialog(this)
                .setTitle("С праздником!")
                .setView(box)
                .setPositiveButton("В галерею", new DialogInterface.OnClickListener() {
                    @Override public void onClick(DialogInterface d, int w) {
                        Postcard.saveToGalleryWithToast(MainActivity.this, bmp,
                                "ШагоСад-День-народного-единства");
                    }
                })
                .setNegativeButton("Закрыть", null)
                .show();
    }

    /** Текст по центру с одинаковым верхним отступом — чтобы блок был симметричным. */
    private TextView centered(String text, float size, int color, boolean medium, int topMargin) {
        TextView v = new TextView(this);
        v.setText(text);
        v.setTextSize(size);
        v.setTextColor(color);
        v.setGravity(Gravity.CENTER);
        v.setTextAlignment(TextView.TEXT_ALIGNMENT_CENTER);
        v.setLineSpacing(dp(5), 1f);
        if (medium) v.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.topMargin = dp(topMargin);
        v.setLayoutParams(lp);
        return v;
    }
    /** D-37: при 200% кнопки профиля идут в один столбец, а не рвут слова пополам. */
    private LinearLayout.LayoutParams profileBtnLp(boolean bigFont, boolean first) {
        LinearLayout.LayoutParams p;
        if (bigFont) {
            p = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,
                    ViewGroup.LayoutParams.WRAP_CONTENT);
            if (!first) p.topMargin = dp(Ui.GAP);
        } else {
            p = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
            if (first) p.rightMargin = dp(Ui.GAP);
        }
        return p;
    }

    private ScrollView buildProfilePage() {
        final boolean bigFont = getResources().getConfiguration().fontScale >= 1.5f;
        ScrollView scroll = new ScrollView(this);
        scroll.setFillViewport(true);

        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setPadding(dp(Ui.SCREEN_PAD), dp(4), dp(Ui.SCREEN_PAD), dp(16));

        // аватарка с карандашом в правом верхнем углу: видно, что можно менять
        FrameLayout avatarBox = new FrameLayout(this);
        // поле вокруг круга: значок стоит в углу контейнера, поэтому не обрезается
        // и не наезжает на обводку аватарки
        int boxSide = 152;           // вью 112 dp и поля вокруг: главная кнопка видна без прокрутки
        avatar = new AvatarView(this);
        // Действие «Сменить аватар» — только у карандаша (48 dp): сам круг
        // не дублирует кнопку и не перехватывает касания.
        avatar.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
        FrameLayout.LayoutParams avP = new FrameLayout.LayoutParams(dp(112), dp(112));
        avP.gravity = Gravity.CENTER;
        avatarBox.addView(avatar, avP);

        EditBadge avatarPen = new EditBadge(this);
        // D-16: карандаш 21 dp → цель касания 48 dp, значок 24 dp внутри.
        View penBtn = Ui.iconButton(this, avatarPen, 24, "Сменить аватар",
                new View.OnClickListener() {
                    @Override public void onClick(View v) { pickAvatar(); }
                });
        FrameLayout.LayoutParams penP = new FrameLayout.LayoutParams(dp(Ui.TOUCH), dp(Ui.TOUCH));
        penP.gravity = Gravity.TOP | Gravity.RIGHT;
        penP.rightMargin = dp(6);
        penP.topMargin = dp(6);
        avatarBox.addView(penBtn, penP);

        LinearLayout.LayoutParams alp = new LinearLayout.LayoutParams(
                dp(boxSide), dp(boxSide));
        alp.gravity = Gravity.CENTER_HORIZONTAL;
        alp.topMargin = dp(8);
        root.addView(avatarBox, alp);

        LinearLayout nickRow = new LinearLayout(this);
        nickRow.setOrientation(LinearLayout.HORIZONTAL);
        // Замечание владельца: имя всегда по центру под аватаркой, а не у левого края.
        // Группа «имя + карандаш» центрируется целиком, поэтому смена длины ника
        // автоматически сохраняет центровку.
        nickRow.setGravity(Gravity.CENTER);
        nickRow.setClickable(true);
        nickRow.setContentDescription("Изменить имя");
        nickRow.setMinimumHeight(dp(Ui.TOUCH));
        nickRow.setPadding(dp(12), dp(4), dp(12), dp(4));
        nickRow.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { editNick(); }
        });

        nickView = new TextView(this);
        nickView.setTextSize(22);
        nickView.setTextColor(Theme.TEXT);
        nickView.setGravity(Gravity.CENTER);
        // Невидимый отступ слева шириной с карандаш справа (19 + 6 dp):
        // группа симметрична, поэтому сам ник стоит точно по центру экрана
        // при любой длине имени.
        View nickPad = new View(this);
        nickRow.addView(nickPad, new LinearLayout.LayoutParams(dp(19) + dp(6), dp(1)));
        nickRow.addView(nickView);

        EditBadge nickPen = new EditBadge(this);
        nickPen.setScale(0.78f);
        LinearLayout.LayoutParams npP = new LinearLayout.LayoutParams(dp(19), dp(19));
        npP.leftMargin = dp(6);
        npP.topMargin = 0;            // выравниваем по верху строки, без обрезки
        nickRow.addView(nickPen, npP);

        LinearLayout.LayoutParams nlp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        nlp.topMargin = dp(10);
        root.addView(nickRow, nlp);

        rankView = new TextView(this);
        rankView.setTextSize(Ui.T_CAPTION);
        rankView.setTextColor(Theme.TEXT);
        rankView.setGravity(Gravity.CENTER);
        root.addView(rankView);

        profSub = new TextView(this);

        profSub.setTextSize(Ui.T_CAPTION);
        profSub.setTextColor(Theme.FAINT);
        profSub.setGravity(Gravity.CENTER);
        LinearLayout.LayoutParams slp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        slp.topMargin = dp(4);
        root.addView(profSub, slp);

        // R-05 / D-24: две смысловые группы с заголовками и одна главная кнопка.
        root.addView(Ui.section(this, "Сад"));

        LinearLayout actions = new LinearLayout(this);
        actions.setOrientation(bigFont ? LinearLayout.VERTICAL : LinearLayout.HORIZONTAL);
        LinearLayout.LayoutParams ap = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        ap.topMargin = dp(4);

        shopButton = Ui.primary(this, "Магазин");
        shopButton.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) {
                startActivity(new Intent(MainActivity.this, ShopActivity.class));
            }
        });
        actions.addView(shopButton, profileBtnLp(bigFont, true));

        herbButton = outlined("Коллекция");
        herbButton.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) {
                startActivity(new Intent(MainActivity.this, CollectionActivity.class));
            }
        });
        actions.addView(herbButton, profileBtnLp(bigFont, false));
        root.addView(actions, ap);

        LinearLayout actions2 = new LinearLayout(this);
        actions2.setOrientation(bigFont ? LinearLayout.VERTICAL : LinearLayout.HORIZONTAL);
        LinearLayout.LayoutParams ap2 = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        ap2.topMargin = dp(8);

        bagButton = outlined("Сумка");
        bagButton.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) {
                startActivity(new Intent(MainActivity.this, BagActivity.class));
            }
        });
        actions2.addView(bagButton, profileBtnLp(bigFont, true));

        achButton = outlined("Достижения");
        achButton.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) {
                startActivity(new Intent(MainActivity.this, AchievementsActivity.class));
            }
        });
        actions2.addView(achButton, profileBtnLp(bigFont, false));
        root.addView(actions2, ap2);

        root.addView(Ui.section(this, "Связь"));
        LinearLayout socialRow = new LinearLayout(this);
        socialRow.setOrientation(bigFont ? LinearLayout.VERTICAL : LinearLayout.HORIZONTAL);
        LinearLayout.LayoutParams srp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        srp.topMargin = dp(4);

        Button rankButton = outlined("Рейтинги");
        rankButton.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) {
                startActivity(new Intent(MainActivity.this, RankingActivity.class));
            }
        });
        socialRow.addView(rankButton, profileBtnLp(bigFont, true));

        Button friendsButton = outlined("Друзья");
        friendsButton.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) {
                startActivity(new Intent(MainActivity.this, FriendsActivity.class));
            }
        });
        socialRow.addView(friendsButton, profileBtnLp(bigFont, false));
        root.addView(socialRow, srp);

        // Главный акцент — на игровых разделах (Магазин), статистика — второстепенная.
        Button statBtn = Ui.secondary(this, "Статистика шагов");
        statBtn.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) {
                startActivity(new Intent(MainActivity.this, StatsActivity.class));
            }
        });
        LinearLayout.LayoutParams sp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        sp.topMargin = dp(20);
        root.addView(statBtn, sp);


        // Медали в профиле не показываем: они живут в отдельном экране
        // «Достижения» (кнопка в ряду выше).

        LinearLayout row1 = new LinearLayout(this);
        row1.setOrientation(LinearLayout.HORIZONTAL);
        LinearLayout.LayoutParams r1p = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        r1p.topMargin = dp(16);

        statP = statCard(row1, "Очки", true);
        pointsCount = new CountUp(statP, new CountUp.Fmt() {
            @Override public String at(int v) { return String.valueOf(v); }
        });
        statS = statCard(row1, "Серия поливов", false);
        root.addView(row1, r1p);

        LinearLayout row2 = new LinearLayout(this);
        row2.setOrientation(LinearLayout.HORIZONTAL);
        LinearLayout.LayoutParams r2p = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        r2p.topMargin = dp(8);
        statW = statCard(row2, "Полито", true);
        statT = statCard(row2, "Шаги сегодня", false);
        root.addView(row2, r2p);

        // серия шагов: дни подряд, когда набрана дневная норма
        LinearLayout row3 = new LinearLayout(this);
        row3.setOrientation(LinearLayout.HORIZONTAL);
        LinearLayout.LayoutParams r3p = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        r3p.topMargin = dp(8);
        statStepsStreak = statCard(row3, "Серия активности", true);
        statNormDays = statCard(row3, "Серия нормы", false);
        root.addView(row3, r3p);

        LinearLayout details = new LinearLayout(this);
        details.setOrientation(LinearLayout.VERTICAL);
        GradientDrawable dbg = new GradientDrawable();
        dbg.setColor(Theme.SURFACE);
        dbg.setCornerRadius(dp(Ui.R_MEDIUM));
        dbg.setStroke(dp(1), Theme.STROKE);
        details.setBackground(dbg);
        details.setPadding(dp(16), dp(8), dp(16), dp(8));
        LinearLayout.LayoutParams dlp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        dlp.topMargin = dp(14);

        dBest = addStatRow(details, "Лучший день", false);
        dAvg = addStatRow(details, "В среднем за день", false);
        dTotal = addStatRow(details, "Шагов всего", false);
        dDays = addStatRow(details, "Дней в саду", false);
        dFlowers = addStatRow(details, "В букете", false);
        dSpecies = addStatRow(details, "Открыток собрано", true);
        root.addView(details, dlp);

        profAch = new TextView(this);
        profAch.setTextSize(Ui.T_CAPTION);
        profAch.setTextColor(Theme.MUTED);
        LinearLayout.LayoutParams alp2 = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        alp2.topMargin = dp(14);
        root.addView(profAch, alp2);

        scroll.addView(root, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        return scroll;
    }


    private void editGoal() {
        final EditText input = new EditText(this);
        input.setInputType(InputType.TYPE_CLASS_NUMBER);
        input.setText(String.valueOf(game.goal));
        input.setTextColor(Theme.TEXT);
        input.setContentDescription("Норма шагов в день, от 1 000 до 100 000");

        Ui.dialog(this)
                .setTitle("Норма шагов в день")
                .setMessage("От неё считается кольцо прогресса и процент.\n"
                        + "Можно поставить от 1 000 до 100 000 шагов.")
                .setView(input)
                .setPositiveButton("Сохранить", new DialogInterface.OnClickListener() {
                    @Override public void onClick(DialogInterface d, int w) {
                        try {
                            int g = Integer.parseInt(input.getText().toString().trim());
                            if (g >= 1000 && g <= 100000) {
                                game.setGoal(g);
                                game.save(MainActivity.this);
                                getSharedPreferences(Steps.PREFS, MODE_PRIVATE)
                                        .edit().putInt("goal", g).apply();
                                refreshAll();
                            }
                        } catch (Exception ignored) { }
                    }
                })
                .setNegativeButton("Отмена", null)
                .show();
    }

    private void editNick() {
        final EditText input = new EditText(this);
        input.setInputType(InputType.TYPE_CLASS_TEXT);
        input.setText(game.nick);
        input.setSelection(input.getText().length());
        input.setTextColor(Theme.TEXT);

        Ui.dialog(this)
                .setTitle("Ник игрока")
                .setView(input)
                .setPositiveButton("Сохранить", new DialogInterface.OnClickListener() {
                    @Override public void onClick(DialogInterface dialog, int which) {
                        String n = input.getText().toString().trim();
                        if (n.isEmpty()) return;
                        if (n.length() > 24) n = n.substring(0, 24);
                        game.nick = n;
                        game.save(MainActivity.this);
                        refreshProfile();
                        lastPushAt = 0;
                        pushScoreToCloud();
                    }
                })
                .setNegativeButton("Отмена", null)
                .show();
    }

    private void pickAvatar() {
        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        // Горизонтальные поля уже даёт карточка диалога (24 dp) и его внешняя рамка (12 dp).
        // Раньше здесь были ещё 16 dp с каждой стороны — сетка из 4 колонок не помещалась,
        // и четвёртый столбец аватаров обрезался справа.
        box.setPadding(0, dp(12), 0, dp(4));

        final UiDialog[] holder = new UiDialog[1];
        UiDialog.Builder builder = Ui.dialog(this);
        builder.setTitle("Аватар");

        int current = game.avatarImage;

        // сетка 4 в ряд, все портреты в прокручиваемой области
        ScrollView scroller = new ScrollView(this);
        LinearLayout grid = new LinearLayout(this);
        grid.setOrientation(LinearLayout.VERTICAL);
        grid.setGravity(Gravity.CENTER_HORIZONTAL);
        scroller.addView(grid);

        final int cols = 4;
        final int gap = dp(10);
        // Доступная ширина = экран минус внешняя рамка диалога (12 dp) и поля карточки (24 dp).
        int avail = getResources().getDisplayMetrics().widthPixels - dp(12 * 2 + 24 * 2);
        final int cell = Math.min(dp(63), Math.max(1, (avail - gap * (cols - 1)) / cols));
        for (int i = 0; i < AvatarView.artCount(); i++) {
            if (i % cols == 0) {
                LinearLayout row = new LinearLayout(this);
                row.setOrientation(LinearLayout.HORIZONTAL);
                LinearLayout.LayoutParams rp = new LinearLayout.LayoutParams(
                        ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
                rp.bottomMargin = dp(8);
                grid.addView(row, rp);
            }
            LinearLayout row = (LinearLayout) grid.getChildAt(grid.getChildCount() - 1);

            final int index = i;
            AvatarView v = new AvatarView(this);
            v.setArtIndex(index);
            v.setNick("preview");
            v.setContentDescription("Аватар " + (index + 1));

            GradientDrawable sel = new GradientDrawable();
            sel.setShape(GradientDrawable.OVAL);
            sel.setColor(Theme.SURFACE);
            if (index == current) sel.setStroke(dp(2), Theme.ACCENT);
            // рамка выбора обводит сам круг аватара, а не всю вью: в AvatarView
            // круг занимает 0.89 от половины, значит по краям остаётся запас
            int inset = Math.round(cell * (1f - 0.89f) / 2f);
            v.setBackground(new android.graphics.drawable.InsetDrawable(sel,
                    inset, inset, inset, inset));

            v.setOnClickListener(new View.OnClickListener() {
                @Override public void onClick(View view) {
                    game.avatarImage = index;
                    game.avatarStyle = 0;
                    game.avatarPalette = 0;
                    game.save(MainActivity.this);
                    refreshProfile();
                    if (holder[0] != null) holder[0].dismiss();
                }
            });

            LinearLayout.LayoutParams vp = new LinearLayout.LayoutParams(cell, cell);
            if (i % cols != cols - 1) vp.rightMargin = gap;
            row.addView(v, vp);
        }

        // Пять полных рядов без обрезанного снизу ряда; остальные — прокруткой.
        LinearLayout.LayoutParams sp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, 5 * (cell + dp(8)));
        box.addView(scroller, sp);

        LinearLayout actions = new LinearLayout(this);
        actions.setOrientation(LinearLayout.VERTICAL);
        LinearLayout.LayoutParams ap = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        ap.topMargin = dp(6);

        Button photoBtn = outlined("Своё фото");
        photoBtn.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) {
                if (holder[0] != null) holder[0].dismiss();
                pickPhoto();
            }
        });
        actions.addView(photoBtn, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, dp(Ui.TOUCH)));

        Button clearBtn = outlined("Убрать фото");
        clearBtn.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) {
                clearAvatar();
                if (holder[0] != null) holder[0].dismiss();
            }
        });
        LinearLayout.LayoutParams cbp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, dp(Ui.TOUCH));
        cbp.topMargin = dp(Ui.GAP);
        actions.addView(clearBtn, cbp);
        box.addView(actions, ap);

        builder.setView(box);
        builder.setNegativeButton("Закрыть", null);
        holder[0] = builder.show();
    }


    private TextView addStatRow(LinearLayout parent, String label, boolean last) {
        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setPadding(0, dp(11), 0, dp(11));

        TextView l = new TextView(this);
        l.setText(label);
        l.setTextSize(Ui.T_CAPTION);
        l.setTextColor(Theme.MUTED);
        row.addView(l, new LinearLayout.LayoutParams(0,
                ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

        TextView v = new TextView(this);
        v.setText("—");
        v.setTextSize(Ui.T_BODY);
        v.setTextColor(Theme.TEXT);
        row.addView(v);

        parent.addView(row, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        // разделитель только между строками: под последней он висел в воздухе
        if (!last) {
            View div = new View(this);
            div.setBackgroundColor(Theme.STROKE);
            parent.addView(div, new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, dp(1)));
        }
        return v;
    }

    private String fmt(int n) {
        return Ui.num(n);
    }

    private void loadAvatar() {
        // сбрасываем кэш: после сброса прогресса фото удалено, и старая
        // картинка не должна висеть в профиле до перезапуска
        avatarBitmap = null;
        try {
            File f = new File(getFilesDir(), "avatar.png");
            if (f.exists()) avatarBitmap = BitmapFactory.decodeFile(f.getAbsolutePath());
        } catch (Exception ignored) { }
    }

    /** Открыть галерею конкретного приложения; false — если такого нет. */
    private boolean pickPhotoWith(String pkg) {
        try {
            Intent i = new Intent(Intent.ACTION_PICK,
                    android.provider.MediaStore.Images.Media.EXTERNAL_CONTENT_URI);
            i.setType("image/*");
            if (pkg != null) {
                i.setPackage(pkg);
                if (getPackageManager().resolveActivity(i, 0) == null) return false;
            }
            startActivityForResult(i, 200);
            return true;
        } catch (Exception e) {
            return false;
        }
    }

    private void pickPhoto() {
        // выбранное фото должно снова стать главным, даже если раньше был портрет
        game.avatarImage = -1;
        game.save(this);

        // галерея телефона: сначала родная, потом Google Фото, потом любой выбор изображения
        if (pickPhotoWith("com.hihonor.photos")) return;
        if (pickPhotoWith("com.google.android.apps.photos")) return;
        if (pickPhotoWith(null)) return;
        try {
            Intent any = new Intent(Intent.ACTION_GET_CONTENT);
            any.addCategory(Intent.CATEGORY_OPENABLE);
            any.setType("image/*");
            startActivityForResult(Intent.createChooser(any, "Выбери фото"), 200);
        } catch (Exception e) {
            Toast.makeText(this, "Не удалось открыть галерею. Попробуй ещё раз.", Toast.LENGTH_SHORT).show();
        }
    }

    private void clearAvatar() {
        avatarBitmap = null;
        try {
            File f = new File(getFilesDir(), "avatar.png");
            if (f.exists()) f.delete();
        } catch (Exception ignored) { }
        refreshProfile();
    }

    @Override
    protected void onActivityResult(int req, int res, Intent data) {
        super.onActivityResult(req, res, data);
        if (Postcard.onSaveResult(this, req, res, data)) return;
        if (req != 200 || res != RESULT_OK || data == null || data.getData() == null) return;
        try {
            android.net.Uri uri = data.getData();

            BitmapFactory.Options bounds = new BitmapFactory.Options();
            bounds.inJustDecodeBounds = true;
            InputStream in = getContentResolver().openInputStream(uri);
            BitmapFactory.decodeStream(in, null, bounds);
            if (in != null) in.close();

            int scale = 1;
            while (bounds.outWidth / scale > 640) scale *= 2;

            BitmapFactory.Options opts = new BitmapFactory.Options();
            opts.inSampleSize = scale;
            in = getContentResolver().openInputStream(uri);
            Bitmap bm = BitmapFactory.decodeStream(in, null, opts);
            if (in != null) in.close();

            if (bm == null) {
                Toast.makeText(this, "Не удалось прочитать фото. Выбери другой файл.", Toast.LENGTH_SHORT).show();
                return;
            }

            avatarBitmap = bm;
            game.avatarImage = -1;
            game.save(this);
            FileOutputStream out = new FileOutputStream(new File(getFilesDir(), "avatar.png"), false);
            bm.compress(Bitmap.CompressFormat.PNG, 92, out);
            out.close();

            refreshProfile();
            Toast.makeText(this, "Фото установлено", Toast.LENGTH_SHORT).show();
        } catch (Exception e) {
            Toast.makeText(this, "Не удалось установить фото. Попробуй ещё раз.", Toast.LENGTH_SHORT).show();
        }
    }


    private void refreshProfile() {
        if (nickView == null) return;
        avatar.setArtIndex(game.avatarImage);
        avatar.setStyle(game.avatarStyle, game.avatarPalette);
        avatar.setPhoto(avatarBitmap);
        avatar.setFrame(game.avatarFrame);
        avatar.setNick(game.nick);
        nickView.setText(game.nick);
        rankView.setText(game.rank() + " · " + game.level() + " уровень");
        // сколько осталось до следующего звания — видно, к чему идёшь
        int toNext = game.pointsToNextRank();
        String nextRank = game.nextRank();
        profSub.setText(nextRank.isEmpty()
                ? "в саду с " + humanDate(game.created)
                : "до звания «" + nextRank + "» " + fmt(toNext) + " очков");
        if (pointsCount != null) pointsCount.set(game.points);
        statS.setText(game.streak + " дн.");
        int stepsStreak = Steps.activityStreak(this);
        if (statStepsStreak != null) statStepsStreak.setText(stepsStreak + " дн.");
        if (statNormDays != null) {
            statNormDays.setText(Steps.stepsStreak(this, game.goal) + " дн.");
        }
        statW.setText(String.valueOf(game.wateredTotal));
        statT.setText(String.valueOf(totalSteps()));

        int opened = 0;
        for (Achievements.Ach a : Achievements.ALL) if (game.unlocked.contains(a.id)) opened++;
        profAch.setText("Достижения: " + opened + " из " + Achievements.ALL.size());
        if (goalButton != null) goalButton.setText("Норма шагов в день: " + fmt(game.goal));
        if (shopButton != null) shopButton.setText("Магазин");
        if (herbButton != null) herbButton.setText("Коллекция");
        if (bagButton != null) bagButton.setText("Сумка");

        int days = Math.max(1, game.daysInGarden());

        dBest.setText(fmt(game.bestDay));
        dAvg.setText(fmt(game.totalSteps / days));
        dTotal.setText(fmt(game.totalSteps));
        dDays.setText(String.valueOf(days));
        dFlowers.setText(String.valueOf(game.bloomed.size()));
        dSpecies.setText(String.valueOf(game.cards.size()));
    }

    private String humanDate(String iso) {
        try {
            String[] p = iso.split("-");
            String[] months = {"января", "февраля", "марта", "апреля", "мая", "июня",
                    "июля", "августа", "сентября", "октября", "ноября", "декабря"};
            return Integer.parseInt(p[2]) + " " + months[Integer.parseInt(p[1]) - 1];
        } catch (Exception e) {
            return iso;
        }
    }

    // ---------------- достижения ----------------


    /** Показать открытку собранного цветка и предложить сохранить. */
    private void showNewCard() {
        if (game.cards.isEmpty()) return;
        final GameState.Card card = game.cards.get(game.cards.size() - 1);
        cardFlowActive = true;

        final Bitmap[] bmp = new Bitmap[1];
        new Thread(new Runnable() {
            @Override public void run() {
                bmp[0] = Postcard.render(MainActivity.this, card);
                ui.post(new Runnable() {
                    @Override public void run() { openCardDialog(card, bmp[0]); }
                });
            }
        }).start();
    }

    private void openCardDialog(final GameState.Card card, Bitmap bmp) {
        if (bmp == null || isFinishing()) { flushPendingAch(); return; }

        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setPadding(dp(12), dp(12), dp(12), dp(4));

        ImageView iv = new ImageView(this);
        iv.setImageBitmap(bmp);
        iv.setScaleType(ImageView.ScaleType.FIT_CENTER);
        int h = (int) (getResources().getDisplayMetrics().heightPixels * 0.55f);
        box.addView(iv, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, h));

        TextView caption = new TextView(this);
        caption.setText(card.name);
        caption.setTextColor(Theme.TEXT);
        caption.setTextSize(14);
        caption.setGravity(Gravity.CENTER);
        caption.setPadding(0, dp(8), 0, 0);
        box.addView(caption);

        Ui.dialog(this)
                .setTitle("Цветок собран")
                .setView(box)
                .setPositiveButton("В галерею", new DialogInterface.OnClickListener() {
                    @Override public void onClick(DialogInterface d, int w) {
                        Bitmap full = Postcard.render(MainActivity.this, card);
                        Postcard.saveToGalleryWithToast(MainActivity.this, full, card.name);
                    }
                })
                .setNegativeButton("Позже", null)
                .setOnDismissListener(new DialogInterface.OnDismissListener() {
                    @Override public void onDismiss(DialogInterface d) { flushPendingAch(); }
                })
                .show();
    }

    private void flushPendingAch() {
        cardFlowActive = false;
        if (pendingAch != null) {
            Toast.makeText(this, pendingAch, Toast.LENGTH_SHORT).show();
            pendingAch = null;
        }
    }

    private void checkAchievements() {
        java.util.List<Achievements.Ach> fresh = Achievements.checkAndUnlock(game, totalSteps());
        if (!fresh.isEmpty()) {
            game.save(this);
            String msg = "Достижение: " + fresh.get(0).title;
            if (cardFlowActive) pendingAch = msg;
            else Toast.makeText(this, msg, Toast.LENGTH_SHORT).show();
            if (waterCount != null) waterCount.set(game.water);
        }
    }

    // ---------------- действия ----------------

    private TextView syncLine;
    private long lastSyncAt = 0;
    private boolean resumed = false;
    private int tickCount = 0;

    /** Строка состояния вместо кнопки: «обновлено только что». */
    private void updateSyncLine() {
        if (syncLine == null) return;
        if (syncing) { syncLine.setText("читаю датчик…"); return; }
        if (lastSyncAt == 0) { syncLine.setText("шаги обновляются автоматически"); return; }
        long sec = Math.max(0, (System.currentTimeMillis() - lastSyncAt) / 1000);
        String when = sec < 5 ? "только что"
                : (sec < 60 ? sec + " с назад"
                : (sec / 60) + " мин назад");
        syncLine.setText("обновлено " + when);
    }

    /** Раз в секунду обновляем подпись и раз в минуту тихо перечитываем датчик. */
    private final Runnable ticker = new Runnable() {
        @Override public void run() {
            updateSyncLine();
            tickCount++;
            if (tickCount % 60 == 0 && tab == 0 && !syncing && resumed) runSync();
            ui.postDelayed(this, 1000);
        }
    };

    // Датчик шагов говорит только когда сделан шаг: пока экран открыт, держим
    // слушатель подключённым, иначе цифра «замирает» до следующего пробуждения.
    private android.hardware.SensorManager liveSensorManager;
    private android.hardware.Sensor liveSensor;
    private long liveSyncAt = 0;

    private final android.hardware.SensorEventListener liveListener =
            new android.hardware.SensorEventListener() {
                @Override public void onSensorChanged(android.hardware.SensorEvent e) {
                    long now = System.currentTimeMillis();
                    if (now - liveSyncAt < 2000) return;   // не чаще раза в 2 секунды
                    liveSyncAt = now;
                    runSync();
                }
                @Override public void onAccuracyChanged(android.hardware.Sensor s, int a) { }
            };

    /** Подписаться на живой счётчик шагов, пока экран приложения открыт. */
    private void startLiveSteps() {
        try {
            // Без разрешения регистрация молча не срабатывает, а старый код
            // всё равно запоминал датчик — и после выдачи разрешения больше
            // не пытался подписаться. Отсюда «0 шагов первые 5 минут».
            if (!SensorSync.hasActivityPermission(this)) return;
            if (liveSensorManager == null) {
                liveSensorManager = (android.hardware.SensorManager)
                        getSystemService(SENSOR_SERVICE);
            }
            if (liveSensorManager == null || liveSensor != null) return;
            android.hardware.Sensor sensor = liveSensorManager.getDefaultSensor(
                    android.hardware.Sensor.TYPE_STEP_COUNTER);
            if (sensor == null) return;
            boolean ok = liveSensorManager.registerListener(liveListener, sensor,
                    android.hardware.SensorManager.SENSOR_DELAY_NORMAL);
            // Живым считаем только реально зарегистрированный датчик.
            liveSensor = ok ? sensor : null;
        } catch (Exception ignored) {
            liveSensor = null;
        }
    }

    private void stopLiveSteps() {
        try {
            if (liveSensorManager != null && liveSensor != null) {
                liveSensorManager.unregisterListener(liveListener);
            }
        } catch (Exception ignored) { }
        liveSensor = null;
    }


    private void runSync() {
        if (syncing) return;
        syncing = true;
        updateSyncLine();
        final MainActivity self = this;

        new Thread(new Runnable() {
            @Override public void run() {
                final SensorSync.Result r;
                try {
                    r = SensorSync.sync(self);
                } catch (Exception e) {
                    ui.post(new Runnable() {
                        @Override public void run() {
                            syncing = false;
                            updateSyncLine();
                        }
                    });
                    return;
                }
                ui.post(new Runnable() {
                    @Override public void run() {
                        syncing = false;
                        lastSyncAt = System.currentTimeMillis();
                        updateSyncLine();
                        refreshAll();
                    }
                });
            }
        }).start();
    }

    private void askFirstRunPermissions() {
        SharedPreferences p = getSharedPreferences(Steps.PREFS, MODE_PRIVATE);
        // ключ сменили в 10.6: появилась геолокация для погоды, и выданные ранее
        // разрешения не должны «заглушать» новый запрос
        if (p.getBoolean("asked_perms2", false)) return;
        p.edit().putBoolean("asked_perms2", true).apply();
        askRuntimePermissions();
    }

    /**
     * Полночь должна быть точной: иначе Android/OEM сдвигает будильник на час,
     * и шаги, пройденные вечером, оказываются в следующем дне. Просим точные
     * будильники и исключение из экономии батареи — по одному разу, без нытья.
     */
    private void ensureMidnightPermissions() {
        SharedPreferences p = getSharedPreferences(Steps.PREFS, MODE_PRIVATE);
        if (Build.VERSION.SDK_INT >= 31) {
            AlarmManager am = (AlarmManager) getSystemService(ALARM_SERVICE);
            if (am != null && !am.canScheduleExactAlarms()) {
                if (!p.getBoolean("asked_exact_alarm", false)) {
                    p.edit().putBoolean("asked_exact_alarm", true).apply();
                    Ui.dialog(this)
                            .setTitle("Точные будильники")
                            .setMessage("Чтобы шаги разделялись ровно в полночь, разреши "
                                    + "приложению точные будильники. Без этого полночный замер "
                                    + "может задержаться на час, и вечерние шаги уйдут в следующий день.")
                            .setPositiveButton("Разрешить", new DialogInterface.OnClickListener() {
                                @Override public void onClick(DialogInterface d, int w) {
                                    try {
                                        startActivity(new Intent(
                                                Settings.ACTION_REQUEST_SCHEDULE_EXACT_ALARM,
                                                Uri.parse("package:" + getPackageName())));
                                    } catch (Exception ignored) { }
                                }
                            })
                            .setNegativeButton("Позже", null)
                            .show();
                }
                return;   // без точного будильника батарею не просим — сначала главное
            }
        }
        PowerManager pm = (PowerManager) getSystemService(POWER_SERVICE);
        if (pm != null && !pm.isIgnoringBatteryOptimizations(getPackageName())
                && !p.getBoolean("asked_battery_free", false)) {
            p.edit().putBoolean("asked_battery_free", true).apply();
            Ui.dialog(this)
                    .setTitle("Экономия батареи")
                    .setMessage("Чтобы будильники не засыпали вместе с телефоном, "
                            + "открой список приложений, найди ШагоСад и выбери «Без ограничений» "
                            + "(на разных телефонах — «Не ограничивать»).")
                    .setPositiveButton("Открыть", new DialogInterface.OnClickListener() {
                        @Override public void onClick(DialogInterface d, int w) {
                            try {
                                // без разрешения REQUEST_IGNORE_BATTERY_OPTIMIZATIONS:
                                // Play Protect считал его подозрительным
                                startActivity(new Intent(
                                        Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS));
                            } catch (Exception ignored) { }
                        }
                    })
                    .setNegativeButton("Позже", null)
                    .show();
        }
    }

    private void askRuntimePermissions() {
        List<String> need = new ArrayList<>();
        if (!hasStepPermission()) need.add("android.permission.ACTIVITY_RECOGNITION");
        if (checkSelfPermission("android.permission.ACCESS_COARSE_LOCATION")
                != PackageManager.PERMISSION_GRANTED) {
            need.add("android.permission.ACCESS_COARSE_LOCATION");
        }
        if (Build.VERSION.SDK_INT < 29
                && checkSelfPermission("android.permission.WRITE_EXTERNAL_STORAGE")
                   != PackageManager.PERMISSION_GRANTED) {
            need.add("android.permission.WRITE_EXTERNAL_STORAGE");
        }
        if (Build.VERSION.SDK_INT >= 33
                && checkSelfPermission("android.permission.POST_NOTIFICATIONS")
                   != PackageManager.PERMISSION_GRANTED) {
            need.add("android.permission.POST_NOTIFICATIONS");
        }
        if (need.isEmpty()) return;
        requestPermissions(need.toArray(new String[0]), REQ_PERMS);
    }

    private boolean hasStepPermission() {
        if (Build.VERSION.SDK_INT < 29) return true;
        return checkSelfPermission("android.permission.ACTIVITY_RECOGNITION")
                == PackageManager.PERMISSION_GRANTED;
    }

    private void toggleService() {
        SharedPreferences p = getSharedPreferences(Steps.PREFS, MODE_PRIVATE);
        boolean on = Steps.serviceEnabled(this);
        boolean next = !on;
        p.edit().putBoolean(Steps.KEY_SERVICE, next).apply();

        Intent svc = new Intent(this, StepService.class);
        if (next) {
            svc.setAction(StepService.ACTION_START);
            if (Build.VERSION.SDK_INT >= 26) startForegroundService(svc);
            else startService(svc);
        } else {
            svc.setAction(StepService.ACTION_STOP);
            startService(svc);
        }
        refreshAll();
    }

    @Override
    public void onRequestPermissionsResult(int code, String[] perms, int[] res) {
        super.onRequestPermissionsResult(code, perms, res);
        // Разрешение могло быть выдано уже после первого onResume:
        // подписываемся заново и сразу забираем текущее показание.
        stopLiveSteps();
        runSync();
        startLiveSteps();
        refreshAll();
    }
}
