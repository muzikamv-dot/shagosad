package com.dsh.stepcounter;

import android.content.Intent;
import android.graphics.Color;
import android.os.Bundle;
import android.view.View;
import android.view.ViewGroup;
import android.view.WindowInsets;
import android.widget.Button;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;

/**
 * Согласие на обработку персональных данных.
 *
 * Показывается один раз, на входе, до игры: без согласия сетевая часть (рейтинги, друзья,
 * профиль сада в облаке) не работает, а значит и игра не запускается. Отказ закрывает приложение.
 * Отозвать согласие можно в настройках — тогда экран появится снова.
 */
public class ConsentActivity extends android.app.Activity {

    /** Ключ в общих настройках: 1 — согласие получено. */
    static final String PREFS = "consent";
    static final String KEY_AGREED = "agreed";

    static boolean agreed(android.content.Context c) {
        return c.getSharedPreferences(PREFS, android.content.Context.MODE_PRIVATE)
                .getBoolean(KEY_AGREED, false);
    }

    static void setAgreed(android.content.Context c, boolean value) {
        c.getSharedPreferences(PREFS, android.content.Context.MODE_PRIVATE)
                .edit().putBoolean(KEY_AGREED, value).commit();
    }

    /** Согласие дано: разрешаем будильники, замеры и (если включена) службу. */
    static void grant(android.content.Context c) {
        setAgreed(c, true);
        AlarmScheduler.schedule(c);
        SyncJobService.schedule(c);
        AlarmScheduler.scheduleSync(c);
        try {
            if (Steps.serviceEnabled(c) && SensorSync.hasActivityPermission(c)) {
                android.content.Intent svc = new android.content.Intent(c, StepService.class);
                svc.setAction(StepService.ACTION_START);
                if (android.os.Build.VERSION.SDK_INT >= 26) c.startForegroundService(svc);
                else c.startService(svc);
            }
        } catch (Exception ignored) { }
    }

    /** Отзыв: сначала запрещаем новые замеры и отправку, затем всё отменяем и глушим. */
    static void revoke(android.content.Context c) {
        setAgreed(c, false);
        stopBackground(c);
    }

    /** Остановить все фоновые механизмы сбора и сетевые запросы приложения. */
    static void stopBackground(android.content.Context c) {
        try { AlarmScheduler.cancelAll(c); } catch (Exception ignored) { }
        try { SyncJobService.cancel(c); } catch (Exception ignored) { }
        try { c.stopService(new android.content.Intent(c, StepService.class)); } catch (Exception ignored) { }
        try { c.stopService(new android.content.Intent(c, NightWatchService.class)); } catch (Exception ignored) { }
        try { Social.abortNetwork(); } catch (Exception ignored) { }
        try { Weather.abortNetwork(); } catch (Exception ignored) { }
    }

    @Override protected void onCreate(Bundle b) {
        // ConsentActivity — лаунчер и на свежей установке открывается раньше
        // MainActivity. Без Theme.load палитра остаётся нулевой (все цвета
        // прозрачные), и модератор видит только серый windowBackground.
        Theme.load(this);
        setTheme(Theme.styleRes());
        super.onCreate(b);
        Theme.bars(this);
        getWindow().setStatusBarColor(Color.TRANSPARENT);
        getWindow().setNavigationBarColor(Color.TRANSPARENT);
        if (agreed(this)) {           // уже согласился — сразу в игру
            startGame();
            return;
        }
        // После отзыва (в том числе старыми версиями) не оставляем работающие будильники.
        revoke(this);
        setContentView(build());
    }

    private void startGame() {
        startActivity(new Intent(this, MainActivity.class));
        finish();
    }

    private int dp(int v) { return Ui.dp(this, v); }

