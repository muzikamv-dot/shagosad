package com.dsh.stepcounter;

import android.app.Activity;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.drawable.GradientDrawable;
import android.os.Bundle;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.view.WindowInsets;
import android.widget.Button;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;

/** Магазин: украшения (рамки), инструменты и семена. */
public class ShopActivity extends Activity {

    private static final String[] TAB_NAMES = {"Украшения", "Инструменты", "Семена"};

    private GameState game;
    private LinearLayout list;
    private TextView pointsView;
    private final Button[] tabs = new Button[TAB_NAMES.length];
    private int tab = 0;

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

    /** D-37: при системном шрифте 200% строки и вкладки перестраиваются в столбец. */
    private boolean isBigFont() {
        return getResources().getConfiguration().fontScale >= 1.5f;
    }

    private View build() {
        final int pad = dp(Ui.SCREEN_PAD);

        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setBackgroundColor(Theme.BG_TOP);
        root.setOnApplyWindowInsetsListener(new View.OnApplyWindowInsetsListener() {
            @Override public WindowInsets onApplyWindowInsets(View v, WindowInsets in) {
                v.setPadding(pad, in.getSystemWindowInsetTop() + dp(Ui.S2),
                        pad, in.getSystemWindowInsetBottom() + dp(Ui.S2));
                return in;
            }
        });

        LinearLayout head = new LinearLayout(this);
        head.setOrientation(LinearLayout.HORIZONTAL);
        head.setGravity(Gravity.CENTER_VERTICAL);
        head.setPadding(0, 0, 0, dp(Ui.S2));

        TextView title = new TextView(this);
        title.setText("Магазин");
        title.setTextColor(Theme.ACCENT_SOFT);
        title.setTextSize(Ui.T_TITLE);
        Ui.capTitle(title);
        title.setTypeface(Ui.medium());
        head.addView(title, new LinearLayout.LayoutParams(0,
                ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        head.addView(headerClose("Закрыть магазин"),
                new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT,
                        ViewGroup.LayoutParams.WRAP_CONTENT));
        root.addView(head);
        root.addView(Ui.divider(this));

        pointsView = new TextView(this);
        pointsView.setTextColor(Theme.TEXT);
        pointsView.setTextSize(Ui.T_BODY);
        pointsView.setTypeface(Ui.medium());
        pointsView.setPadding(0, dp(Ui.S2), 0, dp(Ui.S3));
        root.addView(pointsView);

        // вкладки магазина: три равных сегмента на всю ширину,
        // текст по центру, промежутки только между ними.
        // D-37: при крупном системном шрифте — столбец на всю ширину,
        // чтобы «Украшения» и «Инструменты» не рвались посреди слова.
        final boolean bigFont = isBigFont();
        LinearLayout tabRow = new LinearLayout(this);
        tabRow.setOrientation(bigFont ? LinearLayout.VERTICAL : LinearLayout.HORIZONTAL);
        tabRow.setPadding(0, 0, 0, dp(Ui.S3));
        for (int i = 0; i < TAB_NAMES.length; i++) {
            final int mode = i;
            Button chip = new Button(this);
            chip.setText(TAB_NAMES[i]);
            chip.setAllCaps(false);
            chip.setTextSize(Ui.T_CAPTION);
            chip.setTypeface(Ui.medium());
            chip.setGravity(Gravity.CENTER);
            chip.setMinHeight(dp(Ui.TOUCH));
            chip.setMinimumHeight(dp(Ui.TOUCH));
            chip.setMinWidth(dp(Ui.TOUCH));
            chip.setMinimumWidth(dp(Ui.TOUCH));
            chip.setPadding(0, dp(Ui.S1), 0, dp(Ui.S1));
            chip.setStateListAnimator(null);
            chip.setClickable(true);
            chip.setFocusable(true);
            chip.setContentDescription("Вкладка " + TAB_NAMES[i]);
            chip.setOnClickListener(new View.OnClickListener() {
                @Override public void onClick(View v) { selectTab(mode); }
            });
            LinearLayout.LayoutParams lp;
            if (bigFont) {
                lp = new LinearLayout.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
                if (i > 0) lp.topMargin = dp(Ui.GAP);
            } else {
                lp = new LinearLayout.LayoutParams(
                        0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
                if (i > 0) lp.leftMargin = dp(Ui.GAP);
            }
            tabRow.addView(chip, lp);
            tabs[i] = chip;
        }
        root.addView(tabRow);
        root.addView(Ui.divider(this));

        ScrollView scroll = new ScrollView(this);
        list = new LinearLayout(this);
        list.setOrientation(LinearLayout.VERTICAL);
        scroll.addView(list, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        root.addView(scroll, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f));
        // можно открыть сразу на нужной вкладке: shop.putExtra("tab", 1)
        int start = getIntent() == null ? 0 : getIntent().getIntExtra("tab", 0);
        selectTab(Math.max(0, Math.min(TAB_NAMES.length - 1, start)));
        return root;
    }

    private void selectTab(int mode) {
        tab = mode;
        for (int i = 0; i < tabs.length; i++) {
            if (tabs[i] == null) continue;
            boolean on = i == mode;
            GradientDrawable bg = new GradientDrawable();
            bg.setCornerRadius(dp(Ui.R_LARGE));
            bg.setColor(on ? Theme.ACCENT : Theme.SURFACE_HI);
            if (!on) bg.setStroke(dp(1), Theme.STROKE);
            tabs[i].setBackground(bg);
            tabs[i].setTextColor(on ? Theme.ON_ACCENT : Theme.MUTED);
            // D-35/D-36: выбранная вкладка — не только цветом, но и подчёркиванием,
            // состоянием selected для TalkBack и начертанием.
            tabs[i].setSelected(on);
            tabs[i].setTypeface(on ? Ui.medium() : Ui.sans());
            if (on) {
                tabs[i].setPaintFlags(tabs[i].getPaintFlags() | Paint.UNDERLINE_TEXT_FLAG);
            } else {
                tabs[i].setPaintFlags(tabs[i].getPaintFlags() & ~Paint.UNDERLINE_TEXT_FLAG);
            }
        }
        fill();
    }

    private void fill() {
        list.removeAllViews();
        pointsView.setText("Очки: " + Shop.money(game.points) + " · " + game.level() + " уровень");

        if (tab == 1) { fillTools(); return; }
        if (tab == 2) { fillSeeds(); return; }

        // личной рамки разработчика в магазине нет: её надевают только в меню
        // разработчика (настройки → пять тапов по строке версии)
        for (int id = 0; id < Shop.FRAME_NAMES.length; id++) {
            if (id == Shop.DEV_FRAME) continue;
            // подарочная рамка не продаётся: пока её нет — не показываем,
            // а когда подарок забрали, она появляется в списке и её можно надеть
            if (!Shop.forSale(id) && !Shop.owned(game, id)) continue;
            list.addView(row(id));
        }
    }

    private View row(final int id) {
        final boolean bigFont = isBigFont();
        boolean owned = Shop.owned(game, id);
        boolean active = game.avatarFrame == id;

        LinearLayout row = new LinearLayout(this);
        // D-37: при крупном шрифте строка товара — вертикальная: сверху
        // аватар и название с весом, снизу кнопка на всю ширину.
        // Иначе фиксированные 88 dp у кнопки рвут слова «наде/ть», «купит/ь».
        row.setOrientation(bigFont ? LinearLayout.VERTICAL : LinearLayout.HORIZONTAL);
        row.setGravity(bigFont ? Gravity.START : Gravity.CENTER_VERTICAL);
        GradientDrawable bg = new GradientDrawable();
        // цвета из темы: здесь были вкомпилированы тёмно-зелёные, и в «Нежной»
        // строки магазина оставались тёмными блоками
        bg.setColor(active ? Theme.SURFACE_HI : Theme.SURFACE);
        bg.setCornerRadius(dp(Ui.R_LARGE));
        bg.setStroke(dp(1), active ? Theme.ACCENT : Theme.CARD_STROKE);
        row.setBackground(bg);
        row.setPadding(dp(Ui.S3), dp(Ui.S2), dp(Ui.S3), dp(Ui.S2));

        // верхняя строка карточки при крупном шрифте: аватар + подписи
        LinearLayout top = null;
        if (bigFont) {
            top = new LinearLayout(this);
            top.setOrientation(LinearLayout.HORIZONTAL);
            top.setGravity(Gravity.CENTER_VERTICAL);
        }
        LinearLayout head = top != null ? top : row;

        AvatarView av = new AvatarView(this);
        av.setArtIndex(game.avatarImage);
        av.setStyle(game.avatarStyle, game.avatarPalette);
        av.setNick(game.nick);
        av.setFrame(id);
        // 72 dp и зазор 8 dp: на 320 dp остаётся место для названия, цены и кнопки
        LinearLayout.LayoutParams ap = new LinearLayout.LayoutParams(dp(72), dp(72));
        ap.rightMargin = dp(Ui.S2);
        head.addView(av, ap);

        LinearLayout col = new LinearLayout(this);
        col.setOrientation(LinearLayout.VERTICAL);

        TextView name = new TextView(this);
        name.setText(Shop.FRAME_NAMES[id]);
        name.setTextColor(Theme.TEXT);
        name.setTextSize(Ui.T_BODY);
        name.setTypeface(Ui.medium());
        col.addView(name);

        final int needLevel = Shop.FRAME_LEVEL[id];
        boolean levelOk = game.level() >= needLevel;
        final int price = Shop.FRAME_PRICES[id];
        boolean canAfford = game.points >= price;
        int missing = Math.max(0, price - game.points);

        // Цена и причина недоступности — короткими строками, без «простыни» в три строки:
        // карточки перестают прыгать по высоте.
        String priceLine = owned ? (active ? "выбрана" : "куплена")
                : Shop.money(price) + " очков";
        TextView sub = new TextView(this);
        sub.setText(priceLine);
        sub.setTextColor(owned ? Theme.SUCCESS : Theme.MUTED);
        sub.setTextSize(Ui.T_CAPTION);
        col.addView(sub);
        if (!owned && (!levelOk || !canAfford)) {
            String note = !levelOk ? "Откроется с " + needLevel + " уровня"
                    : "Не хватает " + Shop.money(missing) + " очков";
            TextView hint = new TextView(this);
            hint.setText(note);
            hint.setTextColor(Theme.WARNING);
            hint.setTextSize(Ui.T_CAPTION);
            LinearLayout.LayoutParams hlp = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            hlp.topMargin = dp(Ui.S1);
            col.addView(hint, hlp);
        }

        head.addView(col, new LinearLayout.LayoutParams(0,
                ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        if (top != null) {
            row.addView(top, new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        }

        Button action = new Button(this);
        action.setAllCaps(false);
        action.setTextSize(Ui.T_BODY);
        action.setTypeface(Ui.medium());
        action.setStateListAnimator(null);
        action.setMinHeight(dp(Ui.TOUCH));
        action.setMinimumHeight(dp(Ui.TOUCH));
        action.setMinWidth(dp(Ui.TOUCH));
        action.setMinimumWidth(dp(Ui.TOUCH));
        action.setPadding(dp(Ui.S1), dp(Ui.S2), dp(Ui.S1), dp(Ui.S2));
        action.setEnabled(!active);
        action.setText(owned ? (active ? "выбрана" : "надеть")
                : (levelOk ? "купить" : "с " + needLevel + " уровня"));
        // D-24: покупка — главное действие (акцент); «надеть» и недоступное — тише.
        boolean buyAccent = !owned && levelOk && canAfford;
        action.setTextColor(owned
                ? (active ? Theme.MUTED : Theme.TEXT)
                : (buyAccent ? Theme.ON_ACCENT : Theme.MUTED));
        GradientDrawable bd = new GradientDrawable();
        bd.setCornerRadius(dp(Ui.R_LARGE));
        bd.setColor(buyAccent ? Theme.ACCENT : (owned && !active ? Theme.SURFACE_HI : Theme.SURFACE));
        if (!buyAccent) bd.setStroke(dp(1), active ? Theme.ACCENT : Theme.STROKE);
        action.setBackground(bd);
        // D-32: если очков не хватает, кнопка объясняет это текстом и подсказкой.
        if (owned) {
            action.setContentDescription(active
                    ? "Рамка «" + Shop.FRAME_NAMES[id] + "» уже выбрана"
                    : "Надеть рамку «" + Shop.FRAME_NAMES[id] + "»");
        } else if (!levelOk) {
            action.setContentDescription("Рамка «" + Shop.FRAME_NAMES[id]
                    + "» откроется с " + needLevel + " уровня");
        } else if (!canAfford) {
            action.setContentDescription("Купить рамку «" + Shop.FRAME_NAMES[id]
                    + "». Не хватает " + Shop.money(missing) + " очков");
        } else {
            action.setContentDescription("Купить рамку «" + Shop.FRAME_NAMES[id] + "»");
        }

        action.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) {
                if (Shop.owned(game, id)) {
                    game.selectFrame(id);
                    game.save(ShopActivity.this);
                    fill();
                } else if (!levelOk) {
                    Toast.makeText(ShopActivity.this,
                            "Рамка откроется с " + needLevel + " уровня", Toast.LENGTH_SHORT).show();
                } else {
                    if (game.buyFrame(id)) {
                        game.save(ShopActivity.this);
                        Toast.makeText(ShopActivity.this,
                                "Куплено: рамка «" + Shop.FRAME_NAMES[id] + "»",
                                Toast.LENGTH_SHORT).show();
                        fill();
                    } else {
                        Toast.makeText(ShopActivity.this,
                                "Не хватает " + Shop.money(price - game.points) + " очков",
                                Toast.LENGTH_SHORT).show();
                    }
                }
            }
        });

        LinearLayout.LayoutParams bp;
        if (bigFont) {
            // кнопка на всю карточку: слово целиком, без переноса на одну букву
            bp = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            bp.topMargin = dp(Ui.S2);
        } else {
            bp = new LinearLayout.LayoutParams(
                    dp(88), ViewGroup.LayoutParams.WRAP_CONTENT);
        }
        row.addView(action, bp);

        LinearLayout.LayoutParams rp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        rp.bottomMargin = dp(Ui.S2);
        row.setLayoutParams(rp);
        return row;
    }

    // ---------------- инструменты и семена ----------------

    private void fillTools() {
        // Общего описания сверху больше нет: у каждого предмета своё, открывается
        // по тапу на иконку (ItemInfo.show).
        list.addView(toolRow("Тяпка", GameState.HOE_PRICE, game.hoes, ToolIcon.HOE));
        list.addView(toolRow("Лопата", GameState.SHOVEL_PRICE, game.shovels, ToolIcon.SHOVEL));
        list.addView(toolRow("Садовник", GameState.GARDENER_PRICE, game.gardeners, ToolIcon.GARDENER));
    }

    /** Строка инструмента с покупкой. */
    private View toolRow(final String name, int price, int owned, final int kind) {
        final boolean bigFont = isBigFont();
        LinearLayout row = new LinearLayout(this);
        // D-37: при крупном шрифте — та же вертикальная раскладка, что у рамок:
        // иконка и подписи сверху, кнопка «купить» на всю ширину снизу.
        row.setOrientation(bigFont ? LinearLayout.VERTICAL : LinearLayout.HORIZONTAL);
        row.setGravity(bigFont ? Gravity.START : Gravity.CENTER_VERTICAL);
        row.setPadding(dp(Ui.S3), dp(Ui.S3), dp(Ui.S3), dp(Ui.S3));
        GradientDrawable bg = new GradientDrawable();
        bg.setCornerRadius(dp(Ui.R_LARGE));
        bg.setColor(Theme.SURFACE);
        bg.setStroke(dp(1), Theme.CARD_STROKE);
        row.setBackground(bg);

        LinearLayout top = null;
        if (bigFont) {
            top = new LinearLayout(this);
            top.setOrientation(LinearLayout.HORIZONTAL);
            top.setGravity(Gravity.CENTER_VERTICAL);
        }
        LinearLayout head = top != null ? top : row;

        ToolIcon.View icon = new ToolIcon.View(this, kind);
        LinearLayout.LayoutParams ip = new LinearLayout.LayoutParams(dp(Ui.TOUCH), dp(Ui.TOUCH));
        ip.rightMargin = dp(Ui.S3);
        // тап по иконке — описание именно этого предмета
        icon.setClickable(true);
        icon.setFocusable(true);
        icon.setContentDescription("Описание: " + name);
        icon.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) {
                ItemInfo.show(ShopActivity.this, kind);
            }
        });
        head.addView(icon, ip);

