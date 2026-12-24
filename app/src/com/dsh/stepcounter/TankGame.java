package com.dsh.stepcounter;

import java.util.Random;

/**
 * Battle City — игровая логика (порт web/game.js, 60 Гц, один игрок, 10 уровней).
 * Класс самодостаточен: только JDK. Никакого UI/ввода/звука — только события SoundListener.
 * Публичные поля состояния читает TankView (один пакет).
 */
public final class TankGame {

    // ─── Константы экрана/поля ───
    public static final int LEVEL_COUNT = 10;
    public static final int NES_W = 256;
    public static final int NES_H = 240;
    public static final int FX = 16, FY = 16, META = 16, GW = 13, GH = 13;
    public static final int TANK_SZ = 16;

    // ─── Направления: 0=UP 1=LEFT 2=DOWN 3=RIGHT ───
    public static final int UP = 0, LEFT = 1, DOWN = 2, RIGHT = 3;
    public static final int[] DX = {0, -1, 0, 1};
    public static final int[] DY = {-1, 0, 1, 0};

    // ─── Типы клеток поля ───
    public static final int BRICK_R = 0, BRICK_B = 1, BRICK_L = 2, BRICK_T = 3, BRICK = 4;
    public static final int STEEL_R = 5, STEEL_B = 6, STEEL_L = 7, STEEL_T = 8, STEEL = 9;
    public static final int WATER = 10, TREES = 11, ICE = 12, EMPTY = 13;

    // ─── Фазы игры ───
    public static final int PHASE_TITLE = 0;
    public static final int PHASE_START = 1;   // баннер STAGE XX (3 c), затем бой
    public static final int PHASE_PLAY = 2;
    public static final int PHASE_CLEAR = 3;   // экран подсчёта после зачистки этапа
    public static final int PHASE_GAMEOVER_TALLY = 4;
    public static final int PHASE_GAMEOVER = 5;
    public static final int PHASE_VICTORY = 6;

    // ─── Позиции ───
    public static final int EAGLE_X = 0x78, EAGLE_Y = 0xD8;
    public static final int P1_SPAWN_X = 0x58, P1_SPAWN_Y = 0xD8;
    public static final int P2_SPAWN_X = 0x98, P2_SPAWN_Y = 0xD8;
    static final int EN_SPAWN_Y = 0x18;
    static final int[] EN_SPAWN_X = {0x18, 0x78, 0xD8};
    // П-образная кирпичная стена вокруг орла: row, col, маска четвертей (TL=bit0..BR=bit3)
    static final int[] EAGLE_WALL_ROW = {11, 11, 11, 12, 12};
    static final int[] EAGLE_WALL_COL = {5, 6, 7, 5, 7};
    static final int[] EAGLE_WALL_BITS = {0b1000, 0b1100, 0b0100, 0b1010, 0b0101};

    static final int[] DIR_TARGET_TABLE = {
        0, 0, 0, 1, 0, 3, 2, 2, 2,
        1, 0, 3, 1, 0, 3, 1, 2, 3
    };
    static final int[] POWERUP_RNG = {0, 1, 2, 3, 4, 5, 4, 3};
    static final int[] POWERUP_COORDS = {48, 96, 144, 192};
    static final int[] WIGGLE_X = {0, -1, 0, 1};
    static final int[] WIGGLE_Y = {-1, 0, 1, 0};
    static final int[] STEEL_BLOCK = {0b1010, 0b1100, 0b0101, 0b0011};

    // Врагов на этап: было 20 как в оригинале; по слову Максима (17.12.2026) сначала 10,
    // затем ещё вдвое меньше — по 5 танков противника на каждом уровне.
    public static final int ENEMIES_PER_STAGE = 5;

    // Таблица типов врагов по этапам (0=basic, 1=fast, 2=power, 3=armor), 20 в таблице;
    // из неё берутся танки через один, чтобы сохранить соотношение типов на этапе.
    static final int[][] ENEMY_TYPE_TABLE = {
        {0,0,0,0,0,0,0,0,0,0,0,0,0,0,0,0,0,0,1,1},
        {3,3,1,1,1,1,0,0,0,0,0,0,0,0,0,0,0,0,0,0},
        {0,0,0,0,0,0,0,0,0,0,0,0,0,0,1,1,1,1,3,3},
        {2,2,2,2,2,2,2,2,2,2,1,1,1,1,1,0,0,3,3,3},
        {2,2,2,2,2,3,3,0,0,0,0,0,0,0,0,1,1,1,1,1},
        {2,2,2,2,2,2,2,1,1,0,0,0,0,0,0,0,0,0,3,3},
        {0,0,0,1,1,1,1,2,2,2,2,2,2,0,0,0,0,0,0,0},
        {2,2,2,2,2,2,2,3,3,1,1,1,1,0,0,0,0,0,0,0},
        {0,0,0,0,0,0,1,1,1,1,2,2,2,2,2,2,2,3,3,3},
        {0,0,0,0,0,0,0,0,0,0,0,0,1,1,2,2,2,2,3,3}
    };

