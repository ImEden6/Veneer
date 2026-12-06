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
    private static final int INNER = CtmTiles.TOP | CtmTiles.RIGHT | CtmTiles.BOTTOM | CtmTiles.LEFT;

    private NativeImage base;
    private NativeImage border;
    private NativeImage corner;

    @BeforeEach
    void images() {
        base = new NativeImage(4, 4, true);
        border = new NativeImage(4, 4, true);
        corner = new NativeImage(4, 4, true);
        base.fillRect(0, 0, 4, 4, B);
        border.fillRect(0, 0, 4, 4, E);
        border.fillRect(1, 1, 2, 2, B);
        for (int[] spot : new int[][]{{0, 0}, {3, 0}, {0, 3}, {3, 3}}) {
            border.setPixel(spot[0], spot[1], C);
        }
        corner.fillRect(0, 0, 4, 4, I);
    }

    @AfterEach
    void close() {
        base.close();
        border.close();
        corner.close();
    }

    private String render(int bits, boolean withCorner) {
        try (NativeImage tile = CtmTiles.tile(base, border, withCorner ? corner : null, 1, bits)) {
            StringBuilder out = new StringBuilder();
            for (int y = 0; y < 4; y++) {
                for (int x = 0; x < 4; x++) {
                    int pixel = tile.getPixel(x, y);
                    out.append(pixel == B ? '.' : pixel == E ? '#' : pixel == C ? 'c' : pixel == I ? 'i' : '?');
                }
                out.append('\n');
            }
            return out.toString();
        }
    }

    @Test
    void noConnectionsIsTheBorderTile() {
        assertEquals("c##c\n#..#\n#..#\nc##c\n", render(0, false));
    }

    @Test
    void allConnectionsIsTheBase() {
        assertEquals("....\n....\n....\n....\n", render(0xFF, false));
    }

    @Test
    void verticalKeepsTheSidesAndSkipsCornerPixels() {
        assertEquals("#..#\n#..#\n#..#\n#..#\n", render(CtmTiles.TOP | CtmTiles.BOTTOM, false));
    }

    @Test
    void horizontalKeepsTopAndBottom() {
        assertEquals("####\n....\n....\n####\n", render(CtmTiles.LEFT | CtmTiles.RIGHT, false));
    }

    @Test
    void innerCornerUsesCornerTextureWhenGiven() {
        assertEquals("c..c\n....\n....\nc..c\n", render(INNER, false));
        assertEquals("i..i\n....\n....\ni..i\n", render(INNER, true));
    }

    @Test
    void sheetPlacesEachCellAndSkipsUnused() {
        int[] cells = {0x00, 0xFF, -1, CtmTiles.TOP | CtmTiles.BOTTOM};
        try (NativeImage sheet = CtmTiles.sheet(base.getWidth(), base.getHeight(), 2, cells, bits -> CtmTiles.tile(base, border, null, 1, bits))) {
            assertEquals(8, sheet.getWidth());
            assertEquals(8, sheet.getHeight());
            assertEquals(C, sheet.getPixel(0, 0));
            assertEquals(B, sheet.getPixel(4, 0));
            assertEquals(0, sheet.getPixel(0, 4));
            assertEquals(E, sheet.getPixel(4, 4));
            assertEquals(B, sheet.getPixel(5, 4));
        }
    }

    @Test
    void sheetQuadrantsFollowTheirNeighbors() {
        int[] cells = {CtmTiles.TOP | CtmTiles.LEFT};
        try (NativeImage sheet = CtmTiles.sheet(base.getWidth(), base.getHeight(), 1, cells, bits -> CtmTiles.tile(base, border, null, 1, bits))) {
            assertEquals(C, sheet.getPixel(0, 0));
            assertEquals(E, sheet.getPixel(3, 1));
            assertEquals(E, sheet.getPixel(1, 3));
            assertEquals(C, sheet.getPixel(3, 3));
        }
    }

    @Test
    void quadrantsAreIndependent() {
        CtmTiles.Connection all = new CtmTiles.Connection(true, true, true);
        try (NativeImage tile = CtmTiles.tile(base, border, null, 1, all, new CtmTiles.Connection(false, false, false), all, all)) {
            assertEquals(B, tile.getPixel(0, 0));
            assertEquals(C, tile.getPixel(3, 0));
            assertEquals(E, tile.getPixel(2, 0));
            assertEquals(B, tile.getPixel(3, 3));
        }
    }

    @Test
    void overlayShowsOnlyTheListedEdges() {
        try (NativeImage tile = CtmTiles.overlay(base, 1, CtmTiles.LEFT | CtmTiles.TOP_RIGHT, 0)) {
            assertEquals(B, tile.getPixel(0, 0));
            assertEquals(B, tile.getPixel(0, 3));
            assertEquals(B, tile.getPixel(3, 0));
            assertEquals(0, tile.getPixel(1, 0));
            assertEquals(0, tile.getPixel(3, 1));
            assertEquals(0, tile.getPixel(2, 2));
        }
    }

    @Test
    void borderWiderThanHalfTheTileIsClamped() {
        try (NativeImage tile = CtmTiles.tile(base, border, null, 9, 0)) {
            assertEquals(C, tile.getPixel(0, 0));
            assertEquals(E, tile.getPixel(1, 0));
        }
    }
}
