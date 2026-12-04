package com.mervyn.veneer.atlas;

import com.google.gson.JsonParser;
import com.mojang.serialization.JsonOps;
import com.mervyn.veneer.composite.CtmTiles;
import org.junit.jupiter.api.Test;

import java.util.HashSet;
import java.util.Set;

import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class CtmSpriteSourceTest {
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

    private static int reduce(int bits) {
        int out = bits & (CtmTiles.TOP | CtmTiles.RIGHT | CtmTiles.BOTTOM | CtmTiles.LEFT);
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
}
