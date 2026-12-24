package com.dsh.stepcounter;

import android.app.Activity;
import android.content.Context;
import android.content.Intent;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Matrix;
import android.graphics.Paint;
import android.graphics.RectF;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.media.AudioAttributes;
import android.media.SoundPool;
import android.os.Bundle;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewGroup;
import android.view.WindowInsets;
import android.widget.Button;
import android.widget.FrameLayout;
import android.widget.HorizontalScrollView;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;

import java.util.ArrayList;
import java.util.List;
import java.util.Random;

/**
 * Экран новогоднего события: фон, снег, ёлка на сугробе, адвент-календарь и
 * перетаскивание украшений на ёлку.
 *
 * Адвент по датам: окошки открываются, когда пришла их дата; пропущенные
 * не сгорают и с 20.12.2026 открываются все сразу, в любом порядке.
 * В тестовом режиме (когда даты не проверяются) открываются все.
 */
public class NewYearActivity extends Activity {

    private GameState game;
    private SceneView scene;
    private LinearLayout tray;
    private TextView adventSub, giftSub;
    private FrameLayout adventOverlay;
    private TextView adventCounter;
    private final LinearLayout[] adventCells = new LinearLayout[NewYear.DAYS + 1];
    private TextView adventHint;
    private TextView adventTapHint;
    private FrameLayout giftsOverlay;
    private TextView giftsCounter;
    private final LinearLayout[] giftCells = new LinearLayout[NewYear.GIFTS + 1];
    private FrameLayout prizeOverlay;
    private LinearLayout prizeCard;
    private FrameLayout summaryOverlay;
    private ImageView summaryImage;
    private Bitmap summaryBitmap;
    private FrameLayout trayLayer;
    private HorizontalScrollView trayScroll;
    private TextView trayEmpty;
    private View topBarView, bottomBarView;
    private int adventCellPx;
    private LinearLayout trayHolder;
    private float downRawX, downRawY;
    private boolean dragFar;
    private int boxOrn = -1;
    /** Перенос игрушки из коробки на ёлку: палец ведёт игрушку, отпустил — повесилась. */
    private boolean trayDragging;
    private int trayDragOrn = -1;
    private float trayDownRawX, trayDownRawY;
    private View trayScrim;
    private SoundPool sounds;
    private int bellSound = -1;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        game = GameState.load(this);

        AudioAttributes attrs = new AudioAttributes.Builder()
                .setUsage(AudioAttributes.USAGE_GAME)
                .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
                .build();
        sounds = new SoundPool.Builder().setMaxStreams(3).setAudioAttributes(attrs).build();
        int bellId = getResources().getIdentifier("ny_bell", "raw", getPackageName());
        if (bellId != 0) bellSound = sounds.load(this, bellId, 1);

        FrameLayout root = new FrameLayout(this);
        root.setBackgroundColor(Theme.BACKGROUND);
        // D-05: системные отступы (статус-бар, камера, навигационная панель)
        // вместо жёсткого topMargin.
        root.setOnApplyWindowInsetsListener(new View.OnApplyWindowInsetsListener() {
            @Override public WindowInsets onApplyWindowInsets(View v, WindowInsets insets) {
                v.setPadding(0, insets.getSystemWindowInsetTop(), 0, insets.getSystemWindowInsetBottom());
                return insets;
            }
        });

