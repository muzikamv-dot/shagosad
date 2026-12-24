package com.dsh.stepcounter;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.DialogInterface;
import android.content.Intent;
import android.graphics.Color;
import android.graphics.drawable.GradientDrawable;
import android.media.AudioAttributes;
import android.media.SoundPool;
import android.os.Bundle;
import android.view.Choreographer;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewGroup;
import android.view.WindowInsets;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.Toast;

import java.util.HashMap;
import java.util.HashSet;
import java.util.ArrayList;

/**
 * Экран игры «Танки» к 23 февраля: Battle City (10 уровней, один игрок).
 *
 * Логика и отрисовка — TankGame и TankView, здесь управление (крестовина + огонь),
 * звук через SoundPool, пауза, сохранение пройденных уровней и награда за все 10.
 */
public class TankActivity extends Activity {

    private TankGame game;
    private TankView view;
    private GameState state;
    private SoundPool sounds;
    private final HashMap<String, Integer> soundIds = new HashMap<>();
    private final HashSet<Integer> soundReady = new HashSet<>();
    /** Звуки, запрошенные до окончания загрузки SoundPool: они проиграются, как только загрузятся. */
    private final HashSet<String> pendingSounds = new HashSet<>();

    private boolean holdingUp, holdingDown, holdingLeft, holdingRight, holdingFire;
    private int firePhase = 0;

    private boolean running;
    private boolean paused;
    private boolean ending;          // показан финальный диалог (победа/поражение)
    /** Открыт диалог победы на этапе: игра стоит, пока не нажали «Дальше». */
    private boolean dialogPaused;
    /** После зачистки 10-го этапа идёт победный экран: не даём случайно выйти. */
    private boolean finalizing;
    private boolean framePosted;
    private long lastNs = 0;
    private double accumulator = 0;
    private TextView pauseBtn;
    private View pauseOverlay;

    private final Choreographer.FrameCallback frame = new Choreographer.FrameCallback() {
        @Override public void doFrame(long frameTimeNanos) {
            framePosted = false;
            if (!running) return;
            if (paused || ending || dialogPaused) {
                // на паузе/диалоге время не копим, иначе после «Дальше»
                // набежит очередь тиков
                lastNs = frameTimeNanos;
                accumulator = 0;
            } else {
                if (lastNs == 0) lastNs = frameTimeNanos;
                double steps = (frameTimeNanos - lastNs) / 1_000_000_000.0 * 60.0;
                lastNs = frameTimeNanos;
                if (steps > 4) steps = 4;
                accumulator += steps;
                while (accumulator >= 1.0) {
                    accumulator -= 1.0;
                    stepOnce();
                }
            }
            if (view != null) view.invalidate();
            if (running) scheduleFrame();
        }
    };

    private void scheduleFrame() {
        if (framePosted) return;
        framePosted = true;
        Choreographer.getInstance().postFrameCallback(frame);
    }

    private int dp(float v) { return Ui.dp(this, v); }

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        Theme.load(this);
        setTheme(Theme.styleRes());
        super.onCreate(savedInstanceState);
        Theme.bars(this);
        getWindow().setStatusBarColor(Color.TRANSPARENT);
        getWindow().setNavigationBarColor(Color.TRANSPARENT);

        state = GameState.load(this);
        game = new TankGame();
        view = new TankView(this, game);

        final FrameLayout root = new FrameLayout(this);
        root.setBackgroundColor(Color.BLACK);
        root.setOnApplyWindowInsetsListener(new View.OnApplyWindowInsetsListener() {
            @Override public WindowInsets onApplyWindowInsets(View v, WindowInsets insets) {
                v.setPadding(0, insets.getSystemWindowInsetTop(), 0, insets.getSystemWindowInsetBottom());
                return insets;
            }
        });

        LinearLayout column = new LinearLayout(this);
        column.setOrientation(LinearLayout.VERTICAL);
        column.setBackgroundColor(Color.BLACK);

        // верхняя строка: выход и пауза
        LinearLayout top = new LinearLayout(this);
        top.setOrientation(LinearLayout.HORIZONTAL);
        top.setGravity(Gravity.CENTER_VERTICAL);
        top.setPadding(dp(8), 0, dp(8), 0);

