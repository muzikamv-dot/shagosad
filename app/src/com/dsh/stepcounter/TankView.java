package com.dsh.stepcounter;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.Rect;
import android.graphics.RectF;
import android.view.View;

import java.util.HashMap;
import java.util.Random;

/**
 * Рендер Battle City (NES 256×240) на Android Canvas по состоянию TankGame.
 * Самодостаточен: использует только ресурс drawable/tank_chr (через getIdentifier).
 * Тик не выполняет — только рисует текущее состояние.
 */
public final class TankView extends View {

    private static final int CHR_CELL = 9;
    private static final int CHR_BORDER = 1;

    private static final int[] NES_MASTER_HEX = new int[64];
    static {
        String s = "7C7C7C 0000FC 0000BC 4428BC 940084 A80020 A81000 881400 503000 007800 006800 005800 004058 000000 000000 000000 "
                + "BCBCBC 0078F8 0058F8 6844FC D800CC E40058 F83800 E45C10 AC7C00 00B800 00A800 00A844 008888 000000 000000 000000 "
                + "F8F8F8 3CBCFC 6888FC 9878F8 F878F8 F85898 F87858 FCA044 F8B800 B8F818 58D854 58F898 00E8D8 787878 000000 000000 "
                + "FCFCFC A4E4FC B8B8F8 D8B8F8 F8B8F8 F8A4C0 F0D0B0 FCE0A8 F8D878 D8F878 B8F8B8 B8F8D8 00FCFC F8D8F8 000000 000000";
        String[] parts = s.trim().split(" ");
        for (int i = 0; i < 64 && i < parts.length; i++) NES_MASTER_HEX[i] = Integer.parseInt(parts[i], 16);
    }

    // 9 наборов BG-палитры (как BG_PALETTE_SETS в game.js)
    private static final int[][][] BG_PALETTE_SETS = {
        {{0x0F,0x17,0x06,0x00},{0x0F,0x3C,0x10,0x12},{0x0F,0x29,0x09,0x0B},{0x0F,0x00,0x10,0x20}},
        {{0x0F,0x17,0x06,0x00},{0x0F,0x3C,0x12,0x12},{0x0F,0x29,0x09,0x0B},{0x0F,0x00,0x10,0x20}},
        {{0x0F,0x17,0x06,0x00},{0x0F,0x12,0x3C,0x12},{0x0F,0x29,0x09,0x0B},{0x0F,0x00,0x10,0x20}},
        {{0x0F,0x16,0x16,0x30},{0x0F,0x3C,0x10,0x16},{0x0F,0x29,0x09,0x27},{0x0F,0x00,0x10,0x20}},
        {{0x0F,0x17,0x06,0x00},{0x0F,0x3C,0x10,0x00},{0x0F,0x29,0x09,0x00},{0x0F,0x00,0x10,0x00}},
        {{0x0F,0x0F,0x06,0x00},{0x0F,0x3C,0x10,0x00},{0x0F,0x29,0x09,0x00},{0x0F,0x00,0x10,0x00}},
        {{0x0F,0x12,0x06,0x00},{0x0F,0x3C,0x10,0x00},{0x0F,0x29,0x09,0x00},{0x0F,0x00,0x10,0x00}},
        {{0x0F,0x00,0x06,0x00},{0x0F,0x3C,0x10,0x00},{0x0F,0x29,0x09,0x00},{0x0F,0x00,0x10,0x00}},
        {{0x0F,0x30,0x06,0x00},{0x0F,0x3C,0x10,0x00},{0x0F,0x29,0x09,0x00},{0x0F,0x00,0x10,0x00}}
    };
    private static final int[][] SP_PALETTE_DATA = {
        {0x0F, 0x18, 0x27, 0x38},
        {0x0F, 0x0A, 0x1B, 0x3B},
        {0x0F, 0x0C, 0x10, 0x20},
        {0x0F, 0x04, 0x16, 0x20}
    };
    // Палитра клеток (BG): brick/steel/water/trees/ice
    private static final int[] TILE_PAL = {0,0,0,0,0, 3,3,3,3,3, 1,2,3};
    private static final int[][] TILE_CHR = {
        null, null, null, null, null,
        {0x20,0x10,0x20,0x10},
        {0x20,0x20,0x10,0x10},
        {0x10,0x20,0x10,0x20},
        {0x10,0x10,0x20,0x20},
        {0x10,0x10,0x10,0x10},
        {0x12,0x12,0x12,0x12},
        {0x22,0x22,0x22,0x22},
        {0x21,0x21,0x21,0x21}
    };
    private static final int[] EAGLE_TILES_OK = {0xC8, 0xCA, 0xC9, 0xCB};
    private static final int[] EAGLE_TILES_DEAD = {0xCC, 0xCE, 0xCD, 0xCF};
    private static final int[] EAGLE_EXP_TILES = {0xF1, 0xF5, 0xF9};

