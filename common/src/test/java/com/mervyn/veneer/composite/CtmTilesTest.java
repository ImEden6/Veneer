package com.mervyn.veneer.composite;

import com.mojang.blaze3d.platform.NativeImage;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;

class CtmTilesTest {
    private static final int B = 0xFF000000;
    private static final int E = 0xFFFFFFFF;
    private static final int C = 0xFFFF0000;
    private static final int I = 0xFF00FF00;

    private NativeImage base;
    private NativeImage border;
    private NativeImage corner;

    @BeforeEach
    void images() {
        base = new NativeImage(4, 4, true);
        border = new NativeImage(4, 4, true);
        corner = new NativeImage(4, 4, true);
        base.fillRect(0, 0, 4, 4, PixelMath.swap(B));
        border.fillRect(0, 0, 4, 4, PixelMath.swap(E));
        border.fillRect(1, 1, 2, 2, PixelMath.swap(B));
        for (int[] spot : new int[][]{{0, 0}, {3, 0}, {0, 3}, {3, 3}}) {
            PixelMath.setArgb(border, spot[0], spot[1], C);
        }
        corner.fillRect(0, 0, 4, 4, PixelMath.swap(I));
    }

    @AfterEach
    void close() {
        base.close();
        border.close();
        corner.close();
    }

    private String render(CtmTiles.Connection connection, boolean withCorner) {
        try (NativeImage tile = CtmTiles.tile(base, border, withCorner ? corner : null, 1, connection)) {
            StringBuilder out = new StringBuilder();
            for (int y = 0; y < 4; y++) {
                for (int x = 0; x < 4; x++) {
                    int pixel = PixelMath.argb(tile, x, y);
                    out.append(pixel == B ? '.' : pixel == E ? '#' : pixel == C ? 'c' : pixel == I ? 'i' : '?');
                }
                out.append('\n');
            }
            return out.toString();
        }
    }

    @Test
    void noConnectionsIsTheBorderTile() {
        assertEquals("c##c\n#..#\n#..#\nc##c\n", render(CtmTiles.Connection.NONE, false));
    }

    @Test
    void allConnectionsIsTheBase() {
        assertEquals("....\n....\n....\n....\n", render(CtmTiles.Connection.ALL, false));
    }

    @Test
    void verticalKeepsTheSidesAndSkipsCornerPixels() {
        assertEquals("#..#\n#..#\n#..#\n#..#\n", render(CtmTiles.Connection.VERTICAL, false));
    }

    @Test
    void horizontalKeepsTopAndBottom() {
        assertEquals("####\n....\n....\n####\n", render(CtmTiles.Connection.HORIZONTAL, false));
    }

    @Test
    void innerCornerUsesCornerTextureWhenGiven() {
        assertEquals("c..c\n....\n....\nc..c\n", render(CtmTiles.Connection.INNER_CORNER, false));
        assertEquals("i..i\n....\n....\ni..i\n", render(CtmTiles.Connection.INNER_CORNER, true));
    }

    @Test
    void quadrantsAreIndependent() {
        try (NativeImage tile = CtmTiles.tile(base, border, null, 1, CtmTiles.Connection.ALL, CtmTiles.Connection.NONE,
                CtmTiles.Connection.ALL, CtmTiles.Connection.ALL)) {
            assertEquals(B, PixelMath.argb(tile, 0, 0));
            assertEquals(C, PixelMath.argb(tile, 3, 0));
            assertEquals(E, PixelMath.argb(tile, 2, 0));
            assertEquals(B, PixelMath.argb(tile, 3, 3));
        }
    }
}