    // Карты 10 этапов из tank_levels.json (0-15 как в game.js)
    private static final int[][][] LEVEL_MAPS = {
        { // stage 1
            {13,13,13,13,13,13,13,13,13,13,13,13,13},
            {13,4,13,4,13,4,13,4,13,4,13,4,13},
            {13,4,13,4,13,4,13,4,13,4,13,4,13},
            {13,4,13,4,13,4,9,4,13,4,13,4,13},
            {13,4,13,4,13,3,13,3,13,4,13,4,13},
            {13,3,13,3,13,1,13,1,13,3,13,3,13},
            {1,13,1,1,13,3,13,3,13,1,1,13,1},
            {8,13,3,3,13,1,13,1,13,3,3,13,8},
            {13,1,13,1,13,4,4,4,13,1,13,1,13},
            {13,4,13,4,13,4,13,4,13,4,13,4,13},
            {13,4,13,4,13,3,13,3,13,4,13,4,13},
            {13,4,13,4,13,13,13,13,13,4,13,4,13},
            {13,13,13,13,13,13,13,13,13,13,13,13,13}
        },
        { // stage 2
            {13,13,13,13,4,13,13,13,4,13,13,13,13},
            {13,11,11,11,4,13,13,13,13,13,6,6,6},
            {4,11,11,11,13,13,13,13,13,13,13,13,13},
            {11,11,11,11,13,13,13,4,13,4,4,4,2},
            {11,11,11,11,4,4,4,3,13,4,13,0,13},
            {11,11,11,11,13,13,4,13,13,13,13,0,13},
            {13,11,13,13,13,13,9,9,9,13,13,11,13},
            {13,1,13,1,13,13,13,13,13,11,11,11,11},
            {4,2,0,4,2,0,3,3,3,11,11,11,11},
            {13,13,13,13,13,4,13,1,1,11,11,11,11},
            {4,13,13,7,13,13,13,3,3,11,11,11,13},
            {4,4,13,7,13,13,13,13,13,11,11,11,13},
            {9,4,4,13,13,13,13,13,13,4,13,13,13}
        },
        { // stage 3
            {13,13,13,9,13,13,13,9,13,13,13,13,13},
            {13,4,13,9,13,13,13,4,13,4,13,4,13},
            {13,4,13,13,13,13,4,4,13,4,9,4,13},
            {13,13,13,4,13,13,13,13,13,9,13,13,13},
            {11,13,13,4,13,13,9,13,13,4,11,4,9},
            {11,11,13,13,13,4,13,13,9,13,11,13,13},
            {13,4,4,4,11,11,11,9,13,13,11,4,13},
            {13,13,13,9,11,4,13,4,13,4,13,4,13},
            {9,4,13,9,13,4,13,4,13,13,13,4,13},
            {13,4,13,4,13,4,4,4,13,4,9,4,13},
            {13,4,13,4,13,4,4,4,13,13,13,13,13},
            {13,4,13,13,13,13,13,13,13,4,13,4,13},
            {13,4,13,4,13,13,13,13,13,4,4,4,13}
        },
        { // stage 4
            {13,11,11,13,13,13,13,13,13,13,13,11,13},
            {11,11,13,13,1,4,4,1,1,13,13,13,11},
            {11,13,13,0,4,4,4,4,4,4,1,13,8},
            {8,13,13,4,4,4,4,4,4,4,4,2,13},
            {13,13,0,3,13,13,13,3,4,4,13,2,13},
            {10,13,0,13,7,13,7,13,4,2,13,13,13},
            {13,13,4,13,1,1,13,13,4,2,13,10,10},
            {13,13,4,4,4,4,4,4,4,4,13,13,13},
            {13,0,4,4,4,4,4,4,4,4,2,13,13},
            {13,3,3,4,4,4,4,4,4,3,3,13,13},
            {13,4,4,1,3,4,4,3,1,4,4,13,11},
            {11,13,3,3,13,13,13,13,3,3,13,11,11},
            {9,11,13,13,13,13,13,13,13,13,11,11,9}
        },
        { // stage 5
            {13,13,13,13,4,4,4,13,13,13,13,13,13},
            {6,13,1,13,4,13,13,13,8,8,9,13,13},
            {9,13,4,13,13,13,4,13,13,13,13,13,13},
            {4,13,4,4,4,13,4,4,13,10,10,10,13},
            {3,13,13,13,3,13,13,13,13,10,13,13,13},
            {13,13,1,13,10,10,13,10,10,10,13,4,4},
            {4,4,13,13,10,4,13,4,2,13,13,13,13},
            {13,13,13,13,10,13,13,13,13,13,5,7,13},
            {10,10,10,13,10,13,9,13,4,13,5,13,13},
            {13,13,13,1,1,13,13,13,13,13,5,4,4},
            {13,13,13,13,4,3,3,3,4,1,13,13,13},
            {4,4,3,13,13,13,13,13,13,3,4,13,13},
            {3,13,13,13,13,13,13,13,13,13,13,13,13}
        },
        { // stage 6
            {13,13,13,13,13,13,13,8,8,13,13,13,13},
            {13,13,9,8,8,8,13,13,13,13,9,13,13},
            {13,13,9,13,13,13,11,13,8,9,9,13,13},
            {13,9,13,13,13,11,9,13,13,13,9,13,13},
            {13,13,13,13,11,9,9,13,13,13,8,9,13},
            {13,9,13,11,9,9,9,13,9,13,13,13,13},
            {13,5,13,9,9,13,13,13,9,9,13,13,13},
            {7,13,13,13,9,13,9,9,9,13,13,5,13},
            {13,5,9,13,13,13,9,9,11,13,13,9,13},
            {13,9,13,13,13,13,9,11,13,13,9,9,13},
            {13,8,8,9,13,13,11,13,13,9,13,13,13},
            {13,13,13,13,13,13,13,13,13,8,13,6,9},
            {6,6,13,13,13,13,13,13,13,13,13,13,13}
        },
        { // stage 7
            {13,13,13,13,13,13,13,13,13,13,13,13,13},
            {13,0,3,4,13,13,13,13,13,13,4,3,2},
            {0,3,13,13,4,13,11,11,13,4,13,13,0},
            {4,13,13,13,4,11,11,11,11,4,13,13,0},
            {4,13,13,0,4,11,9,9,11,4,2,13,4},
            {0,1,1,4,10,10,10,10,10,10,4,4,4},
            {13,4,4,4,9,9,4,9,9,4,4,4,2},
            {13,13,4,4,9,13,4,13,9,4,4,2,13},
            {13,13,4,4,4,4,4,4,4,4,4,2,13},
            {4,11,3,3,3,9,9,3,3,3,3,11,4},
            {4,11,11,11,11,11,11,11,11,11,11,11,4},
            {13,13,11,11,11,1,1,1,11,11,11,11,13},
            {13,13,13,2,13,4,13,4,13,13,2,13,13}
        },
        { // stage 8
            {13,13,13,13,13,0,13,2,11,11,13,13,13},
            {13,2,5,13,2,13,13,13,0,11,2,0,11},
            {13,2,5,13,2,13,4,13,0,11,2,0,11},
            {13,4,13,13,4,13,9,13,4,11,13,4,11},
            {13,13,13,0,8,13,4,13,3,7,13,11,11},
            {4,4,2,13,13,11,4,11,13,13,0,4,4},
            {13,13,13,13,0,11,11,11,2,13,13,13,13},
            {9,4,4,13,3,11,11,11,3,0,4,4,9},
            {8,8,8,13,1,13,11,13,1,13,8,8,8},
            {13,4,13,13,4,13,13,13,4,13,13,13,13},
            {13,4,2,13,13,3,13,3,13,13,0,4,11},
            {13,13,3,13,13,13,13,13,13,13,11,11,11},
            {13,13,1,13,13,13,13,13,13,13,1,11,11}
        },
        { // stage 9
            {13,13,13,13,13,13,4,4,4,4,13,13,13},
            {13,4,4,4,1,13,1,13,13,4,13,13,13},
            {13,13,13,13,4,13,3,13,13,13,13,4,4},
            {13,10,10,10,10,10,13,4,2,13,13,4,8},
            {13,13,6,6,6,10,13,4,13,9,7,4,13},
            {4,13,4,4,4,10,10,10,13,10,4,4,13},
            {13,13,13,13,9,10,13,13,13,10,8,13,13},
            {10,10,10,13,10,10,4,4,13,10,13,13,13},
            {13,13,13,13,13,4,8,8,13,10,10,10,13},
            {4,4,4,13,13,13,13,13,13,13,13,13,13},
            {13,13,4,13,8,8,13,13,13,4,4,13,0},
            {4,13,13,13,13,13,13,13,13,4,13,13,4},
            {13,13,13,13,13,13,13,13,13,13,13,13,13}
        },
        { // stage 10
            {13,13,13,13,13,9,13,4,13,4,4,13,13},
            {13,0,4,4,4,4,13,4,13,13,13,13,13},
            {13,13,13,2,13,4,13,4,4,13,11,11,11},
            {13,0,13,13,13,13,13,9,13,11,11,11,11},
            {13,0,13,4,4,4,9,4,4,11,11,3,9},
            {13,3,3,3,9,13,13,4,13,11,11,13,0},
            {0,4,4,4,13,9,11,11,11,11,11,13,13},
            {13,13,13,9,13,13,11,11,11,11,11,4,13},
            {9,4,13,11,11,11,11,9,11,11,11,4,13},
            {0,4,11,11,11,11,11,13,13,13,13,4,2},
            {13,4,11,11,13,13,13,13,8,4,4,4,13},
            {13,13,11,11,13,13,13,13,13,4,13,0,13},
            {13,1,11,11,13,13,13,13,13,13,13,13,13}
        }
    };