    private final TankGame game;
    private Bitmap chrSheet;
    private final Bitmap frame;
    private final Canvas fc;
    private final Paint paint = new Paint();
    private final Paint rectPaint = new Paint();
    private final HashMap<Integer, Bitmap> tileCache = new HashMap<Integer, Bitmap>();
    private final int[][] pal = new int[8][4];
    private int activeBGSet = -1;
    private int viewW, viewH;
    private boolean loopRunning;
    private final Random rnd = new Random();
    private final Rect srcRect = new Rect(0, 0, TankGame.NES_W, TankGame.NES_H);
    private final RectF dstRect = new RectF();

    public TankView(Context ctx, TankGame game) {
        super(ctx);
        this.game = game;
        setFocusable(true);
        paint.setFilterBitmap(false);
        paint.setAntiAlias(false);
        paint.setDither(false);
        rectPaint.setStyle(Paint.Style.FILL);
        rectPaint.setAntiAlias(false);
        frame = Bitmap.createBitmap(TankGame.NES_W, TankGame.NES_H, Bitmap.Config.ARGB_8888);
        fc = new Canvas(frame);
        loadSheet();
        rebuildPalette();
    }

    /** Включить авто-перерисовку через postInvalidateOnAnimation (по умолчанию выключено). */
    public void setLoopRunning(boolean running) {
        if (loopRunning == running) return;
        loopRunning = running;
        if (running) postInvalidateOnAnimation();
    }

    public void reloadChr() {
        loadSheet();
        tileCache.clear();
    }

    private void loadSheet() {
        try {
            int id = getResources().getIdentifier("tank_chr", "drawable", getContext().getPackageName());
            if (id != 0) chrSheet = BitmapFactory.decodeResource(getResources(), id);
        } catch (Throwable t) {
            chrSheet = null;
        }
        tileCache.clear();
    }

    @Override
    protected void onMeasure(int widthMeasureSpec, int heightMeasureSpec) {
        int w = resolveSize(TankGame.NES_W, widthMeasureSpec);
        int h = resolveSize(TankGame.NES_H, heightMeasureSpec);
        setMeasuredDimension(w, h);
    }

    @Override
    protected void onSizeChanged(int w, int h, int oldw, int oldh) {
        super.onSizeChanged(w, h, oldw, oldh);
        viewW = w;
        viewH = h;
    }

    @Override
    protected void onDraw(Canvas canvas) {
        if (game == null) return;
        if (chrSheet == null) loadSheet();
        syncPalette();
        renderFrame();
        int w = getWidth();
        int h = getHeight();
        if (w <= 0 || h <= 0) return;
        // Кадр растягивается на весь прямоугольник поля (по слову Максима, 17.12.2026):
        // поле стало вытянутым по вертикали и занимает всю высоту между панелями.
        canvas.drawColor(Color.BLACK);
        dstRect.set(0f, 0f, w, h);
        canvas.drawBitmap(frame, srcRect, dstRect, paint);
        if (loopRunning) postInvalidateOnAnimation();
    }

    // ─── Палитра и кеш тайлов ───
    private void syncPalette() {
        int set = game.bgPaletteSet;
        if (set < 0 || set >= BG_PALETTE_SETS.length) set = 0;
        if (set == activeBGSet) return;
        activeBGSet = set;
        rebuildPalette();
    }

    private void rebuildPalette() {
        int set = game.bgPaletteSet;
        if (set < 0 || set >= BG_PALETTE_SETS.length) set = 0;
        activeBGSet = set;
        for (int i = 0; i < 4; i++)
            for (int j = 0; j < 4; j++)
                pal[i][j] = 0xFF000000 | NES_MASTER_HEX[BG_PALETTE_SETS[set][i][j] & 0x3F];
        for (int i = 0; i < 4; i++)
            for (int j = 0; j < 4; j++)
                pal[4 + i][j] = 0xFF000000 | NES_MASTER_HEX[SP_PALETTE_DATA[i][j] & 0x3F];
    }

    private static int grayToIdx(int r) {
        return r < 0x2B ? 0 : r < 0x7F ? 1 : r < 0xD5 ? 2 : 3;
    }

    private Bitmap getTile(int tileAbs, int palIdx, boolean transparent) {
        int key = (tileAbs & 0x1FF) | ((palIdx & 7) << 9) | (transparent ? (1 << 12) : 0) | ((activeBGSet + 1) << 13);
        Bitmap cached = tileCache.get(key);
        if (cached != null) return cached;
        if (chrSheet == null) return null;
        Bitmap bmp = Bitmap.createBitmap(8, 8, Bitmap.Config.ARGB_8888);
        int tcol = tileAbs & 31;
        int trow = (tileAbs >> 5) & 15;
        int sx = tcol * CHR_CELL + CHR_BORDER;
        int sy = trow * CHR_CELL + CHR_BORDER;
        int sw = chrSheet.getWidth();
        int sh = chrSheet.getHeight();
        int[] colors = pal[palIdx & 7];
        for (int py = 0; py < 8; py++) {
            int yy = sy + py;
            if (yy >= sh) continue;
            for (int px = 0; px < 8; px++) {
                int xx = sx + px;
                if (xx >= sw) continue;
                int r = (chrSheet.getPixel(xx, yy) >> 16) & 0xFF;
                int idx = grayToIdx(r);
                if (transparent && idx == 0) continue;
                bmp.setPixel(px, py, colors[idx]);
            }
        }
        tileCache.put(key, bmp);
        return bmp;
    }

