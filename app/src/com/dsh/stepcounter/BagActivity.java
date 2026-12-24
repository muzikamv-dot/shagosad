package com.dsh.stepcounter;

import android.app.Activity;
import android.graphics.Color;
import android.graphics.drawable.GradientDrawable;
import android.os.Bundle;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.view.WindowInsets;
import android.widget.Button;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;

/**
 * Сумка: купленные и бесплатные инструменты, а также редкие семечки.
 * Тяпка срезает сорняки после пропущенного дня, лопата перекапывает засохший цветок,
 * редкое семечко сажается на свободную грядку.
 */
public class BagActivity extends Activity {

    private GameState game;
    private LinearLayout list;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        Theme.load(this);
        setTheme(Theme.styleRes());
        super.onCreate(savedInstanceState);
        Theme.bars(this);
        getWindow().setStatusBarColor(Color.TRANSPARENT);
        game = GameState.load(this);
        setContentView(build());
        fill();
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
        title.setText("Сумка");
        title.setTextColor(Theme.ACCENT_SOFT);
        title.setTextSize(Ui.T_TITLE);
        Ui.capTitle(title);
        title.setTypeface(Ui.medium());
        head.addView(title, new LinearLayout.LayoutParams(0,
                ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        head.addView(headerClose("Закрыть сумку"),
                new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT,
                        ViewGroup.LayoutParams.WRAP_CONTENT));
        root.addView(head);
        root.addView(Ui.divider(this));

        ScrollView scroll = new ScrollView(this);
        list = new LinearLayout(this);
        list.setOrientation(LinearLayout.VERTICAL);
        list.setPadding(0, dp(Ui.S3), 0, dp(Ui.S3));
        scroll.addView(list, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        root.addView(scroll, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f));
        return root;
    }