    // ─── Вложенные типы ───
    public interface SoundListener {
        void onSound(String name);
    }

    public static final class Entity {
        public int slot;
        public int x, y, dir;
        public boolean alive;
        public int type;
        public int starLevel;
        public int shieldTimer;
        public int armorHits;
        public boolean powerUpTank;
        public int blinkFrame;
        public int spawnAnim;
        public int stunTimer;
        public int animBit;
        public int deathTimer;
        public int lastHitBy;
        public boolean isPlayer;
    }

    public static final class Bullet {
        public int slot;
        public int x, y, dir;
        public boolean active;
        public boolean armor;
        public boolean powered;
        public int owner = -1;
        public int explodeTimer;
        public int ex, ey, edir;
    }

    public static final class PowerUp {
        public int x, y, type;
        PowerUp(int x, int y, int type) { this.x = x; this.y = y; this.type = type; }
    }

    public static final class TallyState {
        public int[] countsLeft;
        public int row;
        public int frameTimer;
        public boolean done;
        TallyState(int[] kills) {
            countsLeft = new int[4];
            System.arraycopy(kills, 0, countsLeft, 0, 4);
        }
    }

    // ─── Публичное состояние для TankView ───
    public int phase = PHASE_TITLE;
    public int frameCount;
    public int stageIdx;
    public int selectedStage;
    public int titleFrame;
    public int titleCursor;
    public int bgPaletteSet = 3;
    public int phaseTimer;
    public int[][] grid;
    public int[][] brickBits;
    public Entity[] entities;
    public Bullet[] bullets;
    public PowerUp powerUp;
    public int puFlashTimer;
    public int puFlashPosX, puFlashPosY;
    public boolean puFlashPosSet;
    public int eagleExpTimer;
    public boolean eagleAlive = true;
    public int freezeTimer;
    public int shovelTimer;
    public int enemiesLeft;
    public int activeEnemyCount;
    public int p1Score;
    public int p1Lives = 2;
    public int hiScore = 20000;
    public int newHiScorePlayer;
    public final int[] killCounts = new int[4];
    public TallyState tallyState;
    public int goScrollX, goScrollY, goScrollDir, goScrollTimer, goScrollFrame;
    public int victoryPhase, victoryTimer, victoryScrollX;
    public boolean paused;

    // ─── Внутреннее состояние ───
    private int p1NextLifeScore = 20000;
    private int spawnRot;
    private int spawnDelay;
    private int grenadeFlash;
    private final int[] playerRespawnTimer = new int[2];
    private boolean fireHeld;
    private boolean engineOn;
    private boolean prevFireDown;
    private boolean inputUp, inputDown, inputLeft, inputRight, inputFire;
    private final Random rnd;
    private SoundListener soundListener;

    public TankGame() { this(new Random()); }

    public TankGame(long seed) { this(new Random(seed)); }

    private TankGame(Random r) {
        this.rnd = r;
        grid = new int[GH][GW];
        brickBits = new int[GH][GW];
        for (int row = 0; row < GH; row++)
            for (int col = 0; col < GW; col++) grid[row][col] = EMPTY;
        entities = new Entity[8];
        for (int i = 0; i < 8; i++) entities[i] = makeEntity(i);
        bullets = new Bullet[10];
        for (int i = 0; i < 10; i++) bullets[i] = makeBullet(i);
        showTitle();
    }

    // ─── Публичный API для приложения ───

    public void setSoundListener(SoundListener l) {
        this.soundListener = l;
    }

    /** Старт новой игры с уровня 0..9: сброс счёта/жизней, баннер STAGE + 3 c, затем бой. */
    public void startGame(int level) {
        p1Score = 0;
        p1Lives = 2;
        p1NextLifeScore = 20000;
        newHiScorePlayer = 0;
        paused = false;
        engineOn = false;
        initLevel(clampLevel(level));
    }

    /** Продолжение с уровня 0..9 сразу в бою (без баннера), сброс счёта/жизней. */
    public void continueFromLevel(int level) {
        p1Score = 0;
        p1Lives = 2;
        p1NextLifeScore = 20000;
        newHiScorePlayer = 0;
        paused = false;
        engineOn = false;
        initLevel(clampLevel(level));
        phase = PHASE_PLAY;
        phaseTimer = 0;
        startBGM();
    }

    /** Экран заголовка (без меню-ввода; запуск игры — startGame/continueFromLevel). */
    public void showTitle() {
        bgPaletteSet = 3;
        phase = PHASE_TITLE;
        titleFrame = 0;
        paused = false;
        engineOn = false;
        fireHeld = false;
    }

