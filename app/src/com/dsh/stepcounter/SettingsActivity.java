package com.dsh.stepcounter;

import android.app.Activity;
import android.app.AlarmManager;
import android.app.AlertDialog;
import android.content.ClipData;
import android.content.DialogInterface;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.pm.PackageInfo;
import android.content.pm.PackageManager;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.os.PowerManager;
import android.provider.Settings;
import android.text.InputType;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.view.WindowInsets;
import android.widget.Button;
import android.widget.CheckBox;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;

import java.io.BufferedReader;
import java.io.File;
import java.io.FileReader;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.io.OutputStream;

/** Настройки: норма, разрешения, служба, тест шагов, диагностика, сброс. */
public class SettingsActivity extends Activity {

    private static final int REQ_PERMS = 300;
    /** Почта разработчика для обратной связи. */
    static final String DEV_EMAIL = "muzikamv@gmail.com";

    private GameState game;
    private TextView diagView;
    private Button weatherButton;
    private LinearLayout testBox;
    private ScrollView scroll;

    private void chooseTheme() {
        new AlertDialog.Builder(this)
                .setTitle("Тема оформления")
                .setItems(Theme.NAMES, new DialogInterface.OnClickListener() {
                    @Override public void onClick(DialogInterface d, int which) {
                        if (which == Theme.mode()) return;
                        Theme.save(SettingsActivity.this, which);
                        // пересобираем интерфейс с нуля: цвета вкомпилированы в вью
                        // при их создании, на ходу их не поменять
                        Intent i = new Intent(SettingsActivity.this, MainActivity.class);
                        i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TASK);
                        startActivity(i);
                        finish();
                    }
                })
                .setNegativeButton("Отмена", null)
                .show();
    }

    // ---------------- резервная копия ----------------

    private static final int REQ_SAVE = 4101;
    private static final int REQ_LOAD = 4102;

    /** Сохранение через системный выбор файла: разрешений не требует, работает с 8 по 16. */
    private void backupSave() {
        Intent i = new Intent(Intent.ACTION_CREATE_DOCUMENT);
        i.addCategory(Intent.CATEGORY_OPENABLE);
        i.setType("application/json");
        i.putExtra(Intent.EXTRA_TITLE, "shagosad-" + Steps.today() + ".json");
        try {
            startActivityForResult(i, REQ_SAVE);
        } catch (Exception e) {
            Toast.makeText(this, "На телефоне нет приложения для сохранения файла",
                    Toast.LENGTH_LONG).show();
        }
    }

    private void backupLoad() {
        Intent i = new Intent(Intent.ACTION_OPEN_DOCUMENT);
        i.addCategory(Intent.CATEGORY_OPENABLE);
        i.setType("*/*");
        try {
            startActivityForResult(i, REQ_LOAD);
        } catch (Exception e) {
            Toast.makeText(this, "На телефоне нет приложения для выбора файла",
                    Toast.LENGTH_LONG).show();
        }
    }

    @Override
    protected void onActivityResult(int req, int res, Intent data) {
        super.onActivityResult(req, res, data);
        if (res != RESULT_OK || data == null || data.getData() == null) return;
        Uri uri = data.getData();

        if (req == REQ_SAVE) {
            OutputStream out = null;
            try {
                out = getContentResolver().openOutputStream(uri);
                out.write(Backup.build(this).getBytes("UTF-8"));
                Toast.makeText(this, "Копия сохранена", Toast.LENGTH_LONG).show();
            } catch (Exception e) {
                Toast.makeText(this, "Не удалось сохранить: " + e.getClass().getSimpleName(),
                        Toast.LENGTH_LONG).show();
            } finally {
                try { if (out != null) out.close(); } catch (Exception ignored) { }
            }
        } else if (req == REQ_LOAD) {
            String text = null;
            BufferedReader r = null;
            try {
                InputStream in = getContentResolver().openInputStream(uri);
                r = new BufferedReader(new InputStreamReader(in, "UTF-8"));
                StringBuilder sb = new StringBuilder();
                String line;
                while ((line = r.readLine()) != null) sb.append(line);
                text = sb.toString();
            } catch (Exception e) {
                Toast.makeText(this, "Не удалось прочитать файл", Toast.LENGTH_LONG).show();
            } finally {
                try { if (r != null) r.close(); } catch (Exception ignored) { }
            }
            if (text != null) confirmRestore(text);
        }
    }

    private void confirmRestore(final String text) {
        // если копия сделана в более новой сборке — сначала объясняем, чем это грозит
        String warn = Backup.newerBackupWarning(this, text);
        if (warn != null) {
            new AlertDialog.Builder(this)
                    .setTitle("Копия из новой версии")
                    .setMessage(warn)
                    .setPositiveButton("Всё равно восстановить",
                            new DialogInterface.OnClickListener() {
                                @Override public void onClick(DialogInterface d, int w) {
                                    restoreNow(text);
                                }
                            })
                    .setNegativeButton("Отмена", null)
                    .show();
            return;
        }
        restoreNow(text);
    }

    private void restoreNow(final String text) {
        new AlertDialog.Builder(this)
                .setTitle("Восстановить прогресс?")
                .setMessage("Текущий сад и журнал шагов будут заменены копией из файла.")
                .setPositiveButton("Восстановить", new DialogInterface.OnClickListener() {
                    @Override public void onClick(DialogInterface d, int w) {
                        int n = Backup.restore(SettingsActivity.this, text);
                        if (n < 0) {
                            Toast.makeText(SettingsActivity.this,
                                    "Файл не похож на копию ШагоСада", Toast.LENGTH_LONG).show();
                            return;
                        }
                        // чтобы за уже оплаченные шаги не начислились лейки второй раз
                        try {
                            GameState fresh = GameState.load(SettingsActivity.this);
                            int today = Steps.cachedToday(SettingsActivity.this);
                            fresh.alignWaterBaseline(today);
                            fresh.save(SettingsActivity.this);
                        } catch (Exception ignored) { }

                        // показываем, что именно легло из копии
                        try {
                            GameState check = GameState.load(SettingsActivity.this);
                            Toast.makeText(SettingsActivity.this,
                                    "Восстановлено: медалей " + check.unlocked.size()
                                            + " · очков " + check.points
                                            + " · леек " + check.water
                                            + " · цветов " + check.flowersTotal,
                                    Toast.LENGTH_LONG).show();
                        } catch (Exception ignored) { }

                        // перезапуск: в памяти остались данные до восстановления
                        Intent i = new Intent(SettingsActivity.this, MainActivity.class);
                        i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TASK);
                        startActivity(i);
                        finish();
                    }
                })
                .setNegativeButton("Отмена", null)
                .show();
    }

    private Button goalButton;
    private Button bodyButton;
    private Button themeButton;
    private Button serviceButton;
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

    private GradientDrawable rounded(int color, int radius) {
        GradientDrawable d = new GradientDrawable();
        d.setColor(color);
        d.setCornerRadius(dp(radius));
        return d;
    }

    private TextView section(String text) {
        TextView t = new TextView(this);
        t.setText(text);
        t.setTextColor(Theme.FAINT);
        t.setTextSize(Ui.T_CAPS);
        t.setLetterSpacing(0.10f);
        t.setPadding(0, dp(20), 0, dp(8));
        return t;
    }

    private Button row(String text) {
        Button b = new Button(this);
        b.setText(text);
        b.setAllCaps(false);
        b.setTextSize(14f);
        b.setTypeface(Ui.medium());
        b.setTextColor(Theme.TEXT);
        b.setGravity(Gravity.CENTER_VERTICAL | Gravity.START);
        b.setPadding(dp(16), 0, dp(16), 0);
        GradientDrawable d = new GradientDrawable();
        d.setColor(Theme.SURFACE);
        d.setCornerRadius(dp(22));
        d.setStroke(dp(1), Theme.STROKE);
        b.setBackground(d);
        b.setStateListAnimator(null);
        b.setMinHeight(0);
        b.setMinimumHeight(0);
        LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, dp(52));
        p.bottomMargin = dp(8);
        b.setLayoutParams(p);
        return b;
    }

    private View build() {
        final int pad = dp(18);

        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setBackground(new GradientDrawable(GradientDrawable.Orientation.TL_BR,
                new int[]{Theme.BG_TOP, Theme.BG_BOTTOM}));
        root.setPadding(pad, 0, pad, dp(20));
        root.setOnApplyWindowInsetsListener(new View.OnApplyWindowInsetsListener() {
            @Override public WindowInsets onApplyWindowInsets(View v, WindowInsets in) {
                v.setPadding(pad, in.getSystemWindowInsetTop() + dp(10),
                        pad, in.getSystemWindowInsetBottom());
                return in;
            }
        });

        LinearLayout head = new LinearLayout(this);
        head.setOrientation(LinearLayout.HORIZONTAL);
        head.setGravity(Gravity.CENTER_VERTICAL);
        head.setPadding(0, dp(8), 0, dp(4));

        TextView title = new TextView(this);
        title.setText("НАСТРОЙКИ");
        title.setTextColor(Theme.ACCENT_SOFT);
        title.setTextSize(Ui.T_TITLE);
        title.setLetterSpacing(0.10f);
        title.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
        head.addView(title, new LinearLayout.LayoutParams(0,
                ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

        TextView back = new TextView(this);
        back.setText("закрыть");
        back.setTextColor(Theme.MUTED);
        back.setTextSize(12);
        back.setPadding(dp(10), dp(6), 0, dp(6));
        back.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { finish(); }
        });
        head.addView(back);
        root.addView(head);
        root.addView(Ui.divider(this));

        scroll = new ScrollView(this);
        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);

        // ИГРА
        box.addView(section("ИГРА"));
        goalButton = row("Норма шагов в день: " + game.goal);
        goalButton.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { editGoal(); }
        });
        box.addView(goalButton);

        // рост, вес, пол и калории — в одном окне: так понятнее, чем три отдельные строки
        bodyButton = row(bodySummary());
        bodyButton.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { editBody(); }
        });
        box.addView(bodyButton);

        themeButton = row("Тема: " + Theme.name());
        themeButton.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { chooseTheme(); }
        });
        box.addView(themeButton);

        // как рисуется кольцо шагов на главной: плоское / объём / текстура / 3D

        Button reset = row("Сбросить прогресс");
        reset.setTextColor(0xFFFF9A8A);
        reset.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { confirmReset(); }
        });
        box.addView(reset);

        // РАЗРЕШЕНИЯ
        box.addView(section("РАЗРЕШЕНИЯ"));
        Button perm = row("Доступ к шагам и уведомления");
        perm.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { askPermissions(); }
        });
        box.addView(perm);

        Button exact = row("Точные будильники: "
                + (AlarmScheduler.exactAllowed(this) ? "разрешены" : "нет"));
        exact.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { openExactAlarmSettings(); }
        });
        box.addView(exact);

        Button battery = row("Энергосбережение: "
                + (AlarmScheduler.batteryUnrestricted(this) ? "без ограничений" : "ограничено"));
        battery.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { openBatterySettings(); }
        });
        box.addView(battery);

        // ПОМОЩЬ: одна кнопка для всех — проверить, что мешает шагам,
        // и показать отчёт по телефону (датчик, разрешения, будильники, батарея)
        box.addView(section("ПОМОЩЬ"));
        Button diag = row("Диагностика проблем");
        diag.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) {
                startActivity(new Intent(SettingsActivity.this, DiagnosticsActivity.class));
            }
        });
        box.addView(diag);

        TextView diagHint = new TextView(this);
        diagHint.setText("Проверит счётчик шагов, разрешения, будильники и настройки батареи — "
                + "и покажет, что на этом телефоне мешает считать шаги.");
        diagHint.setTextColor(Theme.FAINT);
        diagHint.setTextSize(11f);
        diagHint.setLineSpacing(dp(2), 1f);
        diagHint.setPadding(dp(16), 0, dp(16), dp(4));
        box.addView(diagHint);

        // ДАННЫЕ
        box.addView(section("ДАННЫЕ"));
        Button saveCopy = row("Сохранить копию прогресса");
        saveCopy.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { backupSave(); }
        });
        box.addView(saveCopy);

        Button loadCopy = row("Восстановить из копии");
        loadCopy.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { backupLoad(); }
        });
        box.addView(loadCopy);



        // ТЕСТ (скрыт, открывается 7 тапами по версии)
        final LinearLayout testBoxRef = new LinearLayout(this);
        testBox = testBoxRef;
        testBox.setOrientation(LinearLayout.VERTICAL);
        testBox.setVisibility(View.GONE);
        testBox.addView(section("ТЕСТ И ДИАГНОСТИКА"));

        // Личная рамка «Разработчик»: в магазине её нет, надеть можно только отсюда
        // и только на телефоне владельца проекта (проверка по ANDROID_ID).
        if (Shop.devFrameMine(this)) {
            final Button devFrame = row(devFrameLabel());
            devFrame.setOnClickListener(new View.OnClickListener() {
                @Override public void onClick(View v) {
                    if (game.avatarFrame == Shop.DEV_FRAME) {
                        game.unequipDevFrame(SettingsActivity.this);
                        Toast.makeText(SettingsActivity.this,
                                "Рамка «Разработчик» снята", Toast.LENGTH_SHORT).show();
                    } else if (game.equipDevFrame(SettingsActivity.this)) {
                        Toast.makeText(SettingsActivity.this,
                                "Рамка «Разработчик» надета", Toast.LENGTH_SHORT).show();
                    } else {
                        Toast.makeText(SettingsActivity.this,
                                "Рамка доступна только на телефоне владельца",
                                Toast.LENGTH_SHORT).show();
                    }
                    devFrame.setText(devFrameLabel());
                }
            });
            testBox.addView(devFrame);
        }

        // новогодний ивент: афиша, включение и сброс — только в меню разработчика
        testBox.addView(section("НОВЫЙ ГОД"));
        final Button decorBtn = row(decorLabel());
        testBox.addView(decorBtn);
        decorBtn.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) {
                boolean now = !NewYearDecor.enabled(SettingsActivity.this);
                NewYearDecor.setAlways(SettingsActivity.this, now);
                decorBtn.setText(decorLabel());
                Toast.makeText(SettingsActivity.this,
                        now ? "Оформление включено (нужен перезапуск)"
                           : "Оформление только по датам (нужен перезапуск)",
                        Toast.LENGTH_SHORT).show();
            }
        });
        // РАЗРАБОТКА (для владельца): принудительно показать афишу или включить ивент

        final Button promoBtn = row(promoLabel());
        testBox.addView(promoBtn);
        promoBtn.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) {
                SharedPreferences p = getSharedPreferences(Steps.PREFS, MODE_PRIVATE);
                boolean now = !p.getBoolean(NewYear.PREF_FORCE_PROMO, false);
                p.edit().putBoolean(NewYear.PREF_FORCE_PROMO, now).apply();
                promoBtn.setText(promoLabel());
                Toast.makeText(SettingsActivity.this,
                        now ? "Афиша включена" : "Афиша выключена", Toast.LENGTH_SHORT).show();
            }
        });

        final Button eventBtn = row(eventLabel());
        testBox.addView(eventBtn);
        eventBtn.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) {
                SharedPreferences p = getSharedPreferences(Steps.PREFS, MODE_PRIVATE);
                boolean now = !p.getBoolean(NewYear.PREF_FORCE_EVENT, false);
                p.edit().putBoolean(NewYear.PREF_FORCE_EVENT, now).apply();
                eventBtn.setText(eventLabel());
                Toast.makeText(SettingsActivity.this,
                        now ? "Ивент включён" : "Ивент считается по датам", Toast.LENGTH_SHORT).show();
            }
        });

        Button nyReset = row("Сбросить новогодний ивент (тест)");
        nyReset.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) {
                new AlertDialog.Builder(SettingsActivity.this)
                        .setTitle("Новогодний ивент")
                        .setMessage("Открытые окошки адвента закроются, подарки под ёлкой вернутся в коробки,\n"
                                + "украшения с ёлки вернутся в коробку. Обычный прогресс (цветы, шаги, открытки) "
                                + "не тронется. Выданные подарки предметами остаются.")
                        .setPositiveButton("Сбросить", new DialogInterface.OnClickListener() {
                            @Override public void onClick(DialogInterface d, int w) {
                                game.nyMask = 0;
                                game.nyGifts = 0;
                                game.nyPlaced = "";
                                game.nyCard = false;
                                game.save(SettingsActivity.this);
                                Toast.makeText(SettingsActivity.this,
                                        "Новогодний ивент сброшен", Toast.LENGTH_SHORT).show();
                            }
                        })
                        .setNegativeButton("Отмена", null)
                        .show();
            }
        });
        testBox.addView(nyReset);

        Button weatherDev = row(weatherLabel());
        weatherDev.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { cycleWeather(); weatherDev.setText(weatherLabel()); }
        });
        testBox.addView(weatherDev);

        boolean serviceOn = Steps.serviceEnabled(this);
        serviceButton = row("Живое уведомление: " + (serviceOn ? "включено" : "выключено"));
        serviceButton.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { toggleService(); }
        });
        testBox.addView(serviceButton);

        Button manual = row("Начислить шаги вручную");
        manual.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { askManual(); }
        });
        testBox.addView(manual);

        // состояние датчика: значение счётчика, сегодняшние шаги, батчинг, разрешение
        Button check = row("Состояние датчика шагов");
        check.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { runDiag(); }
        });
        testBox.addView(check);

        // сам журнал датчика: что реально накопилось в journal.txt
        Button journal = row("Журнал шагов (содержимое)");
        journal.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { showJournal(); }
        });
        testBox.addView(journal);

        Button export = row("Выгрузить журнал шагов в файл");
        export.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { exportJournal(); }
        });
        testBox.addView(export);

        // проверка сцены: посмотреть утро/день/вечер/ночь, не дожидаясь часов
        final Button hourTest = row(hourTestLabel());
        hourTest.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) {
                SharedPreferences p = getSharedPreferences(Steps.PREFS, MODE_PRIVATE);
                float cur = p.getFloat(DayPhase.PREF_HOUR, -1f);
                float next;
                if (cur < 0f) next = 7f;
                else if (cur < 10f) next = 13f;
                else if (cur < 16f) next = 19f;
                else if (cur < 21f) next = 23f;
                else next = -1f;
                p.edit().putFloat(DayPhase.PREF_HOUR, next).apply();
                hourTest.setText(hourTestLabel());
            }
        });
        testBox.addView(hourTest);

        // состояние погоды: реальные данные, кэш и ручное обновление
        final Button weatherStatus = row(weatherStatusLabel());
        weatherStatus.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) {
                weatherStatus.setText("Обновляю погоду…");
                new Thread(new Runnable() {
                    @Override public void run() {
                        final boolean ok = Weather.refreshNow(SettingsActivity.this);
                        ui.post(new Runnable() {
                            @Override public void run() {
                                weatherStatus.setText(weatherStatusLabel());
                                weatherButton.setText(weatherLabel());
                                Toast.makeText(SettingsActivity.this,
                                        ok ? "Погода обновлена"
                                                : "Не удалось: " + Weather.note(SettingsActivity.this),
                                        Toast.LENGTH_LONG).show();
                            }
                        });
                    }
                }, "weather-manual").start();
            }
        });
        testBox.addView(weatherStatus);

        // тест внешнего вида кольца: показать его без прогресса
        Button ringZero = row(ringZeroLabel());
        ringZero.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) {
                boolean now = !getSharedPreferences(Steps.PREFS, MODE_PRIVATE)
                        .getBoolean("ring_test_zero", false);
                getSharedPreferences(Steps.PREFS, MODE_PRIVATE).edit()
                        .putBoolean("ring_test_zero", now).apply();
                startActivity(new Intent(SettingsActivity.this, MainActivity.class));
                finish();
            }
        });
        testBox.addView(ringZero);

        // почему (не) появился сорняк: видно серию пропусков, заморозку и шаги за вчера
        Button weedsInfo = row(weedsDiagnostic());
        weedsInfo.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) {
                Toast.makeText(SettingsActivity.this, weedsDiagnostic(), Toast.LENGTH_LONG).show();
            }
        });
        testBox.addView(weedsInfo);

        // расход бесплатных лимитов Яндекса: свежие цифры с сервера
        Button limits = row("Лимиты Яндекс Облака: показать");
        limits.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { showCloudLimits(); }
        });
        testBox.addView(limits);

        // посмотреть награждение ещё раз, не зарабатывая медаль
        Button achAgain = row("Показать награды заново (тест)");
        achAgain.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) {
                getSharedPreferences(Steps.PREFS, MODE_PRIVATE)
                        .edit().remove(Achievements.PREF_SHOWN).apply();
                Toast.makeText(SettingsActivity.this,
                        "Награды покажутся при следующем запуске", Toast.LENGTH_LONG).show();
            }
        });
        testBox.addView(achAgain);

        // Обучение показывается один раз; чтобы посмотреть его снова или проверить
        // галочку «больше не показывать», сбрасываем флаг и открываем экран
        Button again = row("Показать обучение заново");
        again.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) {
                getSharedPreferences(Steps.PREFS, MODE_PRIVATE).edit()
                        .putBoolean("onboarding_off", false).apply();
                startActivity(new Intent(SettingsActivity.this, OnboardingActivity.class));
            }
        });
        testBox.addView(again);

        // для проверки сорняков и увядания без ожидания дней
        // самопроверка заморозки: применяет садовника, пробует «пропуск» и откатывает всё назад
        Button checkFreeze = row("Проверить заморозку (тест)");
        checkFreeze.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { checkFreeze(); }
        });
        testBox.addView(checkFreeze);

        Button skipDay = row("Смоделировать пропуск дня (тест)");
        skipDay.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) {
                game.simulateMiss();
                game.save(SettingsActivity.this);
                String msg = game.withered ? "Цветок засох" : "Сорняков: " + game.weeds;
                Toast.makeText(SettingsActivity.this, msg, Toast.LENGTH_SHORT).show();
            }
        });
        testBox.addView(skipDay);

        // проверка магазина и инструментов без недели ходьбы
        Button addPoints = row("Начислить 1000 очков (тест)");
        addPoints.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) {
                game.earn(1000);
                game.save(SettingsActivity.this);
                Toast.makeText(SettingsActivity.this,
                        "Очков теперь: " + game.points, Toast.LENGTH_SHORT).show();
            }
        });
        testBox.addView(addPoints);

        // вода: чтобы проверять сад и рост редких цветов без недели ходьбы
        // убрать воду, выданную для скриншотов
        Button waterZero = row("Вода: сбросить в 0 (тест)");
        waterZero.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) {
                game.water = 0;
                game.save(SettingsActivity.this);
                Toast.makeText(SettingsActivity.this, "Вода: 0 леек", Toast.LENGTH_SHORT).show();
            }
        });
        testBox.addView(waterZero);

        Button addWater10 = row("Начислить 10 леек (тест)");
        addWater10.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) {
                game.water += 10;
                game.save(SettingsActivity.this);
                Toast.makeText(SettingsActivity.this,
                        "Леек теперь: " + game.water, Toast.LENGTH_SHORT).show();
            }
        });
        testBox.addView(addWater10);

        // садовник бесплатно: проверять заморозку, не тратя очки владельца
        Button giveGardener = row("Выдать садовника (тест)");
        giveGardener.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) {
                game.gardeners++;
                game.save(SettingsActivity.this);
                Toast.makeText(SettingsActivity.this,
                        "Садовников в инвентаре: " + game.gardeners,
                        Toast.LENGTH_SHORT).show();
            }
        });
        testBox.addView(giveGardener);

        // снять заморозку: чтобы тестовый лёд не висел до полуночи
        Button unfreeze = row("Снять заморозку (тест)");
        unfreeze.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) {
                game.frozenDay = "";
                game.bonusDay = "";
                game.save(SettingsActivity.this);
                Toast.makeText(SettingsActivity.this, "Заморозка снята", Toast.LENGTH_SHORT).show();
            }
        });
        testBox.addView(unfreeze);

        Button addWater100 = row("Начислить 100 леек (тест)");
        addWater100.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) {
                game.water += 100;
                game.save(SettingsActivity.this);
                Toast.makeText(SettingsActivity.this,
                        "Леек теперь: " + game.water, Toast.LENGTH_SHORT).show();
            }
        });
        testBox.addView(addWater100);

        // выдать конкретное редкое семечко: чтобы проверять инвентарь и не тратить очки
        for (final int rareId : Rare.ALL) {
            Button giveRare = row("Выдать семечко: " + Rare.name(rareId) + " (тест)");
            giveRare.setOnClickListener(new View.OnClickListener() {
                @Override public void onClick(View v) {
                    game.buyRareSeed(rareId);   // бесплатно, кладёт в инвентарь
                    game.save(SettingsActivity.this);
                    Toast.makeText(SettingsActivity.this,
                            "Семечек в инвентаре: " + game.rareSeedsTotal(),
                            Toast.LENGTH_SHORT).show();
                }
            });
            testBox.addView(giveRare);
        }


        // для проверки самого сброса: подтверждение словом СБРОС мешает
        // автоматическим прогонам и клавиатурам без кириллицы
        Button hardReset = row("Сброс прогресса (тест, без подтверждения)");
        hardReset.setTextColor(0xFFFF9A8A);
        hardReset.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { doReset(); }
        });
        testBox.addView(hardReset);

        diagView = new TextView(this);
        diagView.setText("Датчик ещё не проверялся");
        diagView.setTextColor(Theme.FAINT);
        diagView.setTextSize(10);
        diagView.setLineSpacing(dp(3), 1f);
        diagView.setTextIsSelectable(true);
        diagView.setPadding(dp(4), dp(4), dp(4), dp(8));
        testBox.addView(diagView);

        // О ПРИЛОЖЕНИИ
        box.addView(section("О ПРИЛОЖЕНИИ"));

        Button privacy = row("Политика конфиденциальности");
        privacy.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) {
                startActivity(new Intent(SettingsActivity.this, PrivacyActivity.class));
            }
        });
        box.addView(privacy);

        Button consent = row("Отозвать согласие на обработку данных");
        consent.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { askRevokeConsent(); }
        });
        box.addView(consent);

        Button changelog = row("История изменений");
        changelog.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) {
                startActivity(new Intent(SettingsActivity.this, ChangelogActivity.class));
            }
        });
        box.addView(changelog);

        // Связь с разработчиком: открываем почтовое приложение с готовым письмом,
        // а если его нет — показываем адрес и копируем в буфер.
        Button contact = row("Связаться с разработчиком");
        contact.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { contactDeveloper(); }
        });
        box.addView(contact);

        TextView version = new TextView(this);
        // пока идёт альфа-тест, версия помечается суффиксом -alpha (см. манифест)
        String tag = versionName();
        boolean alpha = tag != null && tag.toLowerCase(java.util.Locale.US).contains("alpha");
        version.setText("ШагоСад · версия " + tag + " (" + versionCode() + ")"
                + (alpha ? " · альфа-тест" : ""));
        version.setTextColor(Theme.FAINT);
        version.setTextSize(10);
        version.setPadding(0, dp(10), 0, dp(10));
        version.setOnClickListener(new View.OnClickListener() {
            private int taps = 0;
            @Override public void onClick(View v) {
                taps++;
                if (taps >= 5) {
                    testBox.setVisibility(View.VISIBLE);
                    Toast.makeText(SettingsActivity.this,
                            "Тестовые инструменты открыты", Toast.LENGTH_SHORT).show();
                    v.setEnabled(false);
                } else if (taps >= 3) {
                    Toast.makeText(SettingsActivity.this,
                            "Ещё " + (5 - taps) + " до тестовых инструментов",
                            Toast.LENGTH_SHORT).show();
                }
            }
        });
        box.addView(version);
        box.addView(testBox);

        scroll.addView(box, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        root.addView(scroll, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f));
        return root;
    }

    // ---------------- действия ----------------

    /** Короткая строка о параметрах тела для настроек. */
    private String bodySummary() {
        int h = Steps.prefs(this).getInt("height_cm", 170);
        int w = Steps.weightKg(this);
        String sex = game.sex == 1 ? "мужской" : game.sex == 2 ? "женский" : "пол не указан";
        String cal = Steps.showCalories(this) ? "калории видны" : "калории скрыты";
        return "Параметры тела: " + h + " см · " + w + " кг · " + sex + " · " + cal;
    }

    /** Одно окно: рост, вес, пол и показ калорий. */
    private void editBody() {
        LinearLayout col = new LinearLayout(this);
        col.setOrientation(LinearLayout.VERTICAL);
        col.setPadding(dp(18), dp(8), dp(18), dp(4));

        TextView hHint = new TextView(this);
        hHint.setText("Рост, см (нужен для расстояния)");
        hHint.setTextSize(11f);
        hHint.setTextColor(Theme.MUTED);
        col.addView(hHint);

        final EditText hInput = new EditText(this);
        hInput.setInputType(android.text.InputType.TYPE_CLASS_NUMBER);
        hInput.setText(String.valueOf(Steps.prefs(this).getInt("height_cm", 170)));
        col.addView(hInput);

        TextView wHint = new TextView(this);
        wHint.setText("Вес, кг (для оценки калорий)");
        wHint.setTextSize(11f);
        wHint.setTextColor(Theme.MUTED);
        col.addView(wHint);

        final EditText wInput = new EditText(this);
        wInput.setInputType(android.text.InputType.TYPE_CLASS_NUMBER);
        wInput.setText(String.valueOf(Steps.weightKg(this)));
        col.addView(wInput);

        TextView sHint = new TextView(this);
        sHint.setText("Пол (тоже для калорий)");
        sHint.setTextSize(11f);
        sHint.setTextColor(Theme.MUTED);
        sHint.setPadding(0, dp(8), 0, 0);
        col.addView(sHint);

        final String[] sexNames = {"не указан", "мужской", "женский"};
        final int[] sex = {Math.max(0, Math.min(2, game.sex))};
        final Button sexPick = new Button(this);
        sexPick.setText(sexNames[sex[0]]);
        sexPick.setAllCaps(false);
        sexPick.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) {
                sex[0] = (sex[0] + 1) % 3;
                sexPick.setText(sexNames[sex[0]]);
            }
        });
        col.addView(sexPick);

        final CheckBox cal = new CheckBox(this);
        cal.setText("Показывать калории");
        cal.setChecked(Steps.showCalories(this));
        col.addView(cal);

        new AlertDialog.Builder(this)
                .setTitle("Параметры тела")
                .setView(col)
                .setPositiveButton("Сохранить", new DialogInterface.OnClickListener() {
                    @Override public void onClick(DialogInterface d, int w) {
                        int h = parseOr(hInput.getText().toString(), 170);
                        h = Math.max(120, Math.min(220, h));
                        int kg = parseOr(wInput.getText().toString(), 70);
                        kg = Math.max(30, Math.min(200, kg));
                        Steps.prefs(SettingsActivity.this).edit()
                                .putInt("height_cm", h)
                                .putInt("weight_kg", kg)
                                .putBoolean("show_calories", cal.isChecked())
                                .apply();
                        game.sex = sex[0];
                        game.save(SettingsActivity.this);
                        bodyButton.setText(bodySummary());
                    }
                })
                .setNegativeButton("Отмена", null)
                .show();
    }

    private static int parseOr(String text, int fallback) {
        try {
            return Integer.parseInt(text.trim());
        } catch (Exception e) {
            return fallback;
        }
    }

    private void editGoal() {
        final EditText input = new EditText(this);
        input.setInputType(InputType.TYPE_CLASS_NUMBER);
        input.setText(String.valueOf(game.goal));
        input.setTextColor(Theme.TEXT);

        new AlertDialog.Builder(this)
                .setTitle("Норма шагов в день")
                .setView(input)
                .setPositiveButton("Сохранить", new DialogInterface.OnClickListener() {
                    @Override public void onClick(DialogInterface d, int w) {
                        try {
                            int g = Integer.parseInt(input.getText().toString().trim());
                            if (g < 1000 || g > 100000) return;
                            game.setGoal(g);
                            game.save(SettingsActivity.this);
                            getSharedPreferences(Steps.PREFS, MODE_PRIVATE)
                                    .edit().putInt("goal", g).apply();
                            goalButton.setText("Норма шагов в день: " + g);
                        } catch (Exception ignored) { }
                    }
                })
                .setNegativeButton("Отмена", null)
                .show();
    }

    private void editWeight() {
        final EditText input = new EditText(this);
        input.setInputType(InputType.TYPE_CLASS_NUMBER);
        input.setText(String.valueOf(Steps.weightKg(this)));
        input.setTextColor(Theme.TEXT);

        new AlertDialog.Builder(this)
                .setTitle("Вес, кг (для калорий)")
                .setView(input)
                .setPositiveButton("Сохранить", new DialogInterface.OnClickListener() {
                    @Override public void onClick(DialogInterface d, int w) {
                        try {
                            int kg = Integer.parseInt(input.getText().toString().trim());
                            if (kg < 30 || kg > 200) return;
                            Steps.prefs(SettingsActivity.this).edit()
                                    .putInt("weight_kg", kg).apply();
                            if (bodyButton != null) bodyButton.setText(bodySummary());
                        } catch (Exception ignored) { }
                    }
                })
                .setNegativeButton("Отмена", null)
                .show();
    }

    private void toggleCalories() {
        boolean on = Steps.showCalories(this);
        if (!on) {
            // включаем только через честное предупреждение
            new AlertDialog.Builder(this)
                    .setTitle("Калории — это оценка")
                    .setMessage("Расход считается по весу и шагам, без темпа, рельефа и возраста.\n\n"
                            + "Ошибка бывает заметной: считать калории точными нельзя. "
                            + "В приложении такие цифры всегда будут с «≈».\n\nВключить?")
                    .setPositiveButton("Включить", new DialogInterface.OnClickListener() {
                        @Override public void onClick(DialogInterface d, int w) {
                            Steps.prefs(SettingsActivity.this).edit()
                                    .putBoolean("show_calories", true).apply();
                            if (bodyButton != null) bodyButton.setText(bodySummary());
                        }
                    })
                    .setNegativeButton("Не надо", null)
                    .show();
        } else {
            Steps.prefs(this).edit().putBoolean("show_calories", false).apply();
            if (bodyButton != null) bodyButton.setText(bodySummary());
        }
    }
    private void editHeight() {
        final EditText input = new EditText(this);
        input.setInputType(InputType.TYPE_CLASS_NUMBER);
        input.setText(String.valueOf(Steps.prefs(this).getInt("height_cm", 170)));
        input.setTextColor(Theme.TEXT);

        new AlertDialog.Builder(this)
                .setTitle("Рост, см (для расстояния)")
                .setView(input)
                .setPositiveButton("Сохранить", new DialogInterface.OnClickListener() {
                    @Override public void onClick(DialogInterface d, int w) {
                        try {
                            int h = Integer.parseInt(input.getText().toString().trim());
                            if (h < 120 || h > 220) return;
                            Steps.prefs(SettingsActivity.this).edit()
                                    .putInt("height_cm", h).apply();
                            if (bodyButton != null) bodyButton.setText(bodySummary());
                        } catch (Exception ignored) { }
                    }
                })
                .setNegativeButton("Отмена", null)
                .show();
    }

    private void confirmReset() {
        new AlertDialog.Builder(this)
                .setTitle("Сбросить прогресс?")
                .setMessage("Будут стёрты:\n\n"
                        + "• выращенный цветок и его стадия\n"
                        + "• вода и очки\n"
                        + "• серия дней\n"
                        + "• вся коллекция и букет\n"
                        + "• все собранные открытки\n"
                        + "• все достижения и медали\n"
                        + "• купленные рамки\n"
                        + "• имя и аватар (фото)\n"
                        + "• историю шагов за неделю\n"
                        + "• ручные шаги (тестовые)\n\n"
                        + "Останутся: норма шагов и настройки (тема, служба, напоминание).\n\n"
                        + "Действие необратимо.")
                .setPositiveButton("Продолжить", new DialogInterface.OnClickListener() {
                    @Override public void onClick(DialogInterface d, int w) { secondConfirm(); }
                })
                .setNegativeButton("Отмена", null)
                .show();
    }

    private void secondConfirm() {
        final EditText input = new EditText(this);
        input.setHint("напишите СБРОС");
        input.setTextColor(Theme.TEXT);
        input.setHintTextColor(Theme.FAINT);
        input.setGravity(Gravity.CENTER);

        final AlertDialog dialog = new AlertDialog.Builder(this)
                .setTitle("Последнее подтверждение")
                .setMessage("Чтобы стереть прогресс, введите слово СБРОС заглавными буквами.")
                .setView(input)
                .setPositiveButton("Стереть", null)
                .setNegativeButton("Отмена", null)
                .create();

        dialog.setOnShowListener(new DialogInterface.OnShowListener() {
            @Override public void onShow(DialogInterface d) {
                final Button ok = dialog.getButton(AlertDialog.BUTTON_POSITIVE);
                ok.setEnabled(false);
                ok.setTextColor(Theme.MUTED);
                input.addTextChangedListener(new android.text.TextWatcher() {
                    @Override public void beforeTextChanged(CharSequence s, int a, int b, int c) { }
                    @Override public void onTextChanged(CharSequence s, int a, int b, int c) { }
                    @Override public void afterTextChanged(android.text.Editable e) {
                        boolean match = e.toString().trim().equals("СБРОС");
                        ok.setEnabled(match);
                        ok.setTextColor(match ? Color.parseColor("#FF8A7A")
                                : Theme.MUTED);
                    }
                });
                ok.setOnClickListener(new View.OnClickListener() {
                    @Override public void onClick(View v) {
                        doReset();
                        dialog.dismiss();
                    }
                });
            }
        });
        dialog.show();
    }

    private void doReset() {
        game.resetProgress();
        game.ensureIdentity();   // новый ник «Садовник #NNNN» и дата старта — сегодня
        game.gameVersion = GameState.GAME_VERSION;
        game.save(SettingsActivity.this);
        // фото аватара тоже убираем: после полного сброса профиль должен быть чистым
        try {
            java.io.File av = new java.io.File(getFilesDir(), "avatar.png");
            if (av.exists()) av.delete();
        } catch (Exception ignored) { }
        // журнал шагов тоже стираем: иначе недельный график остаётся,
        // хотя «Шагов всего 0» — сброс выглядел недоделанным
        Steps.clearJournal(SettingsActivity.this);
        Steps.prefs(SettingsActivity.this).edit()
                .putInt("manual_steps", 0)
                .putString("manual_day", Steps.today())
                .apply();
        Toast.makeText(SettingsActivity.this, "Прогресс сброшен", Toast.LENGTH_SHORT).show();
    }

    private void openExactAlarmSettings() {
        if (Build.VERSION.SDK_INT < 31) {
            Toast.makeText(this, "Точные будильники на этой версии Android не нужны",
                    Toast.LENGTH_SHORT).show();
            return;
        }
        try {
            startActivity(new Intent(Settings.ACTION_REQUEST_SCHEDULE_EXACT_ALARM,
                    Uri.parse("package:" + getPackageName())));
        } catch (Exception e) {
            Toast.makeText(this, "Не удалось открыть настройки будильников",
                    Toast.LENGTH_SHORT).show();
        }
    }

    private void openBatterySettings() {
        try {
            // без разрешения REQUEST_IGNORE_BATTERY_OPTIMIZATIONS:
            // показываем общий список, пользователь выбирает приложение сам
            startActivity(new Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS));
        } catch (Exception e) {
            try {
                startActivity(new Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
                        Uri.parse("package:" + getPackageName())));
            } catch (Exception ignored) { }
        }
    }

    private void askPermissions() {
        java.util.List<String> need = new java.util.ArrayList<>();
        if (Build.VERSION.SDK_INT >= 29
                && checkSelfPermission("android.permission.ACTIVITY_RECOGNITION")
                   != PackageManager.PERMISSION_GRANTED) {
            need.add("android.permission.ACTIVITY_RECOGNITION");
        }
        if (Build.VERSION.SDK_INT >= 33
                && checkSelfPermission("android.permission.POST_NOTIFICATIONS")
                   != PackageManager.PERMISSION_GRANTED) {
            need.add("android.permission.POST_NOTIFICATIONS");
        }
        if (need.isEmpty()) {
            Toast.makeText(this, "Все разрешения уже выданы", Toast.LENGTH_SHORT).show();
            return;
        }
        requestPermissions(need.toArray(new String[0]), REQ_PERMS);
    }

    /** Подпись кнопки оформления для теста. */
    private String decorLabel() {
        return "Новогоднее оформление: " + (NewYearDecor.enabled(this) ? "включено" : "по датам");
    }
    /** Подпись кнопки афиши для теста. */
    private String promoLabel() {
        boolean on = getSharedPreferences(Steps.PREFS, MODE_PRIVATE)
                .getBoolean(NewYear.PREF_FORCE_PROMO, false);
        return "Реклама ивента: " + (on ? "включена" : "по датам");
    }

    /** Подпись кнопки ивента для теста. */
    private String eventLabel() {
        boolean on = getSharedPreferences(Steps.PREFS, MODE_PRIVATE)
                .getBoolean(NewYear.PREF_FORCE_EVENT, false);
        return "Новогодний ивент: " + (on ? "включён" : "по датам");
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
        serviceButton.setText("Живое уведомление: " + (next ? "включено" : "выключено"));
    }

    private void askManual() {
        final EditText input = new EditText(this);
        input.setInputType(InputType.TYPE_CLASS_NUMBER);
        input.setHint("например 10000");
        input.setTextColor(Theme.TEXT);

        new AlertDialog.Builder(this)
                .setTitle("Начислить шаги")
                .setMessage("Для теста: шаги добавятся к сегодняшним и дадут воду.")
                .setView(input)
                .setPositiveButton("Добавить", new DialogInterface.OnClickListener() {
                    @Override public void onClick(DialogInterface d, int w) {
                        try {
                            int add = Integer.parseInt(input.getText().toString().trim());
                            SharedPreferences p = getSharedPreferences(Steps.PREFS, MODE_PRIVATE);
                            p.edit().putInt("manual_steps", p.getInt("manual_steps", 0) + add).apply();
                            Toast.makeText(SettingsActivity.this, "Добавлено", Toast.LENGTH_SHORT).show();
                        } catch (Exception ignored) { }
                    }
                })
                .setNeutralButton("Сбросить", new DialogInterface.OnClickListener() {
                    @Override public void onClick(DialogInterface d, int w) {
                        getSharedPreferences(Steps.PREFS, MODE_PRIVATE)
                                .edit().putInt("manual_steps", 0).apply();
                    }
                })
                .setNegativeButton("Отмена", null)
                .show();
    }

    /** Погода в саду: авто → ясно → облачно → дождь → снег → авто. */
    private void cycleWeather() {
        SharedPreferences p = getSharedPreferences(Steps.PREFS, MODE_PRIVATE);
        int next = DayPhase.nextWeather(p.getInt(DayPhase.PREF_WEATHER, DayPhase.WEATHER_AUTO));
        p.edit().putInt(DayPhase.PREF_WEATHER, next).apply();
        weatherButton.setText(weatherLabel());
        if (next == DayPhase.WEATHER_AUTO) Weather.refreshAsync(this);
        Toast.makeText(this, "Погода в саду: " + DayPhase.weatherName(next),
                Toast.LENGTH_SHORT).show();
    }

    /** Подпись строки личной рамки «Разработчик» в меню разработчика. */
    private String devFrameLabel() {
        return game.avatarFrame == Shop.DEV_FRAME
                ? "Личная рамка «Разработчик»: снять"
                : "Личная рамка «Разработчик»: надеть";
    }

    private String weatherLabel() {
        int pref = DayPhase.weatherPref(this);
        if (pref != DayPhase.WEATHER_AUTO) {
            return "Погода в саду: " + DayPhase.weatherName(pref);
        }
        if (Weather.hasData(this)) {
            return "Погода в саду: реальная — " + Weather.describe(Weather.code(this));
        }
        return "Погода в саду: авто (нет данных)";
    }

    /** Отзыв согласия: предупреждаем, что игра закроется и спросит согласие заново. */
    private void askRevokeConsent() {
        new android.app.AlertDialog.Builder(this)
                .setTitle("Отозвать согласие?")
                .setMessage("Игра закроется и при следующем запуске снова спросит согласие. "
                        + "Прогресс и цветы на телефоне останутся, но рейтинги и друзья "
                        + "не будут работать, пока согласие не дашь снова.")
                .setPositiveButton("Отозвать", new android.content.DialogInterface.OnClickListener() {
                    @Override public void onClick(android.content.DialogInterface d, int w) {
                        ConsentActivity.setAgreed(SettingsActivity.this, false);
                        finishAffinity();
                    }
                })
                .setNegativeButton("Отмена", null)
                .show();
    }

    /**
     * Самопроверка заморозки: применяем садовника, «промахиваем» день и смотрим,
     * что сорняк не вырос. Потом возвращаем всё как было — тест ничего не меняет.
     */
    private void checkFreeze() {
        GameState g = GameState.load(this);
        int weedsBefore = g.weeds;
        int neglectBefore = g.neglect;
        String frozenBefore = g.frozenDay;
        String bonusBefore = g.bonusDay;
        int gardenersBefore = g.gardeners;
        if (gardenersBefore == 0) g.gardeners = 1;      // только для теста

        boolean applied = g.applyGardener();
        boolean frozenNow = g.isFrozenToday();
        g.simulateMiss();
        int weedsAfter = g.weeds;
        boolean witheredAfter = g.withered;

        // откат: заморозка, сорняки и инвентарь как были
        g.weeds = weedsBefore;
        g.neglect = neglectBefore;
        g.frozenDay = frozenBefore;
        g.bonusDay = bonusBefore;
        g.gardeners = gardenersBefore;
        g.withered = witheredAfter && false;
        g.save(this);

        String verdict = (frozenNow && weedsAfter == weedsBefore)
                ? "OK: заморозка держит, сорняк не вырос"
                : (applied ? "ПРОБЛЕМА: сорняков " + weedsBefore + " → " + weedsAfter
                           : "ПРОБЛЕМА: садовник не применился");
        Toast.makeText(this, verdict + " · заморозка: " + frozenNow
                + " · сорняки: " + weedsBefore + " → " + weedsAfter, Toast.LENGTH_LONG).show();
    }

    /** Подпись тестового переключателя кольца. */
    private String ringZeroLabel() {
        boolean on = getSharedPreferences(Steps.PREFS, MODE_PRIVATE)
                .getBoolean("ring_test_zero", false);
        return "Кольцо без прогресса (тест): " + (on ? "включено" : "выключено");
    }

    /** Диагностика сорняков: почему появились или не появились. */
    private String weedsDiagnostic() {
        GameState g = GameState.load(this);
        int[] last = Steps.lastDays(this, 2);
        int yesterday = last.length > 1 ? last[0] : 0;
        int goal = Math.max(1000, g.goal);
        String bonus = g.bonusDay == null || g.bonusDay.isEmpty() ? "нет" : g.bonusDay;
        String frozen = g.frozenDay == null || g.frozenDay.isEmpty() ? "нет" : g.frozenDay;
        int effective = g.bonusDay != null && g.bonusDay.equals(Steps.shiftDayPublic(Steps.today(), -1))
                ? yesterday * 2 : yesterday;
        int[] last4 = Steps.lastDays(this, 4);
        String tail = "";
        for (int v : last4) tail += Ui.num(v) + " · ";
        return "Сорняки: " + g.weeds + " · пропусков: " + g.neglect
                + " · засох: " + (g.withered ? "да" : "нет")
                + "\nвчера: " + Ui.num(yesterday) + " (норма " + Ui.num(effective)
                + " из " + Ui.num(goal) + ")"
                + "\n4 дня: " + tail
                + "\nбонус: " + bonus + " · заморозка: " + frozen
                + "\nдень проверки: " + (g.checkDay.isEmpty() ? "пусто" : g.checkDay);
    }

    /** Свежий расход бесплатных запросов облака: вызовы, чтения и записи хранилища. */
    private void showCloudLimits() {
        final android.app.AlertDialog dialog = new android.app.AlertDialog.Builder(this)
                .setTitle("Лимиты Яндекс Облака")
                .setMessage("Запрашиваю актуальные цифры…")
                .setNegativeButton("Закрыть", null)
                .create();
        dialog.show();
        Social.stats(new Social.StatsCallback() {
            @Override public void done(org.json.JSONObject data, String error) {
                if (isFinishing()) return;
                if (data == null) {
                    dialog.setMessage("Не получилось получить цифры: " + error);
                    return;
                }
                org.json.JSONObject limits = data.optJSONObject("limits");
                org.json.JSONObject used = data.optJSONObject("used");
                int calls = used == null ? 0 : used.optInt("invocations", 0);
                int gets = used == null ? 0 : used.optInt("gets", 0);
                int puts = used == null ? 0 : used.optInt("puts", 0);
                int limCalls = limits == null ? 1000000 : limits.optInt("invocations", 1000000);
                int limGets = limits == null ? 100000 : limits.optInt("gets", 100000);
                int limPuts = limits == null ? 10000 : limits.optInt("puts", 10000);

                String text = "Период: " + data.optString("periodStart") + " — "
                        + data.optString("periodEnd") + "\n"
                        + "сброс 1-го числа, как в биллинге\n\n"
                        + "Вызовы: " + Ui.num(calls) + " из " + Ui.num(limCalls)
                        + "\nосталось " + Ui.num(Math.max(0, limCalls - calls)) + "\n\n"
                        + "Чтения хранилища: " + Ui.num(gets) + " из " + Ui.num(limGets)
                        + "\nосталось " + Ui.num(Math.max(0, limGets - gets)) + "\n\n"
                        + "Записи хранилища: " + Ui.num(puts) + " из " + Ui.num(limPuts)
                        + "\nосталось " + Ui.num(Math.max(0, limPuts - puts));
                dialog.setMessage(text);
            }
        });
    }

    private String weatherStatusLabel() {
        StringBuilder sb = new StringBuilder("Погода: ");
        if (!Weather.hasData(this)) {
            sb.append("нет данных");
            String n = Weather.note(this);
            if (n != null && n.length() > 0) sb.append(" · ").append(n);
            return sb.toString();
        }
        sb.append(Weather.describe(Weather.code(this)));
        float t = Weather.temp(this);
        if (!Float.isNaN(t)) sb.append(String.format(java.util.Locale.US, " · %.0f°", t));
        int cloud = Weather.cloud(this);
        if (cloud >= 0) sb.append(" · облачность ").append(cloud).append('%');
        long age = (System.currentTimeMillis() - Weather.updatedAt(this)) / 60000L;
        sb.append(" · ").append(age).append(" мин назад");
        return sb.toString();
    }

    private String hourTestLabel() {
        float h = getSharedPreferences(Steps.PREFS, MODE_PRIVATE)
                .getFloat(DayPhase.PREF_HOUR, -1f);
        if (h < 0f) return "Время суток в саду (тест): авто";
        return "Время суток в саду (тест): " + Math.round(h) + ":00";
    }

    /** Почта разработчика: письмо с уже заполненной темой, иначе — адрес и копирование. */
    private void contactDeveloper() {
        String subject = "ШагоСад " + versionName() + " (" + versionCode() + ")";
        Intent mail = new Intent(Intent.ACTION_SENDTO,
                Uri.parse("mailto:" + DEV_EMAIL + "?subject=" + Uri.encode(subject)));
        try {
            startActivity(mail);
            return;
        } catch (Exception ignored) { }

        new AlertDialog.Builder(this)
                .setTitle("Связаться с разработчиком")
                .setMessage(DEV_EMAIL + "\n\nПочтового приложения на телефоне нет — "
                        + "адрес можно скопировать и написать с другого устройства.")
                .setPositiveButton("Копировать", new DialogInterface.OnClickListener() {
                    @Override public void onClick(DialogInterface d, int w) {
                        android.content.ClipboardManager cb = (android.content.ClipboardManager)
                                getSystemService(CLIPBOARD_SERVICE);
                        cb.setPrimaryClip(ClipData.newPlainText("email", DEV_EMAIL));
                        Toast.makeText(SettingsActivity.this,
                                "Адрес скопирован", Toast.LENGTH_SHORT).show();
                    }
                })
                .setNegativeButton("Закрыть", null)
                .show();
    }

    /** Выгрузить журнал шагов в файл, чтобы прислать разработчику. */
    private void exportJournal() {
        try {
            java.io.File src = new java.io.File(getFilesDir(), "journal.txt");
            java.io.File dir = getExternalFilesDir(null);
            java.io.File out = new java.io.File(dir, "journal-" + Steps.today() + ".txt");
            java.io.FileInputStream in = new java.io.FileInputStream(src);
            java.io.FileOutputStream os = new java.io.FileOutputStream(out);
            byte[] buf = new byte[8192];
            int n;
            while ((n = in.read(buf)) > 0) os.write(buf, 0, n);
            in.close();
            os.close();
            new android.app.AlertDialog.Builder(this)
                    .setTitle("Журнал выгружен")
                    .setMessage("Файл: " + out.getAbsolutePath()
                            + "\n\nЕго можно отправить с телефона (файловый менеджер, "
                            + "«Поделиться») или забрать по USB.")
                    .setPositiveButton("Закрыть", null)
                    .show();
        } catch (Exception e) {
            Toast.makeText(this, "Не удалось выгрузить: " + e.getClass().getSimpleName(),
                    Toast.LENGTH_LONG).show();
        }
    }

    private void runDiag() {
        diagView.setText("Опрашиваю датчик…");
        new Thread(new Runnable() {
            @Override public void run() {
                final SensorSync.Result r = SensorSync.sync(SettingsActivity.this);
                ui.post(new Runnable() {
                    @Override public void run() { diagView.setText(r.diag); }
                });
            }
        }).start();
    }

    /**
     * Показать содержимое журнала датчика (journal.txt): сводку и последние строки.
     * Файл лежит в приватной папке приложения, снаружи его не прочитать —
     * поэтому единственный способ увидеть его на телефоне без отладки это окно.
     */
    private void showJournal() {
        File f = new File(getFilesDir(), "journal.txt");
        String all = readText(f);
        String[] lines = all.length() == 0 ? new String[0] : all.split("\n");

        StringBuilder body = new StringBuilder();
        body.append("Файл: ").append(f.getAbsolutePath()).append('\n');
        body.append("Размер: ").append(f.exists() ? f.length() + " Б" : "файла нет").append('\n');
        body.append("Строк: ").append(lines.length).append('\n');
        if (lines.length > 0) {
            body.append("Первая: ").append(lines[0]).append('\n');
            body.append("Последняя: ").append(lines[lines.length - 1]).append('\n');
        }
        body.append("Формат: wallMillis|elapsedNanos|raw\n\n");

        int show = Math.min(lines.length, 400);
        if (lines.length > show) {
            body.append("… ниже последние ").append(show).append(" строк из ").append(lines.length).append('\n');
        }
        for (int i = lines.length - show; i < lines.length; i++) {
            body.append(lines[i]).append('\n');
        }
        if (lines.length == 0) body.append("Журнал пуст: замеров ещё не было.\n");

        TextView tv = new TextView(this);
        tv.setText(body.toString());
        tv.setTextSize(9);
        tv.setTextColor(Theme.TEXT);
        tv.setTypeface(Typeface.MONOSPACE);
        tv.setTextIsSelectable(true);
        int pad = dp(14);
        tv.setPadding(pad, pad, pad, pad);

        ScrollView sc = new ScrollView(this);
        sc.addView(tv);

        final String copySource = all;
        new AlertDialog.Builder(this)
                .setTitle("Журнал шагов")
                .setView(sc)
                .setPositiveButton("Копировать", new DialogInterface.OnClickListener() {
                    @Override public void onClick(DialogInterface d, int w) {
                        android.content.ClipboardManager cb = (android.content.ClipboardManager)
                                getSystemService(CLIPBOARD_SERVICE);
                        cb.setPrimaryClip(ClipData.newPlainText("journal.txt", copySource));
                        Toast.makeText(SettingsActivity.this,
                                "Журнал скопирован в буфер", Toast.LENGTH_SHORT).show();
                    }
                })
                .setNegativeButton("Закрыть", null)
                .show();
    }

    /** Прочитать текстовый файл целиком; отсутствие файла — пустая строка. */
    private String readText(File f) {
        if (f == null || !f.exists()) return "";
        StringBuilder sb = new StringBuilder();
        BufferedReader r = null;
        try {
            r = new BufferedReader(new FileReader(f));
            String line;
            while ((line = r.readLine()) != null) sb.append(line).append('\n');
        } catch (Exception ignored) {
        } finally {
            try { if (r != null) r.close(); } catch (Exception ignored) { }
        }
        return sb.toString();
    }

    private String versionName() {
        try {
            PackageInfo pi = getPackageManager().getPackageInfo(getPackageName(), 0);
            return pi.versionName;
        } catch (Exception e) { return "?"; }
    }

    private int versionCode() {
        try {
            PackageInfo pi = getPackageManager().getPackageInfo(getPackageName(), 0);
            return Build.VERSION.SDK_INT >= 28 ? (int) pi.getLongVersionCode() : pi.versionCode;
        } catch (Exception e) { return 0; }
    }
}
