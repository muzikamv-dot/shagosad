package com.dsh.stepcounter;

import android.app.Activity;
import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.Intent;
import android.graphics.Color;
import android.graphics.drawable.GradientDrawable;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.provider.Settings;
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

import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.List;
import java.util.Locale;

/**
 * «Диагностика проблем» — экран для любого пользователя.
 *
 * Проверка идёт в отдельном потоке (датчик слушается три секунды), потом
 * экран заполняется отчётом: что мешает, что стоит проверить, что в порядке,
 * сведения о телефоне и подсказки под конкретного производителя.
 */
public class DiagnosticsActivity extends Activity {

    private LinearLayout box;
    private String reportText = "";
    /** Первый onResume после создания — не повод бежать проверку заново. */
    private boolean firstResume = true;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        Theme.load(this);
        setTheme(Theme.styleRes());
        super.onCreate(savedInstanceState);
        Theme.bars(this);
        getWindow().setStatusBarColor(Color.TRANSPARENT);
        setContentView(build());
        refresh();
    }

    @Override
    protected void onResume() {
        super.onResume();
        if (firstResume) {
            firstResume = false;
            return;
        }
        // вернулись из системных настроек — проверить заново, стало ли лучше
        refresh();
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
        title.setText("Диагностика");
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
        close.setPadding(dp(Ui.S3), 0, dp(Ui.S2), 0);
        close.setMinHeight(dp(Ui.TOUCH));
        close.setMinimumHeight(dp(Ui.TOUCH));
        close.setMinWidth(dp(Ui.TOUCH));
        close.setMinimumWidth(dp(Ui.TOUCH));
        close.setContentDescription("Закрыть диагностику");
        close.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { finish(); }
        });
        head.addView(close);
        root.addView(head);
        root.addView(Ui.divider(this));

        ScrollView scroll = new ScrollView(this);
        box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setPadding(pad, dp(Ui.S2), pad, dp(Ui.S4));
        scroll.addView(box, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        root.addView(scroll, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f));
        return root;
    }

    /** Запустить проверку заново и показать результат. */
    private void refresh() {
        if (box == null) return;
        box.removeAllViews();

        LinearLayout wait = new LinearLayout(this);
        wait.setOrientation(LinearLayout.VERTICAL);
        wait.setPadding(0, dp(Ui.S3), 0, dp(Ui.S3));
        TextView t = new TextView(this);
        t.setText("Проверяю телефон…");
        t.setTextColor(Theme.TEXT);
        t.setTextSize(Ui.T_BODY);
        wait.addView(t);
        TextView sub = new TextView(this);
        sub.setText("Опрашиваю счётчик шагов (три секунды), разрешения, будильники и настройки батареи.");
        sub.setTextColor(Theme.MUTED);
        sub.setTextSize(Ui.T_CAPTION);
        sub.setLineSpacing(dp(2), 1f);
        sub.setPadding(0, dp(Ui.S2), 0, 0);
        wait.addView(sub);
        box.addView(wait);

        new Thread(new Runnable() {
            @Override public void run() {
                final Diagnostics.Report report;
                try {
                    report = Diagnostics.run(DiagnosticsActivity.this);
                } catch (Throwable e) {
                    runOnUiThread(new Runnable() {
                        @Override public void run() {
                            box.removeAllViews();
                            TextView err = new TextView(DiagnosticsActivity.this);
                            err.setText("Не удалось проверить телефон. Попробуй ещё раз — "
                                    + "проверка безопасна и ничего не меняет.");
                            err.setTextColor(Theme.TEXT);
                            err.setTextSize(Ui.T_BODY);
                            err.setLineSpacing(dp(2), 1f);
                            err.setPadding(0, dp(Ui.S3), 0, dp(Ui.S2));
                            box.addView(err);
                            box.addView(buttons());
                        }
                    });
                    return;
                }
                runOnUiThread(new Runnable() {
                    @Override public void run() { fill(report); }
                });
            }
        }, "diagnostics").start();
    }

    private void fill(Diagnostics.Report r) {
        box.removeAllViews();
        reportText = r.toText();

        box.addView(summary(r));

        addGroup("Разрешения", r.perms);
        addGroup("Когда приложение открыто", r.open);
        addGroup("Когда приложение закрыто", r.closed);

        if (!r.device.isEmpty()) {
            box.addView(sectionTitle("Сведения о телефоне"));
            LinearLayout card = card(Theme.CARD_STROKE);
            for (String[] row : r.device) {
                LinearLayout line = new LinearLayout(this);
                line.setOrientation(LinearLayout.HORIZONTAL);
                line.setPadding(0, dp(Ui.S1), 0, dp(Ui.S1));

                TextView k = new TextView(this);
                k.setText(row[0]);
                k.setTextColor(Theme.MUTED);
                k.setTextSize(Ui.T_CAPTION);
                line.addView(k, new LinearLayout.LayoutParams(dp(128),
                        ViewGroup.LayoutParams.WRAP_CONTENT));

                TextView v = new TextView(this);
                v.setText(row[1]);
                v.setTextColor(Theme.DIM);
                v.setTextSize(Ui.T_CAPTION);
                v.setTextIsSelectable(true);
                v.setLineSpacing(dp(2), 1f);
                line.addView(v, new LinearLayout.LayoutParams(0,
                        ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
                card.addView(line);
            }
            box.addView(card);
        }

        if (!r.tips.isEmpty()) {
            box.addView(sectionTitle("Подсказки для твоего телефона"));
            LinearLayout card = card(Theme.CARD_STROKE);
            for (String tip : r.tips) {
                TextView tv = new TextView(this);
                tv.setText("• " + tip);
                tv.setTextColor(Theme.DIM);
                tv.setTextSize(Ui.T_BODY);
                tv.setLineSpacing(dp(2), 1f);
                tv.setPadding(0, dp(Ui.S1), 0, dp(Ui.S1));
                card.addView(tv);
            }
            box.addView(card);
        }

        box.addView(buttons());

        TextView note = new TextView(this);
        note.setText("Проверка смотрит только сам телефон: сеть и облако для неё не нужны, "
                + "личные данные никуда не отправляются. Хочешь показать отчёт разработчику — "
                + "нажми «Копировать отчёт» и вставь его в письмо.");
        note.setTextColor(Theme.MUTED);
        note.setTextSize(Ui.T_CAPTION);
        note.setLineSpacing(dp(2), 1f);
        note.setPadding(0, dp(Ui.S3), 0, 0);
        box.addView(note);
    }

    /** Шапка: итог и время проверки. */
    private View summary(Diagnostics.Report r) {
        int color = r.worst() == Diagnostics.BAD ? Theme.DANGER
                : r.worst() == Diagnostics.WARN ? Theme.WARNING : Theme.SUCCESS;

        LinearLayout card = card(color);

        LinearLayout line = new LinearLayout(this);
        line.setOrientation(LinearLayout.HORIZONTAL);
        line.setGravity(Gravity.CENTER_VERTICAL);

        View dot = new View(this);
        GradientDrawable dg = new GradientDrawable();
        dg.setShape(GradientDrawable.OVAL);
        dg.setColor(color);
        dot.setBackground(dg);
        LinearLayout.LayoutParams dlp = new LinearLayout.LayoutParams(dp(10), dp(10));
        dlp.rightMargin = dp(Ui.S2);
        line.addView(dot, dlp);

        TextView status = new TextView(this);
        status.setText(r.status());
        status.setTextColor(Theme.TEXT);
        status.setTextSize(18f);
        status.setTypeface(Ui.medium());
        status.setLineSpacing(dp(2), 1f);
        line.addView(status, new LinearLayout.LayoutParams(0,
                ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        card.addView(line);

        TextView when = new TextView(this);
        SimpleDateFormat f = new SimpleDateFormat("dd.MM.yyyy HH:mm", Locale.US);
        when.setText("Проверено " + f.format(new Date(r.at)));
        when.setTextColor(Theme.MUTED);
        when.setTextSize(Ui.T_CAPTION);
        when.setPadding(0, dp(Ui.S2), 0, 0);
        card.addView(when);
        return card;
    }

    private void addGroup(String title, List<Diagnostics.Check> items) {
        if (items == null || items.isEmpty()) return;
        box.addView(sectionTitle(title));
        for (Diagnostics.Check c : items) box.addView(item(c));
    }

    /** Одна находка: словесный статус, заголовок, пояснение и «что сделать». */
    private View item(Diagnostics.Check c) {
        int color = c.level == Diagnostics.BAD ? Theme.DANGER
                : c.level == Diagnostics.WARN ? Theme.WARNING : Theme.SUCCESS;

        LinearLayout card = card(c.level == Diagnostics.OK ? Theme.CARD_STROKE : color);

        TextView mark = new TextView(this);
        mark.setText(c.level == Diagnostics.BAD ? "Проблема"
                : c.level == Diagnostics.WARN ? "Нужно проверить" : "В порядке");
        mark.setTextColor(color);
        mark.setTextSize(Ui.T_CAPTION);
        mark.setTypeface(Ui.medium());
        card.addView(mark);

        TextView title = new TextView(this);
        title.setText(c.title);
        title.setTextColor(Theme.TEXT);
        title.setTextSize(Ui.T_BODY);
        title.setTypeface(Ui.medium());
        title.setPadding(0, dp(Ui.S1), 0, 0);
        card.addView(title);

        if (c.detail.length() > 0) {
            TextView detail = new TextView(this);
            detail.setText(c.detail);
            detail.setTextColor(Theme.DIM);
            detail.setTextSize(Ui.T_BODY);
            detail.setLineSpacing(dp(2), 1f);
            detail.setPadding(0, dp(Ui.S2), 0, 0);
            card.addView(detail);
        }

        if (c.hint.length() > 0) {
            TextView hint = new TextView(this);
            hint.setText("Что сделать: " + c.hint);
            hint.setTextColor(color);
            hint.setTextSize(Ui.T_BODY);
            hint.setLineSpacing(dp(2), 1f);
            hint.setPadding(0, dp(Ui.S2), 0, 0);
            card.addView(hint);
        }
        return card;
    }

    private View buttons() {
        LinearLayout wrap = new LinearLayout(this);
        wrap.setOrientation(LinearLayout.VERTICAL);
        wrap.setPadding(0, dp(Ui.S3), 0, 0);

        Button again = Ui.primary(this, "Проверить ещё раз");
        again.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { refresh(); }
        });
        wrap.addView(again, actionParams());

        Button copy = Ui.secondary(this, "Копировать отчёт");
        copy.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) {
                ClipboardManager cb = (ClipboardManager) getSystemService(CLIPBOARD_SERVICE);
                cb.setPrimaryClip(ClipData.newPlainText("Диагностика ШагоСад", reportText));
                Toast.makeText(DiagnosticsActivity.this,
                        "Отчёт скопирован — можно вставить его в письмо", Toast.LENGTH_SHORT).show();
            }
        });
        wrap.addView(copy, actionParams());

        Button perm = Ui.secondary(this, "Разрешения приложения");
        perm.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) {
                try {
                    startActivity(new Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
                            Uri.parse("package:" + getPackageName())));
                } catch (Exception e) {
                    Toast.makeText(DiagnosticsActivity.this,
                            "Не удалось открыть настройки приложения. Попробуй ещё раз.",
                            Toast.LENGTH_SHORT).show();
                }
            }
        });
        wrap.addView(perm, actionParams());

        Button battery = Ui.secondary(this, "Энергосбережение");
        battery.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) {
                try {
                    // без REQUEST_IGNORE_BATTERY_OPTIMIZATIONS: показываем общий список,
                    // приложение человек выбирает сам (так же сделано в настройках)
                    startActivity(new Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS));
                } catch (Exception e) {
                    Toast.makeText(DiagnosticsActivity.this,
                            "Не удалось открыть список приложений. Попробуй ещё раз.",
                            Toast.LENGTH_SHORT).show();
                }
            }
        });
        wrap.addView(battery, actionParams());

        if (Build.VERSION.SDK_INT >= 31) {
            Button exact = Ui.secondary(this, "Точные будильники");
            exact.setOnClickListener(new View.OnClickListener() {
                @Override public void onClick(View v) {
                    try {
                        startActivity(new Intent(Settings.ACTION_REQUEST_SCHEDULE_EXACT_ALARM,
                                Uri.parse("package:" + getPackageName())));
                    } catch (Exception e) {
                        Toast.makeText(DiagnosticsActivity.this,
                                "Не удалось открыть настройки будильников. Попробуй ещё раз.",
                                Toast.LENGTH_SHORT).show();
                    }
                }
            });
            wrap.addView(exact, actionParams());
        }
        return wrap;
    }

    private LinearLayout.LayoutParams actionParams() {
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.bottomMargin = dp(Ui.S2);
        return lp;
    }

    private TextView sectionTitle(String text) {
        TextView t = new TextView(this);
        t.setText(text);
        t.setTextColor(Theme.ACCENT_SOFT);
        t.setTextSize(Ui.T_BODY);
        t.setTypeface(Ui.medium());
        t.setPadding(0, dp(Ui.S3), 0, dp(Ui.S2));
        return t;
    }

    private LinearLayout card(int stroke) {
        LinearLayout c = new LinearLayout(this);
        c.setOrientation(LinearLayout.VERTICAL);
        GradientDrawable bg = new GradientDrawable();
        bg.setCornerRadius(dp(Ui.R_MEDIUM));
        bg.setColor(Theme.SURFACE);
        bg.setStroke(dp(1), stroke);
        c.setBackground(bg);
        c.setPadding(dp(Ui.S3), dp(Ui.S3), dp(Ui.S3), dp(Ui.S3));
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.bottomMargin = dp(Ui.S2);
        c.setLayoutParams(lp);
        return c;
    }
}
