package com.dsh.stepcounter;

import android.graphics.Color;
import android.os.Bundle;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.view.WindowInsets;
import android.widget.Button;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

/**
 * Политика конфиденциальности — простым языком, без юридического тумана.
 * Лежит прямо в приложении: работает без сети и всегда под рукой.
 */
public class PrivacyActivity extends android.app.Activity {

    @Override protected void onCreate(Bundle b) {
        Theme.load(this);
        setTheme(Theme.styleRes());
        super.onCreate(b);
        Theme.bars(this);
        getWindow().setStatusBarColor(Color.TRANSPARENT);
        setContentView(build());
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

        LinearLayout head = new LinearLayout(this);
        head.setOrientation(LinearLayout.HORIZONTAL);
        head.setGravity(Gravity.CENTER_VERTICAL);
        TextView title = new TextView(this);
        title.setText("Конфиденциальность");
        title.setTextColor(Theme.ACCENT_SOFT);
        // длинное слово: 22 sp, чтобы поместиться рядом с кнопкой «Закрыть» на 320 dp
        title.setTextSize(22f);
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
        close.setContentDescription("Закрыть политику конфиденциальности");
        close.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { finish(); }
        });
        head.addView(close);
        root.addView(head);
        root.addView(Ui.divider(this));

        ScrollView scroll = new ScrollView(this);
        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setPadding(0, dp(Ui.S2), 0, dp(Ui.S4));
        scroll.addView(box, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        root.addView(scroll, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f));

        addHeading(box, "Что приложение берёт с телефона");
        addBody(box, "• Шаги — с датчика шагов телефона (разрешение «Доступ к шагам»). "
                + "Если разрешения нет, приложение ими не пользуется.");
        addBody(box, "• Своё фото для аватара — только если ты сам его выбрал. Фото хранится "
                + "в памяти приложения на телефоне.");
        addBody(box, "• Погоду в саду — по грубым координатам (район города), чтобы показать небо. "
                + "Точное местоположение не запрашивается.");

        addHeading(box, "Что остаётся на телефоне");
        addBody(box, "Прогресс игры, коллекция цветов, магазин, настройки и фото аватара — всё это "
                + "лежит в памяти приложения. Пока согласие действует, приложение в фоне считает шаги "
                + "и отправляет обновлённый счёт в рейтинг и для друзей. Без согласия шаги не собираются "
                + "и данные на сервер не отправляются.");

        addHeading(box, "Что уходит в интернет");
        addBody(box, "• Рейтинги и друзья. Пока согласие действует, приложение само — при запуске и "
                + "в фоновых замерах — отправляет на сервер: код для друзей, ник, число цветов и шагов "
                + "по дням, номер аватара и номер рамки, модель телефона, а также маленькую миниатюру "
                + "твоего фото (96×96). Сервер наш собственный, живёт в России. Миниатюру фото видят "
                + "только те, кому ты дал код для друзей (друзья).");
        addBody(box, "• Погода. Грубые координаты уходят в сервисы прогноза погоды"
                + " (api.met.no, open-meteo.com, wttr.in), больше ничего из данных туда не попадает.");
        addBody(box, "• Хеш устройства — чтобы после переустановки вернуть тот же сад. "
                + "Сам идентификатор телефона на сервер не отправляется.");

        addHeading(box, "Чего мы не делаем");
        addBody(box, "Нет рекламы, нет встроенных счётчиков и трекеров, нет аналитики поведения, "
                + "нет продажи данных. Приложение не читает сообщения, контакты, календарь, "
                + "звонки и микрофон.");

        addHeading(box, "Согласие и правовые основания");
        addBody(box, "Обработка данных идёт на основании твоего согласия (статья 6 и 9 Федерального "
                + "закона № 152-ФЗ «О персональных данных»). Согласие даётся на входе в игру — "
                + "кнопкой «Согласен на обработку данных»; без него игра не запускается, потому что рейтинги "
                + "и друзья — часть игры.");
        addBody(box, "Ник в рейтинге виден другим игрокам, и миниатюра фото видна друзьям — это "
                + "распространение данных в объёме, который ты выбрал сам, давая согласие.");
        addBody(box, "Отозвать согласие можно в любой момент: «Настройки» → «Отозвать согласие на "
                + "обработку данных». Сразу после отзыва прекращаются фоновый сбор шагов, отправка "
                + "данных и сетевые запросы, отменяются будильники и останавливаются фоновые службы. "
                + "Приложение закроется и при следующем запуске спросит согласие снова. Прогресс "
                + "на телефоне останется; уже отправленное на сервер можно удалить по запросу в поддержку.");
        addBody(box, "Оператор обработки: разработчик приложения ШагоСад. Связаться можно письмом на "
                + "muzikamv@gmail.com или со страницы приложения в RuStore.");

        addHeading(box, "Сколько хранится");
        addBody(box, "Данные сада хранятся на сервере, пока ты сам их не удалишь. Кнопка «Сбросить "
                + "прогресс» в настройках очищает прогресс на телефоне, удаляет старый сад из облачных "
                + "рейтингов и у друзей и создаёт новый чистый профиль. Если в этот момент нет сети или "
                + "согласие отозвано, приложение повторит удаление старого сада, когда ты снова откроешь "
                + "игру, заглянешь в рейтинги или друзья и согласие будет действовать. Уже отправленные "
                + "на сервер данные вне старого сада можно удалить по запросу через поддержку со страницы "
                + "приложения в RuStore.");

        addHeading(box, "Дети");
        addBody(box, "Приложение подходит и детям: нет чатов, рекламы и покупок за реальные деньги "
                + "без согласия взрослых. Ник, который ты вводишь, виден другим в рейтинге — "
                + "поэтому не стоит писать в него фамилию, адрес или телефон.");

        addHeading(box, "Изменения");
        addBody(box, "Если политика поменяется, изменения появятся в этом же разделе вместе с "
                + "обновлением приложения.");

        addBody(box, "Дата последнего изменения: 22 декабря 2026 года.");

        return root;
    }

    private void addHeading(LinearLayout box, String text) {
        TextView t = new TextView(this);
        t.setText(text);
        t.setTextColor(Theme.TEXT);
        t.setTextSize(18f);
        t.setTypeface(Ui.medium());
        t.setPadding(0, dp(Ui.S4), 0, dp(Ui.S2));
        box.addView(t);
    }

    private void addBody(LinearLayout box, String text) {
        TextView t = new TextView(this);
        t.setText(text);
        t.setTextColor(Theme.DIM);
        t.setTextSize(Ui.T_BODY);
        t.setLineSpacing(dp(4), 1f);
        t.setPadding(0, dp(Ui.S2), 0, dp(Ui.S2));
        box.addView(t);
    }
}
