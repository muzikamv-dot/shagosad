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
import android.text.Layout;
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

import java.util.List;

/** Гербарий игрока: все собранные цветы с именами и датами. */
public class GalleryActivity extends Activity {

    private GameState game;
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

    /** Склонение — через {@link Ui#plural}, число — через {@link Ui#num}. */

    /** «2026-10-24» → «24 октября 2026»: в списке не должно быть сырого ISO. */
    private static String humanDate(String iso) {
        try {
            String[] p = iso.split("-");
            String[] months = {"января", "февраля", "марта", "апреля", "мая", "июня",
                    "июля", "августа", "сентября", "октября", "ноября", "декабря"};
            return Integer.parseInt(p[2]) + " " + months[Integer.parseInt(p[1]) - 1] + " " + p[0];
        } catch (Exception e) {
            return iso;
        }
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

        TextView title = new TextView(this);
        title.setText("Открытки");
        title.setTextColor(Theme.ACCENT_SOFT);
        title.setTextSize(Ui.T_TITLE);
        Ui.capTitle(title);
        title.setTypeface(Ui.medium());
        head.addView(title, new LinearLayout.LayoutParams(0,
                ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

        Button back = new Button(this);
        back.setText("Закрыть");
        back.setAllCaps(false);
        back.setTextColor(Theme.MUTED);
        back.setTextSize(Ui.T_CAPTION);
        back.setBackground(null);
        back.setPadding(dp(Ui.S3), 0, dp(Ui.S3), 0);
        back.setMinHeight(dp(Ui.TOUCH));
        back.setMinimumHeight(dp(Ui.TOUCH));
        back.setMinWidth(dp(Ui.TOUCH));
        back.setMinimumWidth(dp(Ui.TOUCH));
        back.setContentDescription("Закрыть открытки");
        back.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { finish(); }
        });
        head.addView(back);
        root.addView(head);
        root.addView(Ui.divider(this));

        TextView sub = new TextView(this);
        int cardsCount = game.cards.size();
        sub.setText(Ui.num(cardsCount) + " "
                + Ui.plural(cardsCount, "открытка", "открытки", "открыток")
                + " в коллекции");
        sub.setTextColor(Theme.MUTED);
        sub.setTextSize(Ui.T_CAPTION);
        sub.setPadding(0, dp(Ui.S2), 0, dp(Ui.S3));
        root.addView(sub);

        ScrollView scroll = new ScrollView(this);
        LinearLayout list = new LinearLayout(this);
        list.setOrientation(LinearLayout.VERTICAL);

        if (game.cards.isEmpty()) {
            LinearLayout empty = Ui.emptyState(this, "Пока пусто",
                    "Вырасти первый цветок — он появится здесь с именем, датой и открыткой.");
            list.addView(empty);
        } else {
            List<GameState.Card> cards = game.cards;
            for (int i = cards.size() - 1; i >= 0; i--) {
                list.addView(cardRow(cards.get(i)));
            }
        }

        scroll.addView(list, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        root.addView(scroll, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f));
        return root;
    }

