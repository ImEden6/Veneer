package com.mervyn.veneer.composite;

import com.mojang.blaze3d.platform.NativeImage;
import org.jetbrains.annotations.Nullable;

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

    public static NativeImage tile(NativeImage base, NativeImage border, @Nullable NativeImage corner, int borderWidth,
                                   Connection connection) {
        return tile(base, border, corner, borderWidth, connection, connection, connection, connection);
    }

    public static NativeImage sheet(NativeImage base, NativeImage border, @Nullable NativeImage corner, int borderWidth,
                                    int columns, int[] cells) {
        int w = base.getWidth();
        int h = base.getHeight();
        int rows = cells.length / columns;
        NativeImage sheet = new NativeImage(w * columns, h * rows, true);
        for (int i = 0; i < cells.length; i++) {
            if (cells[i] < 0) {
                continue;
            }
            int bits = cells[i];
            try (NativeImage tile = tile(base, border, corner, borderWidth,
                    Connection.of(bits, TOP, LEFT, TOP_LEFT), Connection.of(bits, TOP, RIGHT, TOP_RIGHT),
                    Connection.of(bits, BOTTOM, LEFT, BOTTOM_LEFT), Connection.of(bits, BOTTOM, RIGHT, BOTTOM_RIGHT))) {
                tile.copyRect(sheet, 0, 0, i % columns * w, i / columns * h, w, h, false, false);
            }
        }
        return sheet;
    }

    public record Connection(boolean vertical, boolean horizontal, boolean diagonal) {
        public static final Connection NONE = new Connection(false, false, false);
        public static final Connection VERTICAL = new Connection(true, false, false);
        public static final Connection HORIZONTAL = new Connection(false, true, false);
        public static final Connection INNER_CORNER = new Connection(true, true, false);
        public static final Connection ALL = new Connection(true, true, true);

        static Connection of(int bits, int vertical, int horizontal, int diagonal) {
            return new Connection((bits & vertical) != 0, (bits & horizontal) != 0, (bits & diagonal) != 0);
        }
    }
}
