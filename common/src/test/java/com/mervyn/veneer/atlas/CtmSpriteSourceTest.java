package com.mervyn.veneer.atlas;

import com.google.gson.JsonParser;
import com.mojang.serialization.JsonOps;
import com.mervyn.veneer.composite.CtmTiles;
import org.junit.jupiter.api.Test;

import java.util.Arrays;
import java.util.HashSet;
import java.util.Set;

import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class CtmSpriteSourceTest {
    private static final int STRAIGHT = CtmTiles.TOP | CtmTiles.RIGHT | CtmTiles.BOTTOM | CtmTiles.LEFT;

    @Test
    void parsesAthena() {
        CtmSpriteSource source = CtmSpriteSource.CODEC.codec().parse(JsonOps.INSTANCE, JsonParser.parseString("""
                {"format": "athena", "sprite": "mypack:block/glass", "base": "mypack:block/glass_base", "border": "mypack:block/glass_border"}"""))
                .getOrThrow();
        assertEquals(CtmSpriteSource.Format.ATHENA, source.format());
        assertEquals(Optional.empty(), source.corner());
        assertEquals(Optional.empty(), source.borderWidth());
    }

    @Test
    void fullLayoutHasEveryConnectionStateOnce() {
        Set<Integer> cells = new HashSet<>();
        for (int cell : CtmSpriteSource.Format.FUSION_FULL.cells) {
            if (cell >= 0) {
                assertTrue(cells.add(cell), "duplicate cell " + cell);
            }
        }
        Set<Integer> states = new HashSet<>();
        for (int bits = 0; bits < 256; bits++) {
            states.add(reduce(bits));
        }
        assertEquals(47, states.size());
        assertEquals(states, cells);
        assertEquals(48, CtmSpriteSource.Format.FUSION_FULL.cells.length);
    }

    @Test
    void continuityLayoutHasEveryConnectionStateOnce() {
        Set<Integer> cells = new HashSet<>();
        for (int cell : CtmSpriteSource.Format.CONTINUITY.cells) {
            assertTrue(cells.add(cell), "duplicate cell " + cell);
            assertEquals(reduce(cell), cell);
        }
        assertEquals(47, cells.size());
        assertEquals(0, CtmSpriteSource.Format.CONTINUITY.cells[0]);
        assertEquals(CtmTiles.RIGHT, CtmSpriteSource.Format.CONTINUITY.cells[1]);
        assertEquals(0xFF, CtmSpriteSource.Format.CONTINUITY.cells[26]);
    }

    @Test
    void compactLayoutIsFiveTiles() {
        assertEquals(5, CtmSpriteSource.Format.FUSION_COMPACT.cells.length);
        assertEquals(5, CtmSpriteSource.Format.FUSION_COMPACT.columns);
    }

    @Test
    void simpleLayoutHasEveryStraightConnectionOnce() {
        Set<Integer> sides = new HashSet<>();
        for (int cell : CtmSpriteSource.Format.FUSION_SIMPLE.cells) {
            int straight = cell & STRAIGHT;
            assertTrue(sides.add(straight), "duplicate cell " + cell);
            assertEquals(reduce(straight | 0xAA), cell);
        }
        assertEquals(16, sides.size());
    }

    @Test
    void lineLayoutsOnlyConnectAlongTheirAxis() {
        int horizontal = CtmTiles.LEFT | CtmTiles.RIGHT;
        int vertical = CtmTiles.TOP | CtmTiles.BOTTOM;
        assertLine(CtmSpriteSource.Format.FUSION_HORIZONTAL.cells, horizontal);
        assertLine(CtmSpriteSource.Format.CONTINUITY_HORIZONTAL.cells, horizontal);
        assertLine(CtmSpriteSource.Format.FUSION_VERTICAL.cells, vertical);
        assertLine(CtmSpriteSource.Format.CONTINUITY_VERTICAL.cells, vertical);

        int[] hv = CtmSpriteSource.Format.CONTINUITY_HORIZONTAL_VERTICAL.cells;
        int[] vh = CtmSpriteSource.Format.CONTINUITY_VERTICAL_HORIZONTAL.cells;
        assertEquals(7, hv.length);
        assertEquals(7, vh.length);
        for (int i = 0; i < 4; i++) {
            assertEquals(CtmSpriteSource.Format.CONTINUITY_HORIZONTAL.cells[i], hv[i]);
            assertEquals(CtmSpriteSource.Format.CONTINUITY_VERTICAL.cells[i], vh[i]);
        }
        for (int i = 0; i < 3; i++) {
            assertEquals(CtmSpriteSource.Format.CONTINUITY_VERTICAL.cells[i], hv[4 + i]);
            assertEquals(CtmSpriteSource.Format.CONTINUITY_HORIZONTAL.cells[i], vh[4 + i]);
        }
    }

    @Test
    void continuityCompactMatchesFusionCompact() {
        assertEquals(Arrays.toString(CtmSpriteSource.Format.FUSION_COMPACT.cells),
                Arrays.toString(CtmSpriteSource.Format.CONTINUITY_COMPACT.cells));
    }

    private static void assertLine(int[] cells, int axis) {
        Set<Integer> seen = new HashSet<>();
        for (int cell : cells) {
            assertEquals(0, cell & ~axis);
            assertTrue(seen.add(cell));
        }
        assertEquals(4, seen.size());
    }

    private static int reduce(int bits) {
        int out = bits & STRAIGHT;
        out |= diagonal(bits, CtmTiles.TOP, CtmTiles.RIGHT, CtmTiles.TOP_RIGHT);
        out |= diagonal(bits, CtmTiles.BOTTOM, CtmTiles.RIGHT, CtmTiles.BOTTOM_RIGHT);
        out |= diagonal(bits, CtmTiles.BOTTOM, CtmTiles.LEFT, CtmTiles.BOTTOM_LEFT);
        out |= diagonal(bits, CtmTiles.TOP, CtmTiles.LEFT, CtmTiles.TOP_LEFT);
        return out;
    }

    private static int diagonal(int bits, int a, int b, int corner) {
        return (bits & a) != 0 && (bits & b) != 0 ? bits & corner : 0;
    }

    @Test
    void unknownFormatFails() {
        assertTrue(CtmSpriteSource.CODEC.codec().parse(JsonOps.INSTANCE, JsonParser.parseString("""
                {"format": "optifine", "sprite": "mypack:block/glass", "base": "mypack:block/a", "border": "mypack:block/b"}""")).isError());
    }

    @Test
    void overlayLayoutsHaveTheSame17Pieces() {
        Set<Integer> fusion = new HashSet<>();
        for (int cell : CtmSpriteSource.Format.FUSION_OVERLAY.cells) {
            if (cell >= 0) {
                assertTrue(fusion.add(cell), "duplicate cell " + cell);
            }
        }
        Set<Integer> continuity = new HashSet<>();
        for (int cell : CtmSpriteSource.Format.CONTINUITY_OVERLAY.cells) {
            assertTrue(continuity.add(cell), "duplicate cell " + cell);
            boolean corner = (cell & STRAIGHT) == 0;
            assertTrue(corner ? Integer.bitCount(cell) == 1 : (cell & ~STRAIGHT) == 0, "cell " + cell);
        }
        assertEquals(17, continuity.size());
        assertEquals(continuity, fusion);
        assertEquals(18, CtmSpriteSource.Format.FUSION_OVERLAY.cells.length);
    }

    @Test
    void overlayFormatsTakeOnlyAnOverlay() {
        assertTrue(CtmSpriteSource.CODEC.codec().parse(JsonOps.INSTANCE, JsonParser.parseString("""
                {"format": "continuity_overlay", "sprite": "mypack:block/a", "overlay": "mypack:block/grass_edge"}""")).isSuccess());
        assertTrue(CtmSpriteSource.CODEC.codec().parse(JsonOps.INSTANCE, JsonParser.parseString("""
                {"format": "continuity_overlay", "sprite": "mypack:block/a", "overlay": "mypack:block/o", "base": "mypack:block/b"}""")).isError());
        assertTrue(CtmSpriteSource.CODEC.codec().parse(JsonOps.INSTANCE, JsonParser.parseString("""
                {"format": "continuity", "sprite": "mypack:block/a", "overlay": "mypack:block/o"}""")).isError());
    }
}
