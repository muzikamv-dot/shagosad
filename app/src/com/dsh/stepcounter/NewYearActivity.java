package com.dsh.stepcounter;

import android.app.Activity;
import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Canvas;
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
 * Экран новогоднего ивента: фон, снег, ёлка на сугробе, адвент-календарь и
 * перетаскивание украшений на ёлку.
 *
 * Адвент по датам: окошко дня открывается в свой день, пропущенные не сгорают.
 * В тестовом режиме (флаг «ивент включён») открываются все.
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
    private FrameLayout giftsOverlay;
    private TextView giftsCounter;
    private final LinearLayout[] giftCells = new LinearLayout[NewYear.GIFTS + 1];
    private FrameLayout prizeOverlay;
    private LinearLayout prizeCard;
    private FrameLayout summaryOverlay;
    private ImageView summaryImage;
    private Bitmap summaryBitmap;
    private FrameLayout trayLayer;
    private int adventCellPx;
    private LinearLayout trayHolder;
    private float downRawX, downRawY;
    private boolean dragFar;
    private int boxOrn = -1;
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
        root.setBackgroundColor(0xFF0B1020);

        scene = new SceneView(this);
        root.addView(scene, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));

        root.addView(buildTopBar(), topBarParams());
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
        lp.topMargin = dp(34);
        lp.leftMargin = dp(16);
        lp.rightMargin = dp(16);
        return lp;
    }

    /** Шапка: назад и название, ниже — три одинаковые кнопки в один ряд. */
    private View buildTopBar() {
        LinearLayout wrap = new LinearLayout(this);
        wrap.setOrientation(LinearLayout.VERTICAL);

        LinearLayout row1 = new LinearLayout(this);
        row1.setOrientation(LinearLayout.HORIZONTAL);
        row1.setGravity(Gravity.CENTER_VERTICAL);

        TextView back = new TextView(this);
        back.setText("‹");
        back.setTextSize(30);
        back.setTextColor(0xFFDCE6F5);
        back.setPadding(dp(12), dp(2), dp(14), dp(6));
        GradientDrawable bbg = new GradientDrawable();
        bbg.setCornerRadius(dp(18));
        bbg.setColor(0x66101830);
        back.setBackground(bbg);
        back.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { finish(); }
        });
        row1.addView(back);

        TextView title = new TextView(this);
        title.setText("ЁЛКА");
        title.setTextSize(20);
        title.setTextColor(0xFFF2F6FF);
        title.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
        title.setLetterSpacing(0.06f);
        title.setPadding(dp(12), 0, 0, 0);
        row1.addView(title, new LinearLayout.LayoutParams(
                0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        wrap.addView(row1);

        LinearLayout row2 = new LinearLayout(this);
        row2.setOrientation(LinearLayout.HORIZONTAL);
        LinearLayout.LayoutParams r2lp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        r2lp.topMargin = dp(10);

        LinearLayout adventBtn = menuButton("Адвент", "0/31");
        adventSub = (TextView) adventBtn.getTag();
        adventBtn.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { showAdvent(true); }
        });
        row2.addView(adventBtn, menuParams(0));

        LinearLayout giftBtn = menuButton("Подарки", "0/8");
        giftSub = (TextView) giftBtn.getTag();
        giftBtn.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { showGifts(true); }
        });
        row2.addView(giftBtn, menuParams(dp(4)));

        LinearLayout boxBtn = menuButton("Коробка", null);
        boxBtn.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { showTray(); }
        });
        row2.addView(boxBtn, menuParams(dp(4)));

        LinearLayout cardBtn = menuButton("Открытка", null);
        cardBtn.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { makePostcard(); }
        });
        row2.addView(cardBtn, menuParams(dp(4)));

        wrap.addView(row2, r2lp);

        // С 1 января под рядом появляется отдельная золотая кнопка итогов года.
        if (NewYear.summaryAvailable(this)) {
            LinearLayout.LayoutParams clp = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            clp.topMargin = dp(8);
            wrap.addView(summaryChip(), clp);
        }
        return wrap;
    }

    /** Кнопка меню: крупная строка и подпись под ней («Адвент» / «12/31»). */
    private LinearLayout menuButton(String main, String sub) {
        LinearLayout b = new LinearLayout(this);
        b.setOrientation(LinearLayout.VERTICAL);
        b.setGravity(Gravity.CENTER);
        b.setPadding(dp(6), dp(7), dp(6), dp(6));
        GradientDrawable bg = new GradientDrawable();
        bg.setCornerRadius(dp(14));
        bg.setColor(0xCC233A61);
        bg.setStroke(dp(1), 0x6680B4FF);
        b.setBackground(bg);

        TextView title = new TextView(this);
        title.setText(main);
        title.setTextSize(11.5f);
        title.setTextColor(0xFFEAF2FF);
        title.setGravity(Gravity.CENTER);
        title.setSingleLine(true);
        b.addView(title);

        TextView tail = new TextView(this);
        tail.setText(sub == null ? "" : sub);
        tail.setTextSize(10);
        tail.setTextColor(0x99C8D6EC);
        tail.setGravity(Gravity.CENTER);
        tail.setSingleLine(true);
        if (sub == null) tail.setVisibility(View.INVISIBLE);
        b.addView(tail);
        b.setTag(tail);
        return b;
    }

    private LinearLayout.LayoutParams menuParams(int leftMargin) {
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        lp.leftMargin = leftMargin;
        return lp;
    }


    /** Всплывающая коробка с украшениями: появляется по тапу, гаснет сама. */
    private View buildTray() {
        FrameLayout layer = new FrameLayout(this);
        trayLayer = layer;
        layer.setVisibility(View.GONE);

        View scrim = new View(this);
        scrim.setBackgroundColor(0x55000000);
        scrim.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { hideTray(); }
        });
        layer.addView(scrim, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));

        LinearLayout holder = new LinearLayout(this);
        holder.setOrientation(LinearLayout.VERTICAL);
        GradientDrawable bg = new GradientDrawable();
        bg.setCornerRadius(dp(22));
        bg.setColor(0xF2101828);
        bg.setStroke(dp(1), 0x44577BB0);
        holder.setBackground(bg);
        holder.setPadding(dp(10), dp(8), dp(10), dp(8));
        trayHolder = holder;

        TextView hint = new TextView(this);
        hint.setText("Тапни игрушку — повесится на ёлку · тяни по ёлке, чтобы перевесить");
        hint.setTextSize(11);
        hint.setTextColor(0x99C8D6EC);
        hint.setPadding(dp(6), 0, dp(6), dp(6));
        holder.addView(hint);

        HorizontalScrollView scroll = new HorizontalScrollView(this);
        scroll.setHorizontalScrollBarEnabled(false);
        tray = new LinearLayout(this);
        tray.setOrientation(LinearLayout.HORIZONTAL);
        tray.setGravity(Gravity.CENTER_VERTICAL);
        scroll.addView(tray);
        holder.addView(scroll);


        FrameLayout.LayoutParams hlp = new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        hlp.gravity = Gravity.BOTTOM;
        hlp.bottomMargin = dp(26);
        hlp.leftMargin = dp(10);
        hlp.rightMargin = dp(10);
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
            }
        }).start();
    }

    /** Окно адвента: просторная карточка, крупные окошки, 4 в ряд. */
    private View buildAdventOverlay() {
        adventOverlay = new FrameLayout(this);
        adventOverlay.setBackgroundColor(0xE6060A16);
        adventOverlay.setVisibility(View.GONE);
        adventOverlay.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { showAdvent(false); }
        });

        LinearLayout card = new LinearLayout(this);
        card.setOrientation(LinearLayout.VERTICAL);
        GradientDrawable cbg = new GradientDrawable();
        cbg.setCornerRadius(dp(28));
        cbg.setColor(0xFF111A2E);
        cbg.setStroke(dp(1), 0x44577BB0);
        card.setBackground(cbg);
        card.setPadding(dp(16), dp(16), dp(16), dp(16));
        card.setOnClickListener(null);

        TextView title = new TextView(this);
        title.setText("АДВЕНТ-КАЛЕНДАРЬ");
        title.setTextSize(18);
        title.setLetterSpacing(0.10f);
        title.setTextColor(0xFFEAF2FF);
        title.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
        title.setGravity(Gravity.CENTER);
        card.addView(title);

        adventCounter = new TextView(this);
        adventCounter.setTextSize(12.5f);
        adventCounter.setTextColor(0x99BFD2EA);
        adventCounter.setGravity(Gravity.CENTER);
        adventCounter.setPadding(0, dp(4), 0, dp(14));
        card.addView(adventCounter);

        ScrollView sc = new ScrollView(this);
        sc.setClipToPadding(false);
        LinearLayout grid = new LinearLayout(this);
        grid.setOrientation(LinearLayout.VERTICAL);
        grid.setGravity(Gravity.CENTER_HORIZONTAL);
        int cols = 4;
        // окошки подгоняем под ширину экрана: 4 колонки с зазорами должны влезть
        int scrW = getResources().getDisplayMetrics().widthPixels;
        int inner = scrW - dp(16) - dp(32) - dp(8);
        adventCellPx = Math.min(dp(80), Math.max(dp(46), inner / cols - dp(8)));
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
        adventHint.setTextSize(11.5f);
        adventHint.setTextColor(0x8CBFD2EA);
        adventHint.setGravity(Gravity.CENTER);
        adventHint.setPadding(0, dp(12), 0, dp(4));
        card.addView(adventHint);

        TextView hint = new TextView(this);
        hint.setText("Нажми на окошко — украшение упадёт в коробку");
        hint.setTextSize(11);
        hint.setTextColor(0x66BFD2EA);
        hint.setGravity(Gravity.CENTER);
        card.addView(hint);

        FrameLayout.LayoutParams lp = new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.leftMargin = dp(10);
        lp.rightMargin = dp(10);
        lp.gravity = Gravity.CENTER;
        adventOverlay.addView(card, lp);
        return adventOverlay;
    }

    private LinearLayout.LayoutParams cellParams() {
        int s = adventCellPx > 0 ? adventCellPx : dp(70);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(s, s * 6 / 5);
        lp.setMargins(dp(4), dp(4), dp(4), dp(4));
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
                NewYear.open(game, day);
                game.save(NewYearActivity.this);
                updateCell(cell, day);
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
        GradientDrawable bg = new GradientDrawable();
        bg.setCornerRadius(dp(16));
        bg.setColor(open ? 0xFF1E3358 : (locked ? 0xFF0E1523 : 0xFF16203A));
        bg.setStroke(dp(1), open ? 0xFF5C88C8 : (locked ? 0xFF1C2739 : 0xFF2A3A5C));
        cell.setBackground(bg);
        cell.removeAllViews();

        TextView num = new TextView(this);
        num.setText(String.valueOf(day));
        num.setTextSize(17);
        num.setTextColor(open ? 0xFFEAF2FF : (locked ? 0xFF41536F : 0xFF7D8CA8));
        num.setGravity(Gravity.CENTER);
        cell.addView(num);

        if (open) {
            ImageView icon = new ImageView(this);
            android.graphics.drawable.Drawable d = NewYear.ornamentDrawable(this, NewYear.ornamentForDay(day));
            if (d != null) icon.setImageDrawable(d);
            icon.setScaleType(ImageView.ScaleType.FIT_CENTER);
            cell.addView(icon, new LinearLayout.LayoutParams(dp(42), dp(42)));
        } else if (locked) {
            TextView snow = new TextView(this);
            snow.setText("❄");
            snow.setTextSize(12);
            snow.setTextColor(0xFF2C3B55);
            snow.setGravity(Gravity.CENTER);
            cell.addView(snow);
        }
    }

    private void updateAdventCounter() {
        if (adventCounter != null) {
            adventCounter.setText("Открыто " + NewYear.openedCount(game) + " из " + NewYear.DAYS
                    + adventTail());
        }
        if (adventHint != null) {
            if (NewYear.datesIgnored(this)) {
                adventHint.setText("Тест: даты не проверяются, можно открыть все");
            } else if (NewYear.availableDays() >= NewYear.DAYS) {
                adventHint.setText("Все окошки открыты — можно выбрать любое");
            } else if (NewYear.availableDays() <= 0) {
                adventHint.setText("Адвент начнётся 1 декабря");
            } else {
                adventHint.setText("Каждый день открывается новое окошко · пропущенные не сгорают");
            }
        }
        if (adventSub != null) {
            adventSub.setText(NewYear.openedCount(game) + "/" + NewYear.DAYS);
        }
        if (giftSub != null) {
            giftSub.setText(NewYear.giftsOpened(game) + "/" + NewYear.GIFTS);
        }
    }

    /** Хвост к счётчику: сколько окошек по календарю уже доступно. */
    private String adventTail() {
        if (NewYear.datesIgnored(this)) return " · тест: все дни";
        if (NewYear.availableDays() >= NewYear.DAYS) return " · открыты все";
        if (NewYear.availableDays() <= 0) return " · ивент ещё не начался";
        return " · сегодня " + NewYear.todayLabel();
    }

    /** Окошки перерисовываем при каждом открытии окна: дата могла смениться в полночь. */
    private void showAdvent(boolean show) {
        adventOverlay.setVisibility(show ? View.VISIBLE : View.GONE);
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
        giftsOverlay.setBackgroundColor(0xE6060A16);
        giftsOverlay.setVisibility(View.GONE);
        giftsOverlay.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { showGifts(false); }
        });

        LinearLayout card = new LinearLayout(this);
        card.setOrientation(LinearLayout.VERTICAL);
        GradientDrawable cbg = new GradientDrawable();
        cbg.setCornerRadius(dp(28));
        cbg.setColor(0xFF111A2E);
        cbg.setStroke(dp(1), 0x44577BB0);
        card.setBackground(cbg);
        card.setPadding(dp(16), dp(16), dp(16), dp(16));
        card.setOnClickListener(null);

        TextView title = new TextView(this);
        title.setText("ПОДАРКИ ПОД ЁЛКОЙ");
        title.setTextSize(18);
        title.setLetterSpacing(0.10f);
        title.setTextColor(0xFFEAF2FF);
        title.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
        title.setGravity(Gravity.CENTER);
        card.addView(title);

        giftsCounter = new TextView(this);
        giftsCounter.setTextSize(12.5f);
        giftsCounter.setTextColor(0x99BFD2EA);
        giftsCounter.setGravity(Gravity.CENTER);
        giftsCounter.setPadding(0, dp(4), 0, dp(14));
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
        hint.setText("По подарку в день с 1 по 8 января · пропущенные не сгорают");
        hint.setTextSize(11.5f);
        hint.setTextColor(0x8CBFD2EA);
        hint.setGravity(Gravity.CENTER);
        hint.setPadding(0, dp(12), 0, dp(4));
        card.addView(hint);

        FrameLayout.LayoutParams lp = new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.leftMargin = dp(10);
        lp.rightMargin = dp(10);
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
        GradientDrawable bg = new GradientDrawable();
        bg.setCornerRadius(dp(16));
        bg.setColor(open ? 0xFF1E3358 : (avail ? 0xFF233A61 : 0xFF0E1523));
        bg.setStroke(dp(1), open ? 0xFF5C88C8 : (avail ? 0xFFE0B96A : 0xFF1C2739));
        cell.setBackground(bg);
        cell.removeAllViews();

        TextView num = new TextView(this);
        num.setText(String.valueOf(day));
        num.setTextSize(13);
        num.setTextColor(avail || open ? 0xFFEAF2FF : 0xFF41536F);
        num.setGravity(Gravity.CENTER);
        cell.addView(num);

        ImageView icon = new ImageView(this);
        int res = NewYear.res(this, open ? ("ny_gift_" + day + "_open")
                : (avail ? "ny_gift_" + day : "ny_flake_1"));
        if (res != 0) icon.setImageResource(res);
        icon.setScaleType(ImageView.ScaleType.FIT_CENTER);
        if (!avail && !open) icon.setAlpha(0.45f);
        cell.addView(icon, new LinearLayout.LayoutParams(dp(44), dp(44)));
    }

    private void refreshGiftViews() {
        for (int day = 1; day <= NewYear.GIFTS; day++) {
            if (giftCells[day] != null) updateGiftCell(giftCells[day], day);
        }
        if (giftsCounter != null) {
            giftsCounter.setText("Забрано " + NewYear.giftsOpened(game) + " из " + NewYear.GIFTS);
        }
        if (giftSub != null) giftSub.setText(NewYear.giftsOpened(game) + "/" + NewYear.GIFTS);
        if (scene != null) scene.invalidate();
    }

    private void showGifts(boolean show) {
        if (giftsOverlay == null) return;
        giftsOverlay.setVisibility(show ? View.VISIBLE : View.GONE);
        if (!show) return;
        refreshGiftViews();
        if (giftsCounter != null) {
            String tail = NewYear.datesIgnored(this) ? " · тест: все дни"
                    : (NewYear.giftDaysCame() <= 0 ? " · подарки с 1 января" : "");
            giftsCounter.setText("Забрано " + NewYear.giftsOpened(game) + " из " + NewYear.GIFTS + tail);
        }
    }

    /** Окно приза: «ДЕНЬ N», картинка, название, пояснение и кнопка «Забрать». */
    private View buildPrizeOverlay() {
        prizeOverlay = new FrameLayout(this);
        prizeOverlay.setBackgroundColor(0xE6060A16);
        prizeOverlay.setVisibility(View.GONE);
        prizeOverlay.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { hidePrize(); }
        });

        prizeCard = new LinearLayout(this);
        prizeCard.setOrientation(LinearLayout.VERTICAL);
        GradientDrawable cbg = new GradientDrawable();
        cbg.setCornerRadius(dp(28));
        cbg.setColor(0xFF111A2E);
        cbg.setStroke(dp(1), 0x44577BB0);
        prizeCard.setBackground(cbg);
        prizeCard.setPadding(dp(16), dp(22), dp(16), dp(18));
        prizeCard.setOnClickListener(null);

        FrameLayout.LayoutParams lp = new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.leftMargin = dp(12);
        lp.rightMargin = dp(12);
        lp.gravity = Gravity.CENTER;
        prizeOverlay.addView(prizeCard, lp);
        return prizeOverlay;
    }

    private void hidePrize() {
        if (prizeOverlay != null) prizeOverlay.setVisibility(View.GONE);
    }

    /** Золотая плашка «Итоги года»: появляется в январе под рядом кнопок. */
    private TextView summaryChip() {
        TextView chip = new TextView(this);
        chip.setText("ИТОГИ ГОДА · " + NewYear.seasonYear());
        chip.setTextSize(13.5f);
        chip.setLetterSpacing(0.10f);
        chip.setTypeface(Typeface.create("sans-serif-medium", Typeface.BOLD));
        chip.setTextColor(0xFF39280C);
        chip.setGravity(Gravity.CENTER);
        chip.setSingleLine(true);
        GradientDrawable bg = new GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM,
                new int[]{0xFFF5DFB0, 0xFFE3BE7E});
        bg.setCornerRadius(dp(18));
        bg.setStroke(dp(1), 0x88FFF3D2);
        chip.setBackground(bg);
        chip.setPadding(dp(14), dp(13), dp(14), dp(13));
        chip.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { showSummary(true); }
        });
        return chip;
    }

    /** Окно итогов: открытка с зимней сценой, заголовком и тремя числами за год. */
    private View buildSummaryOverlay() {
        summaryOverlay = new FrameLayout(this);
        summaryOverlay.setBackgroundColor(0xF2080D1C);
        summaryOverlay.setVisibility(View.GONE);

        summaryImage = new ImageView(this);
        summaryImage.setScaleType(ImageView.ScaleType.FIT_CENTER);
        FrameLayout.LayoutParams ilp = new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT);
        ilp.bottomMargin = dp(70);
        summaryOverlay.addView(summaryImage, ilp);

        LinearLayout bar = new LinearLayout(this);
        bar.setOrientation(LinearLayout.HORIZONTAL);
        FrameLayout.LayoutParams blp = new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        blp.gravity = Gravity.BOTTOM;
        blp.leftMargin = dp(12);
        blp.rightMargin = dp(12);
        blp.bottomMargin = dp(14);
        summaryOverlay.addView(bar, blp);

        TextView save = summaryAction("В ГАЛЕРЕЮ");
        save.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { saveSummary(); }
        });
        bar.addView(save, summaryActionParams(0));

        TextView close = summaryAction("ЗАКРЫТЬ");
        close.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { showSummary(false); }
        });
        bar.addView(close, summaryActionParams(dp(8)));

        return summaryOverlay;
    }

    /** Полупрозрачная кнопка внизу окна: «В галерею» и «Закрыть». */
    private TextView summaryAction(String text) {
        TextView b = new TextView(this);
        b.setText(text);
        b.setTextSize(12);
        b.setLetterSpacing(0.12f);
        b.setTextColor(0xFFEAF2FF);
        b.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
        b.setGravity(Gravity.CENTER);
        GradientDrawable bg = new GradientDrawable();
        bg.setCornerRadius(dp(16));
        bg.setColor(0x33233A61);
        bg.setStroke(dp(1), 0x44577BB0);
        b.setBackground(bg);
        b.setPadding(dp(14), dp(12), dp(14), dp(12));
        return b;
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
    }

    private void saveSummary() {
        if (summaryBitmap == null) return;
        String name = "ШагоСад-Итоги-" + NewYear.seasonYear();
        boolean ok = Postcard.saveToGallery(this, summaryBitmap, name);
        Toast.makeText(this, ok ? ("Сохранено: Pictures/Сад/" + name + ".png")
                : "Не удалось сохранить", Toast.LENGTH_LONG).show();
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
        head.setText("ДЕНЬ " + day);
        head.setTextSize(13);
        head.setLetterSpacing(0.22f);
        head.setTextColor(0x99BFD2EA);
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
            big.setTextSize(56);
            big.setTextColor(0xFFF6DFA6);
            big.setGravity(Gravity.CENTER);
            big.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
            art.addView(big, new FrameLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT,
                    Gravity.CENTER));
        }
        prizeCard.addView(art, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, artH));

        TextView name = new TextView(this);
        name.setText(NewYear.giftTitle(day));
        name.setTextSize(22);
        name.setTextColor(0xFFEAF2FF);
        name.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
        name.setGravity(Gravity.CENTER);
        name.setPadding(0, dp(6), 0, dp(8));
        prizeCard.addView(name);

        TextView desc = new TextView(this);
        desc.setText(NewYear.giftText(day));
        desc.setTextSize(13);
        desc.setTextColor(0x99BFD2EA);
        desc.setGravity(Gravity.CENTER);
        desc.setLineSpacing(dp(3), 1f);
        desc.setPadding(dp(6), 0, dp(6), dp(18));
        prizeCard.addView(desc);

        TextView btn = new TextView(this);
        btn.setGravity(Gravity.CENTER);
        btn.setTextSize(15);
        btn.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
        btn.setPadding(dp(16), dp(13), dp(16), dp(13));
        GradientDrawable bb = new GradientDrawable();
        bb.setCornerRadius(dp(20));
        if (open) {
            btn.setText("Закрыть");
            btn.setTextColor(0xFFEAF2FF);
            bb.setColor(0x33202F4A);
        } else if (avail) {
            btn.setText("Забрать");
            btn.setTextColor(0xFF0B1020);
            bb.setColor(0xFFF0D48A);
        } else {
            btn.setText("Ждать " + NewYear.giftLabel(day));
            btn.setTextColor(0xFF8FA2BE);
            bb.setColor(0x33202F4A);
        }
        btn.setBackground(bb);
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
    }

    /** Пересобирает поднос: украшения, которые открыты, но не висят на ёлке. */
    private void refreshTray() {
        if (tray == null) return;
        tray.removeAllViews();
        List<Integer> free = new ArrayList<>();
        for (int i = 0; i < NewYear.ORNAMENTS; i++) {
            if (NewYear.hasOrnament(game, i) && !scene.isPlaced(i)) free.add(i);
        }
        if (free.isEmpty()) {
            TextView empty = new TextView(this);
            empty.setText("Открой окошки адвента — украшения появятся здесь");
            empty.setTextSize(12);
            empty.setTextColor(0x99C8D6EC);
            empty.setPadding(dp(8), dp(12), dp(8), dp(12));
            tray.addView(empty);
        }
        for (final int orn : free) {
            final ImageView iv = new ImageView(this);
            android.graphics.drawable.Drawable d = NewYear.ornamentDrawable(this, orn);
            if (d != null) iv.setImageDrawable(d);
            iv.setScaleType(ImageView.ScaleType.FIT_CENTER);
            GradientDrawable slot = new GradientDrawable();
            slot.setCornerRadius(dp(14));
            slot.setColor(0xFF16203A);
            slot.setStroke(dp(1), 0xFF2A3A5C);
            iv.setBackground(slot);
            iv.setPadding(dp(6), dp(6), dp(6), dp(6));
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(dp(60), dp(60));
            lp.setMargins(dp(3), dp(3), dp(3), dp(3));
            iv.setTag(orn);
            iv.setOnClickListener(new View.OnClickListener() {
                @Override public void onClick(View v) {
                    scene.beginBoxDrag(orn, 0.5f, 0.42f);
                    scene.endBoxDrag();
                    refreshTray();
                }
            });
            tray.addView(iv, lp);
        }
        updateAdventCounter();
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
        caption.setText("Открытка в коллекции · «ИЗ ИВЕНТОВ»");
        caption.setTextColor(0xFFEAF2FF);
        caption.setTextSize(13);
        caption.setGravity(Gravity.CENTER);
        caption.setPadding(0, dp(8), 0, 0);
        box.addView(caption);

        new android.app.AlertDialog.Builder(this)
                .setTitle("Ёлка-" + (NewYear.seasonYear() + 1))
                .setView(box)
                .setPositiveButton("Сохранить в галерею", new android.content.DialogInterface.OnClickListener() {
                    @Override public void onClick(android.content.DialogInterface d, int w) {
                        boolean ok = Postcard.saveToGallery(NewYearActivity.this, bmp, ("ШагоСад-Ёлка-" + (NewYear.seasonYear() + 1)));
                        Toast.makeText(NewYearActivity.this,
                                ok ? ("Сохранено: Pictures/Сад/ШагоСад-Ёлка-" + (NewYear.seasonYear() + 1) + ".png") : "Не удалось сохранить",
                                Toast.LENGTH_LONG).show();
                    }
                })
                .setNegativeButton("Закрыть", null)
                .show();
    }
    private void playBell() {
        if (sounds != null && bellSound > 0) {
            sounds.play(bellSound, 0.85f, 0.85f, 1, 0, 1f);
        }
    }

    @Override
    protected void onDestroy() {
        if (sounds != null) {
            sounds.release();
            sounds = null;
        }
        super.onDestroy();
    }

    /** Временная отладка: пишем в файл, потому что logcat на телефоне скрыт. */
    private void dbg(String s) {
        try {
            java.io.File f = new java.io.File(getExternalFilesDir(null), "dbg.txt");
            java.io.FileWriter w = new java.io.FileWriter(f, true);
            w.write(new java.text.SimpleDateFormat("HH:mm:ss.SSS", java.util.Locale.US)
                    .format(new java.util.Date()) + " " + s + "\n");
            w.close();
        } catch (Exception ignored) { }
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