    private int chrGrayIdx(int tileAbs, int px, int py) {
        if (chrSheet == null) return 0;
        int tcol = tileAbs & 31;
        int trow = (tileAbs >> 5) & 15;
        int sx = tcol * CHR_CELL + CHR_BORDER + px;
        int sy = trow * CHR_CELL + CHR_BORDER + py;
        if (sx < 0 || sy < 0 || sx >= chrSheet.getWidth() || sy >= chrSheet.getHeight()) return 0;
        int r = (chrSheet.getPixel(sx, sy) >> 16) & 0xFF;
        return grayToIdx(r);
    }

    // ─── Примитивы NES-кадра ───
    private void fillRect(int nx, int ny, int nw, int nh, int color) {
        rectPaint.setColor(color);
        fc.drawRect(nx, ny, nx + nw, ny + nh, rectPaint);
    }

    private void drawCHRTile(int tileAbs, int palIdx, int destX, int destY, boolean transparent) {
        Bitmap bmp = getTile(tileAbs, palIdx, transparent);
        if (bmp == null) return;
        fc.drawBitmap(bmp, destX, destY, null);
    }

    private void drawMetatile(int[] chrTiles, int palIdx, int px, int py) {
        drawCHRTile(chrTiles[0], palIdx, px, py, false);
        drawCHRTile(chrTiles[1], palIdx, px + 8, py, false);
        drawCHRTile(chrTiles[2], palIdx, px, py + 8, false);
        drawCHRTile(chrTiles[3], palIdx, px + 8, py + 8, false);
    }

    private void draw8x16(int t, int palIdx, int px, int py, int bank) {
        int top = bank + (t & 0xFE);
        int bot = bank + (t | 0x01);
        drawCHRTile(top, palIdx, px, py, true);
        drawCHRTile(bot, palIdx, px, py + 8, true);
    }

    private void drawSprite16(int[] sprTiles, int palIdx, int px, int py, boolean pt1) {
        int bank = pt1 ? 0 : 256;
        draw8x16(sprTiles[0], palIdx, px, py, bank);
        draw8x16(sprTiles[1], palIdx, px + 8, py, bank);
    }

    private void drawBigCHRTile(int tileAbs, int palIdx, int destX, int destY) {
        if (chrSheet == null) return;
        for (int ty = 0; ty < 4; ty++) {
            for (int tx = 0; tx < 4; tx++) {
                int bits = 0;
                if (chrGrayIdx(tileAbs, tx * 2, ty * 2) > 0) bits |= 1;
                if (chrGrayIdx(tileAbs, tx * 2 + 1, ty * 2) > 0) bits |= 2;
                if (chrGrayIdx(tileAbs, tx * 2, ty * 2 + 1) > 0) bits |= 4;
                if (chrGrayIdx(tileAbs, tx * 2 + 1, ty * 2 + 1) > 0) bits |= 8;
                if (bits == 0) continue;
                drawCHRTile(bits, palIdx, destX + tx * 8, destY + ty * 8, true);
            }
        }
    }

    private void drawNesText(String str, int x, int y, int palIdx) {
        if (str == null) return;
        String s = str.toUpperCase();
        for (int i = 0; i < s.length(); i++) {
            char ch = s.charAt(i);
            int tile;
            if (ch == 45) tile = 0x6B;
            else if (ch == 46) tile = 0x69;
            else tile = ch;
            if ((tile >= 0x21 && tile <= 0x5F) || tile >= 0x60) {
                drawCHRTile(tile, palIdx, x + i * 8, y, false);
            }
        }
    }

    private void drawBigNesText(String str, int x, int y, int palIdx) {
        if (str == null) return;
        String s = str.toUpperCase();
        for (int i = 0; i < s.length(); i++) {
            int code = s.charAt(i);
            if (code >= 0x21 && code <= 0x5F) {
                drawBigCHRTile(code, palIdx, x + i * 32, y);
            }
        }
    }

    private static String padLeft(String s, int width) {
        StringBuilder sb = new StringBuilder();
        while (sb.length() + s.length() < width) sb.append(' ');
        return sb.append(s).toString();
    }

    private static String fmtScore(int n, int width) {
        String s = Integer.toString(n);
        if (s.length() < 2) s = "0" + s;
        return padLeft(s, width);
    }

