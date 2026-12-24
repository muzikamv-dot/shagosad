package com.dsh.stepcounter;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.DialogInterface;
import android.content.Intent;
import android.graphics.Bitmap;
import android.graphics.Color;
import android.graphics.drawable.GradientDrawable;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.view.WindowInsets;
import android.widget.Button;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.Toast;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * Коллекция по сезонам: у каждого сезона своя полка собранных цветов.
 * Сбор не заканчивается, поэтому «из 365» здесь больше нет.
 * Отсюда же открывается открытка собранного цветка и список сохранённых открыток.
 */
public class CollectionActivity extends Activity {

    private GameState game;
    private CollectionView grid;
    private TextView countView;
    private final Handler ui = new Handler(Looper.getMainLooper());

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        Theme.load(this);
        setTheme(Theme.styleRes());
        super.onCreate(savedInstanceState);
        Theme.bars(this);
        getWindow().setStatusBarColor(Color.TRANSPARENT);
        game = GameState.load(this);
        setContentView(build());
    }

    private int dp(int v) {
        return Math.round(TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_DIP, v,
                getResources().getDisplayMetrics()));
    }

    private View build() {
        final int pad = dp(Ui.SCREEN_PAD);

        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setBackgroundColor(Theme.BG_TOP);
        root.setOnApplyWindowInsetsListener(new View.OnApplyWindowInsetsListener() {
            @Override public WindowInsets onApplyWindowInsets(View v, WindowInsets in) {
                v.setPadding(0, in.getSystemWindowInsetTop(), 0,
                        in.getSystemWindowInsetBottom() + dp(Ui.S2));
                return in;
            }
        });

        // D-37: при системном шрифте 200% заголовок «Коллекция» идёт отдельной
        // строкой на всю ширину, а кнопки — под ним в ряд. Иначе кнопки занимают
        // почти всю ширину и заголовок сжимается в колонку в две буквы.
        final boolean bigFont = getResources().getConfiguration().fontScale >= 1.5f;

        // шапка
        LinearLayout head = new LinearLayout(this);
        head.setOrientation(bigFont ? LinearLayout.VERTICAL : LinearLayout.HORIZONTAL);
        head.setGravity(bigFont ? Gravity.START : Gravity.CENTER_VERTICAL);
        head.setPadding(pad, dp(Ui.S2), pad, dp(Ui.S2));

        TextView title = new TextView(this);
        title.setText("Коллекция");
        title.setTextColor(Theme.ACCENT_SOFT);
        title.setTextSize(Ui.T_TITLE);
        Ui.capTitle(title);
        title.setTypeface(Ui.medium());
        if (bigFont) {
            head.addView(title, new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        } else {
            head.addView(title, new LinearLayout.LayoutParams(0,
                    ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        }

        // при крупном шрифте кнопки — отдельной строкой под заголовком
        LinearLayout actions = null;
        if (bigFont) {
            actions = new LinearLayout(this);
            actions.setOrientation(LinearLayout.HORIZONTAL);
            actions.setGravity(Gravity.CENTER_VERTICAL);
            LinearLayout.LayoutParams alp = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            alp.topMargin = dp(Ui.S1);
            head.addView(actions, alp);
        }

        // D-19/D-35: вместо текстового глифа-стрелки — текстовая кнопка с ролью кнопки
        Button cards = headerButton("Открытки", "Сохранённые открытки", Theme.ACCENT_SOFT);
        cards.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) {
                startActivity(new android.content.Intent(CollectionActivity.this, GalleryActivity.class));
            }
        });
        LinearLayout.LayoutParams clp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        if (!bigFont) clp.leftMargin = dp(Ui.GAP);
        if (actions != null) actions.addView(cards, clp); else head.addView(cards, clp);

        Button close = headerButton("Закрыть", "Закрыть коллекцию", Theme.MUTED);
        close.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { finish(); }
        });
        LinearLayout.LayoutParams xlp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        xlp.leftMargin = dp(Ui.GAP);
        if (actions != null) actions.addView(close, xlp); else head.addView(close, xlp);
        root.addView(head);

        countView = new TextView(this);
        countView.setTextColor(Theme.MUTED);
        countView.setTextSize(Ui.T_CAPTION);
        countView.setPadding(pad, 0, pad, dp(Ui.S2));
        root.addView(countView);

        // фильтров больше нет: коллекция разложена по сезонам
        root.addView(Ui.divider(this));

        // вся страница под шапкой листается одним движением, а не только сетка цветов
        android.widget.ScrollView page = new android.widget.ScrollView(this);
        page.setFillViewport(true);
        page.setClipToPadding(false);
        LinearLayout content = new LinearLayout(this);
        content.setOrientation(LinearLayout.VERTICAL);
        page.addView(content);
        root.addView(page, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f));

        // Уникальные цветы из событий: пока пустые места, они заполнятся,
        // когда в игре появятся праздничные семечки.
        LinearLayout events = new LinearLayout(this);
        events.setOrientation(LinearLayout.VERTICAL);
        events.setPadding(pad, dp(Ui.S3), pad, 0);

        TextView evTitle = new TextView(this);
        evTitle.setText("Из событий");
        evTitle.setTextColor(Theme.MUTED);
        evTitle.setTextSize(Ui.T_CAPTION);
        evTitle.setTypeface(Ui.medium());
        events.addView(evTitle);

        LinearLayout slots = new LinearLayout(this);
        slots.setOrientation(LinearLayout.HORIZONTAL);
        LinearLayout.LayoutParams slp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        slp.topMargin = dp(Ui.S2);
        // Открытки встают в ближайшее к левому краю окно, в порядке самих событий,
        // а не в свой заранее закреплённый номер: пустых окон слева не остаётся.
        // Сначала праздник лета, потом Новый год.
        ArrayList<View> evGot = new ArrayList<View>();

        if (game.eventCard) {
            ImageView got = new ImageView(this);
            int rid = getResources().getIdentifier("event_stage_20", "drawable", getPackageName());
            if (rid != 0) got.setImageResource(rid);
            got.setScaleType(ImageView.ScaleType.FIT_CENTER);
            GradientDrawable gold = new GradientDrawable();
            gold.setColor(Theme.SURFACE_HI);
            gold.setCornerRadius(dp(Ui.R_MEDIUM));
            gold.setStroke(dp(1), Theme.GOLD);
            got.setBackground(gold);
            got.setPadding(dp(Ui.S2), dp(Ui.S2), dp(Ui.S2), dp(Ui.S2));
            got.setFocusable(true);
            got.setContentDescription("Открытка: цветок праздничного события");
            got.setOnClickListener(new View.OnClickListener() {
                @Override public void onClick(View v) { openEventCard(); }
            });
            evGot.add(got);
        }

        if (game.nyCard) {
            ImageView nySlot = new ImageView(this);
            nySlot.setImageBitmap(Postcard.renderTreeThumb(this, game.nyPlaced));
            GradientDrawable nyBg = new GradientDrawable();
            // D-08: слот новогодней открытки — из темы, а не тёмно-синий поверх светлой
            nyBg.setColor(Theme.SURFACE_HI);
            nyBg.setCornerRadius(dp(Ui.R_MEDIUM));
            nyBg.setStroke(dp(1), Theme.GOLD);
            nySlot.setBackground(nyBg);
            nySlot.setPadding(dp(Ui.S2), dp(Ui.S2), dp(Ui.S2), dp(Ui.S2));
            nySlot.setFocusable(true);
            nySlot.setContentDescription("Новогодняя открытка");
            nySlot.setOnClickListener(new View.OnClickListener() {
                @Override public void onClick(View v) { openNewYearCard(); }
            });
            evGot.add(nySlot);
        }

        if (game.tankCard) {
            ImageView tankSlot = new ImageView(this);
            int tankRid = getResources().getIdentifier("tank_postcard", "drawable", getPackageName());
            if (tankRid != 0) tankSlot.setImageResource(tankRid);
            tankSlot.setScaleType(ImageView.ScaleType.CENTER_CROP);
            GradientDrawable tankBg = new GradientDrawable();
            tankBg.setColor(Theme.SURFACE_HI);
            tankBg.setCornerRadius(dp(Ui.R_MEDIUM));
            tankBg.setStroke(dp(1), Theme.GOLD);
            tankSlot.setBackground(tankBg);
            tankSlot.setPadding(dp(Ui.S2), dp(Ui.S2), dp(Ui.S2), dp(Ui.S2));
            tankSlot.setFocusable(true);
            tankSlot.setContentDescription("Открытка к 23 февраля");
            tankSlot.setOnClickListener(new View.OnClickListener() {
                @Override public void onClick(View v) { TankEvent.showPostcardDialog(CollectionActivity.this); }
            });
            evGot.add(tankSlot);
        }

        // Пять колонок — та же сетка, что у «Необычных» ниже: карточки
        // в соседних секциях одинаковой ширины и не «прыгают» при прокрутке.
        int evCount = Math.max(5, evGot.size());
        for (int i = 0; i < evCount; i++) {
            LinearLayout.LayoutParams ilp = new LinearLayout.LayoutParams(0, dp(104), 1f);
            if (i > 0) ilp.leftMargin = dp(Ui.GAP);

            if (i < evGot.size()) {
                slots.addView(evGot.get(i), ilp);
                continue;
            }

            // D-19: пустое место — спокойная рамка без декоративного глифа
            View slot = new View(this);
            GradientDrawable empty = new GradientDrawable();
            empty.setColor(Theme.SURFACE);
            empty.setCornerRadius(dp(Ui.R_MEDIUM));
            empty.setStroke(dp(1), Theme.CARD_STROKE);
            slot.setBackground(empty);
            slots.addView(slot, ilp);
        }
        events.addView(slots, slp);

        TextView evHint = new TextView(this);
        evHint.setText("Здесь появятся цветы из праздничных событий.");
        evHint.setTextColor(Theme.MUTED);
        evHint.setTextSize(Ui.T_CAPTION);
        LinearLayout.LayoutParams ehp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        ehp.topMargin = dp(Ui.S2);
        events.addView(evHint, ehp);
        content.addView(events);

        // Необычные цветы: те, что выросли из семечек магазина (волшебная ромашка)
        LinearLayout unusual = new LinearLayout(this);
        unusual.setOrientation(LinearLayout.VERTICAL);
        unusual.setPadding(pad, dp(Ui.S3), pad, 0);

        TextView unTitle = new TextView(this);
        unTitle.setText("Необычные");
        unTitle.setTextColor(Theme.MUTED);
        unTitle.setTextSize(Ui.T_CAPTION);
        unTitle.setTypeface(Ui.medium());
        unusual.addView(unTitle);

        LinearLayout unSlots = new LinearLayout(this);
        unSlots.setOrientation(LinearLayout.HORIZONTAL);
        LinearLayout.LayoutParams uslp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        uslp.topMargin = dp(Ui.S2);

        // Необычные цветы: по рамке на каждый редкий вид из магазина.
        // Пока ничего не собрано — одна строка вместо пустых рамок.
        int filled = 0;
        for (int species : Rare.ALL) {
            final int sp = species;
            if (findCard(species) == null) continue;
            ImageView view = new ImageView(this);
            android.graphics.Bitmap art = Rare.artCropped(this, sp, Rare.frames(sp));
            if (art != null) view.setImageBitmap(art);
            view.setScaleType(ImageView.ScaleType.FIT_CENTER);
            GradientDrawable gold = new GradientDrawable();
            gold.setColor(Theme.SURFACE_HI);
            gold.setCornerRadius(dp(Ui.R_MEDIUM));
            gold.setStroke(dp(1), Theme.GOLD);
            view.setBackground(gold);
            view.setPadding(dp(Ui.S2), dp(Ui.S2), dp(Ui.S2), dp(Ui.S2));
            view.setFocusable(true);
            view.setContentDescription("Открытка: " + Rare.name(sp));
            view.setOnClickListener(new View.OnClickListener() {
                @Override public void onClick(View v) { openCard(sp); }
            });
            LinearLayout.LayoutParams gp = new LinearLayout.LayoutParams(0, dp(104), 1f);
            if (filled > 0) gp.leftMargin = dp(Ui.GAP);
            unSlots.addView(view, gp);
            filled++;
        }

        if (filled > 0) {
            for (int i = filled; i < Math.max(4, Rare.ALL.length); i++) {
                // D-19: пустое место — спокойная рамка без декоративного глифа
                View slot = new View(this);
                GradientDrawable empty = new GradientDrawable();
                empty.setColor(Theme.SURFACE);
                empty.setCornerRadius(dp(Ui.R_MEDIUM));
                empty.setStroke(dp(1), Theme.CARD_STROKE);
                slot.setBackground(empty);
                LinearLayout.LayoutParams ilp = new LinearLayout.LayoutParams(0, dp(104), 1f);
                ilp.leftMargin = dp(Ui.GAP);
                unSlots.addView(slot, ilp);
            }
            unusual.addView(unSlots, uslp);

            TextView unHint = new TextView(this);
            unHint.setText("Редкие цветы — из семечек магазина и из праздничных подарков; "
                    + "в саду их не встретить случайно.");
            unHint.setTextColor(Theme.MUTED);
            unHint.setTextSize(Ui.T_CAPTION);
            LinearLayout.LayoutParams uhp = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            uhp.topMargin = dp(Ui.S2);
            unusual.addView(unHint, uhp);
        } else {
            // D-32/D-33: вместо пустой полки — объяснение и следующий шаг
            LinearLayout empty = Ui.emptyState(this, "Редких цветов пока нет",
                    "Редкие цветы вырастают из семечек магазина, а праздничные — из событий "
                            + "и подарков. Купи семечко в магазине или загляни в события.");
            unusual.addView(empty, new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        }
        content.addView(unusual);

        // Медали: превью полученных, чтобы коллекция показывала не только цветы
        content.addView(medalsBlock());

        grid = new CollectionView(this);
        grid.setMinimumHeight(dp(240));
        grid.setExpand(true);      // высота по содержимому: листает страница
        grid.setListener(new CollectionView.Listener() {
            @Override public void onSpeciesTap(int species, boolean collected) {
                if (collected) openCard(species);
                else Toast.makeText(CollectionActivity.this,
                        "Этот цветок ещё не собран. Вырасти его в саду — и он появится здесь.",
                        Toast.LENGTH_LONG).show();
            }
        });
        content.addView(grid, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        refresh();
        return root;
    }

    /** Превью полученных медалей: лента монет, по нажатию — экран награды. */
    /** Медали в коллекции: три ленты по металлам — бронза, серебро, золото. */
    private View medalsBlock() {
        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        box.addView(medalStrip("bronze", "Бронза"));
        box.addView(medalStrip("silver", "Серебро"));
        box.addView(medalStrip("gold", "Золото"));

        TextView hint = new TextView(this);
        hint.setText("Нажми на медаль, чтобы вспомнить, за что она.");
        hint.setTextColor(Theme.MUTED);
        hint.setTextSize(Ui.T_CAPTION);
        hint.setPadding(dp(Ui.SCREEN_PAD), dp(Ui.S2), dp(Ui.SCREEN_PAD), 0);
        box.addView(hint);
        return box;
    }

    /** Одна лента медалей одного металла. */
    private View medalStrip(String metal, String label) {
        final int pad = dp(Ui.SCREEN_PAD);
        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setPadding(pad, dp(Ui.S2), pad, 0);

        final java.util.ArrayList<Achievements.Ach> got = new java.util.ArrayList<>();
        int total = 0;
        for (Achievements.Ach a : Achievements.ALL) {
            if (!metal.equals(a.metal)) continue;
            total++;
            if (game.unlocked.contains(a.id)) got.add(a);
        }

        LinearLayout head = new LinearLayout(this);
        head.setOrientation(LinearLayout.HORIZONTAL);
        head.setGravity(Gravity.CENTER_VERTICAL);

        TextView title = new TextView(this);
        title.setText(label);
        title.setTextColor(Theme.MUTED);
        title.setTextSize(Ui.T_CAPTION);
        title.setTypeface(Ui.medium());
        head.addView(title, new LinearLayout.LayoutParams(0,
                ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

        TextView count = new TextView(this);
        count.setText(got.size() + " из " + total);
        count.setTextColor(Theme.MUTED);
        count.setTextSize(Ui.T_CAPTION);
        head.addView(count);
        box.addView(head);

        if (got.isEmpty()) {
            TextView empty = new TextView(this);
            empty.setText("Пока ни одной такой медали");
            empty.setTextColor(Theme.MUTED);
            empty.setTextSize(Ui.T_CAPTION);
            empty.setPadding(0, dp(Ui.S2), 0, 0);
            box.addView(empty);
            return box;
        }

        android.widget.HorizontalScrollView scroll = new android.widget.HorizontalScrollView(this);
        scroll.setHorizontalScrollBarEnabled(false);
        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        for (int i = 0; i < got.size(); i++) {
            final Achievements.Ach a = got.get(i);
            ImageView coin = new ImageView(this);
            int rid = getResources().getIdentifier(a.medal(), "drawable", getPackageName());
            if (rid == 0) {
                rid = getResources().getIdentifier("medal_" + a.id, "drawable", getPackageName());
            }
            if (rid != 0) coin.setImageResource(rid);
            coin.setScaleType(ImageView.ScaleType.FIT_CENTER);
            coin.setFocusable(true);
            coin.setContentDescription("Медаль «" + a.title + "», получено");
            coin.setOnClickListener(new View.OnClickListener() {
                @Override public void onClick(View v) { showAchievement(a); }
            });
            LinearLayout.LayoutParams ilp = new LinearLayout.LayoutParams(dp(Ui.TOUCH), dp(Ui.TOUCH));
            if (i > 0) ilp.leftMargin = dp(Ui.GAP);
            row.addView(coin, ilp);
        }
        android.widget.HorizontalScrollView holder = scroll;
        // Лента медалей тянется вбок, но страница должна листаться вниз.
        // Раньше здесь на любой жест запрещалось перехватывать его странице — и
        // вертикальная прокрутка ломалась, если палец начинал движение на медалях.
        // Теперь запрещаем только когда движение явно горизонтальное.
        final float[] down = new float[2];
        holder.setOnTouchListener(new View.OnTouchListener() {
            @Override public boolean onTouch(View v, android.view.MotionEvent e) {
                android.view.ViewParent par = v.getParent();
                switch (e.getActionMasked()) {
                    case android.view.MotionEvent.ACTION_DOWN:
                        down[0] = e.getX();
                        down[1] = e.getY();
                        if (par != null) par.requestDisallowInterceptTouchEvent(false);
                        break;
                    case android.view.MotionEvent.ACTION_MOVE:
                        float dx = Math.abs(e.getX() - down[0]);
                        float dy = Math.abs(e.getY() - down[1]);
                        boolean sideways = dx > dy * 1.2f && dx > dp(Ui.S2);
                        if (par != null) par.requestDisallowInterceptTouchEvent(sideways);
                        break;
                    default:
                        if (par != null) par.requestDisallowInterceptTouchEvent(false);
                        break;
                }
                return false;
            }
        });
        holder.addView(row, new ViewGroup.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        LinearLayout.LayoutParams slp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        slp.topMargin = dp(Ui.S2);
        box.addView(holder, slp);
        return box;
    }

    /** Показать экран награды для уже полученной медали. */
    private void showAchievement(Achievements.Ach a) {
        java.util.ArrayList<Achievements.Ach> one = new java.util.ArrayList<>();
        one.add(a);
        AchievementActivity.showQueue(this, one);
    }

    /** Пересобрать полки сезонов и подпись «собрано». */
    private void refresh() {
        grid.setCards(game.cards);
        int total = 0, now = 0;
        String nowKey = Season.now();
        for (GameState.Card c : game.cards) {
            if (c == null || c.species == -1) continue;   // праздничные считаются отдельно
            total++;
            if (c.species >= 0 && Season.key(c.date).equals(nowKey)) now++;
        }
        String season = Season.label(nowKey).toLowerCase(Locale.US);
        countView.setText("собрано " + total + " · в этом сезоне " + now
                + " · сейчас " + season);
    }

    /** Праздничная открытка: рисуем ту же, что в коллекции, но по своему шаблону. */
    private void openEventCard() {
        final GameState.Card card = GameState.holidayCard();
        new Thread(new Runnable() {
            @Override public void run() {
                final Bitmap bmp = Postcard.render(CollectionActivity.this, card);
                ui.post(new Runnable() {
                    @Override public void run() { showCard(card, bmp); }
                });
            }
        }).start();
    }

    /** Показать открытку собранного вида. Поиск — по номеру вида. */
    private void openCard(int species) {
        final GameState.Card card = findCard(species);
        if (card == null) {
            Toast.makeText(this,
                    "Не удалось найти открытку. Открой цветок ещё раз из коллекции.",
                    Toast.LENGTH_LONG).show();
            return;
        }
        new Thread(new Runnable() {
            @Override public void run() {
                final Bitmap bmp = Postcard.render(CollectionActivity.this, card);
                ui.post(new Runnable() {
                    @Override public void run() { showCard(card, bmp); }
                });
            }
        }).start();
    }


    private GameState.Card findCard(int species) {
        List<GameState.Card> all = game.cards;
        for (int i = all.size() - 1; i >= 0; i--) {
            if (all.get(i).species == species) return all.get(i);
        }
        return null;
    }

    /** Новогодняя открытка: рендерим заново из текущего состояния ёлки. */
    private void openNewYearCard() {
        final Bitmap bmp = Postcard.renderTree(this, game.nyPlaced, NewYear.openedCount(game));
        if (bmp == null) {
            Toast.makeText(this,
                    "Не удалось нарисовать открытку. Попробуй открыть её ещё раз.",
                    Toast.LENGTH_LONG).show();
            return;
        }
        final int treeYear = NewYear.seasonYear() + 1;

        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setPadding(dp(Ui.S3), dp(Ui.S3), dp(Ui.S3), 0);

        ImageView iv = new ImageView(this);
        iv.setImageBitmap(bmp);
        iv.setScaleType(ImageView.ScaleType.FIT_CENTER);
        iv.setContentDescription("Новогодняя открытка, ёлка-" + treeYear);
        int h = (int) (getResources().getDisplayMetrics().heightPixels * 0.55f);
        box.addView(iv, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, h));

        TextView caption = new TextView(this);
        caption.setText("Ёлка-" + treeYear + " · новогоднее событие");
        caption.setTextColor(Theme.TEXT);
        caption.setTextSize(Ui.T_CAPTION);
        caption.setGravity(Gravity.CENTER);
        caption.setPadding(0, dp(Ui.S2), 0, 0);
        box.addView(caption);

        Ui.dialog(this)
                .setTitle("Ёлка-" + treeYear)
                .setView(box)
                .setPositiveButton("В галерею", new DialogInterface.OnClickListener() {
                    @Override public void onClick(DialogInterface d, int w) {
                        Postcard.saveToGalleryWithToast(CollectionActivity.this, bmp,
                                "ШагоСад-Ёлка-" + treeYear);
                    }
                })
                .setNegativeButton("Закрыть", null)
                .show();
    }
    private void showCard(final GameState.Card card, Bitmap bmp) {
        if (isFinishing()) return;
        if (bmp == null) {
            Toast.makeText(this,
                    "Не удалось нарисовать открытку. Попробуй открыть её ещё раз.",
                    Toast.LENGTH_LONG).show();
            return;
        }

        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setPadding(dp(Ui.S3), dp(Ui.S3), dp(Ui.S3), 0);

        ImageView iv = new ImageView(this);
        iv.setImageBitmap(bmp);
        iv.setScaleType(ImageView.ScaleType.FIT_CENTER);
        iv.setContentDescription("Открытка «" + card.name + "»");
        int h = (int) (getResources().getDisplayMetrics().heightPixels * 0.55f);
        box.addView(iv, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, h));

        TextView caption = new TextView(this);
        caption.setText(card.name);
        caption.setTextColor(Theme.TEXT);
        caption.setTextSize(Ui.T_CAPTION);
        caption.setGravity(Gravity.CENTER);
        caption.setPadding(0, dp(Ui.S2), 0, 0);
        box.addView(caption);

        Ui.dialog(this)
                .setTitle("Открытка")
                .setView(box)
                .setPositiveButton("В галерею", new DialogInterface.OnClickListener() {
                    @Override public void onClick(DialogInterface d, int w) {
                        Bitmap full = Postcard.render(CollectionActivity.this, card);
                        Postcard.saveToGalleryWithToast(CollectionActivity.this, full, card.name);
                    }
                })
                .setNegativeButton("Закрыть", null)
                .show();
    }

    /** Текстовая кнопка шапки: цель касания 48 dp, роль кнопки и имя для TalkBack. */
    private Button headerButton(String label, String description, int color) {
        Button b = new Button(this);
        b.setText(label);
        b.setAllCaps(false);
        b.setTextSize(Ui.T_CAPTION);
        b.setTypeface(Ui.medium());
        b.setTextColor(color);
        b.setMinHeight(dp(Ui.TOUCH));
        b.setMinimumHeight(dp(Ui.TOUCH));
        b.setMinWidth(dp(Ui.TOUCH));
        b.setMinimumWidth(dp(Ui.TOUCH));
        // при крупном шрифте подписи шире: поля поменьше, чтобы две кнопки
        // помещались в ряд даже на 320 dp, цель касания остаётся 48 dp
        int hpad = getResources().getConfiguration().fontScale >= 1.5f ? Ui.S1 : Ui.S2;
        b.setPadding(dp(hpad), 0, dp(hpad), 0);
        b.setStateListAnimator(null);
        TypedValue tv = new TypedValue();
        if (getTheme().resolveAttribute(android.R.attr.selectableItemBackgroundBorderless, tv, true)) {
            b.setBackgroundResource(tv.resourceId);
        } else {
            b.setBackground(null);
        }
        b.setContentDescription(description);
        return b;
    }

    @Override protected void onActivityResult(int req, int res, Intent data) {
        super.onActivityResult(req, res, data);
        Postcard.onSaveResult(this, req, res, data);
    }
}
