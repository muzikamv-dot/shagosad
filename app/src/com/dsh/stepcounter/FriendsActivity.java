package com.dsh.stepcounter;

import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.Context;
import android.os.Bundle;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.view.WindowInsets;
import android.widget.Button;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;

import java.util.List;

/** Экран «Друзья»: свой код для друзей, добавление друга и список друзей с аватарками. */
public class FriendsActivity extends android.app.Activity {

    private GameState game;
    private LinearLayout listBox;
    private TextView codeView;

    @Override protected void onCreate(Bundle b) {
        Theme.load(this);
        setTheme(Theme.styleRes());
        super.onCreate(b);
        Theme.bars(this);
        game = GameState.load(this);
        setContentView(build());
        Social.ensureAsync(this, game.nick, null);
        loadFriends();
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
                        pad, in.getSystemWindowInsetBottom() + dp(Ui.S2));
                return in;
            }
        });

        LinearLayout head = new LinearLayout(this);
        head.setOrientation(LinearLayout.HORIZONTAL);
        head.setGravity(Gravity.CENTER_VERTICAL);

        TextView title = new TextView(this);
        title.setText("Друзья");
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
        close.setContentDescription("Закрыть экран друзей");
        close.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { finish(); }
        });
        head.addView(close);
        root.addView(head);
        root.addView(Ui.divider(this));

        ScrollView scroll = new ScrollView(this);
        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        scroll.addView(box, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        root.addView(scroll, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f));

        // свой код для друзей
        box.addView(Ui.section(this, "Твой код для друзей"));
        LinearLayout codeCard = card();
        codeView = new TextView(this);
        String id = Social.gardenId(this);
        boolean hasId = id != null && !id.isEmpty();
        codeView.setText(hasId ? id : "Код готовится…");
        codeView.setTextColor(Theme.TEXT);
        codeView.setTextSize(hasId ? 24 : Ui.T_VALUE);
        codeView.setTypeface(Ui.medium());
        codeCard.addView(codeView);

        TextView hint = new TextView(this);
        hint.setText("Дай этот код другу — он добавит тебя и будет видеть твои цветы и шаги.\n"
                + "Код меняется, если начать новый сад.");
        hint.setTextColor(Theme.MUTED);
        hint.setTextSize(Ui.T_CAPTION);
        hint.setLineSpacing(dp(2), 1f);
        hint.setPadding(0, dp(Ui.S2), 0, dp(Ui.S2));
        codeCard.addView(hint);

        Button copy = Ui.secondary(this, "Скопировать код");
        copy.setContentDescription("Скопировать код для друзей");
        copy.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) {
                String id = Social.gardenId(FriendsActivity.this);
                if (id == null || id.isEmpty()) {
                    Toast.makeText(FriendsActivity.this,
                            "Код ещё готовится — попробуй через минуту",
                            Toast.LENGTH_SHORT).show();
                    return;
                }
                ClipboardManager cm = (ClipboardManager) getSystemService(Context.CLIPBOARD_SERVICE);
                cm.setPrimaryClip(ClipData.newPlainText("код для друзей", id));
                Toast.makeText(FriendsActivity.this, "Код скопирован", Toast.LENGTH_SHORT).show();
            }
        });
        LinearLayout.LayoutParams clp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        clp.topMargin = dp(Ui.S2);
        codeCard.addView(copy, clp);
        box.addView(codeCard);

        // добавление друга
        box.addView(Ui.section(this, "Добавить друга"));
        LinearLayout addCard = card();
        final EditText input = new EditText(this);
        input.setHint("Код друга");
        input.setHintTextColor(Theme.FAINT);
        input.setTextColor(Theme.TEXT);
        input.setTextSize(Ui.T_BODY);
        input.setSingleLine(true);
        input.setMinHeight(dp(Ui.TOUCH));
        input.setMinimumHeight(dp(Ui.TOUCH));
        addCard.addView(input);
        final TextView addError = new TextView(this);
        addError.setTextColor(Theme.DANGER);
        addError.setTextSize(Ui.T_CAPTION);
        addError.setLineSpacing(dp(2), 1f);
        addError.setPadding(0, dp(Ui.S2), 0, 0);
        addError.setVisibility(View.GONE);
        addCard.addView(addError);
        Button add = Ui.primary(this, "Добавить");
        add.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) {
                String code = input.getText().toString().trim();
                if (code.isEmpty()) {
                    addError.setText("Вставь код друга в поле выше — он есть у друга на экране «Друзья».");
                    addError.setVisibility(View.VISIBLE);
                    return;
                }
                addError.setVisibility(View.GONE);
                addFriend(code, input, addError);
            }
        });
        LinearLayout.LayoutParams alp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        alp.topMargin = dp(Ui.S2);
        addCard.addView(add, alp);
        box.addView(addCard);

        // список
        box.addView(Ui.section(this, "Мои друзья"));
        listBox = new LinearLayout(this);
        listBox.setOrientation(LinearLayout.VERTICAL);
        box.addView(listBox);

        return root;
    }

    private LinearLayout card() {
        LinearLayout c = Ui.card(this);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.topMargin = dp(Ui.S2);
        lp.bottomMargin = dp(Ui.S2);
        c.setLayoutParams(lp);
        return c;
    }

    /** Понятный текст вместо сырой ошибки сервера (D-31). */
    private static String friendlyError(String error, String fallback) {
        if (error == null || error.isEmpty() || "нет связи".equals(error)) {
            return "Нет связи с сервером. Проверь подключение и попробуй ещё раз.";
        }
        if ("нет кода сада".equals(error)) {
            return "Код для друзей ещё готовится. Проверь связь и попробуй ещё раз.";
        }
        if ("код для друзей не подошёл".equals(error)) {
            return "Такой код не подошёл. Проверь его и попробуй ещё раз.";
        }
        if ("такого сада нет".equals(error)) {
            return "Такого сада нет. Проверь код друга и попробуй ещё раз.";
        }
        if ("нужен код друга".equals(error)) {
            return "Нужен код друга. Вставь его в поле выше.";
        }
        return fallback;
    }

    private void addFriend(final String code, final EditText input, final TextView addError) {
        Social.addFriend(this, code, new Social.Callback() {
            @Override public void done(boolean ok, String error) {
                if (!isFinishing()) {
                    if (ok) {
                        input.setText("");
                        addError.setVisibility(View.GONE);
                        Toast.makeText(FriendsActivity.this, "Друг добавлен",
                                Toast.LENGTH_SHORT).show();
                        loadFriends();
                    } else {
                        addError.setText(friendlyError(error,
                                "Не получилось добавить друга. Проверь код и попробуй ещё раз."));
                        addError.setVisibility(View.VISIBLE);
                    }
                }
            }
        });
    }

    private void loadFriends() {
        if (listBox == null) return;
        listBox.removeAllViews();
        listBox.addView(note("Загружаю…"));
        Social.friends(this, new Social.FriendsCallback() {
            @Override public void done(List<Social.Friend> rows, String error) {
                if (isFinishing() || listBox == null) return;
                listBox.removeAllViews();
                String id = Social.gardenId(FriendsActivity.this);
                if (codeView != null && id != null && !id.isEmpty()) {
                    codeView.setText(id);
                    codeView.setTextSize(24);
                }

                if (error != null) {
                    listBox.addView(errorBox(friendlyError(error,
                            "Не удалось загрузить друзей. Попробуй ещё раз.")));
                    return;
                }
                if (rows == null || rows.isEmpty()) {
                    listBox.addView(Ui.emptyState(FriendsActivity.this, "Пока друзей нет",
                            "Скопируй свой код выше и отправь другу. Когда он добавит тебя, "
                                    + "ты появишься здесь."));
                    return;
                }
                for (Social.Friend f : rows) listBox.addView(row(f));
            }
        });
    }

    /** Ошибка с кнопкой «Повторить» (D-31). */
    private View errorBox(String message) {
        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setPadding(0, dp(Ui.S2), 0, dp(Ui.S2));
        TextView t = new TextView(this);
        t.setText(message);
        t.setTextColor(Theme.DANGER);
        t.setTextSize(Ui.T_BODY);
        t.setLineSpacing(dp(2), 1f);
        box.addView(t);
        Button retry = Ui.secondary(this, "Повторить");
        retry.setContentDescription("Повторить загрузку друзей");
        retry.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { loadFriends(); }
        });
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.topMargin = dp(Ui.S2);
        box.addView(retry, lp);
        return box;
    }

    /** Удаление сразу, без отдельного подтверждения — спрашиваем в самой строке. */
    private void removeFriend(String code) {
        if (code == null || code.isEmpty()) return;
        Social.removeFriend(this, code, new Social.Callback() {
            @Override public void done(boolean ok, String error) {
                if (isFinishing()) return;
                if (ok) {
                    loadFriends();
                } else {
                    Toast.makeText(FriendsActivity.this,
                            friendlyError(error,
                                    "Не получилось удалить друга. Попробуй ещё раз."),
                            Toast.LENGTH_SHORT).show();
                }
            }
        });
    }

    private TextView note(String text) {
        TextView t = new TextView(this);
        t.setText(text);
        t.setTextColor(Theme.MUTED);
        t.setTextSize(Ui.T_BODY);
        t.setPadding(0, dp(Ui.S2), 0, dp(Ui.S2));
        return t;
    }

    private View row(final Social.Friend f) {
        LinearLayout card = card();
        card.setOrientation(LinearLayout.HORIZONTAL);
        card.setGravity(Gravity.CENTER_VERTICAL);
        card.setClickable(true);
        card.setFocusable(true);

        AvatarView av = new AvatarView(this);
        if ("photo".equals(f.avatar)) {
            android.graphics.Bitmap ph = Social.decodePhoto(f.photo);
            if (ph != null) av.setPhoto(ph);
        } else if (!f.avatar.isEmpty()) {
            try { av.setArtIndex(Integer.parseInt(f.avatar)); } catch (Exception ignored) { }
        }
        av.setFrame(f.frame);
        LinearLayout.LayoutParams alp = new LinearLayout.LayoutParams(dp(64), dp(64));
        alp.rightMargin = dp(Ui.S3);
        card.addView(av, alp);

        LinearLayout texts = new LinearLayout(this);
        texts.setOrientation(LinearLayout.VERTICAL);
        TextView nick = new TextView(this);
        nick.setText(f.nick);
        nick.setTextColor(Theme.TEXT);
        nick.setTextSize(Ui.T_BODY);
        nick.setTypeface(Ui.medium());
        texts.addView(nick);
        final TextView nums = new TextView(this);
        String numsText = Ui.num(f.flowers) + " " + Ui.flowers(f.flowers) + " · "
                + Ui.num(f.steps) + " " + Ui.pluralWord(f.steps);
        nums.setText(numsText);
        nums.setTextColor(Theme.MUTED);
        nums.setTextSize(Ui.T_CAPTION);
        texts.addView(nums);
        card.setContentDescription("Друг " + f.nick + ", " + numsText
                + ". Нажми, чтобы открыть действия.");

        // по тапу на друга — «Удалить?» и сразу «Удалить/Отмена», без отдельных окон
        final LinearLayout ask = new LinearLayout(this);
        ask.setOrientation(LinearLayout.HORIZONTAL);
        ask.setGravity(Gravity.CENTER_VERTICAL);
        ask.setVisibility(View.GONE);
        TextView askText = new TextView(this);
        askText.setText("Удалить?");
        askText.setTextColor(Theme.TEXT);
        askText.setTextSize(Ui.T_CAPTION);
        ask.addView(askText);

        Button yes = new Button(this);
        yes.setText("Удалить");
        yes.setAllCaps(false);
        yes.setTextSize(Ui.T_CAPTION);
        yes.setTextColor(Theme.DANGER);
        yes.setBackground(null);
        yes.setPadding(dp(Ui.S2), 0, dp(Ui.S2), 0);
        yes.setMinWidth(dp(Ui.TOUCH));
        yes.setMinimumWidth(dp(Ui.TOUCH));
        yes.setMinHeight(dp(Ui.TOUCH));
        yes.setMinimumHeight(dp(Ui.TOUCH));
        yes.setContentDescription("Удалить друга " + f.nick);
        yes.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) {
                removeFriend(f.code);
            }
        });
        ask.addView(yes);

        Button no = new Button(this);
        LinearLayout.LayoutParams nlp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        nlp.leftMargin = dp(Ui.S2);
        no.setText("Отмена");
        no.setAllCaps(false);
        no.setTextSize(Ui.T_CAPTION);
        no.setTextColor(Theme.MUTED);
        no.setBackground(null);
        no.setPadding(dp(Ui.S2), 0, dp(Ui.S2), 0);
        no.setMinWidth(dp(Ui.TOUCH));
        no.setMinimumWidth(dp(Ui.TOUCH));
        no.setMinHeight(dp(Ui.TOUCH));
        no.setMinimumHeight(dp(Ui.TOUCH));
        no.setContentDescription("Оставить друга " + f.nick);
        no.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) {
                ask.setVisibility(View.GONE);
                nums.setVisibility(View.VISIBLE);
            }
        });
        ask.addView(no, nlp);
        texts.addView(ask);

        card.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) {
                nums.setVisibility(View.GONE);
                ask.setVisibility(View.VISIBLE);
            }
        });

        card.addView(texts, new LinearLayout.LayoutParams(0,
                ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        return card;
    }
}
