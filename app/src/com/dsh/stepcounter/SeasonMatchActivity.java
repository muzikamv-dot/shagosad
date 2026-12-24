package com.dsh.stepcounter;

import android.app.Activity;
import android.content.res.AssetManager;
import android.graphics.Color;
import android.media.AudioAttributes;
import android.media.MediaPlayer;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import android.os.VibrationEffect;
import android.os.Vibrator;
import android.os.VibratorManager;
import android.util.Log;
import android.view.View;
import android.view.ViewGroup;
import android.view.WindowInsets;
import android.webkit.JavascriptInterface;
import android.webkit.WebChromeClient;
import android.webkit.WebResourceRequest;
import android.webkit.WebResourceResponse;
import android.webkit.WebSettings;
import android.webkit.WebView;
import android.webkit.ValueCallback;
import android.webkit.WebViewClient;
import android.widget.FrameLayout;

import java.io.ByteArrayInputStream;
import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;
import java.util.HashMap;
import java.util.Map;

import org.json.JSONObject;

/**
 * Встроенный экран «Стражей сезонов» внутри ШагоСада.
 *
 * Игра — не копия и не перерисовка: WebView загружает настоящую Web-сборку Godot-проекта
 * из assets/seasonmatch. Все запросы к https://seasonmatch.local перехватываются и читаются
 * из APK, поэтому сеть игре не нужна. Мост ShagoBridge отдаёт ей ник и аватар игрока из
 * GameState: выбранный портрет/рисунок или фото профиля вместе с купленной рамкой.
 * Звук, касания и сохранение прогресса (localStorage/IndexedDB WebView) остаются внутри
 * приложения. Оригинальный C:\\Godot\\SEASON-MATCH и его Windows EXE не изменяются этой Activity.
 */
public class SeasonMatchActivity extends Activity {
    private static final String TAG = "ShagoSeasonMatch";
    private static final String START_URL = "https://seasonmatch.local/index.html";

    private WebView web;
    private String playerNick = "Садовник";
    private String playerAvatarBase64 = "";
    private Handler uiHandler;
    private Vibrator vibrator;
    private boolean foreground = true;
    // Нативный звук для встроенной Web-сборки: на Android WebView её AudioWorklet отдаёт нули.
    private static final String[] SFX_NAMES = {"block", "defeat", "enemy_frost", "enemy_guard", "enemy_windup", "hit", "invalid", "land", "match", "reset", "reward", "select", "shuffle", "skill_blade", "skill_ward", "swap", "victory"};
    private static final float NATIVE_MUSIC_GAIN = 0.55f;
    private final Map<String, MediaPlayer> sfxPlayers = new HashMap<>();
    private File nativeAudioDir;
    private MediaPlayer musicPlayer;
    private boolean nativeMusicPrepared = false;
    private boolean nativeMusicWanted = false;
    private boolean nativeSfxEnabled = true;
    private boolean webCleaned = false;
    private boolean finishQueued = false;

    /** Мост синхронный: значения подготовлены на UI-потоке до загрузки страницы. */
    public final class ProfileBridge {
        @JavascriptInterface
        public String getNickname() { return playerNick; }

        @JavascriptInterface
        public String getAvatarPngBase64() { return playerAvatarBase64; }

        /** Кнопка «Выход» нарисована внутри игры; возвращает в ШагоСад после синхронизации сохранения. */
        @JavascriptInterface
        public void exitGame() {
            runOnUiThread(new Runnable() {
                @Override public void run() { requestExit(); }
            });
        }

        /** Короткий тактильный отклик на движение самоцветов. Параметры ограничиваем, чтобы не «завибрировать» телефон. */
        @JavascriptInterface
        public void vibrate(final int durationMs, final int amplitude) {
            final Vibrator target = vibrator;
            if (target == null || !target.hasVibrator()) return;
            final int ms = Math.max(6, Math.min(durationMs, 80));
            final int amp = amplitude <= 0 ? VibrationEffect.DEFAULT_AMPLITUDE : Math.max(1, Math.min(amplitude, 255));
            uiHandler.post(new Runnable() {
                @Override public void run() {
                    try {
                        target.vibrate(VibrationEffect.createOneShot(ms, amp));
                    } catch (RuntimeException e) {
                        Log.w(TAG, "Не удалось выполнить виброотклик", e);
                    }
                }
            });
        }