    // ─── Кадр ───
    private void renderFrame() {
        int ph = game.phase;
        if (ph == TankGame.PHASE_TITLE) { drawTitleScreen(); return; }
        if (ph == TankGame.PHASE_VICTORY) { drawVictoryScreen(); return; }
        if (ph == TankGame.PHASE_CLEAR || ph == TankGame.PHASE_GAMEOVER_TALLY) { drawStageClear(); return; }
        if (ph == TankGame.PHASE_GAMEOVER) { drawGameOver(); return; }

        fc.drawColor(0xFF000000);
        drawField();
        for (int i = 2; i < 8; i++) drawEntity(game.entities[i]);
        for (int i = 0; i < 2; i++) drawEntity(game.entities[i]);
        if (game.bullets != null) {
            for (int i = 0; i < game.bullets.length; i++) drawBullet(game.bullets[i]);
        }
        drawPowerUp();
        drawTreesOverlay();
        if (chrSheet != null && game.goScrollTimer > 0 && game.goScrollY < 0xF0) {
            int goX = game.goScrollX;
            int goY = game.goScrollY;
            drawCHRTile(0x78, 7, goX - 8, goY - 8, true);
            drawCHRTile(0x7A, 7, goX, goY - 8, true);
            drawCHRTile(0x79, 7, goX - 8, goY, true);
            drawCHRTile(0x7B, 7, goX, goY, true);
            drawCHRTile(0x7C, 7, goX + 8, goY - 8, true);
            drawCHRTile(0x7E, 7, goX + 16, goY - 8, true);
            drawCHRTile(0x7D, 7, goX + 8, goY, true);
            drawCHRTile(0x7F, 7, goX + 16, goY, true);
        }
        drawHUD();
        if (ph == TankGame.PHASE_START) drawStageBanner();
        if (game.paused) drawPauseOverlay();
    }

    // ─── Поле ───
    private void drawField() {
        fillRect(TankGame.FX, TankGame.FY, TankGame.GW * TankGame.META, TankGame.GH * TankGame.META, 0xFF000000);
        drawBorderTiles();
        for (int row = 0; row < TankGame.GH; row++)
            for (int col = 0; col < TankGame.GW; col++) drawTile(col, row);
        drawEagleBase();
    }

    private void drawBorderTiles() {
        if (chrSheet == null) {
            int borderCol = 0xFF666666;
            fillRect(0, 0, 256, 16, borderCol);
            fillRect(0, 224, 256, 16, borderCol);
            fillRect(0, 16, 16, 208, borderCol);
            fillRect(224, 16, 32, 208, borderCol);
            return;
        }
        int tile = 0x11, palIdx = 0;
        for (int r = 0; r < 2; r++) for (int c = 0; c < 32; c++) drawCHRTile(tile, palIdx, c * 8, r * 8, false);
        for (int r = 28; r < 30; r++) for (int c = 0; c < 32; c++) drawCHRTile(tile, palIdx, c * 8, r * 8, false);
        for (int r = 2; r < 28; r++) for (int c = 0; c < 2; c++) drawCHRTile(tile, palIdx, c * 8, r * 8, false);
        for (int r = 2; r < 28; r++) for (int c = 28; c < 32; c++) drawCHRTile(tile, palIdx, c * 8, r * 8, false);
    }

    private void drawTile(int col, int row) {
        int t = game.grid[row][col];
        int px = TankGame.FX + col * TankGame.META;
        int py = TankGame.FY + row * TankGame.META;
        fillRect(px, py, TankGame.META, TankGame.META, 0xFF000000);
        if (t == TankGame.EMPTY || t >= 13) return;
        if (chrSheet != null) {
            if (t <= TankGame.BRICK) {
                int bits = game.brickBits[row][col];
                int pal2 = TILE_PAL[TankGame.BRICK];
                for (int q = 0; q < 4; q++) {
                    int tileIdx = (bits & (1 << q)) != 0 ? 0x0F : 0x00;
                    drawCHRTile(tileIdx, pal2, px + ((q & 1) != 0 ? 8 : 0), py + (q >= 2 ? 8 : 0), false);
                }
                return;
            }
            int[] chr = TILE_CHR[t];
            if (chr != null) {
                drawMetatile(chr, TILE_PAL[t], px, py);
                return;
            }
        }
        if (t == TankGame.BRICK || (t >= TankGame.BRICK_R && t <= TankGame.BRICK_T)) {
            int bits = game.brickBits[row][col];
            int[] masks = {1, 2, 4, 8};
            int[] oxs = {0, 8, 0, 8};
            int[] oys = {0, 0, 8, 8};
            for (int q = 0; q < 4; q++) {
                if ((bits & masks[q]) == 0) continue;
                int ox = px + oxs[q], oy = py + oys[q];
                fillRect(ox, oy, 8, 8, 0xFFB03000);
                fillRect(ox + 1, oy + 1, 6, 3, 0xFFE84000);
                fillRect(ox + 1, oy + 4, 6, 3, 0xFFB03000);
            }
            return;
        }
        if (t == TankGame.STEEL || (t >= TankGame.STEEL_R && t <= TankGame.STEEL_T)) {
            fillRect(px, py, 16, 16, 0xFF607090);
            fillRect(px + 1, py + 1, 6, 6, 0xFFA0C0D8);
            fillRect(px + 9, py + 9, 6, 6, 0xFFA0C0D8);
            fillRect(px + 1, py + 8, 6, 1, 0xFF607090);
            fillRect(px + 8, py + 1, 1, 6, 0xFF607090);
            return;
        }
        if (t == TankGame.TREES) {
            fillRect(px, py, 16, 16, 0xFF006000);
            int dk = 0xFF003800;
            fillRect(px + 2, py + 2, 3, 3, dk);
            fillRect(px + 9, py + 2, 3, 3, dk);
            fillRect(px + 5, py + 6, 3, 3, dk);
            fillRect(px + 1, py + 10, 3, 3, dk);
            fillRect(px + 10, py + 10, 3, 3, dk);
            return;
        }
        if (t == TankGame.WATER) {
            fillRect(px, py, 16, 16, 0xFF0000B8);
            if (((game.frameCount >> 4) & 1) != 0) {
                fillRect(px + 2, py + 5, 4, 2, 0xFF2244FF);
                fillRect(px + 9, py + 11, 4, 2, 0xFF2244FF);
            } else {
                fillRect(px + 2, py + 11, 4, 2, 0xFF2244FF);
                fillRect(px + 9, py + 5, 4, 2, 0xFF2244FF);
            }
            return;
        }
        if (t == TankGame.ICE) {
            fillRect(px, py, 16, 16, 0xFF98C8F8);
            fillRect(px + 1, py + 1, 8, 1, 0xFFFFFFFF);
            fillRect(px + 9, py + 3, 5, 1, 0xFFFFFFFF);
            fillRect(px + 2, py + 9, 4, 1, 0xFFC8E8FF);
        }
    }

