package com.mervyn.veneer.atlas;

import com.google.gson.JsonParser;
import com.mervyn.veneer.TestPack;
import com.mervyn.veneer.composite.PbrType;
import com.mervyn.veneer.composite.PixelMath;
import com.mojang.serialization.JsonOps;
import net.minecraft.resources.ResourceLocation;
import org.junit.jupiter.api.Test;

import java.util.function.IntBinaryOperator;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

class GeometryTest {
    private static final int RED = 0xFFFF0000;
    private static final int GREEN = 0xFF00FF00;
    private static final int BLUE = 0xFF0000FF;
    private static final int GRAY = 0xFF808080;
    private static final ResourceLocation BASE = ResourceLocation.parse("minecraft:textures/block/base.png");
    private static final ResourceLocation PART = ResourceLocation.parse("minecraft:textures/block/part.png");

    private static CompositeSpriteSource parse(String layers) {
        return CompositeSpriteSource.CODEC.codec().parse(JsonOps.INSTANCE, JsonParser.parseString(
                "{\"sprite\": \"veneer:block/out\", \"layers\": [" + layers + "]}")).getOrThrow();
    }

    private static int[][] albedo(TestPack pack, String layers) {
        CompositeSpriteSource.Albedo albedo = parse(layers).compositeAlbedo(pack);
        try {
            int[][] pixels = new int[albedo.image().getHeight()][albedo.image().getWidth()];
            for (int y = 0; y < pixels.length; y++) {
                for (int x = 0; x < pixels[y].length; x++) {
                    pixels[y][x] = PixelMath.argb(albedo.image(), x, y);
                }
            }
            return pixels;
        } finally {
            albedo.image().close();
        }
    }

    private static IntBinaryOperator quadrants(int size) {
        int half = size / 2;
        return (x, y) -> y < half ? (x < half ? RED : GREEN) : (x < half ? BLUE : GRAY);
    }

    @Test
    void regionCropsBeforeScaling() {
        TestPack pack = new TestPack().png(BASE, 4, 4, quadrants(4));
        int[][] out = albedo(pack, "{\"texture\": \"minecraft:block/base\", \"region\": [2, 0, 2, 2]}");
        assertEquals(2, out.length);
        assertEquals(2, out[0].length);
        assertEquals(GREEN, out[1][1]);
    }

    @Test
    void regionScalesUpToTheOtherLayers() {
        TestPack pack = new TestPack().png(BASE, 4, 4, quadrants(4)).png(PART, 8, 8, (x, y) -> GRAY);
        int[][] out = albedo(pack, "{\"texture\": \"minecraft:block/part\"}, {\"texture\": \"minecraft:block/base\", \"region\": [0, 2, 2, 2]}");
        assertEquals(8, out.length);
        assertEquals(BLUE, out[0][0]);
        assertEquals(BLUE, out[7][7]);
    }

    @Test
    void offsetPlacesUnscaledAndClips() {
        TestPack pack = new TestPack().png(BASE, 4, 4, (x, y) -> GRAY).png(PART, 2, 2, (x, y) -> RED);
        int[][] out = albedo(pack, "{\"texture\": \"minecraft:block/base\"}, {\"texture\": \"minecraft:block/part\", \"offset\": [3, 3]}");
        assertEquals(4, out.length);
        assertEquals(RED, out[3][3]);
        assertEquals(GRAY, out[2][2]);
        assertEquals(GRAY, out[3][2]);
    }

    @Test
    void tileRepeatsFromTheOffset() {
        TestPack pack = new TestPack().png(BASE, 4, 4, (x, y) -> GRAY).png(PART, 2, 2, (x, y) -> x == 0 && y == 0 ? RED : BLUE);
        int[][] out = albedo(pack, "{\"texture\": \"minecraft:block/base\"}, {\"texture\": \"minecraft:block/part\", \"tile\": true, \"offset\": [1, 0]}");
        assertEquals(RED, out[0][1]);
        assertEquals(RED, out[2][3]);
        assertEquals(BLUE, out[0][0]);
        assertEquals(BLUE, out[1][2]);
    }

    @Test
    void cropHappensBeforeTransform() {
        TestPack pack = new TestPack().png(BASE, 4, 4, (x, y) -> x == 0 && y == 0 ? RED : BLUE);
        int[][] out = albedo(pack, "{\"texture\": \"minecraft:block/base\", \"region\": [0, 0, 2, 2], \"rotate\": 90}");
        assertEquals(RED, out[0][1]);
        assertEquals(BLUE, out[0][0]);
    }

    @Test
    void regionAppliesToEveryAnimationFrame() {
        TestPack pack = new TestPack().png(BASE, 2, 4, (x, y) -> x == 0 && y == 0 ? RED : x == 0 && y == 2 ? GREEN : BLUE);
        pack.mcmeta(BASE, "{\"animation\": {}}");
        int[][] out = albedo(pack, "{\"texture\": \"minecraft:block/base\", \"region\": [0, 0, 1, 1]}");
        assertEquals(2, out.length);
        assertEquals(1, out[0].length);
        assertEquals(RED, out[0][0]);
        assertEquals(GREEN, out[1][0]);
    }

    @Test
    void regionOutsideTheFrameFails() {
        TestPack pack = new TestPack().png(BASE, 4, 4, quadrants(4));
        assertNull(parse("{\"texture\": \"minecraft:block/base\", \"region\": [2, 2, 4, 4]}").compositeAlbedo(pack));
    }

    @Test
    void badRegionIsAParseError() {
        assertTrue(CompositeSpriteSource.CODEC.codec().parse(JsonOps.INSTANCE, JsonParser.parseString(
                "{\"sprite\": \"veneer:block/out\", \"layers\": [{\"texture\": \"minecraft:block/base\", \"region\": [0, 0, 2]}]}")).isError());
    }

    @Test
    void pbrRegionFollowsTheAlbedoAtHigherResolution() {
        int mark = 0xFF112233;
        TestPack pack = new TestPack()
                .png(BASE, 4, 4, quadrants(4))
                .png(ResourceLocation.parse("minecraft:textures/block/base_s.png"), 8, 8, (x, y) -> x == 4 && y == 4 ? mark : GRAY);
        CompositeSpriteSource.PbrImage pbr = parse("{\"texture\": \"minecraft:block/base\", \"region\": [2, 2, 2, 2]}")
                .compositePbr(pack, PbrType.SPECULAR);
        try {
            assertEquals(2, pbr.image().getWidth());
            assertEquals(mark, PixelMath.argb(pbr.image(), 0, 0));
        } finally {
            pbr.image().close();
        }
    }

    @Test
    void sizeHasToBeAPowerOfTwo() {
        assertTrue(CompositeSpriteSource.CODEC.codec().parse(JsonOps.INSTANCE, JsonParser.parseString("""
                {"sprite": "mypack:block/out", "size": [24, 24], "layers": [{"generate": {"type": "solid", "color": "#FF0000"}}]}""")).isError());
    }

    @Test
    void scrollPastMaxFramesFails() {
        TestPack pack = new TestPack().png(BASE, 128, 128, (x, y) -> GRAY);
        assertNull(parse("{\"texture\": \"minecraft:block/base\", \"animate\": {\"type\": \"scroll\", \"dx\": 1}}").compositeAlbedo(pack));
    }
}