        /** Выбранная в ШагоСаде тема оформления: игра применяет её к своему интерфейсу. */
        @JavascriptInterface
        public String getThemeJson() { return buildThemeJson(); }

        /** Встроенный Android-звук вместо молчащего в WebView аудиодрайвера Godot. */
        @JavascriptInterface
        public boolean hasNativeAudio() { return true; }

        @JavascriptInterface
        public void setMusicEnabled(final boolean enabled) {
            uiHandler.post(new Runnable() {
                @Override public void run() {
                    nativeMusicWanted = enabled;
                    syncNativeMusic();
                }
            });
        }

        @JavascriptInterface
        public void setSfxEnabled(final boolean enabled) {
            uiHandler.post(new Runnable() {
                @Override public void run() {
                    nativeSfxEnabled = enabled;
                    if (!enabled) stopNativeSfx();
                }
            });
        }

        @JavascriptInterface
        public void playSound(final String name, final float pitch, final float volumeDb) {
            uiHandler.post(new Runnable() {
                @Override public void run() {
                    if (!nativeSfxEnabled || name == null) return;
                    float gain = (float) Math.pow(10.0, Math.max(-60.0, Math.min(0.0, volumeDb)) / 20.0) * 0.8f;
                    gain = Math.max(0.0f, Math.min(1.0f, gain));
                    // Звуки предподготовлены при входе: здесь только быстрый старт, без создания плеера в кадре анимации.
                    MediaPlayer player = sfxPlayers.get(name);
                    if (player == null) return;
                    try {
                        player.setVolume(gain, gain);
                        player.seekTo(0);
                        if (!player.isPlaying()) player.start();
                    } catch (RuntimeException e) {
                        Log.w(TAG, "Не удалось воспроизвести звук: " + name, e);
                    }
                }
            });
        }
    }

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        Theme.load(this);
        setTheme(Theme.styleRes());
        super.onCreate(savedInstanceState);
        Theme.bars(this);
        getWindow().setStatusBarColor(Color.TRANSPARENT);
        getWindow().setNavigationBarColor(Color.TRANSPARENT);