    public void setInput(boolean up, boolean down, boolean left, boolean right, boolean fire) {
        inputUp = up;
        inputDown = down;
        inputLeft = left;
        inputRight = right;
        inputFire = fire;
    }

    public void setPaused(boolean p) {
        if (paused == p) return;
        paused = p;
        engineOn = false;
        sfxPause();
    }

    public boolean isPaused() { return paused; }

    public boolean isGameOver() { return phase == PHASE_GAMEOVER_TALLY || phase == PHASE_GAMEOVER; }

    public boolean isVictory() { return phase == PHASE_VICTORY; }

    public int currentLevel() { return stageIdx; }

    public int score() { return p1Score; }

    /** Оставшиеся танки игрока (как в HUD: p1Lives + 1, не меньше 0). */
    public int lives() { return Math.max(0, p1Lives + 1); }

    /** Номер этапа для показа (1..10). */
    public int stage() { return stageIdx + 1; }

    /** Один шаг 60 Гц. */
    public void tick() {
        if (paused) return;
        frameCount++;
        boolean firePressed = inputFire && !prevFireDown;
        prevFireDown = inputFire;

        if (phase == PHASE_PLAY) {
            boolean anyMoving = entities[0] != null && entities[0].alive && p1Dir() != -1;
            if (anyMoving && !engineOn) {
                sfxStartEngine();
            } else if (!anyMoving && engineOn) {
                engineOn = false;
            }
            tickPaletteFlash();
            tickTimers();
            moveEntities();
            moveBullets();
            bulletBulletCancel();
            bulletEntityCollision();
            tickEnemySpawn();
            handlePlayerFire();
            handleEnemyFire();
            checkPowerUpCollision();
            if (!eagleAlive && eagleExpTimer == 0 && goScrollTimer == 0) {
                goScrollX = 0x70;
                goScrollY = 0xF0;
                goScrollDir = 0;
                goScrollTimer = 0x11;
                goScrollFrame = 0;
            }
            tickGoScroll();
            checkStageClear();
            return;
        }
        if (phase == PHASE_START) {
            phaseTimer--;
            if (phaseTimer <= 0) {
                phase = PHASE_PLAY;
                startBGM();
            }
            return;
        }
        if (phase == PHASE_CLEAR) {
            tickClear();
            return;
        }
        if (phase == PHASE_GAMEOVER_TALLY) {
            tickGameOverTally();
            return;
        }
        if (phase == PHASE_GAMEOVER) {
            if (firePressed) showTitle();
            return;
        }
        if (phase == PHASE_VICTORY) {
            tickVictory(firePressed);
            return;
        }
        if (phase == PHASE_TITLE) {
            titleFrame++;
        }
    }

    private static int clampLevel(int level) {
        if (level < 0) return 0;
        if (level >= LEVEL_COUNT) return LEVEL_COUNT - 1;
        return level;
    }

    // ─── Фабрики ───
    private Entity makeEntity(int slot) {
        Entity e = new Entity();
        e.slot = slot;
        e.isPlayer = slot < 2;
        return e;
    }

    private Bullet makeBullet(int slot) {
        Bullet b = new Bullet();
        b.slot = slot;
        return b;
    }

    // ─── Звуковые события (имена файлов tank_*.wav без префикса) ───
    private void sound(String name) {
        SoundListener l = soundListener;
        if (l != null) l.onSound(name);
    }
    private void sfxPlayerFire() { sound("fire"); }
    private void sfxEnemyFire() { sound("enemy_fire"); }
    private void sfxBrickHit() { sound("brick"); }
    private void sfxSteelHit() { sound("steel"); }
    private void sfxArmorHit() { sound("armor"); }
    private void sfxEntityKill() { sound("explosion"); }
    private void sfxPowerUpAppear() { sound("powerup_appear"); }
    private void sfxPowerUpCollect() { sound("powerup"); }
    private void sfxEagleHit() { sound("eagle_hit"); sound("eagle_alarm"); }
    private void sfxLifeUp() { sound("life"); }
    private void sfxStageClear() { engineOn = false; sound("stage_clear"); }
    private void sfxGameOver() { engineOn = false; }
    private void sfxVictory() { engineOn = false; sound("victory"); }
    private void sfxTallyTick() { sound("tally_tick"); }
    private void sfxTallyDone() { sound("tally_done"); }
    private void sfxPause() { sound("pause"); }
    private void sfxStartEngine() { engineOn = true; sound("engine"); }
    private void startBGM() { sound("bgm"); }

    // ─── Инициализация уровня ───
    private void initLevel(int idx) {
        stageIdx = ((idx % LEVEL_COUNT) + LEVEL_COUNT) % LEVEL_COUNT;
        frameCount = 0;
        bgPaletteSet = 0;
        phase = PHASE_START;
        phaseTimer = 180;
        eagleAlive = true;
        eagleExpTimer = 0;
        freezeTimer = 0;
        shovelTimer = 0;
        powerUp = null;
        puFlashTimer = 0;
        puFlashPosSet = false;
        puFlashPosX = 0;
        puFlashPosY = 0;
        grenadeFlash = 0;
        spawnRot = 0;
        spawnDelay = Math.max(50, 186 - stageIdx * 4);
        enemiesLeft = ENEMIES_PER_STAGE;
        activeEnemyCount = 0;
        playerRespawnTimer[0] = 0;
        playerRespawnTimer[1] = 0;
        goScrollX = 0x70;
        goScrollY = 240;
        goScrollDir = 0;
        goScrollTimer = 0;
        goScrollFrame = 0;
        for (int i = 0; i < 4; i++) killCounts[i] = 0;
        tallyState = null;
        for (int row = 0; row < GH; row++) {
            for (int col = 0; col < GW; col++) {
                int t = LEVEL_MAPS[stageIdx][row][col];
                grid[row][col] = t;
                brickBits[row][col] = brickInitBits(t);
            }
        }
        for (int row = 0; row < GH; row++)
            for (int col = 0; col < GW; col++)
                if (grid[row][col] >= BRICK_R && grid[row][col] < BRICK) grid[row][col] = BRICK;
        setEagleWall(false);
        entities = new Entity[8];
        for (int i = 0; i < 8; i++) entities[i] = makeEntity(i);
        bullets = new Bullet[10];
        for (int i = 0; i < 10; i++) bullets[i] = makeBullet(i);
        spawnPlayer(0);
        fireHeld = false;
    }