    private View cardRow(final GameState.Card card) {
        // При системном шрифте 150% и крупнее прежняя строка не помещается:
        // текст сжимается до ~80 dp и рвётся посреди слов. Тогда карточка
        // перестраивается: сверху картинка + название/дата на всю ширину,
        // действие «Открыть ›» — отдельной строкой ниже. При обычном шрифте
        // раскладка остаётся прежней.
        final boolean bigFont = getResources().getConfiguration().fontScale >= 1.5f;

        LinearLayout row = new LinearLayout(this);
        row.setOrientation(bigFont ? LinearLayout.VERTICAL : LinearLayout.HORIZONTAL);
        if (!bigFont) row.setGravity(Gravity.CENTER_VERTICAL);
        GradientDrawable bg = new GradientDrawable();
        bg.setColor(Theme.SURFACE);
        bg.setCornerRadius(dp(Ui.R_LARGE));
        bg.setStroke(dp(1), Theme.STROKE);
        row.setBackground(bg);
        row.setPadding(dp(Ui.S3), dp(Ui.S3), dp(Ui.S3), dp(Ui.S3));
        row.setClickable(true);
        row.setFocusable(true);
        row.setContentDescription("Открытка «" + card.name + "», " + humanDate(card.date)
                + ". Открыть.");

        ImageView iv = new ImageView(this);
        Bitmap b = Postcard.flowerTinted(this, card.species, card.seed);
        if (b != null) iv.setImageBitmap(b);
        LinearLayout.LayoutParams ilp = new LinearLayout.LayoutParams(dp(64), dp(64));
        ilp.rightMargin = dp(Ui.S3);

        LinearLayout col = new LinearLayout(this);
        col.setOrientation(LinearLayout.VERTICAL);

        TextView name = new TextView(this);
        name.setText(card.name);
        name.setTextColor(Theme.TEXT);
        name.setTextSize(Ui.T_BODY);
        name.setTypeface(Ui.medium());
        if (bigFont) {
            // Перенос только по словам: без дефисов и разрывов внутри слова.
            name.setBreakStrategy(Layout.BREAK_STRATEGY_BALANCED);
            name.setHyphenationFrequency(Layout.HYPHENATION_FREQUENCY_NONE);
        }
        col.addView(name);

        TextView date = new TextView(this);
        date.setText(humanDate(card.date));
        date.setTextColor(Theme.MUTED);
        date.setTextSize(Ui.T_CAPTION);
        if (bigFont) {
            date.setBreakStrategy(Layout.BREAK_STRATEGY_BALANCED);
            date.setHyphenationFrequency(Layout.HYPHENATION_FREQUENCY_NONE);
        }
        col.addView(date);

        TextView open = new TextView(this);
        open.setText("Открыть");
        open.setTextColor(Theme.ACCENT_SOFT);
        open.setTextSize(Ui.T_CAPTION);
        open.setTypeface(Ui.medium());
        View chevron = Ui.chevron(this, Theme.ACCENT_SOFT);

        if (bigFont) {
            LinearLayout top = new LinearLayout(this);
            top.setOrientation(LinearLayout.HORIZONTAL);
            top.setGravity(Gravity.TOP);
            top.addView(iv, ilp);
            top.addView(col, new LinearLayout.LayoutParams(0,
                    ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
            row.addView(top, new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

            LinearLayout action = new LinearLayout(this);
            action.setOrientation(LinearLayout.HORIZONTAL);
            action.setGravity(Gravity.END | Gravity.CENTER_VERTICAL);
            action.setMinimumHeight(dp(Ui.TOUCH));
            action.setPadding(0, dp(Ui.S2), 0, 0);
            action.addView(open);
            action.addView(chevron);
            LinearLayout.LayoutParams alp = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            alp.topMargin = dp(Ui.S2);
            row.addView(action, alp);
        } else {
            row.addView(iv, ilp);
            row.addView(col, new LinearLayout.LayoutParams(0,
                    ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
            row.addView(open);
            row.addView(chevron);
        }

        row.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { openCard(card); }
        });

        LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        p.bottomMargin = dp(Ui.S3);
        row.setLayoutParams(p);
        return row;
    }

    private void openCard(final GameState.Card card) {
        final Bitmap bmp = Postcard.render(this, card);

        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        ImageView iv = new ImageView(this);
        iv.setImageBitmap(bmp);
        iv.setScaleType(ImageView.ScaleType.FIT_CENTER);
        int h = (int) (getResources().getDisplayMetrics().heightPixels * 0.55f);
        box.addView(iv, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, h));

        Ui.dialog(this)
                .setTitle(card.name)
                .setView(box)
                .setPositiveButton("В галерею", new DialogInterface.OnClickListener() {
                    @Override public void onClick(DialogInterface d, int w) {
                        Postcard.saveToGalleryWithToast(GalleryActivity.this, bmp, card.name);
                    }
                })
                .setNegativeButton("Закрыть", null)
                .show();
    }

    @Override protected void onActivityResult(int req, int res, Intent data) {
        super.onActivityResult(req, res, data);
        Postcard.onSaveResult(this, req, res, data);
    }
}