        GameState state = GameState.load(this);
        playerNick = SeasonMatchEvent.playerNick(state);
        playerAvatarBase64 = SeasonMatchEvent.avatarBase64(this, state);
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            VibratorManager manager = (VibratorManager) getSystemService(VIBRATOR_MANAGER_SERVICE);
            if (manager != null) vibrator = manager.getDefaultVibrator();
        } else {
            vibrator = (Vibrator) getSystemService(VIBRATOR_SERVICE);
        }

        final FrameLayout root = new FrameLayout(this);
        root.setBackgroundColor(Color.BLACK);
        root.setOnApplyWindowInsetsListener(new View.OnApplyWindowInsetsListener() {
            @Override public WindowInsets onApplyWindowInsets(View v, WindowInsets insets) {
                v.setPadding(0, insets.getSystemWindowInsetTop(), 0, insets.getSystemWindowInsetBottom());
                return insets;
            }
        });

        // Никакой отдельной верхней панели: игра занимает весь экран под строкой состояния.
        // Заголовок и кнопка «Выход» нарисованы в её собственной шапке; выход идёт через мост.
        uiHandler = new Handler(Looper.getMainLooper());
        initNativeAudio();
        web = new WebView(this);
        web.setBackgroundColor(Color.BLACK);
        WebSettings settings = web.getSettings();
        settings.setJavaScriptEnabled(true);
        settings.setDomStorageEnabled(true);
        settings.setDatabaseEnabled(true);
        settings.setMediaPlaybackRequiresUserGesture(false);
        settings.setAllowFileAccess(false);
        settings.setAllowContentAccess(false);
        settings.setSupportZoom(false);
        settings.setBuiltInZoomControls(false);
        settings.setDisplayZoomControls(false);
        settings.setCacheMode(WebSettings.LOAD_NO_CACHE);
        if (!AppFlavor.STORE) WebView.setWebContentsDebuggingEnabled(true);
        web.addJavascriptInterface(new ProfileBridge(), "ShagoBridge");
        web.setWebChromeClient(new WebChromeClient() {
            @Override public boolean onConsoleMessage(android.webkit.ConsoleMessage msg) {
                Log.d(TAG, msg.message() + " @" + msg.lineNumber());
                return true;
            }
        });
        web.setWebViewClient(new WebViewClient() {
            @Override public WebResourceResponse shouldInterceptRequest(WebView view, WebResourceRequest request) {
                Uri uri = request.getUrl();
                if (uri == null || !"https".equals(uri.getScheme()) || !"seasonmatch.local".equals(uri.getHost())) {
                    return missing("text/plain", "Встроенная игра работает только из ресурсов приложения");
                }
                String path = uri.getPath();
                if (path == null || path.isEmpty() || "/".equals(path)) path = "/index.html";
                while (path.startsWith("/")) path = path.substring(1);
                if (path.contains("..")) return missing("text/plain", "Not found");
                String mime = mimeOf(path);
                try {
                    InputStream in = getAssets().open(SeasonMatchEvent.ASSET_DIR + "/" + path);
                    Map<String, String> headers = new HashMap<>();
                    headers.put("Cache-Control", "no-store");
                    headers.put("X-Content-Type-Options", "nosniff");
                    String encoding = mime.startsWith("text/") || mime.endsWith("javascript") ? "utf-8" : null;
                    return new WebResourceResponse(mime, encoding, 200, "OK", headers, in);
                } catch (IOException e) {
                    Log.w(TAG, "asset missing: " + path);
                    return missing("text/plain", "Not found: " + path);
                }
            }

            @Override public boolean shouldOverrideUrlLoading(WebView view, WebResourceRequest request) {
                return true; // никаких внешних переходов из игры
            }
        });

        root.addView(web, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
        setContentView(root);
        web.loadUrl(START_URL);
    }

    private static String mimeOf(String path) {
        String p = path.toLowerCase();
        if (p.endsWith(".html") || p.endsWith(".htm")) return "text/html";
        if (p.endsWith(".js")) return "application/javascript";
        if (p.endsWith(".wasm")) return "application/wasm";
        if (p.endsWith(".png")) return "image/png";
        if (p.endsWith(".json")) return "application/json";
        if (p.endsWith(".css")) return "text/css";
        if (p.endsWith(".svg")) return "image/svg+xml";
        return "application/octet-stream";
    }

    private static WebResourceResponse missing(String mime, String text) {
        Map<String, String> headers = new HashMap<>();
        headers.put("Cache-Control", "no-store");
        return new WebResourceResponse(mime, "utf-8", 404, "Not Found", headers,
                new ByteArrayInputStream(text.getBytes(StandardCharsets.UTF_8)));
    }

    /**
     * Просит Web-оболочку вытолкнуть user:// из памяти в IndexedDB и ждёт окончания sync.
     * Без этого при мгновенном onPause/onDestroy несохранённый ход терялся при следующем входе.
     */
    private void flushWebStorage(final Runnable after) {
        if (web == null) {
            after.run();
            return;
        }
        final long deadline = SystemClock.uptimeMillis() + 2500L;
        web.evaluateJavascript("(function(){try{if(!window.__shagoPersist)return 'unavailable';window.__shagoPersist();return 'started';}catch(e){return 'error';}})()",
                new ValueCallback<String>() {
                    @Override public void onReceiveValue(String ignored) { pollWebStorage(after, deadline); }
                });
    }

    private void pollWebStorage(final Runnable after, final long deadline) {
        if (web == null) {
            after.run();
            return;
        }
        web.evaluateJavascript("(function(){try{return window.__shagoPersistStatus?window.__shagoPersistStatus():'unavailable';}catch(e){return 'error';}})()",
                new ValueCallback<String>() {
                    @Override public void onReceiveValue(String raw) {
                        String state = raw == null ? "" : raw.replace("\"", "");
                        if ("ok".equals(state) || "error".equals(state) || "unavailable".equals(state)
                                || SystemClock.uptimeMillis() >= deadline) {
                            after.run();
                        } else if (web != null) {
                            uiHandler.postDelayed(new Runnable() {
                                @Override public void run() { pollWebStorage(after, deadline); }
                            }, 50);
                        }
                    }
                });
    }

    private static String themeHex(int color) { return String.format("#%06X", color & 0xFFFFFF); }

    /** Полная палитра Theme.java в виде JSON для GDScript; без картинок и внешних зависимостей. */
    private static String buildThemeJson() {
        try {
            JSONObject o = new JSONObject();
            o.put("id", Theme.mode());
            o.put("name", Theme.name());
            o.put("light", Theme.isLight());
            o.put("bg_top", themeHex(Theme.BG_TOP));
            o.put("bg_bottom", themeHex(Theme.BG_BOTTOM));
            o.put("surface", themeHex(Theme.SURFACE));
            o.put("surface_hi", themeHex(Theme.SURFACE_HI));
            o.put("stroke", themeHex(Theme.STROKE));
            o.put("text", themeHex(Theme.TEXT));
            o.put("dim", themeHex(Theme.DIM));
            o.put("muted", themeHex(Theme.MUTED));
            o.put("accent", themeHex(Theme.ACCENT));
            o.put("accent_soft", themeHex(Theme.ACCENT_SOFT));
            o.put("accent_deep", themeHex(Theme.ACCENT_DEEP));
            o.put("cyan", themeHex(Theme.CYAN));
            o.put("gold", themeHex(Theme.GOLD));
            o.put("danger", themeHex(Theme.DANGER));
            o.put("success", themeHex(Theme.SUCCESS));
            o.put("card", themeHex(Theme.CARD));
            o.put("card_stroke", themeHex(Theme.CARD_STROKE));
            o.put("nav", themeHex(Theme.NAV));
            o.put("panel_border", themeHex(Theme.PANEL_BORDER));
            o.put("chip", themeHex(Theme.CHIP));
            o.put("chip_border", themeHex(Theme.CHIP_BORDER));
            o.put("on_accent", themeHex(Theme.ON_ACCENT));
            return o.toString();
        } catch (Exception e) {
            Log.w(TAG, "Не удалось передать палитру темы", e);
            return "{}";
        }
    }

    private void extractAudioAsset(String name, File dst) throws IOException {
        File tmp = new File(dst.getParentFile(), dst.getName() + ".tmp");
        try (InputStream in = getAssets().open(SeasonMatchEvent.ASSET_DIR + "/audio/" + name + ".wav");
             OutputStream out = new FileOutputStream(tmp)) {
            byte[] buf = new byte[8192];
            int n;
            while ((n = in.read(buf)) > 0) out.write(buf, 0, n);
        }
        if (dst.exists() && !dst.delete()) throw new IOException("Не удалось обновить " + dst);
        if (!tmp.renameTo(dst)) throw new IOException("Не удалось переименовать " + tmp);
    }

    /**
     * Запасной нативный проигрыватель для встроенной Web-сборки.
     * На HONOR её AudioWorklet исправно крутит буферы, но движок присылает нули, поэтому
     * музыку и короткие эффекты играют MediaPlayer из тех же WAV-файлов игры.
     * Обычные Windows/Web-сборки этот путь не используют и звучат через AudioDirector Godot.
     */
    private void initNativeAudio() {
        try {
            File dir = new File(getCacheDir(), "seasonmatch_audio_native");
            if (!dir.isDirectory() && !dir.mkdirs()) throw new IOException("Не удалось создать каталог звуков");
            for (String name : SFX_NAMES) extractAudioAsset(name, new File(dir, name + ".wav"));
            File musicFile = new File(dir, "music.wav");
            extractAudioAsset("music", musicFile);
            nativeAudioDir = dir;
            // Готовим короткие голоса заранее, чтобы создание MediaPlayer не тормозило анимацию боя.
            for (String name : SFX_NAMES) {
                MediaPlayer fx = null;
                try {
                    fx = new MediaPlayer();
                    fx.setAudioAttributes(new AudioAttributes.Builder()
                            .setUsage(AudioAttributes.USAGE_GAME)
                            .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
                            .build());
                    fx.setDataSource(new File(dir, name + ".wav").getAbsolutePath());
                    fx.setLooping(false);
                    fx.prepare();
                    sfxPlayers.put(name, fx);
                } catch (Exception e) {
                    Log.w(TAG, "Не удалось подготовить эффект: " + name, e);
                    if (fx != null) { try { fx.release(); } catch (RuntimeException ignored) {} }
                }
            }
            final MediaPlayer mp = new MediaPlayer();
            musicPlayer = mp;
            mp.setAudioAttributes(new AudioAttributes.Builder()
                    .setUsage(AudioAttributes.USAGE_MEDIA)
                    .setContentType(AudioAttributes.CONTENT_TYPE_MUSIC)
                    .build());
            mp.setDataSource(musicFile.getAbsolutePath());
            mp.setLooping(true);
            mp.setVolume(NATIVE_MUSIC_GAIN, NATIVE_MUSIC_GAIN);
            mp.setOnPreparedListener(new MediaPlayer.OnPreparedListener() {
                @Override public void onPrepared(MediaPlayer player) {
                    if (musicPlayer != player) return;
                    nativeMusicPrepared = true;
                    syncNativeMusic();
                }
            });
            mp.setOnErrorListener(new MediaPlayer.OnErrorListener() {
                @Override public boolean onError(MediaPlayer player, int what, int extra) {
                    Log.w(TAG, "Ошибка MediaPlayer: " + what + "/" + extra);
                    if (musicPlayer == player) nativeMusicPrepared = false;
                    return true;
                }
            });
            mp.prepareAsync();
        } catch (Exception e) {
            Log.w(TAG, "Нативное аудио не запущено", e);
        }
    }

    private void syncNativeMusic() {
        if (musicPlayer == null || !nativeMusicPrepared) return;
        try {
            boolean playing = musicPlayer.isPlaying();
            boolean want = nativeMusicWanted && foreground;
            if (want && !playing) musicPlayer.start();
            else if (!want && playing) musicPlayer.pause();
        } catch (IllegalStateException e) {
            Log.w(TAG, "Не удалось переключить музыку", e);
        }
    }

    private void stopNativeSfx() {
        for (MediaPlayer player : sfxPlayers.values()) {
            try {
                if (player.isPlaying()) { player.pause(); player.seekTo(0); }
            } catch (RuntimeException ignored) {}
        }
    }

    private void releaseNativeAudio() {
        nativeMusicPrepared = false;
        for (MediaPlayer fx : sfxPlayers.values()) {
            try { fx.stop(); } catch (RuntimeException ignored) {}
            try { fx.release(); } catch (RuntimeException ignored) {}
        }
        sfxPlayers.clear();
        MediaPlayer mp = musicPlayer;
        musicPlayer = null;
        if (mp != null) {
            try { mp.stop(); } catch (RuntimeException ignored) {}
            try { mp.release(); } catch (RuntimeException ignored) {}
        }
        nativeAudioDir = null;
    }

    private void cleanupWeb() {
        if (webCleaned) return;
        webCleaned = true;
        WebView old = web;
        web = null;
        if (old != null) {
            old.stopLoading();
            old.removeJavascriptInterface("ShagoBridge");
            old.destroy();
        }
    }

    /**
     * Аккуратное закрытие: сначала дожидаемся IndexedDB-sync, затем штатный finish().
     * OnDestroy обязан сразу вызвать super.onDestroy(); откладывать его нельзя — Android
     * завершает процесс с SuperNotCalledException.
     */
    private void requestExit() {
        if (finishQueued || isFinishing() || isDestroyed()) return;
        finishQueued = true;
        flushWebStorage(new Runnable() {
            @Override public void run() {
                finishQueued = false;
                if (!isFinishing() && !isDestroyed()) finish();
            }
        });
    }

    @Override public void onBackPressed() { requestExit(); }

    @Override protected void onResume() {
        super.onResume();
        foreground = true;
        syncNativeMusic();
        if (web != null) {
            web.resumeTimers();
            web.onResume();
        }
    }

    @Override protected void onPause() {
        foreground = false;
        super.onPause();
        syncNativeMusic();
        if (web != null && !webCleaned) {
            // Пауза таймеров только после подтверждения sync: иначе IndexedDB не успевает записать ход.
            flushWebStorage(new Runnable() {
                @Override public void run() {
                    if (!foreground && web != null && !webCleaned) {
                        web.onPause();
                        web.pauseTimers();
                    }
                }
            });
        }
    }

    @Override protected void onDestroy() {
        // Сохранение к этому моменту уже синхронизировано в onPause или requestExit.
        // super.onDestroy() вызывается синхронно и ровно один раз; WebView освобождаем без loadUrl(about:blank).
        releaseNativeAudio();
        cleanupWeb();
        super.onDestroy();
    }
}
