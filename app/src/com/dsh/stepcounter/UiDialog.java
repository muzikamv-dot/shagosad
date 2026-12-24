package com.dsh.stepcounter;

import android.app.Dialog;
import android.content.Context;
import android.content.DialogInterface;
import android.graphics.Color;
import android.graphics.drawable.ColorDrawable;
import android.graphics.drawable.GradientDrawable;
import android.os.Bundle;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.view.Window;
import android.view.WindowManager;
import android.widget.Button;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

/**
 * Фирменное окно вместо системного серого AlertDialog: тот же Theme, что и в
 * приложении, скруглённая карточка, без КАПС-кнопок. Интерфейс совместим с
 * привычным Builder (setTitle/setMessage/setView/setPositiveButton/...).
 */
public final class UiDialog extends Dialog {

    public static final int BUTTON_POSITIVE = DialogInterface.BUTTON_POSITIVE;
    public static final int BUTTON_NEGATIVE = DialogInterface.BUTTON_NEGATIVE;
    public static final int BUTTON_NEUTRAL = DialogInterface.BUTTON_NEUTRAL;

    private final Button posButton, negButton, neutralButton;

    private UiDialog(Context c, Builder b) {
        super(c);
        requestWindowFeature(Window.FEATURE_NO_TITLE);
        setCancelable(b.cancelable);
        setCanceledOnTouchOutside(b.cancelable);

        FrameLayout outer = new FrameLayout(c);
        int side = Ui.dp(c, 12);
        outer.setPadding(side, side, side, Ui.dp(c, 16));

        LinearLayout card = new LinearLayout(c);
        card.setOrientation(LinearLayout.VERTICAL);
        GradientDrawable bg = new GradientDrawable();
        bg.setCornerRadius(Ui.dp(c, Ui.R_LARGE));
        bg.setColor(Theme.SURFACE);
        bg.setStroke(Ui.dp(c, 1), Theme.STROKE);
        card.setBackground(bg);
        card.setPadding(Ui.dp(c, Ui.S4), Ui.dp(c, Ui.S4), Ui.dp(c, Ui.S4), Ui.dp(c, Ui.S3));
        outer.addView(card, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        int screenH = c.getResources().getDisplayMetrics().heightPixels;
        ScrollView scroller = new ScrollView(c);
        scroller.setVerticalScrollBarEnabled(false);
        LinearLayout content = new LinearLayout(c);
        content.setOrientation(LinearLayout.VERTICAL);
        scroller.addView(content, new ScrollView.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        card.addView(scroller, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        if (b.title != null && b.title.length() > 0) {
            TextView title = new TextView(c);
            title.setText(b.title);
            title.setTextColor(Theme.TEXT);
            title.setTextSize(22f);
            title.setTypeface(Ui.medium());
            title.setLineSpacing(Ui.dp(c, 2), 1f);
            content.addView(title, new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        }
        if (b.message != null && b.message.length() > 0) {
            TextView msg = new TextView(c);
            msg.setText(b.message);
            msg.setTextColor(Theme.DIM);
            msg.setTextSize(Ui.T_BODY);
            msg.setLineSpacing(Ui.dp(c, 3), 1f);
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            lp.topMargin = Ui.dp(c, Ui.S2);
            content.addView(msg, lp);
        }
        if (b.items != null) {
            for (int i = 0; i < b.items.length; i++) {
                final int idx = i;
                final boolean active = i == b.checkedIndex;
                TextView row = new TextView(c);
                row.setText((active ? "✓  " : "") + b.items[i]);
                row.setTextColor(Theme.TEXT);
                row.setTextSize(Ui.T_BODY);
                if (active) row.setTypeface(Ui.medium());
                row.setGravity(Gravity.CENTER_VERTICAL);
                row.setPadding(Ui.dp(c, Ui.S3), 0, Ui.dp(c, Ui.S3), 0);
                row.setMinHeight(Ui.dp(c, 52));
                row.setClickable(true);
                row.setFocusable(true);
                row.setSelected(active);
                row.setContentDescription(b.items[i] + (active ? ", выбрано" : ""));
                GradientDrawable rbg = new GradientDrawable();
                rbg.setCornerRadius(Ui.dp(c, Ui.R_MEDIUM));
                rbg.setColor(active ? Theme.CHIP : Theme.SURFACE_HI);
                if (active) rbg.setStroke(Ui.dp(c, 2), Theme.ACCENT);
                row.setBackground(rbg);
                row.setOnClickListener(new View.OnClickListener() {
                    @Override public void onClick(View v) {
                        if (b.itemsListener != null) {
                            b.itemsListener.onClick(UiDialog.this, idx);
                        }
                        dismiss();
                    }
                });
                LinearLayout.LayoutParams rlp = new LinearLayout.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
                rlp.topMargin = Ui.dp(c, Ui.S2);
                content.addView(row, rlp);
            }
        }
        if (b.customView != null) {
            if (b.customView.getParent() instanceof ViewGroup) {
                ((ViewGroup) b.customView.getParent()).removeView(b.customView);
            }
            LinearLayout.LayoutParams vlp = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            vlp.topMargin = Ui.dp(c, Ui.S3);
            content.addView(b.customView, vlp);
        }

        LinearLayout buttonRow = new LinearLayout(c);
        buttonRow.setOrientation(LinearLayout.HORIZONTAL);
        buttonRow.setGravity(Gravity.CENTER_VERTICAL);
        boolean hasPos = b.posText != null;
        boolean hasNeg = b.negText != null;
        boolean hasNeutral = b.neutralText != null;
        if (hasPos || hasNeg || hasNeutral) {
            LinearLayout.LayoutParams blp = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            blp.topMargin = Ui.dp(c, Ui.S4);
            card.addView(buttonRow, blp);
        }
        if (hasNeutral) {
            final Button neutral = Ui.secondary(c, b.neutralText.toString());
            neutralButton = neutral;
            neutral.setOnClickListener(new View.OnClickListener() {
                @Override public void onClick(View v) {
                    if (b.neutralListener != null) b.neutralListener.onClick(UiDialog.this, BUTTON_NEUTRAL);
                    dismiss();
                }
            });
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                    0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
            lp.rightMargin = Ui.dp(c, Ui.S2);
            buttonRow.addView(neutral, lp);
        } else {
            neutralButton = null;
        }
        if (hasNeg) {
            final Button neg = Ui.secondary(c, b.negText.toString());
            negButton = neg;
            neg.setOnClickListener(new View.OnClickListener() {
                @Override public void onClick(View v) {
                    if (b.negListener != null) b.negListener.onClick(UiDialog.this, BUTTON_NEGATIVE);
                    dismiss();
                }
            });
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                    0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
            if (hasPos) lp.rightMargin = Ui.dp(c, Ui.S2);
            buttonRow.addView(neg, lp);
        } else {
            negButton = null;
        }
        if (hasPos) {
            final Button pos = Ui.primary(c, b.posText.toString());
            posButton = pos;
            pos.setOnClickListener(new View.OnClickListener() {
                @Override public void onClick(View v) {
                    boolean close = true;
                    if (b.posListener != null) b.posListener.onClick(UiDialog.this, BUTTON_POSITIVE);
                    dismiss();
                }
            });
            buttonRow.addView(pos, new LinearLayout.LayoutParams(
                    hasNeg ? 0 : ViewGroup.LayoutParams.MATCH_PARENT,
                    ViewGroup.LayoutParams.WRAP_CONTENT, hasNeg ? 1f : 0f));
        } else {
            posButton = null;
        }

        setContentView(outer);
        Window w = getWindow();
        if (w != null) {
            w.setBackgroundDrawable(new ColorDrawable(Color.TRANSPARENT));
            w.addFlags(WindowManager.LayoutParams.FLAG_DIM_BEHIND);
            WindowManager.LayoutParams lp = w.getAttributes();
            lp.width = WindowManager.LayoutParams.MATCH_PARENT;
            lp.height = WindowManager.LayoutParams.WRAP_CONTENT;
            lp.gravity = Gravity.BOTTOM;
            lp.dimAmount = 0.55f;
            w.setAttributes(lp);
        }
        if (b.onShow != null) {
            setOnShowListener(b.onShow);
        }
        if (b.onDismiss != null) {
            setOnDismissListener(b.onDismiss);
        }
    }

    /** Кнопка окна для проверки/программного включения (как у AlertDialog). */
    public Button getButton(int which) {
        return which == BUTTON_POSITIVE ? posButton : which == BUTTON_NEGATIVE ? negButton
                : which == BUTTON_NEUTRAL ? neutralButton : null;
    }

    public static final class Builder {
        private final Context ctx;
        private CharSequence title, message, posText, negText, neutralText;
        private View customView;
        private CharSequence[] items;
        private int checkedIndex = -1;
        private DialogInterface.OnClickListener posListener, negListener, neutralListener, itemsListener;
        private DialogInterface.OnDismissListener onDismiss;
        private DialogInterface.OnShowListener onShow;
        private boolean cancelable = true;

        public Builder(Context c) { ctx = c; }

        public Builder setTitle(CharSequence s) { title = s; return this; }
        public Builder setMessage(CharSequence s) { message = s; return this; }
        public Builder setView(View v) { customView = v; return this; }
        public Builder setItems(CharSequence[] arr, DialogInterface.OnClickListener l) {
            items = arr; itemsListener = l; return this;
        }
        /** Список с отмеченным текущим пунктом: галочка, рамка и «выбрано» для TalkBack. */
        public Builder setItems(CharSequence[] arr, int checked, DialogInterface.OnClickListener l) {
            items = arr; checkedIndex = checked; itemsListener = l; return this;
        }
        public Builder setPositiveButton(CharSequence s, DialogInterface.OnClickListener l) {
            posText = s; posListener = l; return this;
        }
        public Builder setNegativeButton(CharSequence s, DialogInterface.OnClickListener l) {
            negText = s; negListener = l; return this;
        }
        public Builder setNeutralButton(CharSequence s, DialogInterface.OnClickListener l) {
            neutralText = s; neutralListener = l; return this;
        }
        public Builder setCancelable(boolean b) { cancelable = b; return this; }
        public Builder setOnDismissListener(DialogInterface.OnDismissListener l) {
            onDismiss = l; return this;
        }
        public Builder setOnShowListener(DialogInterface.OnShowListener l) {
            onShow = l; return this;
        }
        public UiDialog create() { return new UiDialog(ctx, this); }
        public UiDialog show() { UiDialog d = create(); d.show(); return d; }
    }
}
