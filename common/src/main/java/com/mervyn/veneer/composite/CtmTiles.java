package com.mervyn.veneer.composite;

import com.mojang.blaze3d.platform.NativeImage;
import org.jetbrains.annotations.Nullable;

public final class CtmTiles {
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
                    pixel = border.getPixel(x, y);
                } else if (openY) {
                    pixel = border.getPixel(edgeX ? inwardX : x, y);
                } else if (openX) {
                    pixel = border.getPixel(x, edgeY ? inwardY : y);
                } else if (edgeX && edgeY && !connection.diagonal()) {
                    pixel = (corner != null ? corner : border).getPixel(x, y);
                } else {
                    pixel = base.getPixel(x, y);
                }
                tile.setPixel(x, y, pixel);
            }
        }
        return tile;
    }

    public static NativeImage tile(NativeImage base, NativeImage border, @Nullable NativeImage corner, int borderWidth,
                                   Connection connection) {
        return tile(base, border, corner, borderWidth, connection, connection, connection, connection);
    }

    public record Connection(boolean vertical, boolean horizontal, boolean diagonal) {
        public static final Connection NONE = new Connection(false, false, false);
        public static final Connection VERTICAL = new Connection(true, false, false);
        public static final Connection HORIZONTAL = new Connection(false, true, false);
        public static final Connection INNER_CORNER = new Connection(true, true, false);
        public static final Connection ALL = new Connection(true, true, true);
    }
}