    private void spawnPlayer(int slot) {
        Entity e = entities[slot];
        e.x = slot == 0 ? P1_SPAWN_X : P2_SPAWN_X;
        e.y = slot == 0 ? P1_SPAWN_Y : P2_SPAWN_Y;
        e.dir = UP;
        e.alive = true;
        e.spawnAnim = 30;
        e.shieldTimer = 3;
        e.starLevel = 0;
        e.blinkFrame = 0;
        e.stunTimer = 0;
    }

    private void spawnEnemy() {
        if (enemiesLeft <= 0) return;
        if (activeEnemyCount >= 4) return;
        for (int i = 2; i <= 7; i++) {
            Entity e = entities[i];
            if (e.alive || e.deathTimer > 0) continue;
            e.x = EN_SPAWN_X[spawnRot % 3];
            e.y = EN_SPAWN_Y;
            e.dir = DOWN;
            e.alive = true;
            e.spawnAnim = 30;
            int[] typeRow = ENEMY_TYPE_TABLE[Math.min(stageIdx, ENEMY_TYPE_TABLE.length - 1)];
            int order = ENEMIES_PER_STAGE - enemiesLeft;
            e.type = typeRow[(order * 2) % typeRow.length];
        // бонусные танки (дают улучшение): 2-й и 4-й из пяти
        e.powerUpTank = (enemiesLeft == 4 || enemiesLeft == 2);
            e.armorHits = e.type >= 3 ? 3 : 0;
            e.shieldTimer = 0;
            e.blinkFrame = 0;
            spawnRot = (spawnRot + 1) % 3;
            enemiesLeft--;
            activeEnemyCount++;
            return;
        }
    }

    // ─── Геометрия и проходимость ───
    private static boolean rectsOverlap(int ax, int ay, int aw, int ah, int bx, int by, int bw, int bh) {
        return ax < bx + bw && ax + aw > bx && ay < by + bh && ay + ah > by;
    }

    private boolean passable8(int px, int py) {
        int col = Math.floorDiv(px - FX, META);
        int row = Math.floorDiv(py - FY, META);
        if (col < 0 || col >= GW || row < 0 || row >= GH) return false;
        int t = grid[row][col];
        if (t == EMPTY || t == ICE || t == TREES) return true;
        if (t <= BRICK) {
            int qx = (px - FX - col * META) >> 3;
            int qy = (py - FY - row * META) >> 3;
            return (brickBits[row][col] & (1 << (qy * 2 + qx))) == 0;
        }
        if (t >= STEEL_R && t <= STEEL_T) {
            int qx = (px - FX - col * META) >> 3;
            int qy = (py - FY - row * META) >> 3;
            return (STEEL_BLOCK[t - STEEL_R] & (1 << (qy * 2 + qx))) == 0;
        }
        return false;
    }

    private boolean canMove(Entity e, int d) {
        int nx = e.x + DX[d];
        int ny = e.y + DY[d];
        if (nx - 8 < FX || nx - 8 + TANK_SZ > FX + GW * META) return false;
        if (ny - 8 < FY || ny - 8 + TANK_SZ > FY + GH * META) return false;
        if (eagleAlive && rectsOverlap(nx - 8, ny - 8, TANK_SZ, TANK_SZ, EAGLE_X - 8, EAGLE_Y - 8, 16, 16))
            return false;
        int p1x, p1y, p2x, p2y;
        if (d == 0) { p1x = nx - 8; p1y = ny - 8; p2x = nx + 7; p2y = ny - 8; }
        else if (d == 1) { p1x = nx - 8; p1y = ny - 8; p2x = nx - 8; p2y = ny + 7; }
        else if (d == 2) { p1x = nx - 8; p1y = ny + 7; p2x = nx + 7; p2y = ny + 7; }
        else { p1x = nx + 7; p1y = ny - 8; p2x = nx + 7; p2y = ny + 7; }
        if (!passable8(p1x, p1y) || !passable8(p2x, p2y)) return false;
        return true;
    }

    // ─── ИИ врагов ───
    private int calcDirToTarget(Entity e, int tx, int ty) {
        int dx = tx - e.x, dy = ty - e.y;
        int sx = dx == 0 ? 0 : (dx > 0 ? 1 : -1);
        int sy = dy == 0 ? 0 : (dy > 0 ? 1 : -1);
        int tableIdx = (sy + 1) * 3 + (sx + 1);
        int setOffset = rnd.nextDouble() < 0.5 ? 9 : 0;
        return DIR_TARGET_TABLE[tableIdx + setOffset];
    }

    private void speedCtrlMove(Entity e) {
        int frameHi = (frameCount >> 6) & 0xFF;
        int sdm = Math.max(50, 190 - stageIdx * 4);
        if ((sdm >> 2) >= frameHi) {
            e.dir = calcDirToTarget(e, EAGLE_X, EAGLE_Y);
        } else if ((sdm >> 3) >= frameHi) {
            e.dir = rnd.nextInt(4);
        } else {
            Entity target = entities[0];
            if (target != null && target.alive) e.dir = calcDirToTarget(e, target.x, target.y);
            else e.dir = rnd.nextInt(4);
        }
    }

    private void randomDirChange(Entity e) {
        if (rnd.nextDouble() < 0.5) {
            speedCtrlMove(e);
        } else {
            if (rnd.nextDouble() < 0.5) e.dir = (e.dir + 1) & 3;
            else e.dir = (e.dir + 3) & 3;
        }
    }

    // ─── Движение сущностей ───
    private void moveEntities() {
        for (int i = 0; i < 8; i++) {
            Entity e = entities[i];
            if (!e.alive || e.spawnAnim > 0) continue;
            int itlx = e.x - 8, itly = e.y - 8;
            int icol = Math.floorDiv(itlx - FX, META);
            int irow = Math.floorDiv(itly - FY, META);
            boolean onIce = irow >= 0 && irow < GH && icol >= 0 && icol < GW && grid[irow][icol] == ICE;
            if (e.isPlayer) {
                if (e.slot == 1) continue;
                if ((frameCount & 3) == 2) continue;
                if (e.stunTimer > 0) { e.stunTimer--; continue; }
                int d = p1Dir();
                if (!onIce) {
                    if (d == -1) continue;
                    if (d != e.dir) {
                        if (d != (e.dir ^ 2)) {
                            e.x = (e.x + 4) & 0xF8;
                            e.y = (e.y + 4) & 0xF8;
                        }
                        e.dir = d;
                    }
                }
                if (canMove(e, e.dir)) { e.x += DX[e.dir]; e.y += DY[e.dir]; }
                e.animBit ^= 4;
            } else {
                if (freezeTimer > 0) continue;
                if (e.type != 1 && (((i ^ frameCount) & 1) != 0)) continue;
                if (!onIce) {
                    if ((e.x & 7) == 0 && (e.y & 7) == 0) {
                        if (rnd.nextInt(16) == 0) {
                            speedCtrlMove(e);
                            continue;
                        }
                    }
                    if (!canMove(e, e.dir)) {
                        if (rnd.nextInt(4) == 0) {
                            e.x = (e.x + 4) & 0xF8;
                            e.y = (e.y + 4) & 0xF8;
                            e.dir ^= 2;
                            continue;
                        }
                        e.animBit ^= 4;
                        continue;
                    }
                }
                e.x += DX[e.dir];
                e.y += DY[e.dir];
                e.animBit ^= 4;
            }
        }
    }