    private void drawEagleBase() {
        int ex = TankGame.EAGLE_X, ey = TankGame.EAGLE_Y;
        if (game.eagleExpTimer > 0) {
            int t = game.eagleExpTimer;
            int a = t >> 2;
            int phase = Math.abs(Math.abs(a - 5) - 5);
            if (phase == 0) {
                // Nothing: final frames of explosion
            } else if (phase >= 1 && phase <= 3) {
                int tileBase = EAGLE_EXP_TILES[phase - 1];
                if (chrSheet != null) {
                    int tL = tileBase, tR = tileBase + 2;
                    drawCHRTile(tL & 0xFE, 7, ex - 8, ey - 8, true);
                    drawCHRTile((tL & 0xFE) + 1, 7, ex - 8, ey, true);
                    drawCHRTile(tR & 0xFE, 7, ex, ey - 8, true);
                    drawCHRTile((tR & 0xFE) + 1, 7, ex, ey, true);
                } else {
                    int col = phase == 1 ? 0xFFFF8800 : phase == 2 ? 0xFFFFCC00 : 0xFFFF4400;
                    fillRect(ex - 8, ey - 8, 16, 16, col);
                }
            } else {
                int tBase = phase == 4 ? 0xD0 : 0xE0;
                if (chrSheet != null) {
                    for (int c = 0; c < 4; c++) {
                        for (int r = 0; r < 4; r++) {
                            int tile = tBase + c * 2 + (r & 1) + ((r >> 1) * 8);
                            drawCHRTile(tile, 7, ex - 16 + c * 8, ey - 16 + r * 8, true);
                        }
                    }
                } else {
                    fillRect(ex - 16, ey - 16, 32, 32, phase == 4 ? 0xFFC0B000 : 0xFF600000);
                }
            }
        } else {
            int[] tiles = game.eagleAlive ? EAGLE_TILES_OK : EAGLE_TILES_DEAD;
            if (chrSheet != null) {
                drawMetatile(tiles, 0, ex - 8, ey - 8);
            } else if (game.eagleAlive) {
                fillRect(ex - 4, ey - 4, 8, 8, 0xFF000000);
                fillRect(ex - 2, ey - 4, 4, 8, 0xFFC0B000);
                fillRect(ex - 4, ey, 8, 4, 0xFFC0B000);
            } else {
                fillRect(ex - 4, ey - 4, 8, 8, 0xFF600000);
            }
        }
    }