    private void fill() {
        list.removeAllViews();

        boolean hasSeeds = false;
        for (java.util.Map.Entry<Integer, Integer> e : game.rareSeeds.entrySet()) {
            if (e.getValue() != null && e.getValue().intValue() > 0) { hasSeeds = true; break; }
        }
        if (hasSeeds || game.hoes > 0 || game.shovels > 0 || game.gardeners > 0) {
            String tip = "Нажми на иконку, чтобы прочитать описание.";
            if (hasSeeds && !game.plotEmpty()) {
                tip = "Грядка занята — посадить семечко можно после сбора цветка. " + tip;
            }
            list.addView(tipBanner(tip));
        }

        // редкие семечки: купил в магазине — лежит здесь, посадил — пропадает отсюда
        for (java.util.Map.Entry<Integer, Integer> e : game.rareSeeds.entrySet()) {
            int species = e.getKey().intValue();
            int count = e.getValue() == null ? 0 : e.getValue().intValue();
            if (count > 0) list.addView(rareSeedCard(species, count));
        }

        // пока инструмент не куплен — его строки нет; пустая сумка
        // показывает объяснение и подсказку в конце fill()
        if (game.hoes > 0) {
            list.addView(tool("Тяпка", game.hoes,
                    "срезает один сорняк. Сорняки появляются, если не выполнить норму шагов.",
                    GameState.HOE_PRICE, ToolIcon.HOE));
        }
        if (game.shovels > 0) {
            list.addView(tool("Лопата", game.shovels,
                    "перекапывает землю, если цветок засох после трёх пропусков подряд.",
                    GameState.SHOVEL_PRICE, ToolIcon.SHOVEL));
        }
        if (game.gardeners > 0) {
            list.addView(gardener(game.gardeners));
        }
        if (game.isFrozenToday()) {
            list.addView(card("Грядка заморожена до полуночи",
                    "Пока лёд стоит, с цветком ничего нельзя. Завтра шаги будут считаться "
                            + "вдвое для закрытия дневной нормы."));
        }

        if (game.neglect > 0) {
            String status;
            if (game.withered) {
                status = "Цветок засох — нужна лопата: она перекопает землю и вернёт грядку.";
            } else if (game.weeds > 0) {
                status = "На цветке сорняков: " + game.weeds + ". Срежь их тяпкой.";
            } else {
                status = "Сорняков пока нет. Выполняй норму шагов каждый день — "
                        + "тогда цветок останется здоровым.";
            }
            list.addView(card("Пропусков подряд: " + game.neglect, status));
        }

        // D-32/D-33: пустая сумка объясняет, что здесь появится и куда идти
        if (list.getChildCount() == 0) {
            LinearLayout empty = Ui.emptyState(this, "Сумка пока пуста",
                    "Купленные инструменты и редкие семечки появляются здесь. "
                            + "Загляни в магазин: там тяпка, лопата, садовник и необычные семечки.");
            list.addView(empty, new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        }
    }

    /** Одна общая подсказка сверху списка, вместо повтора в каждой карточке. */
    private View tipBanner(String text) {
        TextView t = new TextView(this);
        t.setText(text);
        t.setTextColor(Theme.MUTED);
        t.setTextSize(Ui.T_CAPTION);
        t.setLineSpacing(dp(2), 1f);
        t.setBackground(Ui.card(this).getBackground());
        t.setPadding(dp(Ui.S3), dp(Ui.S2), dp(Ui.S3), dp(Ui.S2));
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.bottomMargin = dp(Ui.S2);
        t.setLayoutParams(lp);
        return t;
    }

    /**
     * Редкое семечко в сумке. Кнопка «Посадить» работает, когда грядка свободна;
     * после посадки семечко из сумки исчезает.
     */
    private View rareSeedCard(final int species, int count) {
        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setPadding(dp(Ui.S3), dp(Ui.S3), dp(Ui.S3), dp(Ui.S3));
        GradientDrawable bg = new GradientDrawable();
        bg.setCornerRadius(dp(Ui.R_LARGE));
        bg.setColor(Theme.SURFACE_HI);
        bg.setStroke(dp(1), Theme.GOLD);
        box.setBackground(bg);

        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);

        android.widget.ImageView icon = new android.widget.ImageView(this);
        int seedIconRes = Rare.seedIcon(this, species);
        android.graphics.Bitmap seedArt = seedIconRes == 0 ? Rare.art(this, species, 0) : null;
        if (seedIconRes != 0) icon.setImageResource(seedIconRes);
        else if (seedArt != null) icon.setImageBitmap(seedArt);
        icon.setScaleType(android.widget.ImageView.ScaleType.FIT_CENTER);
        GradientDrawable ico = new GradientDrawable();
        ico.setColor(Theme.SURFACE);
        ico.setCornerRadius(dp(Ui.R_MEDIUM));
        ico.setStroke(dp(1), Theme.CARD_STROKE);
        icon.setBackground(ico);
        icon.setPadding(dp(Ui.S2), dp(Ui.S2), dp(Ui.S2), dp(Ui.S2));
        // тап по иконке — описание именно этого семечка
        icon.setClickable(true);
        icon.setFocusable(true);
        icon.setContentDescription("Описание семечка: " + Rare.name(species));
        icon.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) {
                ItemInfo.show(BagActivity.this, Rare.name(species),
                        "Редкое семечко: посади на грядку и полей 10 раз — "
                                + "вырастет необычный цветок и даст открытку в коллекцию.\n\n"
                                + "После посадки семечко из сумки исчезает.");
            }
        });
        LinearLayout.LayoutParams ilp = new LinearLayout.LayoutParams(dp(Ui.TOUCH), dp(Ui.TOUCH));
        ilp.rightMargin = dp(Ui.S3);
        row.addView(icon, ilp);

        TextView t = new TextView(this);
        t.setText(Rare.name(species));
        t.setTextColor(Theme.TEXT);
        t.setTextSize(Ui.T_BODY);
        t.setTypeface(Ui.medium());
        row.addView(t, new LinearLayout.LayoutParams(0,
                ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

        TextView c = new TextView(this);
        c.setText(count + " шт.");
        c.setTextSize(Ui.T_CAPTION);
        c.setTypeface(Ui.medium());
        c.setTextColor(Theme.ACCENT_SOFT);
        row.addView(c);
        box.addView(row);

        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.bottomMargin = dp(Ui.S2);
        box.setLayoutParams(lp);

        if (game.plotEmpty()) {
            Button plant = new Button(this);
            plant.setAllCaps(false);
            plant.setTextSize(Ui.T_BODY);
            plant.setTypeface(Ui.medium());
            plant.setStateListAnimator(null);
            plant.setMinHeight(dp(Ui.TOUCH));
            plant.setMinimumHeight(dp(Ui.TOUCH));
            plant.setPadding(dp(Ui.S3), dp(Ui.S2), dp(Ui.S3), dp(Ui.S2));
            GradientDrawable bbg = new GradientDrawable();
            bbg.setCornerRadius(dp(Ui.R_LARGE));
            bbg.setColor(Theme.GOLD);
            plant.setText("Посадить");
            // в светлых темах золото тёмное — на нём читается только белый текст
            plant.setTextColor(Theme.isLight() ? Color.WHITE : Theme.ON_ACCENT);
            plant.setOnClickListener(new View.OnClickListener() {
                @Override public void onClick(View v) { plantSeed(species); }
            });
            plant.setBackground(bbg);
            LinearLayout.LayoutParams plp = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            plp.topMargin = dp(Ui.S2);
            box.addView(plant, plp);
        }
        return box;
    }

    /** Посадить семечко из сумки: оно уходит на грядку и пропадает из списка. */
    private void plantSeed(int species) {
        if (!game.plantRareSeed(species)) {
            Toast.makeText(this, "Грядка занята. Сначала собери выросший цветок в саду.",
                    Toast.LENGTH_LONG).show();
            return;
        }
        game.save(this);
        fill();
        Toast.makeText(this, "Семечко посажено — расти его в саду",
                Toast.LENGTH_SHORT).show();
    }

    /** Карточка инструмента: иконка, название и количество. Описание — по тапу на иконку. */
    private View tool(String name, int count, String desc, int price, int kind) {
        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setPadding(dp(Ui.S3), dp(Ui.S3), dp(Ui.S3), dp(Ui.S3));
        GradientDrawable bg = new GradientDrawable();
        bg.setCornerRadius(dp(Ui.R_LARGE));
        bg.setColor(Theme.SURFACE);
        bg.setStroke(dp(1), Theme.CARD_STROKE);
        box.setBackground(bg);

        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);

        ToolIcon.View icon = new ToolIcon.View(this, kind);
        LinearLayout.LayoutParams ip = new LinearLayout.LayoutParams(dp(Ui.TOUCH), dp(Ui.TOUCH));
        ip.rightMargin = dp(Ui.S3);
        icon.setClickable(true);
        icon.setFocusable(true);
        icon.setContentDescription("Описание: " + name);
        icon.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { ItemInfo.show(BagActivity.this, kind); }
        });
        row.addView(icon, ip);

        TextView t = new TextView(this);
        t.setText(name);
        t.setTextColor(Theme.TEXT);
        t.setTextSize(Ui.T_BODY);
        t.setTypeface(Ui.medium());
        row.addView(t, new LinearLayout.LayoutParams(0,
                ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

        TextView c = new TextView(this);
        c.setText(count > 0 ? count + " шт." : "нет");
        c.setTextSize(Ui.T_CAPTION);
        c.setTypeface(Ui.medium());
        c.setTextColor(count > 0 ? Theme.ACCENT_SOFT : Theme.MUTED);
        row.addView(c);
        box.addView(row);

        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.bottomMargin = dp(Ui.S2);
        box.setLayoutParams(lp);
        return box;
    }

    /**
     * Садовник: применяется на грядку и даёт день без штрафов.
     * Из сумки уходит в момент применения.
     */
    private View gardener(int count) {
        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setPadding(dp(Ui.S3), dp(Ui.S3), dp(Ui.S3), dp(Ui.S3));
        GradientDrawable bg = new GradientDrawable();
        bg.setCornerRadius(dp(Ui.R_LARGE));
        bg.setColor(Theme.SURFACE);
        bg.setStroke(dp(1), Theme.GOLD);
        box.setBackground(bg);

        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);

        ToolIcon.View icon = new ToolIcon.View(this, ToolIcon.GARDENER);
        LinearLayout.LayoutParams ip = new LinearLayout.LayoutParams(dp(Ui.TOUCH), dp(Ui.TOUCH));
        ip.rightMargin = dp(Ui.S3);
        icon.setClickable(true);
        icon.setFocusable(true);
        icon.setContentDescription("Описание: Садовник");
        icon.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) {
                ItemInfo.show(BagActivity.this, ToolIcon.GARDENER);
            }
        });
        row.addView(icon, ip);

        TextView t = new TextView(this);
        t.setText("Садовник");
        t.setTextColor(Theme.TEXT);
        t.setTextSize(Ui.T_BODY);
        t.setTypeface(Ui.medium());
        row.addView(t, new LinearLayout.LayoutParams(0,
                ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

        TextView c = new TextView(this);
        c.setText(count + " шт.");
        c.setTextSize(Ui.T_CAPTION);
        c.setTypeface(Ui.medium());
        c.setTextColor(Theme.ACCENT_SOFT);
        row.addView(c);
        box.addView(row);

        Button apply = new Button(this);
        apply.setAllCaps(false);
        apply.setTextSize(Ui.T_BODY);
        apply.setTypeface(Ui.medium());
        apply.setStateListAnimator(null);
        apply.setMinHeight(dp(Ui.TOUCH));
        apply.setMinimumHeight(dp(Ui.TOUCH));
        apply.setPadding(dp(Ui.S3), dp(Ui.S2), dp(Ui.S3), dp(Ui.S2));
        GradientDrawable bbg = new GradientDrawable();
        bbg.setCornerRadius(dp(Ui.R_LARGE));
        if (game.isFrozenToday()) {
            // второй садовник сегодня не нужен: грядка уже подо льдом
            bbg.setColor(Theme.SURFACE);
            apply.setText("Уже заморожено до полуночи");
            apply.setTextColor(Theme.MUTED);
            apply.setEnabled(false);
        } else {
            bbg.setColor(Theme.GOLD);
            apply.setText("Применить на грядку");
            // в светлых темах золото тёмное — на нём читается только белый текст
            apply.setTextColor(Theme.isLight() ? Color.WHITE : Theme.ON_ACCENT);
            apply.setOnClickListener(new View.OnClickListener() {
                @Override public void onClick(View v) { applyGardener(); }
            });
        }
        apply.setBackground(bbg);
        box.addView(apply, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.bottomMargin = dp(Ui.S2);
        box.setLayoutParams(lp);
        return box;
    }

    /** Применить садовника: +1 день заморозки, садовник уходит из сумки. */
    private void applyGardener() {
        if (!game.applyGardener()) {
            Toast.makeText(this,
                    "Не удалось применить садовника. Попробуй ещё раз.",
                    Toast.LENGTH_SHORT).show();
            return;
        }
        game.save(this);
        fill();
        Toast.makeText(this, "Грядка заморожена: пропущенный день пройдёт без штрафа",
                Toast.LENGTH_LONG).show();
    }

    /** Простая карточка с заголовком и текстом. */
    private View card(String title, String text) {
        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setPadding(dp(Ui.S3), dp(Ui.S3), dp(Ui.S3), dp(Ui.S3));
        GradientDrawable bg = new GradientDrawable();
        bg.setCornerRadius(dp(Ui.R_LARGE));
        bg.setColor(Theme.SURFACE);
        bg.setStroke(dp(1), Theme.CARD_STROKE);
        box.setBackground(bg);

        TextView t = new TextView(this);
        t.setText(title);
        t.setTextColor(Theme.TEXT);
        t.setTextSize(Ui.T_BODY);
        t.setTypeface(Ui.medium());
        box.addView(t);

        if (text != null && !text.isEmpty()) {
            TextView d = new TextView(this);
            d.setText(text);
            d.setTextColor(Theme.MUTED);
            d.setTextSize(Ui.T_CAPTION);
            d.setPadding(0, dp(Ui.S2), 0, 0);
            d.setLineSpacing(dp(Ui.S1), 1f);
            box.addView(d);
        }

        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.bottomMargin = dp(Ui.S2);
        box.setLayoutParams(lp);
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