        scene = new SceneView(this);
        root.addView(scene, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));

        topBarView = buildTopBar();
        bottomBarView = buildBottomBar();
        root.addView(topBarView, topBarParams());
        if (bottomBarView != null) root.addView(bottomBarView, bottomBarParams());
        root.addView(buildTray(), new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
        root.addView(buildAdventOverlay(), new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
        root.addView(buildGiftsOverlay(), new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
        root.addView(buildPrizeOverlay(), new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
        root.addView(buildSummaryOverlay(), new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));

        setContentView(root);
        refreshTray();
    }

    private FrameLayout.LayoutParams topBarParams() {
        FrameLayout.LayoutParams lp = new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.topMargin = dp(12);
        lp.leftMargin = dp(Ui.SCREEN_PAD);
        lp.rightMargin = dp(Ui.SCREEN_PAD);
        return lp;
    }

    /** Верх экрана: шапка с навигацией и сразу под ней — компактное меню ёлки. */
    private View buildTopBar() {
        LinearLayout chrome = new LinearLayout(this);
        chrome.setOrientation(LinearLayout.VERTICAL);

        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setBackground(roundBg(Theme.SURFACE, Ui.R_MEDIUM, Theme.STROKE));
        row.setPadding(dp(Ui.S3), dp(Ui.S1), dp(Ui.S1), dp(Ui.S1));

        TextView title = Ui.title(this, "Ёлка");
        row.addView(title, new LinearLayout.LayoutParams(
                0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

        Button close = new Button(this);
        close.setText("Закрыть");
        close.setAllCaps(false);
        close.setTextColor(Theme.MUTED);
        close.setTextSize(Ui.T_CAPTION);
        close.setBackground(null);
        close.setPadding(dp(Ui.S3), 0, dp(Ui.S3), 0);
        close.setMinHeight(dp(Ui.TOUCH));
        close.setMinimumHeight(dp(Ui.TOUCH));
        close.setMinWidth(dp(Ui.TOUCH));
        close.setMinimumWidth(dp(Ui.TOUCH));
        close.setContentDescription("Закрыть ёлку");
        close.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { finish(); }
        });
        row.addView(close);
        chrome.addView(row, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        View menu = buildMenuBar();
        LinearLayout.LayoutParams mlp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        mlp.topMargin = dp(Ui.GAP);
        chrome.addView(menu, mlp);
        return chrome;
    }

    private FrameLayout.LayoutParams bottomBarParams() {
        FrameLayout.LayoutParams lp = new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.gravity = Gravity.BOTTOM;
        lp.leftMargin = dp(Ui.SCREEN_PAD);
        lp.rightMargin = dp(Ui.SCREEN_PAD);
        lp.bottomMargin = dp(16);
        return lp;
    }

    /** Нижняя панель: только главное действие января — «Итоги года». */
    private View buildBottomBar() {
        if (!NewYear.summaryAvailable(this)) return null;
        LinearLayout wrap = new LinearLayout(this);
        wrap.setOrientation(LinearLayout.VERTICAL);
        Button summary = summaryButton();
        wrap.addView(summary, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        return wrap;
    }

    /**
     * Меню ёлки под шапкой: четыре компактные кнопки в один ряд.
     * Раньше они стояли внизу и закрывали нижние ветки ёлки; владелец попросил
     * перенести меню наверх. При крупном шрифте подписи идут в одну строку,
     * а ряд можно прокрутить по горизонтали.
     */
    private View buildMenuBar() {
        final boolean big = getResources().getConfiguration().fontScale >= 1.5f;
        HorizontalScrollView scroll = new HorizontalScrollView(this);
        scroll.setHorizontalScrollBarEnabled(false);
        scroll.setFillViewport(true);

        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);

        int gap = dp(Ui.GAP);
        int avail = getResources().getDisplayMetrics().widthPixels - dp(Ui.SCREEN_PAD * 2);
        int btnW = big ? 0 : Math.max(dp(72), (avail - 3 * gap) / 4);

        LinearLayout adventBtn = menuButton("Адвент", "0/" + NewYear.DAYS);
        adventSub = (TextView) adventBtn.getTag();
        adventBtn.setContentDescription("Адвент, открыто " + NewYear.openedCount(game)
                + " из " + NewYear.DAYS);
        adventBtn.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { showAdvent(true); }
        });
        row.addView(adventBtn, menuButtonParams(true, btnW, big));

        LinearLayout giftBtn = menuButton("Подарки", "0/" + NewYear.GIFTS);
        giftSub = (TextView) giftBtn.getTag();
        giftBtn.setContentDescription("Подарки, забрано " + NewYear.giftsOpened(game)
                + " из " + NewYear.GIFTS);
        giftBtn.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { showGifts(true); }
        });
        row.addView(giftBtn, menuButtonParams(false, btnW, big));

        LinearLayout boxBtn = menuButton("Коробка", null);
        boxBtn.setContentDescription("Коробка с украшениями");
        boxBtn.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { showTray(); }
        });
        row.addView(boxBtn, menuButtonParams(false, btnW, big));

        LinearLayout cardBtn = menuButton("Открытка", null);
        cardBtn.setContentDescription("Открытка с ёлкой");
        cardBtn.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { makePostcard(); }
        });
        row.addView(cardBtn, menuButtonParams(false, btnW, big));

        scroll.addView(row, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        return scroll;
    }

    /**
     * Компактная кнопка меню: подпись и счётчик. При обычном шрифте — двумя
     * строками, при крупном — в одну строку, чтобы верхняя панель не перекрывала
     * звезду и верхушку ёлки.
     */
    private LinearLayout menuButton(String main, String sub) {
        final boolean big = getResources().getConfiguration().fontScale >= 1.5f;
        LinearLayout b = new LinearLayout(this);
        b.setOrientation(big ? LinearLayout.HORIZONTAL : LinearLayout.VERTICAL);
        b.setGravity(Gravity.CENTER);
        b.setMinimumWidth(dp(Ui.TOUCH));
        b.setMinimumHeight(dp(Ui.TOUCH));
        b.setPadding(dp(4), dp(6), dp(4), dp(6));
        b.setBackground(roundBg(Theme.SURFACE, Ui.R_MEDIUM, Theme.STROKE));
        b.setClickable(true);
        b.setFocusable(true);

        TextView title = new TextView(this);
        title.setText(main);
        title.setTextSize(Ui.T_CAPTION);
        title.setTextColor(Theme.TEXT);
        title.setTypeface(Ui.medium());
        title.setGravity(Gravity.CENTER);
        if (big) {
            title.setSingleLine(true);
            title.setMaxLines(1);
        } else {
            title.setMaxLines(2);
        }
        b.addView(title);

        TextView tail = new TextView(this);
        tail.setText(sub == null ? "" : sub);
        tail.setTextSize(Ui.T_CAPTION);
        tail.setTextColor(Theme.MUTED);
        tail.setGravity(Gravity.CENTER);
        tail.setSingleLine(true);
        if (sub == null) tail.setVisibility(View.INVISIBLE);
        if (big) {
            LinearLayout.LayoutParams tlp = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            tlp.leftMargin = dp(4);
            b.addView(tail, tlp);
        } else {
            b.addView(tail);
        }
        b.setTag(tail);
        return b;
    }

    private LinearLayout.LayoutParams menuButtonParams(boolean firstInRow, int width, boolean big) {
        LinearLayout.LayoutParams lp;
        if (big) {
            lp = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        } else {
            lp = new LinearLayout.LayoutParams(width, ViewGroup.LayoutParams.WRAP_CONTENT);
        }
        if (!firstInRow) lp.leftMargin = dp(Ui.GAP);
        return lp;
    }

    /** Скруглённая заливка из токенов темы. */
    private GradientDrawable roundBg(int color, int radiusDp, int strokeColor) {
        GradientDrawable d = new GradientDrawable();
        d.setCornerRadius(dp(radiusDp));
        d.setColor(color);
        if (strokeColor != 0) d.setStroke(dp(1), strokeColor);
        return d;
    }

    /** Тот же цвет темы, но с нужной прозрачностью (без литералов в вёрстке). */
    private static int withAlpha(int color, int alpha) {
        return Color.argb(alpha, Color.red(color), Color.green(color), Color.blue(color));
    }

    /** Затемнение оверлея: в светлых темах — тёмный текст темы, в тёмных — фон навигации. */
    private static int scrimColor(int alpha) {
        return withAlpha(Theme.isLight() ? Theme.TEXT : Theme.NAV, alpha);
    }

    /** Карточка оверлея: тональная поверхность темы, радиус 24 dp, поля 16 dp. */
    private LinearLayout overlayCard() {
        LinearLayout card = new LinearLayout(this);
        card.setOrientation(LinearLayout.VERTICAL);
        card.setBackground(roundBg(Theme.SURFACE, Ui.R_LARGE, Theme.STROKE));
        card.setPadding(dp(16), dp(16), dp(16), dp(16));
        // Тап по самой карточке не закрывает окно: закрывают только кнопка «назад» и тап мимо.
        card.setOnClickListener(null);
        return card;
    }

    /** Всплывающая коробка с украшениями: появляется по тапу, гаснет сама. */
    private View buildTray() {
        FrameLayout layer = new FrameLayout(this);
        trayLayer = layer;
        layer.setVisibility(View.GONE);

        View scrim = new View(this);
        trayScrim = scrim;
        scrim.setBackgroundColor(scrimColor(128));
        scrim.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { hideTray(); }
        });
        layer.addView(scrim, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));

        LinearLayout holder = new LinearLayout(this);
        holder.setOrientation(LinearLayout.VERTICAL);
        holder.setBackground(roundBg(Theme.SURFACE, Ui.R_LARGE, Theme.STROKE));
        holder.setPadding(dp(16), dp(16), dp(16), dp(16));
        trayHolder = holder;

        TextView hint = new TextView(this);
        hint.setText("Перетащи игрушку на ёлку или коснись её, чтобы повесить сразу");
        hint.setTextSize(Ui.T_CAPTION);
        hint.setTextColor(Theme.DIM);
        hint.setPadding(0, 0, 0, dp(8));
        holder.addView(hint);

        HorizontalScrollView scroll = new HorizontalScrollView(this);
        scroll.setHorizontalScrollBarEnabled(false);
        trayScroll = scroll;
        tray = new LinearLayout(this);
        tray.setOrientation(LinearLayout.HORIZONTAL);
        tray.setGravity(Gravity.CENTER_VERTICAL);
        scroll.addView(tray);
        holder.addView(scroll);

        // D-32: пустое состояние — обычный текст в карточке, а не строка
        // внутри горизонтальной прокрутки, где длинная подсказка обрезается.
        TextView empty = new TextView(this);
        trayEmpty = empty;
        empty.setTextSize(Ui.T_CAPTION);
        empty.setTextColor(Theme.MUTED);
        empty.setPadding(0, dp(4), 0, dp(4));
        empty.setLineSpacing(dp(2), 1f);
        empty.setVisibility(View.GONE);
        holder.addView(empty);

        FrameLayout.LayoutParams hlp = new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        hlp.gravity = Gravity.BOTTOM;
        hlp.bottomMargin = dp(24);
        hlp.leftMargin = dp(Ui.SCREEN_PAD);
        hlp.rightMargin = dp(Ui.SCREEN_PAD);
        layer.addView(holder, hlp);
        return layer;
    }

    /** Коробка выезжает снизу и остаётся открытой, пока её не закроют. */
    private void showTray() {
        if (trayLayer == null || trayHolder == null) return;
        if (trayLayer.getVisibility() == View.VISIBLE) {
            hideTray();
            return;
        }
        refreshTray();
        trayLayer.setVisibility(View.VISIBLE);
        updateChromeA11y();
        trayHolder.setTranslationY(trayHolder.getHeight() > 0 ? trayHolder.getHeight() + dp(40) : dp(400));
        trayHolder.animate().translationY(0f).setDuration(220).start();
    }

    /** Закрыть коробку (тап мимо неё или повторный тап по кнопке). */
    private void hideTray() {
        if (trayLayer == null || trayHolder == null) return;
        if (trayLayer.getVisibility() != View.VISIBLE) return;
        final float out = trayHolder.getHeight() > 0 ? trayHolder.getHeight() + dp(40) : dp(400);
        trayHolder.animate().translationY(out).setDuration(200).withEndAction(new Runnable() {
            @Override public void run() {
                if (trayLayer != null) trayLayer.setVisibility(View.GONE);
                updateChromeA11y();
            }
        }).start();
    }

    /**
     * D-35: пока открыто окно поверх ёлки, TalkBack не должен уходить
     * в скрытые под ним кнопки меню и в нижние слои оверлеев.
     */
    private void updateChromeA11y() {
        View[] layers = { summaryOverlay, prizeOverlay, giftsOverlay, adventOverlay, trayLayer };
        View top = null;
        for (View l : layers) {
            if (l != null && l.getVisibility() == View.VISIBLE) { top = l; break; }
        }
        int chromeMode = top == null ? View.IMPORTANT_FOR_ACCESSIBILITY_AUTO
                : View.IMPORTANT_FOR_ACCESSIBILITY_NO_HIDE_DESCENDANTS;
        // Скрываем шапку и меню не только от TalkBack, но и из разметки
        // доступности: под оверлеем они не видны глазами, значит и нажимать
        // по ним вслепую нельзя. После закрытия окна возвращаем на место.
        if (topBarView != null) {
            topBarView.setImportantForAccessibility(chromeMode);
            topBarView.setVisibility(top == null ? View.VISIBLE : View.INVISIBLE);
        }
        if (bottomBarView != null) {
            bottomBarView.setImportantForAccessibility(chromeMode);
            bottomBarView.setVisibility(top == null ? View.VISIBLE : View.INVISIBLE);
        }
        for (View l : layers) {
            if (l == null) continue;
            l.setImportantForAccessibility(l == top ? View.IMPORTANT_FOR_ACCESSIBILITY_AUTO
                    : View.IMPORTANT_FOR_ACCESSIBILITY_NO_HIDE_DESCENDANTS);
        }
    }

    /**
     * Шапка окна оверлея: стрелка «назад к ёлке» слева, название экрана.
     * Стрелка закрывает окно, а не весь экран.
     */
    private View overlayHeader(String text, final Runnable back) {
        LinearLayout head = new LinearLayout(this);
        head.setOrientation(LinearLayout.HORIZONTAL);
        head.setGravity(Gravity.CENTER_VERTICAL);

        View chev = Ui.chevron(this, Theme.TEXT);
        chev.setRotation(180f);
        FrameLayout arrow = Ui.iconButton(this, chev, 24, "Назад к ёлке",
                new View.OnClickListener() {
                    @Override public void onClick(View v) { back.run(); }
                });
        head.addView(arrow, new LinearLayout.LayoutParams(dp(Ui.TOUCH), dp(Ui.TOUCH)));

        TextView title = Ui.title(this, text);
        title.setGravity(Gravity.START | Gravity.CENTER_VERTICAL);
        title.setMaxLines(2);
        LinearLayout.LayoutParams tlp = new LinearLayout.LayoutParams(
                0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        tlp.leftMargin = dp(Ui.GAP);
        head.addView(title, tlp);
        return head;
    }

    /** Окно адвента: просторная карточка, крупные окошки, 4 в ряд. */
    private View buildAdventOverlay() {
        adventOverlay = new FrameLayout(this);
        adventOverlay.setBackgroundColor(scrimColor(230));
        adventOverlay.setVisibility(View.GONE);
        adventOverlay.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { showAdvent(false); }
        });

        LinearLayout card = overlayCard();

        card.addView(overlayHeader("Адвент-календарь", new Runnable() {
            @Override public void run() { showAdvent(false); }
        }));

        adventCounter = new TextView(this);
        adventCounter.setTextSize(Ui.T_CAPTION);
        adventCounter.setTextColor(Theme.DIM);
        adventCounter.setGravity(Gravity.CENTER);
        adventCounter.setPadding(0, dp(8), 0, dp(8));
        card.addView(adventCounter);

        ScrollView sc = new ScrollView(this);
        sc.setClipToPadding(false);
        LinearLayout grid = new LinearLayout(this);
        grid.setOrientation(LinearLayout.VERTICAL);
        grid.setGravity(Gravity.CENTER_HORIZONTAL);
        int cols = 4;
        // окошки подгоняем под ширину экрана: 4 колонки с зазорами должны влезть
        int scrW = getResources().getDisplayMetrics().widthPixels;
        int inner = scrW - dp(Ui.SCREEN_PAD * 2) - dp(32);
        adventCellPx = Math.min(dp(80), Math.max(dp(Ui.TOUCH), inner / cols - dp(Ui.GAP)));
        LinearLayout row = null;
        for (int day = 1; day <= NewYear.DAYS; day++) {
            if ((day - 1) % cols == 0) {
                row = new LinearLayout(this);
                row.setOrientation(LinearLayout.HORIZONTAL);
                row.setGravity(Gravity.CENTER_HORIZONTAL);
                grid.addView(row);
            }
            row.addView(adventCell(day), cellParams());
        }
        sc.addView(grid, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        int gridH = Math.min(dp(560), (int) (getResources().getDisplayMetrics().heightPixels * 0.62f));
        card.addView(sc, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, gridH));

        adventHint = new TextView(this);
        adventHint.setTextSize(Ui.T_CAPTION);
        adventHint.setTextColor(Theme.MUTED);
        adventHint.setGravity(Gravity.CENTER);
        adventHint.setPadding(0, dp(8), 0, dp(4));
        card.addView(adventHint);

        adventTapHint = new TextView(this);
        adventTapHint.setText("Коснись окошка — украшение упадёт в коробку");
        adventTapHint.setTextSize(Ui.T_CAPTION);
        adventTapHint.setTextColor(Theme.MUTED);
        adventTapHint.setGravity(Gravity.CENTER);
        card.addView(adventTapHint);

        FrameLayout.LayoutParams lp = new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.leftMargin = dp(Ui.SCREEN_PAD);
        lp.rightMargin = dp(Ui.SCREEN_PAD);
        lp.gravity = Gravity.CENTER;
        adventOverlay.addView(card, lp);
        return adventOverlay;
    }

    private LinearLayout.LayoutParams cellParams() {
        int s = adventCellPx > 0 ? adventCellPx : dp(70);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(s, s * 6 / 5);
        int m = dp(Ui.GAP / 2);
        lp.setMargins(m, m, m, m);
        return lp;
    }

    private View adventCell(final int day) {
        final LinearLayout cell = new LinearLayout(this);
        cell.setOrientation(LinearLayout.VERTICAL);
        cell.setGravity(Gravity.CENTER);
        cell.setClickable(true);
        adventCells[day] = cell;
        updateCell(cell, day);
        cell.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) {
                if (NewYear.isOpen(game, day)) {
                    Toast.makeText(NewYearActivity.this,
                            "Окошко " + day + " уже открыто", Toast.LENGTH_SHORT).show();
                    return;
                }
                if (!NewYear.isAvailable(NewYearActivity.this, day)) {
                    Toast.makeText(NewYearActivity.this,
                            "Окошко дня откроется " + NewYear.dayLabel(day),
                            Toast.LENGTH_SHORT).show();
                    return;
                }
                if (!NewYear.open(game, day)) return;
                game.save(NewYearActivity.this);
                // Пропущенные окошки можно открывать все сразу — перерисовываем все ячейки.
                for (int d = 1; d <= NewYear.DAYS; d++) {
                    if (adventCells[d] != null) updateCell(adventCells[d], d);
                }
                refreshTray();
                updateAdventCounter();
                playBell();
                int orn = NewYear.ornamentForDay(day);
                Toast.makeText(NewYearActivity.this,
                        "День " + day + ": " + NewYear.NAMES[orn], Toast.LENGTH_SHORT).show();
            }
        });
        return cell;
    }

    private void updateCell(LinearLayout cell, int day) {
        boolean open = NewYear.isOpen(game, day);
        boolean locked = !open && !NewYear.isAvailable(this, day);
        cell.setBackground(roundBg(locked ? Theme.SURFACE : (open ? Theme.SURFACE_HI : Theme.CHIP),
                Ui.R_MEDIUM, locked ? Theme.STROKE : (open ? Theme.STROKE : Theme.ACCENT)));
        cell.removeAllViews();

        TextView num = new TextView(this);
        num.setText(String.valueOf(day));
        num.setTextSize(Ui.T_BODY);
        num.setTypeface(Ui.medium());
        num.setTextColor(locked ? Theme.MUTED : Theme.TEXT);
        num.setGravity(Gravity.CENTER);
        cell.addView(num);

        String desc;
        if (open) {
            ImageView icon = new ImageView(this);
            int orn = NewYear.ornamentForDay(day);
            android.graphics.drawable.Drawable d = NewYear.ornamentDrawable(this, orn);
            if (d != null) icon.setImageDrawable(d);
            icon.setScaleType(ImageView.ScaleType.FIT_CENTER);
            cell.addView(icon, new LinearLayout.LayoutParams(dp(42), dp(42)));
            desc = "День " + day + ", открыт: " + NewYear.NAMES[orn];
        } else if (locked) {
            desc = "День " + day + ", откроется " + NewYear.dayLabel(day);
        } else {
            desc = "День " + day + ", можно открыть";
        }
        cell.setContentDescription(desc);
    }

    private void updateAdventCounter() {
        if (adventCounter != null) {
            adventCounter.setText("Открыто " + NewYear.openedCount(game) + " из " + NewYear.DAYS
                    + adventTail());
        }
        if (adventHint != null) {
            if (NewYear.datesIgnored(this)) {
                adventHint.setText("Тест: даты не проверяются, можно открыть все");
            } else if (NewYear.openedCount(game) >= NewYear.DAYS) {
                adventHint.setText("Все окошки открыты");
            } else if (NewYear.availableDays() <= 0) {
                adventHint.setText("Адвент начнётся 1 декабря");
            } else {
                int today = NewYear.todayWindow();
                boolean todayOpen = today >= 1 && NewYear.isOpen(game, today);
                boolean missed = NewYear.hasMissed(this, game);
                if (missed && today >= 1 && !todayOpen) {
                    adventHint.setText("Можно открыть пропущенные окошки и окошко дня");
                } else if (missed) {
                    adventHint.setText("Пропущенные окошки можно открыть все сразу");
                } else if (today >= 1 && !todayOpen) {
                    adventHint.setText("Окошко дня ещё не открыто");
                } else {
                    adventHint.setText("Сегодня окошко уже открыто. Следующее — завтра");
                }
            }
        }
        if (adventTapHint != null) {
            boolean canOpen = NewYear.datesIgnored(this)
                    ? NewYear.openedCount(game) < NewYear.DAYS
                    : availableUnopened() > 0;
            adventTapHint.setVisibility(canOpen ? View.VISIBLE : View.GONE);
        }
        if (adventSub != null) {
            adventSub.setText(NewYear.openedCount(game) + "/" + NewYear.DAYS);
            View parent = (View) adventSub.getParent();
            if (parent != null) {
                parent.setContentDescription("Адвент, открыто " + NewYear.openedCount(game)
                        + " из " + NewYear.DAYS);
            }
        }
        if (giftSub != null) {
            giftSub.setText(NewYear.giftsOpened(game) + "/" + NewYear.GIFTS);
            View parent = (View) giftSub.getParent();
            if (parent != null) {
                parent.setContentDescription("Подарки, забрано " + NewYear.giftsOpened(game)
                        + " из " + NewYear.GIFTS);
            }
        }
    }

    /** Хвост к счётчику: сколько окошек ещё можно открыть. */
    private String adventTail() {
        if (NewYear.datesIgnored(this)) return ". Тест: все дни";
        if (NewYear.openedCount(game) >= NewYear.DAYS) return "";
        int avail = NewYear.availableDays();
        if (avail <= 0) return ". Событие ещё не началось";
        int unopened = availableUnopened();
        if (unopened > 0) return ". Можно открыть ещё " + unopened;
        // «Сегодня всё открыто, следующее — завтра» уже говорит подсказка ниже:
        // второй раз в счётчике она только шумит.
        return "";
    }

    /** Сколько доступных по дате окошек ещё не открыто. */
    private int availableUnopened() {
        int avail = NewYear.availableDays();
        int n = 0;
        for (int day = 1; day <= avail; day++) {
            if (!NewYear.isOpen(game, day)) n++;
        }
        return n;
    }

    /** Окошки перерисовываем при каждом открытии окна: дата могла смениться в полночь. */
    private void showAdvent(boolean show) {
        adventOverlay.setVisibility(show ? View.VISIBLE : View.GONE);
        updateChromeA11y();
        if (!show) return;
        for (int day = 1; day <= NewYear.DAYS; day++) {
            if (adventCells[day] != null) updateCell(adventCells[day], day);
        }
        updateAdventCounter();
    }

    // ---------------- подарки под ёлкой: 1–8 января ----------------

    /** Окно подарков: восемь коробок, по одной на день января. */
    private View buildGiftsOverlay() {
        giftsOverlay = new FrameLayout(this);
        giftsOverlay.setBackgroundColor(scrimColor(230));
        giftsOverlay.setVisibility(View.GONE);
        giftsOverlay.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { showGifts(false); }
        });

        LinearLayout card = overlayCard();

        card.addView(overlayHeader("Подарки под ёлкой", new Runnable() {
            @Override public void run() { showGifts(false); }
        }));

        giftsCounter = new TextView(this);
        giftsCounter.setTextSize(Ui.T_CAPTION);
        giftsCounter.setTextColor(Theme.DIM);
        giftsCounter.setGravity(Gravity.CENTER);
        giftsCounter.setPadding(0, dp(8), 0, dp(8));
        card.addView(giftsCounter);

        LinearLayout row = null;
        for (int day = 1; day <= NewYear.GIFTS; day++) {
            if ((day - 1) % 4 == 0) {
                row = new LinearLayout(this);
                row.setOrientation(LinearLayout.HORIZONTAL);
                row.setGravity(Gravity.CENTER_HORIZONTAL);
                card.addView(row);
            }
            row.addView(giftCell(day), cellParams());
        }

        TextView hint = new TextView(this);
        hint.setText("По подарку в день с 1 по 8 января. Пропущенные дни не сгорают");
        hint.setTextSize(Ui.T_CAPTION);
        hint.setTextColor(Theme.MUTED);
        hint.setGravity(Gravity.CENTER);
        hint.setPadding(0, dp(8), 0, dp(4));
        card.addView(hint);

        FrameLayout.LayoutParams lp = new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.leftMargin = dp(Ui.SCREEN_PAD);
        lp.rightMargin = dp(Ui.SCREEN_PAD);
        lp.gravity = Gravity.CENTER;
        giftsOverlay.addView(card, lp);
        return giftsOverlay;
    }

    private View giftCell(final int day) {
        final LinearLayout cell = new LinearLayout(this);
        cell.setOrientation(LinearLayout.VERTICAL);
        cell.setGravity(Gravity.CENTER);
        cell.setClickable(true);
        giftCells[day] = cell;
        updateGiftCell(cell, day);
        cell.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) {
                if (NewYear.giftOpen(game, day) || NewYear.isGiftAvailable(NewYearActivity.this, day)) {
                    showPrize(day);
                } else {
                    Toast.makeText(NewYearActivity.this,
                            "Подарок откроется " + NewYear.giftLabel(day), Toast.LENGTH_SHORT).show();
                }
            }
        });
        return cell;
    }

    private void updateGiftCell(LinearLayout cell, int day) {
        boolean open = NewYear.giftOpen(game, day);
        boolean avail = NewYear.isGiftAvailable(this, day);
        cell.setBackground(roundBg(open ? Theme.SURFACE_HI : (avail ? Theme.CHIP : Theme.SURFACE),
                Ui.R_MEDIUM, open ? Theme.STROKE : (avail ? Theme.ACCENT : Theme.STROKE)));
        cell.removeAllViews();

        TextView num = new TextView(this);
        num.setText(String.valueOf(day));
        num.setTextSize(Ui.T_BODY);
        num.setTypeface(Ui.medium());
        num.setTextColor((avail || open) ? Theme.TEXT : Theme.MUTED);
        num.setGravity(Gravity.CENTER);
        cell.addView(num);

        ImageView icon = new ImageView(this);
        int res = NewYear.res(this, open ? ("ny_gift_" + day + "_open")
                : (avail ? "ny_gift_" + day : "ny_flake_1"));
        if (res != 0) icon.setImageResource(res);
        icon.setScaleType(ImageView.ScaleType.FIT_CENTER);
        if (!avail && !open) icon.setAlpha(0.45f);
        cell.addView(icon, new LinearLayout.LayoutParams(dp(44), dp(44)));

        String state = open ? ", забран" : (avail ? ", можно забрать"
                : ", откроется " + NewYear.giftLabel(day));
        cell.setContentDescription("Подарок, " + NewYear.giftLabel(day) + state);
    }

    private void refreshGiftViews() {
        for (int day = 1; day <= NewYear.GIFTS; day++) {
            if (giftCells[day] != null) updateGiftCell(giftCells[day], day);
        }
        if (giftsCounter != null) {
            giftsCounter.setText("Забрано " + NewYear.giftsOpened(game) + " из " + NewYear.GIFTS);
        }
        if (giftSub != null) {
            giftSub.setText(NewYear.giftsOpened(game) + "/" + NewYear.GIFTS);
            View parent = (View) giftSub.getParent();
            if (parent != null) {
                parent.setContentDescription("Подарки, забрано " + NewYear.giftsOpened(game)
                        + " из " + NewYear.GIFTS);
            }
        }
        if (scene != null) scene.invalidate();
    }

    private void showGifts(boolean show) {
        if (giftsOverlay == null) return;
        giftsOverlay.setVisibility(show ? View.VISIBLE : View.GONE);
        updateChromeA11y();
        if (!show) return;
        refreshGiftViews();
        if (giftsCounter != null) {
            String tail = NewYear.datesIgnored(this) ? ". Тест: все дни"
                    : (NewYear.giftDaysCame() <= 0 ? ". Подарки с 1 января" : "");
            giftsCounter.setText("Забрано " + NewYear.giftsOpened(game) + " из " + NewYear.GIFTS + tail);
        }
    }

    /** Окно приза: «День N», картинка, название, пояснение и кнопка «Забрать». */
    private View buildPrizeOverlay() {
        prizeOverlay = new FrameLayout(this);
        prizeOverlay.setBackgroundColor(scrimColor(230));
        prizeOverlay.setVisibility(View.GONE);
        prizeOverlay.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { hidePrize(); }
        });

        prizeCard = overlayCard();
        prizeCard.setPadding(dp(16), dp(24), dp(16), dp(16));

        FrameLayout.LayoutParams lp = new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.leftMargin = dp(Ui.SCREEN_PAD);
        lp.rightMargin = dp(Ui.SCREEN_PAD);
        lp.gravity = Gravity.CENTER;
        prizeOverlay.addView(prizeCard, lp);
        return prizeOverlay;
    }

    private void hidePrize() {
        if (prizeOverlay != null) prizeOverlay.setVisibility(View.GONE);
        updateChromeA11y();
    }

    /** Главная кнопка «Итоги года»: появляется в январе в нижней панели. */
    private Button summaryButton() {
        Button b = Ui.primary(this, "Итоги года за " + NewYear.seasonYear());
        b.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { showSummary(true); }
        });
        return b;
    }

    /** Окно итогов: открытка с зимней сценой, заголовком и тремя числами за год. */
    private View buildSummaryOverlay() {
        summaryOverlay = new FrameLayout(this);
        summaryOverlay.setBackgroundColor(scrimColor(242));
        summaryOverlay.setVisibility(View.GONE);

        summaryImage = new ImageView(this);
        summaryImage.setScaleType(ImageView.ScaleType.FIT_CENTER);
        FrameLayout.LayoutParams ilp = new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT);
        ilp.bottomMargin = dp(72);
        summaryOverlay.addView(summaryImage, ilp);

        LinearLayout bar = new LinearLayout(this);
        bar.setOrientation(LinearLayout.HORIZONTAL);
        FrameLayout.LayoutParams blp = new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        blp.gravity = Gravity.BOTTOM;
        blp.leftMargin = dp(Ui.SCREEN_PAD);
        blp.rightMargin = dp(Ui.SCREEN_PAD);
        blp.bottomMargin = dp(16);
        summaryOverlay.addView(bar, blp);

        Button save = Ui.primary(this, "В галерею");
        save.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { saveSummary(); }
        });
        bar.addView(save, summaryActionParams(0));

        Button close = Ui.secondary(this, "Закрыть");
        close.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { showSummary(false); }
        });
        bar.addView(close, summaryActionParams(dp(Ui.GAP)));

        return summaryOverlay;
    }

    private LinearLayout.LayoutParams summaryActionParams(int leftMargin) {
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0,
                ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        lp.leftMargin = leftMargin;
        return lp;
    }

    private void showSummary(boolean show) {
        if (summaryOverlay == null) return;
        if (show) {
            summaryBitmap = Postcard.renderSummary(this, NewYear.summary(this));
            if (summaryImage != null) summaryImage.setImageBitmap(summaryBitmap);
        }
        summaryOverlay.setVisibility(show ? View.VISIBLE : View.GONE);
        updateChromeA11y();
    }

    private void saveSummary() {
        if (summaryBitmap == null) return;
        String name = "ШагоСад-Итоги-" + NewYear.seasonYear();
        Postcard.saveToGalleryWithToast(this, summaryBitmap, name);
    }

    /** Показать окно подарка дня — и из-под ёлки, и из списка подарков. */
    private void showPrize(final int day) {
        if (prizeCard == null) return;
        final boolean open = NewYear.giftOpen(game, day);
        final boolean avail = NewYear.isGiftAvailable(this, day);
        int screenW = getResources().getDisplayMetrics().widthPixels;
        int artH = (int) (screenW * 0.40f);

        prizeCard.removeAllViews();

        TextView head = new TextView(this);
        head.setText("День " + day);
        head.setTextSize(22f);
        head.setTypeface(Ui.medium());
        head.setTextColor(Theme.MUTED);
        head.setGravity(Gravity.CENTER);
        prizeCard.addView(head);

        FrameLayout art = new FrameLayout(this);
        String icon = NewYear.giftIcon(day);
        if (icon != null) {
            ImageView iv = new ImageView(this);
            int res = NewYear.res(this, icon);
            if (res != 0) iv.setImageResource(res);
            iv.setScaleType(ImageView.ScaleType.FIT_CENTER);
            art.addView(iv, new FrameLayout.LayoutParams(artH, artH, Gravity.CENTER));
        } else {
            TextView big = new TextView(this);
            big.setText("+" + NewYear.giftValue(day));
            big.setTextSize(40f);
            big.setTextColor(Theme.ACCENT);
            big.setGravity(Gravity.CENTER);
            big.setTypeface(Ui.medium());
            art.addView(big, new FrameLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT,
                    Gravity.CENTER));
        }
        prizeCard.addView(art, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, artH));

        TextView name = Ui.title(this, NewYear.giftTitle(day));
        name.setGravity(Gravity.CENTER);
        name.setPadding(0, dp(8), 0, dp(8));
        prizeCard.addView(name);

        TextView desc = new TextView(this);
        desc.setText(NewYear.giftText(day));
        desc.setTextSize(Ui.T_BODY);
        desc.setTextColor(Theme.DIM);
        desc.setGravity(Gravity.CENTER);
        desc.setLineSpacing(dp(2), 1f);
        desc.setPadding(dp(8), 0, dp(8), dp(24));
        prizeCard.addView(desc);

        Button btn;
        if (open) {
            btn = Ui.secondary(this, "Закрыть");
        } else if (avail) {
            btn = Ui.primary(this, "Забрать");
        } else {
            btn = Ui.secondary(this, "Ждать " + NewYear.giftLabel(day));
            btn.setTextColor(Theme.MUTED);
            btn.setEnabled(false);
        }
        btn.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) {
                if (!NewYear.giftOpen(game, day)
                        && NewYear.isGiftAvailable(NewYearActivity.this, day)) {
                    NewYear.claimGift(game, day);
                    game.save(NewYearActivity.this);
                    playBell();
                    Toast.makeText(NewYearActivity.this,
                            "Забрано: " + NewYear.giftTitle(day), Toast.LENGTH_SHORT).show();
                    hidePrize();
                    refreshGiftViews();
                    refreshTray();
                    updateAdventCounter();
                } else {
                    hidePrize();
                }
            }
        });
        prizeCard.addView(btn, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        prizeOverlay.setVisibility(View.VISIBLE);
        updateChromeA11y();
    }

    /** Пересобирает поднос: украшения, которые открыты, но не висят на ёлке. */
    private void refreshTray() {
        if (tray == null) return;
        tray.removeAllViews();
        List<Integer> free = new ArrayList<>();
        boolean anyUnlocked = false;
        for (int i = 0; i < NewYear.ORNAMENTS; i++) {
            if (NewYear.hasOrnament(game, i)) {
                anyUnlocked = true;
                if (!scene.isPlaced(i)) free.add(i);
            }
        }
        if (free.isEmpty()) {
            if (trayScroll != null) trayScroll.setVisibility(View.GONE);
            if (trayEmpty != null) {
                trayEmpty.setVisibility(View.VISIBLE);
                trayEmpty.setText(anyUnlocked
                        ? "Все украшения уже на ёлке. Удерживай игрушку на ёлке, чтобы снять её."
                        : "Открой окошки адвента — украшения появятся здесь");
            }
        } else {
            if (trayScroll != null) trayScroll.setVisibility(View.VISIBLE);
            if (trayEmpty != null) trayEmpty.setVisibility(View.GONE);
        }
        for (final int orn : free) {
            final ImageView iv = new ImageView(this);
            android.graphics.drawable.Drawable d = NewYear.ornamentDrawable(this, orn);
            if (d != null) iv.setImageDrawable(d);
            iv.setScaleType(ImageView.ScaleType.FIT_CENTER);
            iv.setBackground(roundBg(Theme.CHIP, Ui.R_MEDIUM, Theme.CHIP_BORDER));
            iv.setPadding(dp(8), dp(8), dp(8), dp(8));
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(dp(60), dp(60));
            int m = dp(Ui.GAP / 2);
            lp.setMargins(m, m, m, m);
            iv.setTag(orn);
            // D-34: у игрушки есть доступное действие — повесить её сразу,
            // без перетаскивания; TalkBack вызывает onClick, а не onTouch.
            iv.setContentDescription("Повесить украшение: " + NewYear.NAMES[orn]);
            iv.setClickable(true);
            iv.setFocusable(true);
            iv.setOnClickListener(new View.OnClickListener() {
                @Override public void onClick(View v) { hangOrnamentFromTray(orn); }
            });
            bindOrnamentDrag(iv, orn);
            tray.addView(iv, lp);
        }
        updateAdventCounter();
    }

    /** Повесить игрушку из коробки сразу — обычный тап и действие TalkBack. */
    private void hangOrnamentFromTray(int orn) {
        if (scene == null) return;
        scene.beginBoxDrag(orn, 0.5f, 0.42f);
        scene.endBoxDrag();
        game.save(this);
        playBell();
        refreshTray();
    }

    /**
     * Игрушка в коробке: тап вешает её сразу, а зажал и потянул — игрушка едет за пальцем
     * и остаётся там, где отпустил. Отпустил над коробкой — возвращается на место.
     */
    private void bindOrnamentDrag(final ImageView iv, final int orn) {
        iv.setOnTouchListener(new View.OnTouchListener() {
            @Override public boolean onTouch(View v, MotionEvent e) {
                switch (e.getActionMasked()) {
                    case MotionEvent.ACTION_DOWN: {
                        trayDragOrn = orn;
                        trayDragging = false;
                        trayDownRawX = e.getRawX();
                        trayDownRawY = e.getRawY();
                        // Пока ведём игрушку, ни коробка, ни её прокрутка не должны
                        // забирать жест: иначе вместо переноса получился бы тап.
                        disallowIntercept(v);
                        return true;
                    }
                    case MotionEvent.ACTION_MOVE: {
                        if (trayDragOrn != orn) return false;
                        if (!trayDragging) {
                            float dx = e.getRawX() - trayDownRawX;
                            float dy = e.getRawY() - trayDownRawY;
                            if (dx * dx + dy * dy < (float) dp(9) * dp(9)) return true;
                            trayDragging = true;
                            startTrayDrag(orn, e.getRawX(), e.getRawY());
                            // коробку приглушаем, чтобы ёлка была видна целиком
                            if (trayHolder != null) trayHolder.setAlpha(0.3f);
                            if (trayScrim != null) trayScrim.setAlpha(0.12f);
                        }
                        moveTrayDrag(e.getRawX(), e.getRawY());
                        return true;
                    }
                    case MotionEvent.ACTION_CANCEL: {
                        allowIntercept(v);
                        restoreTrayAlpha();
                        boolean was = trayDragging;
                        trayDragging = false;
                        trayDragOrn = -1;
                        // жест отменили — игрушку не вешаем, она остаётся в коробке
                        if (was) {
                            scene.cancelBoxDrag();
                            refreshTray();
                        }
                        return true;
                    }
                    case MotionEvent.ACTION_UP: {
                        allowIntercept(v);
                        restoreTrayAlpha();
                        boolean was = trayDragging;
                        trayDragging = false;
                        trayDragOrn = -1;
                        if (was) {
                            finishTrayDrag(e.getRawX(), e.getRawY());
                        } else {
                            // обычный тап: игрушка сразу встаёт на ёлку
                            hangOrnamentFromTray(orn);
                        }
                        return true;
                    }
                }
                return false;
            }
        });
    }

    /** Запрещаем всем родителям коробки перехватывать жесты, пока тянем игрушку. */
    private void disallowIntercept(View v) {
        ViewGroup p = (ViewGroup) v.getParent();
        while (p != null) {
            p.requestDisallowInterceptTouchEvent(true);
            android.view.ViewParent up = p.getParent();
            p = up instanceof ViewGroup ? (ViewGroup) up : null;
        }
    }

    /** Возвращаем перехват жестов прокрутке коробки, когда игрушку отпустили. */
    private void allowIntercept(View v) {
        ViewGroup p = (ViewGroup) v.getParent();
        while (p != null) {
            p.requestDisallowInterceptTouchEvent(false);
            android.view.ViewParent up = p.getParent();
            p = up instanceof ViewGroup ? (ViewGroup) up : null;
        }
    }

    private void restoreTrayAlpha() {
        if (trayHolder != null) trayHolder.setAlpha(1f);
        if (trayScrim != null) trayScrim.setAlpha(1f);
    }

    /** Координаты пальца в долях сцены: сцена и коробка лежат в одном окне поверх экрана. */
    private float sceneShareX(float rawX) {
        int[] loc = new int[2];
        scene.getLocationOnScreen(loc);
        float w = scene.getWidth() <= 0 ? 1f : scene.getWidth();
        return (rawX - loc[0]) / w;
    }

    private float sceneShareY(float rawY) {
        int[] loc = new int[2];
        scene.getLocationOnScreen(loc);
        float h = scene.getHeight() <= 0 ? 1f : scene.getHeight();
        return (rawY - loc[1]) / h;
    }

    private void startTrayDrag(int orn, float rawX, float rawY) {
        scene.beginBoxDrag(orn, sceneShareX(rawX), sceneShareY(rawY));
    }

    private void moveTrayDrag(float rawX, float rawY) {
        scene.moveBoxDrag(sceneShareX(rawX), sceneShareY(rawY));
    }

    /** Отпустили: на ёлке — вешаем, над самой коробкой — игрушка возвращается. */
    private void finishTrayDrag(float rawX, float rawY) {
        if (isOverTray(rawY)) {
            scene.cancelBoxDrag();
        } else {
            scene.endBoxDrag();
            game.save(this);
            playBell();
        }
        refreshTray();
    }

    /** Палец отпущен над коробкой — значит, игрушку не понесли на ёлку. */
    private boolean isOverTray(float rawY) {
        if (trayHolder == null || trayHolder.getHeight() <= 0) return false;
        int[] loc = new int[2];
        trayHolder.getLocationOnScreen(loc);
        return rawY >= loc[1];
    }

    /** Собирает открытку с ёлкой игрока: превью, сохранение флага и кнопка «в галерею». */
    private void makePostcard() {
        final Bitmap bmp = Postcard.renderTree(this, game.nyPlaced, NewYear.openedCount(game));
        game.nyCard = true;
        game.save(this);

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
        caption.setText("Открытка в коллекции · «Из событий»");
        caption.setTextColor(Theme.TEXT);
        caption.setTextSize(Ui.T_CAPTION);
        caption.setGravity(Gravity.CENTER);
        caption.setPadding(0, dp(8), 0, 0);
        box.addView(caption);

        Ui.dialog(this)
                .setTitle("Ёлка-" + (NewYear.seasonYear() + 1))
                .setView(box)
                .setPositiveButton("В галерею", new android.content.DialogInterface.OnClickListener() {
                    @Override public void onClick(android.content.DialogInterface d, int w) {
                        Postcard.saveToGalleryWithToast(NewYearActivity.this, bmp,
                                "ШагоСад-Ёлка-" + (NewYear.seasonYear() + 1));
                    }
                })
                .setNegativeButton("Закрыть", null)
                .show();
    }
    @Override protected void onActivityResult(int req, int res, Intent data) {
        super.onActivityResult(req, res, data);
        Postcard.onSaveResult(this, req, res, data);
    }

    private void playBell() {
        if (sounds != null && bellSound > 0) {
            sounds.play(bellSound, 0.85f, 0.85f, 1, 0, 1f);
        }
    }

    /** Системная «назад»: сначала закрываем открытое окно, только потом выходим с ёлки. */
    @Override
    public void onBackPressed() {
        if (prizeOverlay != null && prizeOverlay.getVisibility() == View.VISIBLE) { hidePrize(); return; }
        if (summaryOverlay != null && summaryOverlay.getVisibility() == View.VISIBLE) { showSummary(false); return; }
        if (adventOverlay != null && adventOverlay.getVisibility() == View.VISIBLE) { showAdvent(false); return; }
        if (giftsOverlay != null && giftsOverlay.getVisibility() == View.VISIBLE) { showGifts(false); return; }
        if (trayLayer != null && trayLayer.getVisibility() == View.VISIBLE) { hideTray(); return; }
        super.onBackPressed();
    }

    /**
     * Уходя с ёлки (в том числе в фон), сохраняем раскладку: иначе игрушки,
     * добавленные перетаскиванием из коробки, остались бы только в памяти.
     */
    @Override
    protected void onPause() {
        if (game != null) game.save(this);
        super.onPause();
    }

    @Override
    protected void onDestroy() {
        if (sounds != null) {
            sounds.release();
            sounds = null;
        }
        super.onDestroy();
    }

    private int dp(float v) {
        return Math.round(v * getResources().getDisplayMetrics().density);
    }

    /** Сцена: небо, сугроб, ёлка, гирлянда, украшения и снег. */
    private class SceneView extends View {

        private Bitmap bg, drift, tree, garland, star;
        private final Bitmap[] ornaments = new Bitmap[NewYear.ORNAMENTS];
        private final Bitmap[] flakes = new Bitmap[3];
        /** Подарки под ёлкой: закрытая и открытая коробка каждого дня. */
        private final Bitmap[] giftClosed = new Bitmap[NewYear.GIFTS];
        private final Bitmap[] giftOpen = new Bitmap[NewYear.GIFTS];
        private final Paint glowPaint = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.FILTER_BITMAP_FLAG);
        private final Paint badgePaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint numPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        /** Мягкое золотое свечение вокруг коробки — готовая картинка, чтобы не строить шейдер каждый кадр. */
        private Bitmap glow;

        /** Для каждой строки картинки ёлки: полуширина кроны в долях половины ширины. */
        private float[] silhouette;

        private final List<Placed> placed = new ArrayList<>();
        private final Random rnd = new Random(2026);

        private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.FILTER_BITMAP_FLAG);
        private final Paint shadowPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Matrix m = new Matrix();

        private final float[] snowX = new float[46];
        private final float[] snowY = new float[46];
        private final float[] snowS = new float[46];
        private final float[] snowV = new float[46];
        private final int[] snowKind = new int[46];
        private long lastFrame = 0;

        private int dragIndex = -1;
        private int giftDown = -1;
        /** Сколько подарков уже доступно — кэш на секунду, чтобы не звать календарь каждый кадр. */
        private int giftCame = 0;
        private long giftCameAt = -1;
        private float dragDx, dragDy;
        private long downTime = 0;
        private float downX, downY;
        private boolean moved = false;

        SceneView(Context ctx) {
            super(ctx);
            bg = decode("ny_bg");
            drift = decode("ny_drift");
            tree = decode("ny_tree");
            garland = decode("ny_garland");
            star = decode("ny_star");
            for (int i = 0; i < NewYear.ORNAMENTS; i++) {
                ornaments[i] = decode(String.format("ny_orn_%02d", i + 1));
            }
            for (int i = 0; i < 3; i++) {
                flakes[i] = decode("ny_flake_" + (i + 1));
            }
            for (int i = 0; i < NewYear.GIFTS; i++) {
                giftClosed[i] = decode("ny_gift_" + (i + 1));
                giftOpen[i] = decode("ny_gift_" + (i + 1) + "_open");
            }
            numPaint.setTextAlign(Paint.Align.CENTER);
            numPaint.setTypeface(Typeface.DEFAULT_BOLD);
            glow = makeGlow();
            buildSilhouette();

            for (int i = 0; i < snowX.length; i++) {
                snowX[i] = rnd.nextFloat();
                snowY[i] = rnd.nextFloat();
                snowS[i] = 0.010f + rnd.nextFloat() * 0.026f;
                snowV[i] = 0.035f + rnd.nextFloat() * 0.075f;
                snowKind[i] = rnd.nextInt(3);
            }
            parsePlaced();
        }

        private Bitmap decode(String name) {
            int id = NewYear.res(getContext(), name);
            return id == 0 ? null : BitmapFactory.decodeResource(getResources(), id);
        }

        /** Круглое золотое свечение с прозрачными краями: подарок, который ждёт. */
        private Bitmap makeGlow() {
            int s = 192;
            Bitmap b = Bitmap.createBitmap(s, s, Bitmap.Config.ARGB_8888);
            Canvas cc = new Canvas(b);
            Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
            p.setShader(new android.graphics.RadialGradient(s / 2f, s / 2f, s / 2f,
                    new int[]{0x99FFD678, 0x44FFD678, 0x00FFD678},
                    new float[]{0f, 0.5f, 1f}, android.graphics.Shader.TileMode.CLAMP));
            cc.drawCircle(s / 2f, s / 2f, s / 2f, p);
            return b;
        }

        /** Считает силуэт ёлки по альфе: где кончаются ветки на каждой строке. */
        private void buildSilhouette() {
            if (tree == null) return;
            int bw = tree.getWidth();
            int bh = tree.getHeight();
            int[] px = new int[bw * bh];
            tree.getPixels(px, 0, bw, 0, 0, bw, bh);
            float[] raw = new float[bh];
            for (int y = 0; y < bh; y++) {
                int l = -1, r = -1;
                int row = y * bw;
                for (int x = 0; x < bw; x++) {
                    if ((px[row + x] >>> 24) > 40) {
                        if (l < 0) l = x;
                        r = x;
                    }
                }
                if (l < 0) { raw[y] = -1f; continue; }
                float half = Math.max(r - bw / 2f, bw / 2f - l);
                raw[y] = half / (bw / 2f);
            }
            // сглаживаем: берём максимум в окне, чтобы нить не проваливалась между ярусами
            silhouette = new float[bh];
            int win = Math.max(1, bh / 400);
            for (int y = 0; y < bh; y++) {
                float best = -1f;
                for (int k = -win; k <= win; k++) {
                    int yy = y + k;
                    if (yy < 0 || yy >= bh) continue;
                    if (raw[yy] > best) best = raw[yy];
                }
                silhouette[y] = best;
            }
        }

        /** Полуширина кроны в пикселях экрана на заданной высоте. */
        private float crownHalfAt(RectF tr, float y) {
            if (silhouette == null || silhouette.length == 0 || tree == null) {
                return tr.width() * 0.4f;
            }
            float f = (y - tr.top) / tr.height();
            int row = (int) (f * (silhouette.length - 1));
            row = Math.max(0, Math.min(silhouette.length - 1, row));
            float frac = silhouette[row];
            if (frac < 0f) return 0f;
            return tr.width() * 0.5f * frac;
        }
        private void parsePlaced() {
            placed.clear();
            String s = game.nyPlaced == null ? "" : game.nyPlaced;
            for (String part : s.split(";")) {
                if (part.trim().isEmpty()) continue;
                String[] kv = part.split(":");
                if (kv.length != 2) continue;
                String[] xy = kv[1].split(",");
                if (xy.length != 2) continue;
                try {
                    Placed p = new Placed();
                    p.id = Integer.parseInt(kv[0]);
                    p.nx = Float.parseFloat(xy[0]);
                    p.ny = Float.parseFloat(xy[1]);
                    placed.add(p);
                } catch (NumberFormatException ignored) { }
            }
        }

        void savePlaced() {
            StringBuilder sb = new StringBuilder();
            for (Placed p : placed) {
                sb.append(p.id).append(':')
                        .append(String.format(java.util.Locale.US, "%.4f,%.4f", p.nx, p.ny))
                        .append(';');
            }
            game.nyPlaced = sb.toString();
        }

        boolean isPlaced(int id) {
            for (Placed p : placed) if (p.id == id) return true;
            return false;
        }

        /** Взять игрушку из коробки и тащить по экрану. */
        void beginBoxDrag(int id, float nx, float ny) {
            if (isPlaced(id)) return;
            Placed p = new Placed();
            p.id = id;
            p.nx = clamp(nx, 0.02f, 0.98f);
            p.ny = clamp(ny, 0.03f, 0.98f);
            placed.add(p);
            dragIndex = placed.size() - 1;
            invalidate();
        }

        void endBoxDrag() {
            if (dragIndex < 0 || dragIndex >= placed.size()) return;
            Placed p = placed.get(dragIndex);
            if (p.id == NewYear.TOP_ORNAMENT) {
                RectF tr = treeRect();
                // макушку ставим на верхушку, если её положили в верхнюю половину ёлки
                if (p.ny < 0.55f) {
                    p.nx = 0.5f;
                    p.ny = (tr.top - getHeight() * 0.05f) / getHeight();
                }
            }
            dragIndex = -1;
            savePlaced();
            // пишем сразу: коллекция и открытка читают раскладку из файла
            game.save(NewYearActivity.this);
            invalidate();
        }

        /** Ведём игрушку из коробки за пальцем, пока её не отпустили. */
        void moveBoxDrag(float nx, float ny) {
            if (dragIndex < 0 || dragIndex >= placed.size()) return;
            Placed p = placed.get(dragIndex);
            p.nx = clamp(nx, 0.02f, 0.98f);
            p.ny = clamp(ny, 0.03f, 0.98f);
            invalidate();
        }

        /** Игрушку не донесли до ёлки — убираем её со сцены, в коробке она осталась. */
        void cancelBoxDrag() {
            if (dragIndex < 0 || dragIndex >= placed.size()) return;
            placed.remove(dragIndex);
            dragIndex = -1;
            invalidate();
        }

        /** Рамка игрушки с сохранением пропорций: не расплющивает форму. */
        private RectF ornRect(Bitmap b, float cx, float cy, float size) {
            float bw = b.getWidth();
            float bh = b.getHeight();
            float k = size / Math.max(bw, bh);
            float w = bw * k;
            float h = bh * k;
            return new RectF(cx - w / 2f, cy - h / 2f, cx + w / 2f, cy + h / 2f);
        }
        private float ornSize() {
            return getWidth() * 0.115f;
        }
        /** Размер игрушки: макушка-звезда заметно крупнее. */
        private float ornSizeFor(int id) {
            float s = ornSize();
            return id == NewYear.TOP_ORNAMENT ? s * 1.85f : s;
        }

        /** Прямоугольник сугроба: ширина по экрану, высота по пропорции картинки. */
        private RectF driftRect() {
            float w = getWidth();
            float h = getHeight();
            float dw = w * 1.12f;
            float dh = drift == null ? h * 0.14f : dw * drift.getHeight() / (float) drift.getWidth();
            float bottom = h - h * 0.005f;
            return new RectF((w - dw) / 2f, bottom - dh, (w + dw) / 2f, bottom);
        }

        private RectF treeRect() {
            float w = getWidth();
            float h = getHeight();
            RectF dr = driftRect();
            float th = h * 0.62f;
            float tw = tree == null ? w * 0.6f : th * tree.getWidth() / tree.getHeight();
            float bottom = dr.bottom - dr.height() * 0.55f;
            return new RectF((w - tw) / 2f, bottom - th, (w + tw) / 2f, bottom);
        }

        /**
         * Подарки под ёлкой: два ряда по четыре на сугробе. Дни 1–4 стоят впереди
         * крупнее, дни 5–8 — за ними, помельче: так восемь коробок читаются с первого взгляда.
         */
        private final float[] giftX = {0.155f, 0.385f, 0.615f, 0.845f};

        private float giftSize(int day) {
            int row = (day - 1) / 4;
            return getWidth() * (row == 0 ? 0.150f : 0.128f);
        }

        private float giftBase(int day) {
            RectF dr = driftRect();
            float bottomBase = dr.bottom - dr.height() * 0.02f;
            int row = (day - 1) / 4;
            if (row == 0) return bottomBase;
            return bottomBase - getWidth() * 0.150f * 0.90f;
        }

        private RectF giftRect(int day) {
            float s = giftSize(day);
            float cx = getWidth() * giftX[(day - 1) % 4];
            float base = giftBase(day);
            return new RectF(cx - s / 2f, base - s, cx + s / 2f, base);
        }

        /** Коробки: забранные — открытые, доступные подсвечены, закрытые приглушены. */
        private void drawGifts(Canvas c) {
            if (getWidth() <= 0) return;
            long now = System.currentTimeMillis();
            // дату подарка пересчитываем раз в секунду, а не на каждом кадре
            long sec = now / 1000L;
            if (sec != giftCameAt) {
                giftCameAt = sec;
                giftCame = NewYear.datesIgnored(getContext()) ? NewYear.GIFTS : NewYear.giftDaysCame();
            }
            // до 1 января под ёлкой пусто: коробки не рисуем, чтобы праздник не начинался
            // раньше срока (слово владельца 2.12.2026: «подарки под ёлкой видны до 1 января»)
            if (giftCame <= 0) return;
            for (int day = NewYear.GIFTS; day >= 1; day--) {
                RectF r = giftRect(day);
                boolean opened = NewYear.giftOpen(game, day);
                boolean avail = day <= giftCame;
                Bitmap b = opened ? giftOpen[day - 1] : giftClosed[day - 1];
                if (b == null) continue;

                shadowPaint.setColor(0x59081020);
                c.drawOval(new RectF(r.centerX() - r.width() * 0.46f, r.bottom - r.height() * 0.07f,
                        r.centerX() + r.width() * 0.46f, r.bottom + r.height() * 0.015f), shadowPaint);

                if (avail && !opened && glow != null) {
                    float pulse = 0.5f + 0.5f * (float) Math.sin(now / 430.0 + day * 0.9);
                    glowPaint.setAlpha((int) (110 + 100 * pulse));
                    float gr = r.width() * 1.05f;
                    float cy = r.bottom - r.height() * 0.45f;
                    c.drawBitmap(glow, null, new RectF(r.centerX() - gr, cy - gr,
                            r.centerX() + gr, cy + gr), glowPaint);
                }

                paint.setAlpha(avail || opened ? 255 : 150);
                c.drawBitmap(b, null, r, paint);
                paint.setAlpha(255);

                if (!avail && !opened) {
                    Bitmap fl = flakes[0];
                    if (fl != null) {
                        float fs = r.width() * 0.32f;
                        float fx = r.centerX();
                        float fy = r.bottom - r.height() * 0.55f;
                        paint.setAlpha(180);
                        c.drawBitmap(fl, null, new RectF(fx - fs / 2f, fy - fs / 2f,
                                fx + fs / 2f, fy + fs / 2f), paint);
                        paint.setAlpha(255);
                    }
                } else {
                    float sz = r.width() * 0.26f;
                    float bx = r.centerX();
                    float by = r.bottom - r.height() * 0.62f;
                    badgePaint.setColor(opened ? 0x99243A5E : 0xC01A2B47);
                    c.drawCircle(bx, by, sz * 0.62f, badgePaint);
                    numPaint.setTextSize(sz);
                    numPaint.setColor(opened ? 0xFF9FB6D8 : 0xFFFFE9B0);
                    c.drawText(String.valueOf(day), bx, by + sz * 0.36f, numPaint);
                }
            }
        }

        @Override
        protected void onDraw(Canvas c) {
            float w = getWidth();
            float h = getHeight();

            drawCover(c, bg, w, h);

            RectF tr = treeRect();

            if (drift != null) {
                c.drawBitmap(drift, null, driftRect(), paint);
            }

            if (tree != null) {
                // тень под ёлкой
                shadowPaint.setColor(0x44000000);
                float sw = tr.width() * 0.30f;
                float sh = h * 0.012f;
                c.drawOval(new RectF(tr.centerX() - sw, tr.bottom - sh * 0.5f,
                        tr.centerX() + sw, tr.bottom + sh * 0.5f), shadowPaint);
                c.drawBitmap(tree, null, tr, paint);
            }


            drawGarland(c, tr);

            long nowMs = System.currentTimeMillis();
            for (Placed p : placed) {
                Bitmap b = ornaments[p.id];
                if (b == null) continue;
                RectF r = ornRect(b, p.nx * w, p.ny * h, ornSizeFor(p.id));
                // лёгкое покачивание: поворот вокруг точки подвеса (верх игрушки)
                // макушка-звезда жёстко сидит на верхушке и не качается
                float sway = p.id == NewYear.TOP_ORNAMENT ? 0f
                        : (float) Math.sin(nowMs / 900.0 + p.id * 1.7) * 2.6f;
                m.reset();
                m.postRotate(sway, r.centerX(), r.top);
                c.save();
                c.concat(m);
                c.drawBitmap(b, null, r, paint);
                c.restore();
            }

            if (dragIndex >= 0) {
                Placed p = placed.get(dragIndex);
                Bitmap b = ornaments[p.id];
                if (b != null) {
                    paint.setAlpha(230);
                    c.drawBitmap(b, null, ornRect(b, p.nx * w, p.ny * h, ornSizeFor(p.id) * 1.12f), paint);
                    paint.setAlpha(255);
                }
            }

            drawGifts(c);
            drawSnow(c, w, h);
            stepSnow();
        }

        /**
         * Гирлянда по силуэту ёлки: на каждой высоте нить идёт от края веток к центру
         * с провисом — две половины, каждая повёрнута к центру вниз.
         */
        private void drawGarland(Canvas c, RectF tr) {
            if (garland == null) return;
            float[] fracs = {0.33f, 0.55f, 0.75f};
            float[] sags = {0.026f, 0.030f, 0.034f};
            for (int i = 0; i < fracs.length; i++) {
                float y = tr.top + tr.height() * fracs[i];
                // ширину берём по высоте концов нити: там крона уже, чем в середине провиса
                float half = crownHalfAt(tr, y) * 0.95f;
                if (half <= 0f) continue;
                float sag = tr.height() * sags[i];
                drawGarlandHalf(c, tr.centerX() - half, y, half, sag, true);
                drawGarlandHalf(c, tr.centerX(), y + sag, half, sag, false);
            }
        }

        private void drawGarlandHalf(Canvas c, float left, float yEdge, float halfW, float sag,
                                     boolean toCenter) {
            float segH = garland.getHeight() * halfW / (float) garland.getWidth();
            float cx = left + halfW / 2f;
            float cy = yEdge + (toCenter ? -sag / 2f : sag / 2f);
            float angle = (float) Math.toDegrees(Math.atan2(sag, halfW)) * (toCenter ? 1f : -1f);
            m.reset();
            m.postRotate(angle, cx, cy);
            c.save();
            c.concat(m);
            RectF r = new RectF(cx - halfW / 2f, cy - segH / 2f, cx + halfW / 2f, cy + segH / 2f);
            c.drawBitmap(garland, null, r, paint);
            c.restore();
        }

        private void drawCover(Canvas c, Bitmap b, float w, float h) {
            if (b == null) {
                c.drawColor(0xFF0B1020);
                return;
            }
            float k = Math.max(w / b.getWidth(), h / b.getHeight());
            float dw = b.getWidth() * k;
            float dh = b.getHeight() * k;
            RectF r = new RectF((w - dw) / 2f, (h - dh) / 2f, (w + dw) / 2f, (h + dh) / 2f);
            c.drawBitmap(b, null, r, paint);
        }

        private void drawSnow(Canvas c, float w, float h) {
            buildSilhouette();

            for (int i = 0; i < snowX.length; i++) {
                Bitmap b = flakes[snowKind[i] % 3];
                if (b == null) continue;
                float s = w * snowS[i];
                float x = snowX[i] * w;
                float y = snowY[i] * h;
                m.reset();
                m.postRotate((snowX[i] * 720f) % 360f, x, y);
                c.save();
                c.concat(m);
                RectF r = new RectF(x - s / 2f, y - s / 2f, x + s / 2f, y + s / 2f);
                c.drawBitmap(b, null, r, paint);
                c.restore();
            }
        }

        private void stepSnow() {
            long now = System.currentTimeMillis();
            if (lastFrame == 0) lastFrame = now;
            float dt = Math.min(0.05f, (now - lastFrame) / 1000f);
            lastFrame = now;
            buildSilhouette();

            for (int i = 0; i < snowX.length; i++) {
                snowY[i] += snowV[i] * dt;
                snowX[i] += (float) Math.sin(now / 1800.0 + i) * 0.004f * dt * 60f;
                if (snowY[i] > 1.02f) {
                    snowY[i] = -0.03f;
                    snowX[i] = rnd.nextFloat();
                }
                if (snowX[i] < -0.02f) snowX[i] = 1.02f;
                if (snowX[i] > 1.02f) snowX[i] = -0.02f;
            }
            postInvalidateOnAnimation();
        }

        @Override
        public boolean onTouchEvent(MotionEvent e) {
            float w = getWidth();
            float h = getHeight();
            float x = e.getX();
            float y = e.getY();
            float s = ornSize();

            switch (e.getActionMasked()) {
                case MotionEvent.ACTION_DOWN: {
                    downX = x; downY = y; moved = false;
                    downTime = System.currentTimeMillis();
                    giftDown = -1;
                    for (int i = placed.size() - 1; i >= 0; i--) {
                        Placed p = placed.get(i);
                        float px = p.nx * w, py = p.ny * h;
                        if (Math.abs(x - px) < s * 0.62f && Math.abs(y - py) < s * 0.62f) {
                            dragIndex = i;
                            dragDx = px - x;
                            dragDy = py - y;
                            break;
                        }
                    }
                    // коробок до 1 января нет — и тап по их месту не должен их «ловить»
                    if (dragIndex < 0 && giftCame > 0) {
                        for (int day = 1; day <= NewYear.GIFTS; day++) {
                            RectF gr = giftRect(day);
                            if (x >= gr.left && x <= gr.right && y >= gr.top && y <= gr.bottom) {
                                giftDown = day;
                                break;
                            }
                        }
                    }
                    return true;
                }
                case MotionEvent.ACTION_MOVE: {
                    if (dragIndex < 0) return false;
                    if (Math.abs(x - downX) > dp(6) || Math.abs(y - downY) > dp(6)) moved = true;
                    Placed p = placed.get(dragIndex);
                    p.nx = clamp((x + dragDx) / w, 0.04f, 0.96f);
                    p.ny = clamp((y + dragDy) / h, 0.08f, 0.94f);
                    invalidate();
                    return true;
                }
                case MotionEvent.ACTION_UP:
                case MotionEvent.ACTION_CANCEL: {
                    if (dragIndex < 0) {
                        if (!moved && giftDown > 0) {
                            final int day = giftDown;
                            giftDown = -1;
                            if (NewYear.giftOpen(game, day)
                                    || NewYear.isGiftAvailable(getContext(), day)) {
                                showPrize(day);
                            } else {
                                Toast.makeText(getContext(),
                                        "Подарок откроется " + NewYear.giftLabel(day),
                                        Toast.LENGTH_SHORT).show();
                            }
                            return true;
                        }
                        giftDown = -1;
                        // тап по пустому месту — всплывает коробка с украшениями
                        if (!moved && System.currentTimeMillis() - downTime < 450) showTray();
                        return true;
                    }
                    Placed p = placed.get(dragIndex);
                    long held = System.currentTimeMillis() - downTime;

                    if (!moved && held > 550) {
                        // долгое нажатие — снять украшение
                        placed.remove(dragIndex);
                        savePlaced();
                        game.save(NewYearActivity.this);
                        dragIndex = -1;
                        invalidate();
                        refreshTray();
                        Toast.makeText(getContext(), "Украшение снято", Toast.LENGTH_SHORT).show();
                        return true;
                    }

                    savePlaced();
                    game.save(NewYearActivity.this);
                    dragIndex = -1;
                    invalidate();
                    return true;
                }
            }
            return false;
        }

        private float clamp(float v, float lo, float hi) {
            return v < lo ? lo : (v > hi ? hi : v);
        }

        private class Placed {
            int id;
            float nx, ny;
        }
    }
}