    // ─── Ввод игрока и стрельба ───
    private int p1Dir() {
        if (inputUp) return UP;
        if (inputLeft) return LEFT;
        if (inputDown) return DOWN;
        if (inputRight) return RIGHT;
        return -1;
    }

    private void handlePlayerFire() {
        boolean p1press = inputFire;
        if (p1press && !fireHeld) {
            Entity e = entities[0];
            if (e.alive && e.spawnAnim == 0) tryFire(e);
        }
        fireHeld = p1press;
    }

    private void handleEnemyFire() {
        if (freezeTimer > 0) return;
        for (int i = 2; i <= 7; i++) {
            Entity e = entities[i];
            if (!e.alive || e.spawnAnim > 0) continue;
            if (rnd.nextInt(32) == 0) tryFire(e);
        }
    }

    private void tryFire(Entity e) {
        Bullet b = bullets[e.slot];
        if (b.active) {
            if (e.starLevel < 0x40) return;
            int sec = e.slot < 2 ? 8 + (e.slot ^ 1) : -1;
            if (sec < 0 || bullets[sec].active) return;
            b = bullets[sec];
        }
        b.x = e.x + DX[e.dir] * 8;
        b.y = e.y + DY[e.dir] * 8;
        b.dir = e.dir;
        b.active = true;
        b.explodeTimer = 0;
        b.armor = e.starLevel >= 0x60;
        b.powered = e.starLevel >= 0x20 || (!e.isPlayer && e.type == 2);
        b.owner = e.slot;
        if (e.isPlayer) sfxPlayerFire(); else sfxEnemyFire();
    }

    // ─── Пули ───
    private void triggerBulletExplosion(Bullet b) {
        b.explodeTimer = 12;
        b.ex = b.x - 5;
        b.ey = b.y - 8;
        b.edir = b.dir;
    }

    private static final int HIT_NONE = 0, HIT_BRICK = 1, HIT_SOLID = 2;

    private void moveBullets() {
        for (int i = 0; i < bullets.length; i++) {
            Bullet b = bullets[i];
            if (!b.active) continue;
            int spd = b.powered ? 4 : 2;
            b.x += DX[b.dir] * spd;
            b.y += DY[b.dir] * spd;
            if (b.x < FX - 4 || b.x > FX + GW * META + 4 || b.y < FY - 4 || b.y > FY + GH * META + 4) {
                b.active = false;
                continue;
            }
            if (!b.powered && (((b.slot ^ frameCount) & 1) == 0)) continue;
            if (eagleAlive && Math.abs(b.x - EAGLE_X) < 12 && Math.abs(b.y - EAGLE_Y) < 8) {
                eagleAlive = false;
                eagleExpTimer = 39;
                sfxEagleHit();
                triggerBulletExplosion(b);
                b.active = false;
                continue;
            }
            int isHoriz = b.dir & 1;
            int px = isHoriz != 0 ? 0 : 1;
            int py = isHoriz != 0 ? 1 : 0;
            int hitA = bulletHitsTileAt(b, b.x, b.y);
            if (hitA == HIT_BRICK) tryBrickAt(b.x + px * 4, b.y + py * 4);
            int hitC = bulletHitsTileAt(b, b.x - px, b.y - py);
            if (hitC == HIT_BRICK) tryBrickAt(b.x - px * 5, b.y - py * 5);
            if (hitA != HIT_NONE || hitC != HIT_NONE) {
                triggerBulletExplosion(b);
                b.active = false;
            }
        }
        for (int i = 0; i < bullets.length; i++) {
            Bullet b = bullets[i];
            if (!b.active && b.explodeTimer > 0) b.explodeTimer--;
        }
    }

    private void tryBrickAt(int bx, int by) {
        int col = Math.floorDiv(bx - FX, META);
        int row = Math.floorDiv(by - FY, META);
        if (col < 0 || col >= GW || row < 0 || row >= GH) return;
        int t = grid[row][col];
        if (t != BRICK && !(t >= BRICK_R && t <= BRICK_T)) return;
        int localX = bx - (FX + col * META);
        int localY = by - (FY + row * META);
        int qbit = 1 << ((localY / 8) * 2 + (localX / 8));
        if ((brickBits[row][col] & qbit) != 0) destroyBrick(row, col, bx, by);
    }

    private int bulletHitsTileAt(Bullet b, int bx, int by) {
        int col = Math.floorDiv(bx - FX, META);
        int row = Math.floorDiv(by - FY, META);
        if (col < 0 || col >= GW || row < 0 || row >= GH) return HIT_NONE;
        int t = grid[row][col];
        int localX = bx - (FX + col * META);
        int localY = by - (FY + row * META);
        int qx = localX >= 8 ? 1 : 0;
        int qy = localY >= 8 ? 1 : 0;
        int qbit = 1 << (qy * 2 + qx);
        if (t == STEEL || (t >= STEEL_R && t <= STEEL_T)) {
            if (t >= STEEL_R && t <= STEEL_T) {
                if ((STEEL_BLOCK[t - STEEL_R] & qbit) == 0) return HIT_NONE;
            }
            if (b.armor) grid[row][col] = EMPTY;
            if (b.owner < 2) sfxSteelHit();
            return HIT_SOLID;
        }
        if (t == BRICK || (t >= BRICK_R && t <= BRICK_T)) {
            if ((brickBits[row][col] & qbit) == 0) return HIT_NONE;
            destroyBrick(row, col, bx, by);
            if (b.owner < 2) sfxBrickHit();
            return HIT_BRICK;
        }
        return HIT_NONE;
    }

