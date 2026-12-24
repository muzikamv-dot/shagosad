package com.dsh.stepcounter;

import android.app.Activity;
import android.content.Context;
import android.content.Intent;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Canvas;
import android.util.Base64;
import android.view.View;

import java.io.ByteArrayOutputStream;
import java.io.File;

/**
 * «Стражи сезонов» — постоянная игра ШагоСада на вкладке «События».
 *
 * Пока идёт праздничный ивент или его афиша, вкладка принадлежит ивенту. В остальное время
 * вместо пустой заглушки показывается карточка игры; после февральского ивента она остаётся
 * навсегда. Сама игра — сохранённый Godot-проект C:\\Godot\\SEASON-MATCH, его Web-сборка
 * упакована в assets/seasonmatch. Ник и аватар игрока передаются мосту ShagoBridge.
 */
public final class SeasonMatchEvent {

    public static final String ID = "seasonmatch";
    public static final String NAME = "Стражи сезонов";
    public static final String ASSET_DIR = "seasonmatch";
    /** Размер квадрата аватара для портрета героя в Godot. */
    public static final int AVATAR_PX = 192;

    private SeasonMatchEvent() { }

    /** Игра — постоянный запасной раздел вкладки «События», в том числе после 28 февраля 2027. */
    public static boolean available(Context ctx) {
        return ctx != null;
    }

    /** Открыть встроенную игру. Активный праздничный ивент при этом не затрагивается. */
    public static void open(Context ctx) {
        if (ctx == null) return;
        ctx.startActivity(new Intent(ctx, SeasonMatchActivity.class));
    }

    /** Ник игрока из профиля ШагоСада; пустой заменяется именем по умолчанию. */
    public static String playerNick(GameState game) {
        if (game == null) return "Садовник";
        String nick = game.nick == null ? "" : game.nick.trim();
        return nick.isEmpty() ? "Садовник" : nick;
    }

    /**
     * Рисует ровно тот аватар, который игрок видит в профиле ШагоСада: выбранный портрет,
     * процедурный значок или личное фото, а также купленную рамку. Возвращает квадрат ARGB.
     */
    public static Bitmap renderPlayerAvatar(Context ctx, GameState game) {
        if (ctx == null || game == null) return null;
        try {
            Theme.load(ctx);
            AvatarView avatar = new AvatarView(ctx);
            avatar.setArtIndex(game.avatarImage);
            avatar.setStyle(game.avatarStyle, game.avatarPalette);
            avatar.setFrame(game.avatarFrame);
            avatar.setNick(playerNick(game));
            File photoFile = new File(ctx.getFilesDir(), "avatar.png");
            if (photoFile.exists()) {
                Bitmap photo = BitmapFactory.decodeFile(photoFile.getAbsolutePath());
                if (photo != null) avatar.setPhoto(photo);
            }
            int px = AVATAR_PX;
            int exact = View.MeasureSpec.makeMeasureSpec(px, View.MeasureSpec.EXACTLY);
            avatar.measure(exact, exact);
            avatar.layout(0, 0, px, px);
            Bitmap out = Bitmap.createBitmap(px, px, Bitmap.Config.ARGB_8888);
            Canvas canvas = new Canvas(out);
            avatar.draw(canvas);
            return out;
        } catch (Throwable ignored) {
            return null;
        }
    }

    /** PNG без data:-префикса, Base64 для JavaScriptBridge. Пусто — Godot оставит Искру. */
    public static String avatarBase64(Context ctx, GameState game) {
        Bitmap bitmap = renderPlayerAvatar(ctx, game);
        if (bitmap == null) return "";
        try {
            ByteArrayOutputStream bytes = new ByteArrayOutputStream();
            if (!bitmap.compress(Bitmap.CompressFormat.PNG, 100, bytes)) return "";
            String encoded = Base64.encodeToString(bytes.toByteArray(), Base64.NO_WRAP);
            bitmap.recycle();
            return encoded;
        } catch (Throwable ignored) {
            return "";
        }
    }
}