        LinearLayout col = new LinearLayout(this);
        col.setOrientation(LinearLayout.VERTICAL);

        TextView t = new TextView(this);
        t.setText(name);
        t.setTextColor(Theme.TEXT);
        t.setTextSize(Ui.T_BODY);
        t.setTypeface(Ui.medium());
        col.addView(t);

        boolean affordable = game.points >= price;
        int missing = Math.max(0, price - game.points);
        String priceText = Shop.money(price) + " очков"
                + (owned > 0 ? " · у тебя " + owned : "");
        if (!affordable) priceText += " · не хватает " + Shop.money(missing) + " очков";
        TextView d = new TextView(this);
        d.setText(priceText);
        d.setTextColor(affordable ? Theme.MUTED : Theme.WARNING);
        d.setTextSize(Ui.T_CAPTION);
        d.setLineSpacing(dp(Ui.S1), 1f);
        d.setPadding(0, dp(Ui.S1), 0, 0);
        col.addView(d);

        head.addView(col, new LinearLayout.LayoutParams(0,
                ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        if (top != null) {
            row.addView(top, new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        }

        Button action = new Button(this);
        action.setAllCaps(false);
        action.setTextSize(Ui.T_BODY);
        action.setTypeface(Ui.medium());
        action.setStateListAnimator(null);
        action.setMinHeight(dp(Ui.TOUCH));
        action.setMinimumHeight(dp(Ui.TOUCH));
        action.setMinWidth(dp(Ui.TOUCH));
        action.setMinimumWidth(dp(Ui.TOUCH));
        action.setPadding(dp(Ui.S1), dp(Ui.S2), dp(Ui.S1), dp(Ui.S2));
        action.setText("купить");
        action.setTextColor(affordable ? Theme.ON_ACCENT : Theme.MUTED);
        GradientDrawable bd = new GradientDrawable();
        bd.setCornerRadius(dp(Ui.R_LARGE));
        bd.setColor(affordable ? Theme.ACCENT : Theme.SURFACE_HI);
        if (!affordable) bd.setStroke(dp(1), Theme.STROKE);
        action.setBackground(bd);
        action.setContentDescription(affordable
                ? "Купить " + name
                : "Купить " + name + ". Не хватает " + Shop.money(missing) + " очков");
        action.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) {
                boolean ok;
                if (kind == ToolIcon.HOE) ok = game.buyHoe();
                else if (kind == ToolIcon.SHOVEL) ok = game.buyShovel();
                else ok = game.buyGardener();
                if (ok) {
                    game.save(ShopActivity.this);
                    Toast.makeText(ShopActivity.this, "Куплено: " + name,
                            Toast.LENGTH_SHORT).show();
                    fill();
                } else {
                    Toast.makeText(ShopActivity.this,
                            "Не хватает " + Shop.money(price - game.points) + " очков",
                            Toast.LENGTH_SHORT).show();
                }
            }
        });
        LinearLayout.LayoutParams bp;
        if (bigFont) {
            bp = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            bp.topMargin = dp(Ui.S2);
        } else {
            bp = new LinearLayout.LayoutParams(
                    dp(88), ViewGroup.LayoutParams.WRAP_CONTENT);
        }
        row.addView(action, bp);

        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.bottomMargin = dp(Ui.S2);
        row.setLayoutParams(lp);
        return row;
    }

    private void fillSeeds() {
        int before = list.getChildCount();

        // необычные цветы за очки: ромашка, розовая заря и следующие.
        // Купленное семечко в магазине больше не показываем — оно лежит в сумке.
        // Рождественская звезда не продаётся: её семечко дают под ёлкой 1 января.
        for (int speciesId : Rare.ALL) {
            if (!Rare.onSale(speciesId)) continue;
            if (game.rareSold(speciesId)) continue;
            list.addView(rareSeedCard(speciesId));
        }

        // праздничное семечко: только во время события и только один раз
        if (Event.active(this) && !game.eventSeed && !game.eventCard) {
            list.addView(eventSeedCard());
        }

        // D-32/D-33: вместо «Семян нет» — объяснение и следующий шаг
        if (list.getChildCount() == before) {
            LinearLayout empty = Ui.emptyState(this, "Семян сейчас нет",
                    "Редкие семечки появляются в магазине по сезонам, а праздничное — "
                            + "во время события. Посаженные растут в саду, а купленные лежат "
                            + "в «Сумке» — загляни туда.");
            Button toBag = Ui.secondary(this, "Открыть сумку");
            toBag.setOnClickListener(new View.OnClickListener() {
                @Override public void onClick(View v) {
                    startActivity(new android.content.Intent(ShopActivity.this, BagActivity.class));
                }
            });
            LinearLayout.LayoutParams blp = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            blp.topMargin = dp(Ui.S3);
            empty.addView(toBag, blp);
            list.addView(empty, new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        }
    }

    /** Редкий цветок: покупается за очки, семечко живёт в сумке до посадки. */
    private View rareSeedCard(final int species) {
        final int priceValue = Rare.price(species);
        final boolean bigFont = isBigFont();

        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setPadding(dp(Ui.S3), dp(Ui.S3), dp(Ui.S3), dp(Ui.S3));
        GradientDrawable bg = new GradientDrawable();
        bg.setCornerRadius(dp(Ui.R_LARGE));
        bg.setColor(Theme.SURFACE_HI);
        bg.setStroke(dp(1), Theme.GOLD);
        box.setBackground(bg);
        LinearLayout.LayoutParams cardLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        cardLp.bottomMargin = dp(Ui.S2);
        box.setLayoutParams(cardLp);

        // D-37: при крупном шрифте иконка сверху, название и цена — под ней
        // во всю ширину карточки: в узкой колонке справа слово «Волшебная» рвётся.
        LinearLayout head = new LinearLayout(this);
        head.setOrientation(bigFont ? LinearLayout.VERTICAL : LinearLayout.HORIZONTAL);
        head.setGravity(bigFont ? Gravity.START : Gravity.CENTER_VERTICAL);

        ImageView icon = new ImageView(this);
        // сначала отдельный квадратный значок семечка, иначе — первый кадр цветка
        int seedIconRes = Rare.seedIcon(this, species);
        android.graphics.Bitmap seedArt = seedIconRes == 0 ? Rare.art(this, species, 0) : null;
        if (seedIconRes != 0) icon.setImageResource(seedIconRes);
        else if (seedArt != null) icon.setImageBitmap(seedArt);
        icon.setScaleType(ImageView.ScaleType.FIT_CENTER);
        GradientDrawable ico = new GradientDrawable();
        ico.setColor(Theme.SURFACE);
        ico.setCornerRadius(dp(Ui.R_MEDIUM));
        ico.setStroke(dp(1), Theme.CARD_STROKE);
        icon.setBackground(ico);
        icon.setPadding(dp(Ui.S2), dp(Ui.S2), dp(Ui.S2), dp(Ui.S2));
        // тап по иконке — описание этого семечка
        icon.setClickable(true);
        icon.setFocusable(true);
        icon.setContentDescription("Описание семечка: " + Rare.name(species));
        icon.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) {
                ItemInfo.show(ShopActivity.this, Rare.name(species),
                        "Необычный цветок: полей его в саду 10 раз — и он даст открытку "
                                + "в коллекцию, которой нет у других.\n\n"
                                + "После покупки семечко будет лежать в сумке: посади его "
                                + "сами, когда грядка в саду освободится. Обычный цветок при этом "
                                + "никуда не пропадёт.\n\n"
                                + "Цена: " + Shop.money(priceValue) + " очков.");
            }
        });
        LinearLayout.LayoutParams ilp = new LinearLayout.LayoutParams(dp(76), dp(76));
        if (bigFont) {
            ilp.bottomMargin = dp(Ui.S2);
        } else {
            ilp.rightMargin = dp(Ui.S3);
        }
        head.addView(icon, ilp);

        LinearLayout texts = new LinearLayout(this);
        texts.setOrientation(LinearLayout.VERTICAL);

        TextView t = new TextView(this);
        t.setText(Rare.name(species));
        t.setTextColor(Theme.TEXT);
        t.setTextSize(Ui.T_BODY);
        t.setTypeface(Ui.medium());
        texts.addView(t);

        TextView price = new TextView(this);
        price.setText(Shop.money(priceValue) + " очков");
        price.setTextColor(Theme.TEXT);
        price.setTextSize(Ui.T_CAPTION);
        price.setPadding(0, dp(Ui.S1), 0, 0);
        texts.addView(price);

        if (bigFont) {
            head.addView(texts, new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        } else {
            head.addView(texts, new LinearLayout.LayoutParams(0,
                    ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        }
        box.addView(head);

        TextView note = new TextView(this);
        note.setText("10 поливов — и открытка в коллекцию");
        note.setTextColor(Theme.MUTED);
        note.setTextSize(Ui.T_CAPTION);
        note.setLineSpacing(dp(Ui.S1), 1f);
        note.setPadding(0, dp(Ui.S2), 0, dp(Ui.S3));
        box.addView(note);

        Button buy = new Button(this);
        buy.setAllCaps(false);
        buy.setTextSize(Ui.T_BODY);
        buy.setTypeface(Ui.medium());
        buy.setStateListAnimator(null);
        buy.setMinHeight(dp(Ui.TOUCH));
        buy.setMinimumHeight(dp(Ui.TOUCH));
        buy.setPadding(dp(Ui.S3), dp(Ui.S2), dp(Ui.S3), dp(Ui.S2));
        GradientDrawable bbg = new GradientDrawable();
        bbg.setCornerRadius(dp(Ui.R_LARGE));
        if (game.points >= priceValue) {
            bbg.setColor(Theme.GOLD);
            buy.setText("Купить");
            // в светлых темах золото тёмное — на нём читается только белый текст
            buy.setTextColor(Theme.isLight() ? Color.WHITE : Theme.ON_ACCENT);
            buy.setEnabled(true);
            buy.setOnClickListener(new View.OnClickListener() {
                @Override public void onClick(View v) { buyRare(species); }
            });
        } else {
            bbg.setColor(Theme.SURFACE);
            buy.setText("Не хватает " + Shop.money(priceValue - game.points) + " очков");
            buy.setTextColor(Theme.MUTED);
            buy.setEnabled(false);
        }
        buy.setBackground(bbg);
        box.addView(buy, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        return box;
    }

    /** Купить редкое семечко: оно уходит в сумку, сажают его уже оттуда. */
    private void buyRare(int speciesId) {
        if (game.rareSold(speciesId)) return;
        int cost = Rare.price(speciesId);
        if (game.points < cost) {
            Toast.makeText(this,
                    "Не хватает " + Shop.money(cost - game.points) + " очков",
                    Toast.LENGTH_SHORT).show();
            return;
        }
        game.points -= cost;
        game.buyRareSeed(speciesId);
        game.save(this);
        Toast.makeText(this,
                "Семечко в сумке — посади его, когда грядка свободна",
                Toast.LENGTH_LONG).show();
        selectTab(2);
    }

    /** Бесплатное праздничное семечко на время события. */
    private View eventSeedCard() {
        final boolean bigFont = isBigFont();
        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setPadding(dp(Ui.S3), dp(Ui.S3), dp(Ui.S3), dp(Ui.S3));
        GradientDrawable bg = new GradientDrawable();
        bg.setCornerRadius(dp(Ui.R_LARGE));
        bg.setColor(Theme.SURFACE_HI);
        bg.setStroke(dp(1), Theme.GOLD);
        box.setBackground(bg);
        LinearLayout.LayoutParams cardLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        cardLp.bottomMargin = dp(Ui.S2);
        box.setLayoutParams(cardLp);

        // верхняя часть: иконка семечка слева, тексты справа;
        // D-37: при крупном шрифте иконка сверху, тексты под ней на всю ширину
        LinearLayout head = new LinearLayout(this);
        head.setOrientation(bigFont ? LinearLayout.VERTICAL : LinearLayout.HORIZONTAL);
        head.setGravity(bigFont ? Gravity.START : Gravity.CENTER_VERTICAL);

        ImageView icon = new ImageView(this);
        // отдельная иконка семечка: кадр обрезан по растению, поэтому семечко
        // занимает всю иконку, а не нижнюю треть высокого кадра стадии
        int rid = getResources().getIdentifier("event_seed_icon", "drawable", getPackageName());
        if (rid == 0) rid = getResources().getIdentifier("event_stage_01", "drawable", getPackageName());
        if (rid != 0) icon.setImageResource(rid);
        icon.setScaleType(ImageView.ScaleType.FIT_CENTER);
        GradientDrawable ico = new GradientDrawable();
        ico.setColor(Theme.SURFACE);
        ico.setCornerRadius(dp(Ui.R_MEDIUM));
        ico.setStroke(dp(1), Theme.CARD_STROKE);
        icon.setBackground(ico);
        icon.setPadding(dp(Ui.S2), dp(Ui.S2), dp(Ui.S2), dp(Ui.S2));
        LinearLayout.LayoutParams ilp = new LinearLayout.LayoutParams(dp(76), dp(76));
        if (bigFont) {
            ilp.bottomMargin = dp(Ui.S2);
        } else {
            ilp.rightMargin = dp(Ui.S3);
        }
        head.addView(icon, ilp);

        LinearLayout texts = new LinearLayout(this);
        texts.setOrientation(LinearLayout.VERTICAL);

        TextView t = new TextView(this);
        t.setText("Праздничное семечко · бесплатно");
        t.setTextColor(Theme.TEXT);
        t.setTextSize(Ui.T_BODY);
        t.setTypeface(Ui.medium());
        texts.addView(t);

        TextView d = new TextView(this);
        d.setText(Event.NAME + " · " + Event.WHEN);
        d.setTextColor(Theme.MUTED);
        d.setTextSize(Ui.T_CAPTION);
        LinearLayout.LayoutParams dlp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        dlp.topMargin = dp(Ui.S1);
        texts.addView(d, dlp);

        if (bigFont) {
            head.addView(texts, new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        } else {
            head.addView(texts, new LinearLayout.LayoutParams(0,
                    ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        }
        box.addView(head);

        TextView about = new TextView(this);
        about.setText("Уникальный цветок из 20 стадий. Растёт на вкладке «События», "
                + "поливается обычными лейками. Одно на игрока.");
        about.setTextColor(Theme.MUTED);
        about.setTextSize(Ui.T_CAPTION);
        about.setLineSpacing(dp(Ui.S1), 1f);
        LinearLayout.LayoutParams alp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        alp.topMargin = dp(Ui.S2);
        box.addView(about, alp);


        Button take = Ui.primary(this, "Получить");
        take.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) {
                game.eventSeed = true;
                game.eventStage = 0;
                game.save(ShopActivity.this);
                Toast.makeText(ShopActivity.this,
                        "Семечко у тебя: растить его можно на вкладке «События»",
                        Toast.LENGTH_LONG).show();
                selectTab(tab);
            }
        });
        LinearLayout.LayoutParams blp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        blp.topMargin = dp(Ui.S3);
        box.addView(take, blp);
        return box;
    }

    /** Кнопка «закрыть» в шапке: цель касания 48 dp, осмысленное имя для TalkBack. */
    private Button headerClose(String description) {
        Button b = new Button(this);
        b.setText("Закрыть");
        b.setAllCaps(false);
        b.setTextSize(Ui.T_CAPTION);
        b.setTypeface(Ui.medium());
        b.setTextColor(Theme.MUTED);
        b.setMinHeight(dp(Ui.TOUCH));
        b.setMinimumHeight(dp(Ui.TOUCH));
        b.setMinWidth(dp(Ui.TOUCH));
        b.setMinimumWidth(dp(Ui.TOUCH));
        b.setPadding(dp(Ui.S2), 0, dp(Ui.S2), 0);
        b.setStateListAnimator(null);
        TypedValue tv = new TypedValue();
        if (getTheme().resolveAttribute(android.R.attr.selectableItemBackgroundBorderless, tv, true)) {
            b.setBackgroundResource(tv.resourceId);
        } else {
            b.setBackground(null);
        }
        b.setContentDescription(description);
        b.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { finish(); }
        });
        return b;
    }
}