    private void destroyBrick(int row, int col, int bx, int by) {
        int localX = bx - (FX + col * META);
        int localY = by - (FY + row * META);
        int qx = localX >= 8 ? 1 : 0;
        int qy = localY >= 8 ? 1 : 0;
        int mask = 1 << (qy * 2 + qx);
        brickBits[row][col] &= ~mask;
        int bits = brickBits[row][col];
        if (bits == 0) grid[row][col] = EMPTY;
        else if ((bits & 0b1010) == bits) grid[row][col] = BRICK_R;
        else if ((bits & 0b1100) == bits) grid[row][col] = BRICK_B;
        else if ((bits & 0b0101) == bits) grid[row][col] = BRICK_L;
        else if ((bits & 0b0011) == bits) grid[row][col] = BRICK_T;
        else grid[row][col] = BRICK;
    }

    private void bulletEntityCollision() {
        for (int bi = 0; bi < bullets.length; bi++) {
            Bullet b = bullets[bi];
            if (!b.active) continue;
            boolean isPlayerBullet = b.owner < 2;
            for (int ei = 0; ei < 8; ei++) {
                Entity e = entities[ei];
                if (!e.alive || e.spawnAnim > 0) continue;
                boolean targetIsPlayer = ei < 2;
                if (!isPlayerBullet && !targetIsPlayer) continue;
                if (isPlayerBullet && targetIsPlayer) {
                    if (((ei ^ bi) & 1) == 0) continue;
                }
                if (ei == b.owner) continue;
                if (Math.abs(b.x - e.x) >= 10) continue;
                if (Math.abs(b.y - e.y) >= 10) continue;
                triggerBulletExplosion(b);
                b.active = false;
                if (!isPlayerBullet) {
                    if (e.shieldTimer > 0) continue;
                    killEntity(e);
                } else if (targetIsPlayer) {
                    if (e.stunTimer > 0 || e.shieldTimer > 0) continue;
                    e.stunTimer = 200;
                } else {
                    e.lastHitBy = b.owner;
                    if (e.armorHits > 0) {
                        e.armorHits--;
                        e.blinkFrame = 20;
                        sfxArmorHit();
                    } else {
                        killEntity(e);
                    }
                }
            }
        }
    }

    private void bulletBulletCancel() {
        int[] playerSlots = {0, 8};
        for (int pi : playerSlots) {
            Bullet pb = bullets[pi];
            if (!pb.active) continue;
            for (int ei = 2; ei <= 7; ei++) {
                Bullet eb = bullets[ei];
                if (!eb.active) continue;
                if (Math.abs(pb.x - eb.x) < 6 && Math.abs(pb.y - eb.y) < 6) {
                    triggerBulletExplosion(pb);
                    triggerBulletExplosion(eb);
                    pb.active = false;
                    eb.active = false;
                }
            }
        }
    }

    // ─── Смерть / счёт ───
    private void checkGameOverScroll() {
        if (goScrollTimer == 0) {
            goScrollX = 0x70;
            goScrollY = 0xF0;
            goScrollDir = 0;
            goScrollTimer = 0x11;
            goScrollFrame = 0;
        }
    }

    private void killEntity(Entity e) {
        if (!e.alive) return;
        e.alive = false;
        e.deathTimer = 24;
        if (e.isPlayer) {
            int slot = e.slot;
            if (slot == 0) {
                p1Lives--;
                if (p1Lives < 0) {
                    checkGameOverScroll();
                } else {
                    playerRespawnTimer[0] = 120;
                }
            } else {
                checkGameOverScroll();
            }
        } else {
            activeEnemyCount--;
            int pts = (1 + Math.min(e.type, 3)) * 100;
            p1Score += pts;
            while (p1Score >= p1NextLifeScore) {
                p1Lives++;
                sfxLifeUp();
                p1NextLifeScore += 20000;
            }
            killCounts[Math.min(e.type, 3)]++;
            sfxEntityKill();
            if (e.powerUpTank && powerUp == null) spawnPowerUp();
        }
    }

    // ─── Бонусы ───
    private void spawnPowerUp() {
        int type = POWERUP_RNG[rnd.nextInt(8)];
        int x = 0, y = 0;
        for (int attempt = 0; attempt < 8; attempt++) {
            x = POWERUP_COORDS[rnd.nextInt(4)];
            y = POWERUP_COORDS[rnd.nextInt(4)];
            if (powerUp == null || Math.abs(x - powerUp.x) >= 8 || Math.abs(y - powerUp.y) >= 8) break;
        }
        powerUp = new PowerUp(x, y, type);
        sfxPowerUpAppear();
    }

    private void checkPowerUpCollision() {
        if (powerUp == null) return;
        for (int i = 0; i < 2; i++) {
            Entity e = entities[i];
            if (!e.alive || e.spawnAnim > 0) continue;
            if (Math.abs(e.x - powerUp.x) < 12 && Math.abs(e.y - powerUp.y) < 12) {
                sfxPowerUpCollect();
                applyPowerUp(e, powerUp.type);
                puFlashPosX = powerUp.x;
                puFlashPosY = powerUp.y;
                puFlashPosSet = true;
                puFlashTimer = 50;
                powerUp = null;
                return;
            }
        }
    }

    private void applyPowerUp(Entity e, int type) {
        switch (type) {
            case 0:
                e.shieldTimer = 10;
                break;
            case 1:
                freezeTimer = 10;
                break;
            case 2:
                shovelTimer = 20;
                setEagleWall(true);
                break;
            case 3:
                e.starLevel = Math.min(e.starLevel + 0x20, 0x60);
                break;
            case 4:
                for (int i = 2; i <= 7; i++) {
                    if (entities[i].alive) killEntity(entities[i]);
                }
                grenadeFlash = 8;
                break;
            case 5:
                if (e.slot == 0) {
                    p1Lives++;
                    sfxLifeUp();
                }
                break;
            default:
                break;
        }
    }

    // ─── Спавн врагов, таймеры ───
    private void tickEnemySpawn() {
        if (enemiesLeft <= 0 || activeEnemyCount >= 4) return;
        if (spawnDelay > 0) {
            spawnDelay--;
            return;
        }
        spawnEnemy();
        spawnDelay = Math.max(50, 186 - stageIdx * 4);
    }

