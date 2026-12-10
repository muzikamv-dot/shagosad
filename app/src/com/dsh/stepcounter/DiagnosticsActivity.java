package com.dsh.stepcounter;

import android.app.Activity;
import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.Intent;
import android.graphics.Color;
import android.graphics.Typeface;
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
        final int pad = dp(16);

        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setBackground(new GradientDrawable(GradientDrawable.Orientation.TL_BR,
                new int[]{Theme.BG_TOP, Theme.BG_BOTTOM}));
        root.setOnApplyWindowInsetsListener(new View.OnApplyWindowInsetsListener() {
            @Override public WindowInsets onApplyWindowInsets(View v, WindowInsets in) {
                v.setPadding(0, in.getSystemWindowInsetTop(), 0, in.getSystemWindowInsetBottom());
                return in;
            }
        });

        LinearLayout head = new LinearLayout(this);
        head.setOrientation(LinearLayout.HORIZONTAL);
        head.setGravity(Gravity.CENTER_VERTICAL);
        head.setPadding(pad, dp(12), pad, dp(8));

        TextView title = new TextView(this);
        title.setText("ДИАГНОСТИКА");
        title.setTextColor(Theme.ACCENT_SOFT);
        title.setTextSize(Ui.T_TITLE);
        title.setLetterSpacing(0.10f);
        title.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
        head.addView(title, new LinearLayout.LayoutParams(0,
                ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

        TextView close = new TextView(this);
        close.setText("закрыть");
        close.setTextColor(Theme.MUTED);
        close.setTextSize(12);
        close.setPadding(dp(8), dp(6), 0, dp(6));
        close.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { finish(); }
        });
        head.addView(close);
        root.addView(head);
        root.addView(Ui.divider(this));

        ScrollView scroll = new ScrollView(this);
        box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setPadding(pad, dp(10), pad, dp(28));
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
        wait.setPadding(dp(4), dp(16), dp(4), dp(16));
        TextView t = new TextView(this);
        t.setText("Проверяю телефон…");
        t.setTextColor(Theme.TEXT);
        t.setTextSize(14);
        wait.addView(t);
        TextView sub = new TextView(this);
        sub.setText("Опрашиваю счётчик шагов (три секунды), разрешения, будильники и настройки батареи.");
        sub.setTextColor(Theme.MUTED);
        sub.setTextSize(11.5f);
        sub.setPadding(0, dp(6), 0, 0);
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
                            err.setText("Не удалось проверить телефон: " + e.getClass().getSimpleName()
                                    + ". Попробуйте нажать «Проверить ещё раз».");
                            err.setTextColor(Theme.TEXT);
                            err.setTextSize(13);
                            box.addView(err);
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

        addGroup("РАЗРЕШЕНИЯ", r.perms);
        addGroup("КОГДА ПРИЛОЖЕНИЕ ОТКРЫТО", r.open);
        addGroup("КОГДА ПРИЛОЖЕНИЕ ЗАКРЫТО (В ФОНЕ)", r.closed);

        if (!r.device.isEmpty()) {
            box.addView(sectionTitle("СВЕДЕНИЯ О ТЕЛЕФОНЕ"));
            LinearLayout card = card(Theme.CARD_STROKE);
            for (String[] row : r.device) {
                LinearLayout line = new LinearLayout(this);
                line.setOrientation(LinearLayout.HORIZONTAL);
                line.setPadding(0, dp(4), 0, dp(4));

                TextView k = new TextView(this);
                k.setText(row[0]);
                k.setTextColor(Theme.MUTED);
                k.setTextSize(11.5f);
                line.addView(k, new LinearLayout.LayoutParams(dp(118),
                        ViewGroup.LayoutParams.WRAP_CONTENT));

                TextView v = new TextView(this);
                v.setText(row[1]);
                v.setTextColor(Theme.DIM);
                v.setTextSize(11.5f);
                v.setTextIsSelectable(true);
                line.addView(v, new LinearLayout.LayoutParams(0,
                        ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
                card.addView(line);
            }
            box.addView(card);
        }

        if (!r.tips.isEmpty()) {
            box.addView(sectionTitle("ПОДСКАЗКИ ДЛЯ ВАШЕГО ТЕЛЕФОНА"));
            LinearLayout card = card(Theme.CARD_STROKE);
            for (String tip : r.tips) {
                TextView tv = new TextView(this);
                tv.setText("• " + tip);
                tv.setTextColor(Theme.DIM);
                tv.setTextSize(11.5f);
                tv.setLineSpacing(dp(2), 1f);
                tv.setPadding(0, dp(3), 0, dp(3));
                card.addView(tv);
            }
            box.addView(card);
        }

        box.addView(buttons());

        TextView note = new TextView(this);
        note.setText("Проверка смотрит только сам телефон: сеть и облако для неё не нужны, "
                + "личные данные никуда не отправляются. Хотите показать отчёт разработчику — "
                + "нажмите «Копировать отчёт» и вставьте его в письмо.");
        note.setTextColor(Theme.FAINT);
        note.setTextSize(10.5f);
        note.setLineSpacing(dp(2), 1f);
        note.setPadding(dp(4), dp(14), dp(4), 0);
        box.addView(note);
    }

    /** Шапка: итог и время проверки. */
    private View summary(Diagnostics.Report r) {
        int color = r.worst() == Diagnostics.BAD ? Theme.PINK
                : r.worst() == Diagnostics.WARN ? Theme.GOLD : Theme.ACCENT;

        LinearLayout card = card(color);
        card.setPadding(dp(14), dp(12), dp(14), dp(12));

        LinearLayout line = new LinearLayout(this);
        line.setOrientation(LinearLayout.HORIZONTAL);
        line.setGravity(Gravity.CENTER_VERTICAL);

        View dot = new View(this);
        GradientDrawable dg = new GradientDrawable();
        dg.setShape(GradientDrawable.OVAL);
        dg.setColor(color);
        dot.setBackground(dg);
        LinearLayout.LayoutParams dlp = new LinearLayout.LayoutParams(dp(10), dp(10));
        dlp.rightMargin = dp(9);
        dlp.topMargin = dp(4);
        line.addView(dot, dlp);

        TextView status = new TextView(this);
        status.setText(r.status());
        status.setTextColor(Theme.TEXT);
        status.setTextSize(13.5f);
        status.setTypeface(Ui.medium());
        status.setLineSpacing(dp(2), 1f);
        line.addView(status, new LinearLayout.LayoutParams(0,
                ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        card.addView(line);

        TextView when = new TextView(this);
        SimpleDateFormat f = new SimpleDateFormat("dd.MM.yyyy HH:mm", Locale.US);
        when.setText("проверено " + f.format(new Date(r.at)));
        when.setTextColor(Theme.MUTED);
        when.setTextSize(10.5f);
        when.setPadding(0, dp(6), 0, 0);
        card.addView(when);
        return card;
    }

    private void addGroup(String title, List<Diagnostics.Check> items) {
        if (items == null || items.isEmpty()) return;
        box.addView(sectionTitle(title));
        for (Diagnostics.Check c : items) box.addView(item(c));
    }

    /** Одна находка: цветная пометка, заголовок, пояснение и «что сделать». */
    private View item(Diagnostics.Check c) {
        int color = c.level == Diagnostics.BAD ? Theme.PINK
                : c.level == Diagnostics.WARN ? Theme.GOLD : Theme.ACCENT;

        LinearLayout card = card(c.level == Diagnostics.OK ? Theme.CARD_STROKE : color);

        LinearLayout top = new LinearLayout(this);
        top.setOrientation(LinearLayout.HORIZONTAL);
        top.setGravity(Gravity.CENTER_VERTICAL);

        TextView mark = new TextView(this);
        mark.setText(c.level == Diagnostics.BAD ? "!" : c.level == Diagnostics.WARN ? "~" : "✓");
        mark.setTextColor(c.level == Diagnostics.OK ? Theme.ACCENT : color);
        mark.setTextSize(12);
        mark.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
        mark.setGravity(Gravity.CENTER);
        GradientDrawable mbg = new GradientDrawable();
        mbg.setShape(GradientDrawable.OVAL);
        mbg.setColor(Theme.CHIP);
        mbg.setStroke(dp(1), c.level == Diagnostics.OK ? Theme.CHIP_BORDER : color);
        mark.setBackground(mbg);
        LinearLayout.LayoutParams mlp = new LinearLayout.LayoutParams(dp(18), dp(18));
        mlp.rightMargin = dp(9);
        top.addView(mark, mlp);

        TextView title = new TextView(this);
        title.setText(c.title);
        title.setTextColor(Theme.TEXT);
        title.setTextSize(12.5f);
        title.setTypeface(Ui.medium());
        top.addView(title, new LinearLayout.LayoutParams(0,
                ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        card.addView(top);

        if (c.detail.length() > 0) {
            TextView detail = new TextView(this);
            detail.setText(c.detail);
            detail.setTextColor(Theme.DIM);
            detail.setTextSize(11.5f);
            detail.setLineSpacing(dp(2), 1f);
            detail.setPadding(dp(27), dp(5), 0, 0);
            card.addView(detail);
        }

        if (c.hint.length() > 0) {
            TextView hint = new TextView(this);
            hint.setText("Что сделать: " + c.hint);
            hint.setTextColor(color);
            hint.setTextSize(11f);
            hint.setLineSpacing(dp(2), 1f);
            hint.setPadding(dp(27), dp(6), 0, 0);
            card.addView(hint);
        }
        return card;
    }

    private View buttons() {
        LinearLayout wrap = new LinearLayout(this);
        wrap.setOrientation(LinearLayout.VERTICAL);
        wrap.setPadding(0, dp(16), 0, 0);

        TextView again = action("Проверить ещё раз", true);
        again.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { refresh(); }
        });
        wrap.addView(again);

        TextView copy = action("Копировать отчёт", false);
        copy.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) {
                ClipboardManager cb = (ClipboardManager) getSystemService(CLIPBOARD_SERVICE);
                cb.setPrimaryClip(ClipData.newPlainText("Диагностика ШагоСад", reportText));
                Toast.makeText(DiagnosticsActivity.this,
                        "Отчёт скопирован — можно вставить его в письмо", Toast.LENGTH_SHORT).show();
            }
        });
        wrap.addView(copy);

        TextView perm = action("Разрешения приложения", false);
        perm.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) {
                try {
                    startActivity(new Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
                            Uri.parse("package:" + getPackageName())));
                } catch (Exception e) {
                    Toast.makeText(DiagnosticsActivity.this,
                            "Не удалось открыть настройки приложения", Toast.LENGTH_SHORT).show();
                }
            }
        });
        wrap.addView(perm);

        TextView battery = action("Энергосбережение", false);
        battery.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) {
                try {
                    // без REQUEST_IGNORE_BATTERY_OPTIMIZATIONS: показываем общий список,
                    // приложение человек выбирает сам (так же сделано в настройках)
                    startActivity(new Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS));
                } catch (Exception e) {
                    Toast.makeText(DiagnosticsActivity.this,
                            "Не удалось открыть список приложений", Toast.LENGTH_SHORT).show();
                }
            }
        });
        wrap.addView(battery);

        if (Build.VERSION.SDK_INT >= 31) {
            TextView exact = action("Точные будильники", false);
            exact.setOnClickListener(new View.OnClickListener() {
                @Override public void onClick(View v) {
                    try {
                        startActivity(new Intent(Settings.ACTION_REQUEST_SCHEDULE_EXACT_ALARM,
                                Uri.parse("package:" + getPackageName())));
                    } catch (Exception e) {
                        Toast.makeText(DiagnosticsActivity.this,
                                "Не удалось открыть настройки будильников", Toast.LENGTH_SHORT).show();
                    }
                }
            });
            wrap.addView(exact);
        }
        return wrap;
    }

    /** Кнопка-строка в общем стиле приложения. */
    private TextView action(String text, boolean primary) {
        TextView b = new TextView(this);
        b.setText(text);
        b.setTextSize(12.5f);
        b.setTypeface(Ui.medium());
        b.setGravity(Gravity.CENTER);
        b.setTextColor(primary ? Theme.ON_ACCENT : Theme.TEXT);
        GradientDrawable bg = new GradientDrawable();
        bg.setCornerRadius(dp(18));
        bg.setColor(primary ? Theme.ACCENT : Theme.SURFACE);
        if (!primary) bg.setStroke(dp(1), Theme.STROKE);
        b.setBackground(bg);
        b.setPadding(dp(14), dp(12), dp(14), dp(12));
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.bottomMargin = dp(8);
        b.setLayoutParams(lp);
        b.setClickable(true);
        b.setFocusable(true);
        return b;
    }

    private TextView sectionTitle(String text) {
        TextView t = new TextView(this);
        t.setText(text);
        t.setTextColor(Theme.ACCENT_SOFT);
        t.setTextSize(Ui.T_CAPS);
        t.setLetterSpacing(0.09f);
        t.setTypeface(Ui.medium());
        t.setPadding(dp(4), dp(18), dp(4), dp(8));
        return t;
    }

    private LinearLayout card(int stroke) {
        LinearLayout c = new LinearLayout(this);
        c.setOrientation(LinearLayout.VERTICAL);
        GradientDrawable bg = new GradientDrawable();
        bg.setCornerRadius(dp(18));
        bg.setColor(Theme.SURFACE);
        bg.setStroke(dp(1), stroke);
        c.setBackground(bg);
        c.setPadding(dp(13), dp(11), dp(13), dp(11));
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.bottomMargin = dp(8);
        c.setLayoutParams(lp);
        return c;
    }
}