        TextView exitBtn = textButton("Выход");
        exitBtn.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) {
                if (finalizing) return;
                Haptics.tap(TankActivity.this);
                finish();
            }
        });
        top.addView(exitBtn);
        top.addView(new View(this), new LinearLayout.LayoutParams(0, 1, 1f));

        pauseBtn = textButton("Пауза");
        pauseBtn.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) {
                if (finalizing) return;
                Haptics.tap(TankActivity.this);
                setPaused(!paused);
            }
        });
        top.addView(pauseBtn);
        column.addView(top, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, dp(48)));

        // Поле занимает всё пространство между верхней строкой и управлением,
        // управление прижато к нижнему краю.
        column.addView(view, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f));
        column.addView(buildControls(), new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        root.addView(column, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));

        pauseOverlay = buildPauseOverlay();
        pauseOverlay.setVisibility(View.GONE);
        root.addView(pauseOverlay, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));

        setContentView(root);

        initSounds();
        game.setSoundListener(new TankGame.SoundListener() {
            @Override public void onSound(String name) { playSound(name); }
        });

        // старт с сохранённого уровня; после полного прохождения — снова с первого
        if (state.tankLevel >= TankEvent.LEVELS) {
            // страховка на случай старого сохранения: 10 этапов пройдены — награда выдана
            if (!state.tankCard) state.awardTank();
            state.tankLevel = 0;
            state.save(this);
        }
        int startLevel = Math.max(0, Math.min(TankEvent.LEVELS - 1, state.tankLevel));
        game.continueFromLevel(startLevel);
    }

    /** Один шаг 60 Гц + проверка прогресса/победы/поражения. */
    private void stepOnce() {
        boolean fire = holdingFire;
        if (holdingFire) {
            firePhase++;
            // удержание огня: импульс раз в 14 тиков, как на классической приставке
            if (firePhase % 14 >= 10) fire = false;
        } else {
            firePhase = 0;
        }
        game.setInput(holdingUp, holdingDown, holdingLeft, holdingRight, fire);
        game.tick();

        // победа на этапе: все враги уничтожены, пошёл подсчёт очков
        if (game.phase == TankGame.PHASE_CLEAR) {
            int won = Math.min(TankEvent.LEVELS, game.stageIdx + 1);
            if (won > state.tankLevel) {
                state.tankLevel = won;
                if (won >= TankEvent.LEVELS) finalizing = true;
                state.save(this);
                if (!state.tankCard && won < TankEvent.LEVELS) showWinDialog(won);
            }
        }

        if (!ending && game.phase == TankGame.PHASE_VICTORY) {
            ending = true;
            onVictory();
        } else if (!ending && game.phase == TankGame.PHASE_GAMEOVER) {
            ending = true;
            onGameOver();
        }
    }

    private void onVictory() {
        state.save(this);
        if (sounds != null) sounds.autoPause();

        UiDialog.Builder b = Ui.dialog(this);
        b.setTitle("Победа!");
        b.setMessage(!state.tankCard
                ? "Все 10 побед!\n\nНаграды: семечко «Февральской розы» и открытка к 23 февраля."
                : "Все 10 побед!\n\nНаграды за ивент уже в сумке.");
        b.setCancelable(false);
        b.setPositiveButton("Получить награды", new DialogInterface.OnClickListener() {
            @Override public void onClick(DialogInterface d, int w) {
                boolean got = state.awardTank();
                state.save(TankActivity.this);
                Toast.makeText(TankActivity.this, got
                        ? "Награды получены: семечко «Февральской розы» и открытка"
                        : "Награды уже в сумке", Toast.LENGTH_LONG).show();
                finishRun();
            }
        });
        b.show();
    }

    /** Награда уже получена: сброс прогресса к 1 уровню и возврат в окно ивента. */
    private void finishRun() {
        state.tankLevel = 0;
        state.save(this);
        finalizing = false;
        TankEvent.openEventWindow(this);
        finish();
    }

    @Override public void onBackPressed() {
        if (finalizing) return;   // награда уже получена, идём на победный экран
        super.onBackPressed();
    }

    private void onGameOver() {
        if (sounds != null) sounds.autoPause();
        UiDialog.Builder b = Ui.dialog(this);
        b.setTitle("Игра окончена");
        b.setMessage("Пройденные уровни сохранены — можно продолжить с того же этапа.");
        b.setCancelable(false);
        b.setPositiveButton("Ещё раз", new DialogInterface.OnClickListener() {
            @Override public void onClick(DialogInterface d, int w) { restart(); }
        });
        b.setNegativeButton("Выйти", new DialogInterface.OnClickListener() {
            @Override public void onClick(DialogInterface d, int w) { finish(); }
        });
        b.show();
    }

    /** После победы на этапе: «Ещё N побед до приза». Игра ждёт «Дальше». */
    private void showWinDialog(int won) {
        dialogPaused = true;
        if (sounds != null) sounds.autoPause();
        final int left = TankEvent.LEVELS - won;
        UiDialog.Builder b = Ui.dialog(this);
        b.setTitle("Победа!");
        b.setMessage("Этап " + won + " пройден.\n\nЕщё " + left + " "
                + TankEvent.winsWord(left) + " до приза.");
        b.setCancelable(false);
        b.setPositiveButton("Дальше", new DialogInterface.OnClickListener() {
            @Override public void onClick(DialogInterface d, int w) { resumeAfterDialog(); }
        });
        b.setOnDismissListener(new DialogInterface.OnDismissListener() {
            @Override public void onDismiss(DialogInterface d) { resumeAfterDialog(); }
        });
        b.show();
    }

    private void resumeAfterDialog() {
        if (!dialogPaused) return;
        dialogPaused = false;
        lastNs = 0;
        accumulator = 0;
        if (sounds != null && !paused) sounds.autoResume();
    }

    private void restart() {
        ending = false;
        paused = false;
        dialogPaused = false;
        pauseOverlay.setVisibility(View.GONE);
        pauseBtn.setText("Пауза");
        int lvl = Math.max(0, Math.min(TankEvent.LEVELS - 1, state.tankLevel));
        game.continueFromLevel(lvl);
        if (sounds != null) sounds.autoResume();
        lastNs = 0;
        accumulator = 0;
        scheduleFrame();
    }

    private void setPaused(boolean p) {
        if (ending || paused == p) return;
        paused = p;
        if (p) {
            holdingUp = holdingDown = holdingLeft = holdingRight = holdingFire = false;
        }
        game.setPaused(p);
        pauseBtn.setText(p ? "Продолжить" : "Пауза");
        pauseOverlay.setVisibility(p ? View.VISIBLE : View.GONE);
        if (sounds != null) {
            if (p) sounds.autoPause(); else sounds.autoResume();
        }
        if (!p) {
            lastNs = 0;
            accumulator = 0;
        }
    }

    @Override protected void onResume() {
        super.onResume();
        if (!ending) {
            running = true;
            lastNs = 0;
            accumulator = 0;
            scheduleFrame();
            if (sounds != null && !paused) sounds.autoResume();
        }
    }

    @Override protected void onPause() {
        running = false;
        if (sounds != null) sounds.autoPause();
        persistProgress();
        super.onPause();
    }

    @Override protected void onDestroy() {
        running = false;
        if (sounds != null) {
            sounds.release();
            sounds = null;
        }
        super.onDestroy();
    }

    private void persistProgress() {
        if (state == null || game == null) return;
        int cleared = Math.max(0, Math.min(TankEvent.LEVELS, game.currentLevel()));
        if (cleared > state.tankLevel) {
            state.tankLevel = cleared;
            state.save(this);
        }
    }

    // ---------------- управление ----------------

    private View buildControls() {
        final int bs = 54;

        LinearLayout bar = new LinearLayout(this);
        bar.setOrientation(LinearLayout.HORIZONTAL);
        bar.setGravity(Gravity.CENTER_VERTICAL);
        bar.setPadding(dp(12), dp(6), dp(16), dp(10));

        LinearLayout pad = new LinearLayout(this);
        pad.setOrientation(LinearLayout.VERTICAL);
        pad.setGravity(Gravity.CENTER_HORIZONTAL);

        LinearLayout r1 = new LinearLayout(this);
        r1.setGravity(Gravity.CENTER);
        r1.addView(spacer(bs), padLp(bs));
        r1.addView(makeDir("↑", "Вверх", 0), padLp(bs));
        r1.addView(spacer(bs), padLp(bs));
        pad.addView(r1);

        LinearLayout r2 = new LinearLayout(this);
        r2.setGravity(Gravity.CENTER);
        r2.addView(makeDir("←", "Влево", 2), padLp(bs));
        r2.addView(spacer(bs), padLp(bs));
        r2.addView(makeDir("→", "Вправо", 3), padLp(bs));
        pad.addView(r2);

        LinearLayout r3 = new LinearLayout(this);
        r3.setGravity(Gravity.CENTER);
        r3.addView(spacer(bs), padLp(bs));
        r3.addView(makeDir("↓", "Вниз", 1), padLp(bs));
        r3.addView(spacer(bs), padLp(bs));
        pad.addView(r3);

        bar.addView(pad, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        bar.addView(new View(this), new LinearLayout.LayoutParams(0, 1, 1f));
        bar.addView(makeFire(), new LinearLayout.LayoutParams(dp(80), dp(80)));
        return bar;
    }

    private LinearLayout.LayoutParams padLp(int size) {
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(dp(size), dp(size));
        int m = dp(3);
        lp.setMargins(m, m, m, m);
        return lp;
    }

    private View spacer(int size) {
        return new View(this);
    }

    private View makeDir(String symbol, String desc, final int dir) {
        final TextView b = new TextView(this);
        b.setText(symbol);
        b.setTextSize(18);
        b.setTextColor(Theme.TEXT);
        b.setGravity(Gravity.CENTER);
        b.setIncludeFontPadding(false);
        b.setContentDescription(desc);
        final GradientDrawable normal = new GradientDrawable();
        normal.setCornerRadius(dp(14));
        normal.setColor(Theme.SURFACE_HI);
        normal.setStroke(dp(1), Theme.STROKE);
        final GradientDrawable pressed = new GradientDrawable();
        pressed.setCornerRadius(dp(14));
        pressed.setColor(Theme.ACCENT);
        pressed.setStroke(dp(2), Theme.ACCENT_SOFT);
        b.setBackground(normal);
        b.setFocusable(true);
        b.setClickable(true);
        b.setOnTouchListener(new View.OnTouchListener() {
            @Override public boolean onTouch(View v, MotionEvent e) {
                switch (e.getActionMasked()) {
                    case MotionEvent.ACTION_DOWN:
                        setHold(dir, true);
                        Haptics.tap(TankActivity.this);
                        v.setBackground(pressed);
                        b.setTextColor(Theme.ON_ACCENT);
                        b.animate().scaleX(0.90f).scaleY(0.90f).setDuration(55).start();
                        return true;
                    case MotionEvent.ACTION_UP:
                    case MotionEvent.ACTION_CANCEL:
                        setHold(dir, false);
                        v.setBackground(normal);
                        b.setTextColor(Theme.TEXT);
                        b.animate().scaleX(1f).scaleY(1f).setDuration(95).start();
                        return true;
                }
                return false;
            }
        });
        return b;
    }

    private View makeFire() {
        final TextView b = new TextView(this);
        b.setText("ОГОНЬ");
        b.setTextSize(14);
        b.setTypeface(Ui.medium());
        b.setTextColor(Theme.ON_ACCENT);
        b.setGravity(Gravity.CENTER);
        b.setIncludeFontPadding(false);
        b.setContentDescription("Огонь");
        final GradientDrawable normal = new GradientDrawable();
        normal.setShape(GradientDrawable.OVAL);
        normal.setColor(Theme.ACCENT);
        final GradientDrawable pressed = new GradientDrawable();
        pressed.setShape(GradientDrawable.OVAL);
        pressed.setColor(Theme.ACCENT_DEEP);
        pressed.setStroke(dp(2), Theme.ACCENT_SOFT);
        b.setBackground(normal);
        b.setFocusable(true);
        b.setClickable(true);
        b.setOnTouchListener(new View.OnTouchListener() {
            @Override public boolean onTouch(View v, MotionEvent e) {
                switch (e.getActionMasked()) {
                    case MotionEvent.ACTION_DOWN:
                        setHold(4, true);
                        Haptics.tap(TankActivity.this);
                        v.setBackground(pressed);
                        b.animate().scaleX(0.90f).scaleY(0.90f).setDuration(55).start();
                        return true;
                    case MotionEvent.ACTION_UP:
                    case MotionEvent.ACTION_CANCEL:
                        setHold(4, false);
                        v.setBackground(normal);
                        b.animate().scaleX(1f).scaleY(1f).setDuration(95).start();
                        return true;
                }
                return false;
            }
        });
        return b;
    }

    private void setHold(int dir, boolean on) {
        switch (dir) {
            case 0: holdingUp = on; break;
            case 1: holdingDown = on; break;
            case 2: holdingLeft = on; break;
            case 3: holdingRight = on; break;
            case 4: holdingFire = on; if (on) firePhase = 0; break;
        }
    }

    private TextView textButton(String label) {
        TextView t = new TextView(this);
        t.setText(label);
        t.setTextSize(Ui.T_CAPTION);
        t.setTextColor(Theme.MUTED);
        t.setGravity(Gravity.CENTER);
        t.setIncludeFontPadding(false);
        t.setMinHeight(dp(Ui.TOUCH));
        t.setMinimumHeight(dp(Ui.TOUCH));
        t.setMinWidth(dp(Ui.TOUCH));
        t.setMinimumWidth(dp(Ui.TOUCH));
        t.setPadding(dp(12), 0, dp(12), 0);
        t.setFocusable(true);
        t.setClickable(true);
        return t;
    }

    private View buildPauseOverlay() {
        FrameLayout layer = new FrameLayout(this);
        layer.setBackgroundColor(Theme.SCRIM);
        layer.setClickable(true);

        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setGravity(Gravity.CENTER_HORIZONTAL);
        GradientDrawable bg = new GradientDrawable();
        bg.setColor(Theme.SURFACE);
        bg.setCornerRadius(dp(Ui.R_LARGE));
        bg.setStroke(dp(1), Theme.STROKE);
        box.setBackground(bg);
        box.setPadding(dp(24), dp(20), dp(24), dp(20));

        TextView title = new TextView(this);
        title.setText("Пауза");
        title.setTextSize(22);
        title.setTypeface(Ui.medium());
        title.setTextColor(Theme.TEXT);
        title.setGravity(Gravity.CENTER);
        box.addView(title);

        TextView btn = new TextView(this);
        btn.setText("Продолжить");
        btn.setTextSize(Ui.T_BODY);
        btn.setTypeface(Ui.medium());
        btn.setTextColor(Theme.ON_ACCENT);
        btn.setGravity(Gravity.CENTER);
        btn.setMinHeight(dp(Ui.TOUCH));
        btn.setMinimumHeight(dp(Ui.TOUCH));
        btn.setPadding(dp(24), dp(12), dp(24), dp(12));
        GradientDrawable bbg = new GradientDrawable();
        bbg.setCornerRadius(dp(Ui.R_LARGE));
        bbg.setColor(Theme.ACCENT);
        btn.setBackground(bbg);
        btn.setFocusable(true);
        btn.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { setPaused(false); }
        });
        LinearLayout.LayoutParams blp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        blp.topMargin = dp(12);
        box.addView(btn, blp);

        FrameLayout.LayoutParams lp = new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.gravity = Gravity.CENTER;
        layer.addView(box, lp);
        return layer;
    }

    // ---------------- звук ----------------

    private void initSounds() {
        AudioAttributes attrs = new AudioAttributes.Builder()
                .setUsage(AudioAttributes.USAGE_GAME)
                .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
                .build();
        sounds = new SoundPool.Builder().setMaxStreams(6).setAudioAttributes(attrs).build();
        sounds.setOnLoadCompleteListener(new SoundPool.OnLoadCompleteListener() {
            @Override public void onLoadComplete(SoundPool sp, int sampleId, int status) {
                if (status != 0 || sounds == null) return;
                soundReady.add(sampleId);
                // звук мог быть запрошен до завершения загрузки (например, мелодия
                // уровня сразу при входе в игру) — проигрываем его сейчас
                for (String n : new ArrayList<String>(pendingSounds)) {
                    Integer sid = soundIds.get(n);
                    if (sid != null && sid == sampleId) {
                        pendingSounds.remove(n);
                        sp.play(sampleId, 1f, 1f, 1, 0, 1f);
                    }
                }
            }
        });
        final String[] names = {
                "pause", "bgm", "life", "powerup", "explosion", "powerup_appear",
                "eagle_hit", "brick", "steel", "armor", "fire", "enemy_fire",
                "engine", "eagle_alarm", "tally_tick", "stage_clear", "victory",
                "tally_done"
        };
        for (String n : names) {
            int res = getResources().getIdentifier("tank_" + n, "raw", getPackageName());
            if (res == 0) continue;
            int id = sounds.load(this, res, 1);
            soundIds.put(n, id);
        }
    }

    private void playSound(String name) {
        if (sounds == null || name == null) return;
        Integer id = soundIds.get(name);
        if (id == null) return;
        if (soundReady.contains(id)) {
            sounds.play(id, 1f, 1f, 1, 0, 1f);
        } else {
            pendingSounds.add(name);
        }
    }

    @Override protected void onActivityResult(int req, int res, Intent data) {
        super.onActivityResult(req, res, data);
        Postcard.onSaveResult(this, req, res, data);
    }
}