    // ─── Танки ───
    private void drawEntity(TankGame.Entity e) {
        if (e == null) return;
        if (!e.alive && e.deathTimer > 0) {
            int t = e.deathTimer;
            if (chrSheet != null) {
                if (t >= 22) {
                    burst16(e.x, e.y, 0xF0);
                } else if (t >= 19) {
                    burst16(e.x, e.y, 0xF4);
                } else if (t >= 16) {
                    burst16(e.x, e.y, 0xF8);
                } else if (t >= 10) {
                    int base = (t >= 13) ? 0xD0 : 0xE0;
                    for (int row = 0; row < 4; row++) {
                        for (int col = 0; col < 4; col++) {
                            int tileAbs = base + (row & 1) + col * 2 + (row >> 1) * 8;
                            drawCHRTile(tileAbs, 7, e.x - 16 + col * 8, e.y - 16 + row * 8, true);
                        }
                    }
                } else if (t >= 7) {
                    burst16(e.x, e.y, 0xF8);
                } else {
                    burst16(e.x, e.y, 0xF0);
                }
            } else {
                int phase = (24 - t) / 4;
                int r = 2 + phase * 2;
                fillRect(e.x - r, e.y - r, r * 2, r * 2, 0xFFFF8800);
            }
            return;
        }
        if (!e.alive) return;

        if (e.spawnAnim > 0) {
            fillRect(e.x - 8, e.y - 8, TankGame.TANK_SZ, TankGame.TANK_SZ, 0xFF000000);
            if (chrSheet != null) {
                int[] SPAWN_SEQ = {0xAD,0xAD,0xA9,0xA9,0xA5,0xA5,0xA1,0xA1,0xA1,0xA5,0xA5,0xA9,0xA9,0xAD,0xAD};
                int seqIdx = Math.min(14, (30 - e.spawnAnim) / 2);
                int T = SPAWN_SEQ[seqIdx];
                int sx = e.x - 8, sy = e.y - 8;
                int tl = T & 0xFE, tr = (T + 2) & 0xFE;
                drawCHRTile(tl, 7, sx, sy, true);
                drawCHRTile(tr, 7, sx + 8, sy, true);
                drawCHRTile(tl + 1, 7, sx, sy + 8, true);
                drawCHRTile(tr + 1, 7, sx + 8, sy + 8, true);
            } else {
                int phase = (e.spawnAnim / 10) % 4;
                int[] cols = {0xFFFFFFFF, 0xFFFFFF00, 0xFFFF8800, 0xFFFF4400};
                int r = 3 + (3 - phase);
                fillRect(e.x - r, e.y - r, r * 2, r * 2, cols[phase]);
            }
            return;
        }

        if (e.shieldTimer > 0 && chrSheet == null && ((game.frameCount >> 1) & 1) != 0) {
            fillRect(e.x - 9, e.y - 9, TankGame.TANK_SZ + 2, TankGame.TANK_SZ + 2, 0xFFFFFF80);
        }
        if (e.blinkFrame > 0 && (game.frameCount & 3) < 2) return;

        if (chrSheet != null) {
            int entityBase = e.isPlayer ? e.starLevel : (0x80 + e.type * 0x20);
            int tileBase = entityBase + e.dir * 8 + e.animBit;
            int palIdx;
            if (e.slot == 0) palIdx = 4;
            else if (e.slot == 1) palIdx = 5;
            else if (e.powerUpTank && ((game.frameCount >> 3) & 1) != 0) palIdx = 7;
            else palIdx = 6;
            int T = 256 + tileBase;
            drawCHRTile(T, palIdx, e.x - 8, e.y - 8, true);
            drawCHRTile(T + 2, palIdx, e.x, e.y - 8, true);
            drawCHRTile(T + 1, palIdx, e.x - 8, e.y, true);
            drawCHRTile(T + 3, palIdx, e.x, e.y, true);
        } else {
            int col;
            if (e.slot == 0) col = 0xFFF8E800;
            else if (e.slot == 1) col = 0xFF48C840;
            else col = (e.powerUpTank && ((game.frameCount >> 3) & 1) != 0) ? 0xFFFF8800 : 0xFFC8C8C8;
            fillRect(e.x - 7, e.y - 7, 12, 12, col);
            int tx = e.x - 4, ty = e.y - 4;
            fillRect(tx, ty, 6, 6, adjust(col, 20));
            if (e.dir == 0) fillRect(e.x - 1, e.y - 7, 2, 7, adjust(col, 20));
            if (e.dir == 1) fillRect(e.x - 7, e.y - 1, 7, 2, adjust(col, 20));
            if (e.dir == 2) fillRect(e.x - 1, e.y, 2, 7, adjust(col, 20));
            if (e.dir == 3) fillRect(e.x, e.y - 1, 7, 2, adjust(col, 20));
        }

        if (e.shieldTimer > 0 && chrSheet != null) {
            int base = ((game.frameCount >> 1) & 1) != 0 ? 0x2D : 0x29;
            int[] shieldTiles = {base, base + 2};
            drawSprite16(shieldTiles, 6, e.x - 8, e.y - 8, true);
        }
    }

    private void burst16(int cx, int cy, int base) {
        drawCHRTile(base, 7, cx - 8, cy - 8, true);
        drawCHRTile(base + 1, 7, cx - 8, cy, true);
        drawCHRTile(base + 2, 7, cx, cy - 8, true);
        drawCHRTile(base + 3, 7, cx, cy, true);
    }

    private static int adjust(int color, int amount) {
        int r = Math.max(0, Math.min(255, ((color >> 16) & 0xFF) + amount));
        int g = Math.max(0, Math.min(255, ((color >> 8) & 0xFF) + amount));
        int b = Math.max(0, Math.min(255, (color & 0xFF) + amount));
        return 0xFF000000 | (r << 16) | (g << 8) | b;
    }

    // ─── Пули ───
    private void drawBullet(TankGame.Bullet b) {
        if (b == null) return;
        if (b.explodeTimer > 0) {
            int T = (0xB1 + b.edir * 2) & 0xFE;
            if (chrSheet != null) {
                drawCHRTile(T, 7, b.ex, b.ey, true);
                drawCHRTile(T + 1, 7, b.ex, b.ey + 8, true);
            } else {
                fillRect(b.ex, b.ey, 8, 16, 0xFFFFFFFF);
            }
        }
        if (!b.active) return;
        boolean horiz = b.dir == 1 || b.dir == 3;
        if (horiz) fillRect(b.x - 3, b.y - 1, 6, 3, 0xFFFFFFFF);
        else fillRect(b.x - 1, b.y - 3, 3, 6, 0xFFFFFFFF);
    }