    private View build() {
        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setBackgroundColor(Theme.BG_TOP);
        final int pad = dp(Ui.SCREEN_PAD);
        root.setOnApplyWindowInsetsListener(new View.OnApplyWindowInsetsListener() {
            @Override public WindowInsets onApplyWindowInsets(View v, WindowInsets in) {
                v.setPadding(pad, in.getSystemWindowInsetTop() + dp(Ui.S2),
                        pad, in.getSystemWindowInsetBottom() + dp(Ui.S3));
                return in;
            }
        });

        TextView title = new TextView(this);
        title.setText("Согласие на обработку данных");
        title.setTextColor(Theme.ACCENT_SOFT);
        title.setTextSize(Ui.T_TITLE);
        Ui.capTitle(title);
        title.setTypeface(Ui.medium());
        root.addView(title);

        TextView lead = new TextView(this);
        lead.setText("ШагоСад — игра с общим рейтингом и друзьями, поэтому без согласия она "
                + "не сможет работать. Ниже коротко: что именно мы берём и куда это уходит.");
        lead.setTextColor(Theme.MUTED);
        lead.setTextSize(Ui.T_BODY);
        lead.setLineSpacing(dp(2), 1f);
        lead.setPadding(0, dp(Ui.S2), 0, dp(Ui.S2));
        root.addView(lead);
        root.addView(Ui.divider(this));

        ScrollView scroll = new ScrollView(this);
        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setPadding(0, dp(Ui.S2), 0, dp(Ui.S2));
        scroll.addView(box, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        root.addView(scroll, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f));

        line(box, "• Шаги и цветы — чтобы считать прогресс и показывать тебя в рейтинге.");
        line(box, "• Ник, номер аватара и рамки — чтобы тебя узнавали друзья и в списке садов.");
        line(box, "• Своё фото (если поставишь) — отправляется маленькой миниатюрой 96×96 и видно "
                + "тем, кому ты дал код для друзей.");
        line(box, "• Грубые координаты (район города) — только для прогноза погоды в саду.");
        line(box, "• Хеш устройства — чтобы после переустановки вернуть тот же сад, "
                + "а не создавать новый. Сам идентификатор телефона не отправляется.");
        line(box, "Всё это хранится на нашем собственном сервере в России. Рекламы, трекеров "
                + "и аналитики в приложении нет, данные мы не продаём.");
        line(box, "Ник в рейтинге виден другим игрокам — поэтому не пиши туда фамилию, адрес "
                + "или телефон.");
        line(box, "Согласие можно отозвать в любой момент: «Настройки» → «Отозвать согласие на "
                + "обработку данных». Фоновый сбор шагов и отправка данных сразу прекратятся, "
                + "будут отменены будильники и остановлены службы. Прогресс останется на телефоне, "
                + "а сад с сервера можно удалить по запросу в поддержку.");

        Button more = Ui.secondary(this, "Полная политика конфиденциальности");
        more.setContentDescription("Открыть полную политику конфиденциальности");
        more.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) {
                startActivity(new Intent(ConsentActivity.this, PrivacyActivity.class));
            }
        });
        LinearLayout.LayoutParams mlp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        mlp.topMargin = dp(Ui.S2);
        root.addView(more, mlp);

        // одна главная кнопка на экран (D-24): согласие; остальные — тише
        Button agree = Ui.primary(this, "Согласен на обработку данных");
        agree.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) {
                grant(ConsentActivity.this);
                Social.ensureAsync(getApplicationContext(), null, null);
                startGame();
            }
        });
        LinearLayout.LayoutParams alp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        alp.topMargin = dp(Ui.S3);
        root.addView(agree, alp);

        Button deny = new Button(this);
        deny.setText("Не согласен");
        deny.setAllCaps(false);
        deny.setTextColor(Theme.MUTED);
        deny.setTextSize(Ui.T_BODY);
        deny.setBackground(null);
        deny.setPadding(dp(Ui.S3), 0, dp(Ui.S3), 0);
        deny.setMinHeight(dp(Ui.TOUCH));
        deny.setMinimumHeight(dp(Ui.TOUCH));
        deny.setMinWidth(dp(Ui.TOUCH));
        deny.setMinimumWidth(dp(Ui.TOUCH));
        deny.setContentDescription("Не согласен, закрыть приложение");
        deny.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) {
                // без согласия не собираем и не отправляем; закрываем, коротко объяснив почему
                revoke(ConsentActivity.this);
                Toast.makeText(ConsentActivity.this,
                        "Без согласия игра не сможет работать. Приложение закрывается.",
                        Toast.LENGTH_SHORT).show();
                finishAffinity();
            }
        });
        LinearLayout.LayoutParams dlp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        dlp.topMargin = dp(Ui.S2);
        root.addView(deny, dlp);

        return root;
    }

    private void line(LinearLayout box, String text) {
        TextView t = new TextView(this);
        t.setText(text);
        t.setTextColor(Theme.TEXT);
        t.setTextSize(Ui.T_BODY);
        t.setLineSpacing(dp(2), 1f);
        t.setPadding(0, dp(Ui.S2), 0, dp(Ui.S2));
        box.addView(t);
    }
}