    private void tickTimers() {
        for (int i = 0; i < 2; i++) {
            Entity e = entities[i];
            if (e.shieldTimer > 0 && (frameCount & 63) == 0) e.shieldTimer--;
        }
        if (freezeTimer > 0 && (frameCount & 63) == 0) freezeTimer--;
        if (shovelTimer > 0 && (frameCount & 15) == 0) {
            shovelTimer--;
            if (shovelTimer == 0) {
                setEagleWall(false);
            } else if (shovelTimer < 4) {
                setEagleWall(((frameCount >> 4) & 1) != 0);
            }
        }
        if (puFlashTimer > 0) puFlashTimer--;
        if (grenadeFlash > 0) {
            grenadeFlash--;
            bgPaletteSet = 5 + (frameCount & 3);
            if (grenadeFlash == 0) bgPaletteSet = 0;
        }
        for (Entity e : entities) {
            if (e.spawnAnim > 0) e.spawnAnim--;
            if (e.blinkFrame > 0) e.blinkFrame--;
            if (!e.alive && e.deathTimer > 0) e.deathTimer--;
        }
        if (playerRespawnTimer[0] > 0) {
            playerRespawnTimer[0]--;
            if (playerRespawnTimer[0] == 0 && !entities[0].alive) spawnPlayer(0);
        }
        if (eagleExpTimer > 0) eagleExpTimer--;
    }

    // ─── Палитра (водная анимация) ───
    private void tickPaletteFlash() {
        int f = frameCount & 0x3F;
        if (f == 0) bgPaletteSet = 1;
        else if (f == 32) bgPaletteSet = 2;
    }

    // ─── Стена орла ───
    private void setEagleWall(boolean steel) {
        for (int i = 0; i < EAGLE_WALL_ROW.length; i++) {
            int r = EAGLE_WALL_ROW[i], c = EAGLE_WALL_COL[i];
            if (steel) {
                grid[r][c] = STEEL;
                brickBits[r][c] = 0;
            } else {
                grid[r][c] = BRICK;
                brickBits[r][c] = EAGLE_WALL_BITS[i];
            }
        }
    }

    // ─── Кисти квадрантов ───
    private static int brickInitBits(int t) {
        if (t == BRICK_R) return 0b1010;
        if (t == BRICK_B) return 0b1100;
        if (t == BRICK_L) return 0b0101;
        if (t == BRICK_T) return 0b0011;
        if (t == BRICK) return 0b1111;
        return 0;
    }

    // ─── Прокрутка GAME OVER ───
    private void tickGoScroll() {
        if (goScrollTimer <= 0) return;
        goScrollFrame++;
        if ((goScrollFrame & 0x0F) == 0) {
            goScrollTimer--;
            if (goScrollTimer == 0) {
                goScrollY = 0xF0;
                boolean allDead = p1Lives < 0;
                if (allDead || !eagleAlive) {
                    phase = PHASE_GAMEOVER_TALLY;
                    phaseTimer = 25;
                    bgPaletteSet = 3;
                    sfxGameOver();
                    tallyState = new TallyState(killCounts);
                    tallyState.frameTimer = 7;
                    newHiScorePlayer = 0;
                    if (p1Score > hiScore) {
                        hiScore = p1Score;
                        newHiScorePlayer = 1;
                    }
                }
            }
        }
        if (goScrollTimer >= 10) {
            goScrollX += WIGGLE_X[goScrollDir];
            goScrollY += WIGGLE_Y[goScrollDir];
        }
    }

    // ─── Проверка зачистки этапа ───
    private void checkStageClear() {
        if (phase != PHASE_PLAY) return;
        if (enemiesLeft == 0 && activeEnemyCount == 0) {
            phase = PHASE_CLEAR;
            phaseTimer = 25;
            sfxStageClear();
            tallyState = new TallyState(killCounts);
            tallyState.frameTimer = 7;
        }
    }

    // ─── Экран подсчёта после этапа ───
    private void tickClear() {
        if (phaseTimer > 0) {
            phaseTimer--;
            return;
        }
        TallyState ts = tallyState;
        if (ts == null) return;
        if (!ts.done) {
            while (ts.row < 4 && killCounts[ts.row] == 0) ts.row++;
            if (ts.row >= 4) {
                ts.done = true;
                phaseTimer = 100;
                sfxTallyDone();
            } else {
                ts.frameTimer--;
                if (ts.frameTimer <= 0) {
                    ts.countsLeft[ts.row] = Math.max(0, ts.countsLeft[ts.row] - 1);
                    sfxTallyTick();
                    ts.frameTimer = 8;
                }
                if (ts.countsLeft[ts.row] == 0) {
                    ts.row++;
                    ts.frameTimer = 20;
                }
            }
        } else {
            phaseTimer--;
            if (phaseTimer <= 0) {
                if (stageIdx == LEVEL_COUNT - 1) {
                    phase = PHASE_VICTORY;
                    victoryPhase = 0;
                    victoryTimer = 180;
                    sfxVictory();
                    victoryScrollX = 0;
                } else {
                    initLevel(stageIdx + 1);
                }
            }
        }
    }

    private void tickGameOverTally() {
        if (phaseTimer > 0) {
            phaseTimer--;
            return;
        }
        TallyState ts = tallyState;
        if (ts == null) return;
        if (!ts.done) {
            while (ts.row < 4 && killCounts[ts.row] == 0) ts.row++;
            if (ts.row >= 4) {
                ts.done = true;
                phaseTimer = 120;
                // звук проигранного боя — джингл конца подсчёта (slot 27)
                sfxTallyDone();
            } else {
                ts.frameTimer--;
                if (ts.frameTimer <= 0) {
                    ts.countsLeft[ts.row] = Math.max(0, ts.countsLeft[ts.row] - 1);
                    sfxTallyTick();
                    ts.frameTimer = 8;
                }
                if (ts.countsLeft[ts.row] == 0) {
                    ts.row++;
                    ts.frameTimer = 20;
                }
            }
        } else {
            phaseTimer--;
            if (phaseTimer <= 0) {
                phase = PHASE_GAMEOVER;
                bgPaletteSet = 3;
            }
        }
    }

    // ─── Победный экран ───
    private void tickVictory(boolean firePressed) {
        victoryTimer--;
        if (victoryPhase == 0) {
            if (victoryTimer <= 0) {
                victoryPhase = 1;
                victoryTimer = 240;
            }
        } else if (victoryPhase == 1) {
            victoryScrollX = 240 - victoryTimer;
            if (victoryTimer <= 0) {
                victoryPhase = 2;
                victoryTimer = 240;
                victoryScrollX = 0;
            }
        } else if (victoryPhase == 2) {
            if (victoryTimer <= 0) victoryPhase = 3;
        } else {
            if (firePressed) showTitle();
        }
    }
}