    // ─── Бонусы ───
    private void drawPowerUp() {
        if (game.puFlashTimer > 0 && game.puFlashPosSet) {
            int[] t = {0x3B, 0x3D};
            drawSprite16(t, 6, game.puFlashPosX - 8, game.puFlashPosY - 8, true);
            return;
        }
        if (game.powerUp == null) return;
        if (((game.frameCount >> 3) & 1) != 0) return;
        int base = 0x81 + game.powerUp.type * 4;
        int[] t = {base, base + 2};
        drawSprite16(t, 6, game.powerUp.x - 8, game.powerUp.y - 8, true);
    }

    // ─── Лес поверх танков ───
    private void drawTreesOverlay() {
        int[] chr = TILE_CHR[TankGame.TREES];
        int palIdx = TILE_PAL[TankGame.TREES];
        for (int row = 0; row < TankGame.GH; row++) {
            for (int col = 0; col < TankGame.GW; col++) {
                if (game.grid[row][col] != TankGame.TREES) continue;
                int px = TankGame.FX + col * TankGame.META;
                int py = TankGame.FY + row * TankGame.META;
                if (chrSheet != null) {
                    drawCHRTile(chr[0], palIdx, px, py, true);
                    drawCHRTile(chr[1], palIdx, px + 8, py, true);
                    drawCHRTile(chr[2], palIdx, px, py + 8, true);
                    drawCHRTile(chr[3], palIdx, px + 8, py + 8, true);
                } else {
                    fillRect(px, py, 16, 16, 0xFF006000);
                    int dk = 0xFF003800;
                    fillRect(px + 2, py + 2, 3, 3, dk);
                    fillRect(px + 9, py + 2, 3, 3, dk);
                    fillRect(px + 5, py + 6, 3, 3, dk);
                    fillRect(px + 1, py + 10, 3, 3, dk);
                    fillRect(px + 10, py + 10, 3, 3, dk);
                }
            }
        }
    }

    // ─── HUD ───
    private void drawHUD() {
        int hx = 28 * 8;
        if (chrSheet != null) {
            for (int r = 0; r < 30; r++)
                for (int c = 28; c < 32; c++) drawCHRTile(0x11, 0, c * 8, r * 8, false);
        } else {
            fillRect(hx, 0, 32, 240, 0xFF666666);
        }
        int total = game.enemiesLeft + game.activeEnemyCount;
        for (int i = 0; i < TankGame.ENEMIES_PER_STAGE; i++) {
            int col = i % 2, row = i / 2;
            if (i < total) {
                if (chrSheet != null) drawCHRTile(0x6A, 0, hx + 8 + col * 8, 3 * 8 + row * 8, false);
                else fillRect(hx + 8 + col * 8, 3 * 8 + row * 8, 8, 6, 0xFFC8C8C8);
            } else {
                if (chrSheet != null) drawCHRTile(0x11, 0, hx + 8 + col * 8, 3 * 8 + row * 8, false);
            }
        }
        int p1y = 18 * 8;
        if (chrSheet != null) {
            drawCHRTile(0x58, 0, hx + 8, 17 * 8, false);
            drawCHRTile(0x13, 0, hx + 16, 17 * 8, false);
            drawCHRTile(0x14, 0, hx + 8, p1y, false);
            int p1d = game.p1Lives + 1;
            if (p1d >= 10) drawCHRTile(0x6E + p1d / 10, 0, hx + 8, p1y, false);
            drawCHRTile(0x6E + (p1d % 10), 0, hx + 16, p1y, false);
        }
        int sty = 23 * 8;
        if (chrSheet != null) {
            drawCHRTile(0x6C, 0, hx + 8, sty, false);
            drawCHRTile(0xFC, 0, hx + 16, sty, false);
            drawCHRTile(0x6D, 0, hx + 8, sty + 8, false);
            drawCHRTile(0xFD, 0, hx + 16, sty + 8, false);
            int sd = game.stageIdx + 1;
            if (sd >= 10) drawCHRTile(0x6E + sd / 10, 0, hx + 8, sty + 16, false);
            drawCHRTile(0x6E + (sd % 10), 0, hx + 16, sty + 16, false);
        }
        if (game.freezeTimer > 0) drawNesText("FREEZE", hx, sty + 20, 0);
    }

    private void drawStageBanner() {
        String stageStr = "STAGE  " + (game.stageIdx + 1);
        int tw = stageStr.length() * 8;
        int bx = (256 - tw) / 2 - 8;
        int by = 108;
        int bw = tw + 16;
        int bh = 16;
        fillRect(bx, by, bw, bh, 0xFF000000);
        drawNesText(stageStr, bx + 8, by + 4, 3);
    }

    private void drawPauseOverlay() {
        int x = (TankGame.NES_W - 5 * 8) / 2;
        fillRect(x - 8, 108, 5 * 8 + 16, 24, 0xFF000000);
        drawNesText("PAUSE", x, 116, 3);
    }

