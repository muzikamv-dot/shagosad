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

/** История изменений: тот же язык, что у остальных экранов — карточки по датам. */
public class ChangelogActivity extends Activity {

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        Theme.load(this);
        setTheme(Theme.styleRes());
        super.onCreate(savedInstanceState);
        Theme.bars(this);
        getWindow().setStatusBarColor(Color.TRANSPARENT);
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
                v.setPadding(0, in.getSystemWindowInsetTop(), 0, in.getSystemWindowInsetBottom());
                return in;
            }
        });

        LinearLayout head = new LinearLayout(this);
        head.setOrientation(LinearLayout.HORIZONTAL);
        head.setGravity(Gravity.CENTER_VERTICAL);
        head.setPadding(pad, dp(Ui.S3), pad, dp(Ui.S2));

        TextView title = new TextView(this);
        title.setText("История");
        title.setTextColor(Theme.ACCENT_SOFT);
        title.setTextSize(Ui.T_TITLE);
        Ui.capTitle(title);
        title.setTypeface(Ui.medium());
        head.addView(title, new LinearLayout.LayoutParams(0,
                ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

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
        close.setContentDescription("Закрыть историю изменений");
        close.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { finish(); }
        });
        head.addView(close);
        root.addView(head);

        root.addView(Ui.divider(this));

        ScrollView scroll = new ScrollView(this);
        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setPadding(pad, dp(Ui.S2), pad, dp(Ui.S4));

        for (int i = 0; i < Changelog.DAYS.length; i++) {
            box.addView(dayCard(Changelog.DAYS[i], i == 0));
        }

        scroll.addView(box, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        root.addView(scroll, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f));
        return root;
    }

    private View dayCard(Changelog.Day day, boolean current) {
        LinearLayout card = new LinearLayout(this);
        card.setOrientation(LinearLayout.VERTICAL);
        GradientDrawable bg = new GradientDrawable();
        bg.setCornerRadius(dp(Ui.R_MEDIUM));
        bg.setColor(current ? Theme.SURFACE_HI : Theme.SURFACE);
        bg.setStroke(dp(1), current ? Theme.ACCENT : Theme.CARD_STROKE);
        card.setBackground(bg);
        card.setPadding(dp(Ui.S3), dp(Ui.S3), dp(Ui.S3), dp(Ui.S3));
        LinearLayout.LayoutParams clp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        clp.bottomMargin = dp(Ui.S3);
        card.setLayoutParams(clp);

        // строка даты: слева дата, справа версии этой даты
        LinearLayout top = new LinearLayout(this);
        top.setOrientation(LinearLayout.HORIZONTAL);
        top.setGravity(Gravity.CENTER_VERTICAL);

        TextView date = new TextView(this);
        date.setText(day.date);
        date.setTextColor(current ? Theme.ACCENT_SOFT : Theme.MUTED);
        date.setTextSize(Ui.T_BODY);
        date.setTypeface(Ui.medium());
        top.addView(date, new LinearLayout.LayoutParams(0,
                ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

        if (day.versions.length() > 0) {
            TextView chip = new TextView(this);
            chip.setText(day.versions);
            chip.setTextColor(Theme.MUTED);
            chip.setTextSize(Ui.T_CAPTION);
            GradientDrawable cbg = new GradientDrawable();
            cbg.setCornerRadius(dp(Ui.R_SMALL));
            cbg.setColor(Theme.CHIP);
            chip.setBackground(cbg);
            chip.setPadding(dp(Ui.S2), dp(Ui.S1), dp(Ui.S2), dp(Ui.S1));
            top.addView(chip);
        }
        card.addView(top);

        for (String item : day.items) {
            LinearLayout row = new LinearLayout(this);
            row.setOrientation(LinearLayout.HORIZONTAL);
            LinearLayout.LayoutParams rlp = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            rlp.topMargin = dp(Ui.S2);

            View dot = new View(this);
            GradientDrawable dg = new GradientDrawable();
            dg.setShape(GradientDrawable.OVAL);
            dg.setColor(current ? Theme.ACCENT : Theme.ACCENT_DEEP);
            dot.setBackground(dg);
            LinearLayout.LayoutParams dlp = new LinearLayout.LayoutParams(dp(6), dp(6));
            dlp.topMargin = dp(8);
            dlp.rightMargin = dp(Ui.S2);
            row.addView(dot, dlp);

            TextView text = new TextView(this);
            text.setText(item);
            text.setTextColor(Theme.DIM);
            text.setTextSize(Ui.T_BODY);
            text.setLineSpacing(dp(2), 1f);
            row.addView(text, new LinearLayout.LayoutParams(0,
                    ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

            card.addView(row, rlp);
        }
        return card;
    }
}
