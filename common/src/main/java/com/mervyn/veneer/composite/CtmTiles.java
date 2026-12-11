package com.mervyn.veneer.composite;

import com.mojang.blaze3d.platform.NativeImage;
import org.jetbrains.annotations.Nullable;

import java.util.SplittableRandom;
import java.util.function.IntFunction;

public final class CtmTiles {
    public static final int TOP = 1;
    public static final int TOP_RIGHT = 2;
    public static final int RIGHT = 4;
    public static final int BOTTOM_RIGHT = 8;
    public static final int BOTTOM = 16;
    public static final int BOTTOM_LEFT = 32;
    public static final int LEFT = 64;
    public static final int TOP_LEFT = 128;

    private CtmTiles() {
    }

    public static NativeImage tile(NativeImage base, NativeImage border, @Nullable NativeImage corner, int borderWidth,
                                   Connection topLeft, Connection topRight, Connection bottomLeft, Connection bottomRight) {
        int w = base.getWidth();
        int h = base.getHeight();
        borderWidth = Math.min(borderWidth, Math.min(w, h) / 2);
        NativeImage tile = new NativeImage(w, h, true);
        for (int y = 0; y < h; y++) {
            boolean top = y < h / 2;
            boolean edgeY = top ? y < borderWidth : y >= h - borderWidth;
            int inwardY = top ? y + borderWidth : y - borderWidth;
            for (int x = 0; x < w; x++) {
                boolean left = x < w / 2;
                Connection connection = top ? (left ? topLeft : topRight) : (left ? bottomLeft : bottomRight);
                boolean edgeX = left ? x < borderWidth : x >= w - borderWidth;
                int inwardX = left ? x + borderWidth : x - borderWidth;

                boolean openY = edgeY && !connection.vertical();
                boolean openX = edgeX && !connection.horizontal();
                int pixel;
                if (openY && openX) {
                    pixel = PixelMath.argb(border, x, y);
                } else if (openY) {
                    pixel = PixelMath.argb(border, edgeX ? inwardX : x, y);
                } else if (openX) {
                    pixel = PixelMath.argb(border, x, edgeY ? inwardY : y);
                } else if (edgeX && edgeY && !connection.diagonal()) {
                    pixel = PixelMath.argb((corner != null ? corner : border), x, y);
                } else {
                    pixel = PixelMath.argb(base, x, y);
                }
                PixelMath.setArgb(tile, x, y, pixel);
            }
        }
        return tile;
    }

    public static NativeImage tile(NativeImage base, NativeImage border, @Nullable NativeImage corner, int borderWidth, int bits) {
        return tile(base, border, corner, borderWidth,
                Connection.of(bits, TOP, LEFT, TOP_LEFT), Connection.of(bits, TOP, RIGHT, TOP_RIGHT),
                Connection.of(bits, BOTTOM, LEFT, BOTTOM_LEFT), Connection.of(bits, BOTTOM, RIGHT, BOTTOM_RIGHT));
    }

    public static NativeImage overlay(NativeImage overlay, int borderWidth, int bits, int emptyArgb) {
        int w = overlay.getWidth();
        int h = overlay.getHeight();
        NativeImage tile = new NativeImage(w, h, true);
        for (int y = 0; y < h; y++) {
            boolean top = y < borderWidth;
            boolean bottom = y >= h - borderWidth;
            for (int x = 0; x < w; x++) {
                boolean left = x < borderWidth;
                boolean right = x >= w - borderWidth;
                boolean shown = top && (bits & TOP) != 0 || right && (bits & RIGHT) != 0
                        || bottom && (bits & BOTTOM) != 0 || left && (bits & LEFT) != 0
                        || top && right && (bits & TOP_RIGHT) != 0 || bottom && right && (bits & BOTTOM_RIGHT) != 0
                        || bottom && left && (bits & BOTTOM_LEFT) != 0 || top && left && (bits & TOP_LEFT) != 0;
                PixelMath.setArgb(tile, x, y, shown ? PixelMath.argb(overlay, x, y) : emptyArgb);
            }
        }
        return tile;
    }

    public static NativeImage variant(NativeImage base, int index, long seed, boolean rotate, boolean flip, float hue, float value,
                                      @Nullable PbrType type) {
        SplittableRandom random = new SplittableRandom(seed + index);
        int turn = random.nextInt(4) * 90;
        boolean mirror = random.nextBoolean();
        float hueShift = (float) (random.nextDouble() * 2 - 1) * hue;
        float valueScale = 1 + (float) (random.nextDouble() * 2 - 1) * value;

        int w = base.getWidth();
        int h = base.getHeight();
        Transform transform = index == 0 ? Transform.NONE : new Transform(rotate ? turn : 0, flip && mirror, false);
        transform.validate(w, h);
        ColorOps jitter = index == 0 || type != null ? ColorOps.NONE : new ColorOps(null, null, new ColorOps.Hsv(hueShift, 1.0F, valueScale), null, null);
        NativeImage tile = new NativeImage(w, h, true);
        for (int y = 0; y < h; y++) {
            for (int x = 0; x < w; x++) {
                int abgr = PixelMath.swap(PixelMath.argb(base, transform.sourceX(x, y, w, h), transform.sourceY(x, y, w, h)));
                if (type == PbrType.NORMAL) {
                    abgr = PbrMath.transformNormal(abgr, transform.rotate(), transform.flipX(), false);
                }
                PixelMath.setArgb(tile, x, y, PixelMath.swap(jitter.apply(abgr, x, y)));
            }
        }
        return tile;
    }

    public static NativeImage sheet(int w, int h, int columns, int[] cells, IntFunction<NativeImage> tiles) {
        int rows = cells.length / columns;
        NativeImage sheet = new NativeImage(w * columns, h * rows, true);
        for (int i = 0; i < cells.length; i++) {
            if (cells[i] < 0) {
                continue;
            }
            try (NativeImage tile = tiles.apply(cells[i])) {
                tile.copyRect(sheet, 0, 0, i % columns * w, i / columns * h, w, h, false, false);
            } catch (RuntimeException e) {
                sheet.close();
                throw e;
            }
        }
        return sheet;
    }

    public record Connection(boolean vertical, boolean horizontal, boolean diagonal) {
        static Connection of(int bits, int vertical, int horizontal, int diagonal) {
            return new Connection((bits & vertical) != 0, (bits & horizontal) != 0, (bits & diagonal) != 0);
        }
    }
}