    // ─── Экран Game Over ───
    private void drawGameOver() {
        fc.drawColor(0xFF000000);
        drawBigNesText("GAME", 64, 84, 0);
        drawBigNesText("OVER", 64, 116, 0);
        if (game.newHiScorePlayer > 0) {
            int flashPal = rnd.nextInt(8);
            drawNesText("HISCORE", 88, 148, flashPal);
            drawNesText(fmtScore(game.hiScore, 6), 88, 158, flashPal);
        }
    }

    // ─── Экран подсчёта (этап / game over) ───
    private void drawStageClear() {
        fc.drawColor(0xFF000000);
        final int[] PTS = {100, 200, 300, 400};
        drawNesText("HI-SCORE", 64, 24, 3);
        drawNesText(fmtScore(game.hiScore, 6), 144, 24, 3);
        drawNesText("STAGE", 96, 40, 3);
        drawNesText(padLeft(Integer.toString(game.stageIdx + 1), 2), 144, 40, 3);
        drawNesText("I-PLAYER", 24, 56, 3);
        drawNesText(fmtScore(game.p1Score, 6), 40, 72, 3);
        TankGame.TallyState ts = game.tallyState;
        if (ts == null) return;
        for (int row = 0; row < 4; row++) {
            int ry = (row * 3 + 12) * 8;
            int total = game.killCounts[row];
            int tallied;
            if (row < ts.row) tallied = total;
            else if (row == ts.row) tallied = total - ts.countsLeft[row];
            else tallied = 0;
            if (row <= ts.row) {
                int rowScore = tallied * PTS[row];
                drawNesText(padLeft(Integer.toString(rowScore), 5), 8, ry, 3);
                drawNesText("PTS", 64, ry, 3);
                drawNesText(padLeft(Integer.toString(tallied), 2), 96, ry, 3);
            }
            drawCHRTile(0x5B, 3, 112, ry, false);
            int T = 256 + 0x80 + row * 0x20;
            drawCHRTile(T, 6, 121, ry - 4, true);
            drawCHRTile(T + 2, 6, 129, ry - 4, true);
            drawCHRTile(T + 1, 6, 121, ry + 4, true);
            drawCHRTile(T + 3, 6, 129, ry + 4, true);
        }
        for (int i = 0; i < 7; i++) drawCHRTile(0x5C, 3, 96 + i * 8, 176, false);
        drawNesText("TOTAL", 48, 184, 3);
        if (ts.done) {
            int totalKills = game.killCounts[0] + game.killCounts[1] + game.killCounts[2] + game.killCounts[3];
            drawNesText(padLeft(Integer.toString(totalKills), 2), 96, 184, 3);
        }
    }

    // ─── Победный экран ───
    private void drawVictoryScreen() {
        fc.drawColor(0xFF000000);
        if (game.victoryPhase == 0 || game.victoryPhase == 1) {
            int sx = -game.victoryScrollX;
            drawNesText("PEACE BE WITH YOU", 56 + sx, 80, 3);
            for (int i = 0; i < 9; i++) {
                drawCHRTile(0x60 + i, 3, 96 + i * 8 + sx, 112, true);
            }
        }
        if (game.victoryPhase == 1 || game.victoryPhase >= 2) {
            int sx2 = game.victoryPhase == 1 ? (256 - game.victoryScrollX) : 0;
            drawNesText("NOW LONG WAR", 80 + sx2, 56, 3);
            drawNesText("COMES TO", 96 + sx2, 80, 3);
            drawNesText("AN END", 104 + sx2, 104, 3);
        }
        if (game.victoryPhase == 3) {
            if (((game.frameCount >> 4) & 1) != 0) {
                drawNesText("PRESS START", 76, 160, 3);
            }
        }
    }

    // ─── Титульный экран ───
    private void drawTitleScreen() {
        fc.drawColor(0xFF000000);
        drawCHRTile(0x5E, 0, 16, 24, true);
        drawCHRTile(0x6B, 0, 24, 24, true);
        drawNesText(fmtScore(game.p1Score, 6), 32, 24, 0);
        drawNesText("HI-", 88, 24, 0);
        drawNesText(fmtScore(game.hiScore, 6), 112, 24, 0);
        drawBigNesText("BATTLE", 26, 46, 0);
        drawBigNesText("CITY", 60, 86, 0);
        drawNesText("1 PLAYER", 88, 136, 0);
        drawNesText("2 PLAYERS", 88, 152, 0);
        drawNesText("CONSTRUCTION", 88, 168, 0);
        int animBit = (game.titleFrame >> 2) & 1;
        int T = 256 + 0x18 + (animBit != 0 ? 4 : 0);
        int cy = 132 + game.titleCursor * 16;
        drawCHRTile(T, 4, 64, cy, true);
        drawCHRTile(T + 2, 4, 72, cy, true);
        drawCHRTile(T + 1, 4, 64, cy + 8, true);
        drawCHRTile(T + 3, 4, 72, cy + 8, true);
        for (int i = 0; i < 9; i++) drawCHRTile(0x60 + i, 0, 88 + i * 8, 184, true);
        drawNesText("@ 1980 1985 NAMCO LTD.", 32, 200, 0);
        drawNesText("ALL RIGHTS RESERVED", 48, 216, 0);
    }
}
