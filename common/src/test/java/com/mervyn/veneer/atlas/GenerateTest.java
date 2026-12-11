package com.mervyn.veneer.atlas;

import com.google.gson.JsonParser;
import com.mervyn.veneer.TestPack;
import com.mervyn.veneer.composite.PbrType;
import com.mervyn.veneer.composite.PixelMath;
import com.mojang.serialization.JsonOps;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.FastColor;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

class GenerateTest {
    private static final int RED = 0xFFFF0000;
    private static final int BLUE = 0xFF0000FF;
    private static final ResourceLocation BASE = ResourceLocation.parse("minecraft:textures/block/base.png");

    private static CompositeSpriteSource parse(String fields, String layers) {
        return CompositeSpriteSource.CODEC.codec().parse(JsonOps.INSTANCE, JsonParser.parseString(
                "{\"sprite\": \"veneer:block/out\"" + fields + ", \"layers\": [" + layers + "]}")).getOrThrow();
    }

    private static int[][] albedo(TestPack pack, String fields, String layers) {
        CompositeSpriteSource.Albedo albedo = parse(fields, layers).compositeAlbedo(pack);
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

    private static TestPack dot() {
        return new TestPack().png(BASE, 4, 4, (x, y) -> x == 1 && y == 1 ? RED : 0);
    }

    @Test
    void solidUsesTheExplicitSize() {
        int[][] out = albedo(new TestPack(), ", \"size\": [4, 2]", "{\"generate\": {\"type\": \"solid\", \"color\": \"#FF0000\"}}");
        assertEquals(2, out.length);
        assertEquals(4, out[0].length);
        assertEquals(RED, out[1][3]);
    }

    @Test
    void everyLayerGeneratedWithoutSizeFails() {
        assertNull(parse("", "{\"generate\": {\"type\": \"solid\"}}").compositeAlbedo(new TestPack()));
    }

    @Test
    void generatedLayersTakeTheSizeOfTheOthers() {
        TestPack pack = new TestPack().png(BASE, 8, 8, (x, y) -> 0xFFFFFFFF);
        int[][] out = albedo(pack, "", "{\"texture\": \"minecraft:block/base\"}, {\"generate\": {\"type\": \"solid\", \"color\": \"#0000FF\"}, \"blend\": \"multiply\"}");
        assertEquals(8, out.length);
        assertEquals(BLUE, out[7][7]);
    }

    @Test
    void gradientRunsAlongItsDirection() {
        int[][] out = albedo(new TestPack(), ", \"size\": [4, 4]", "{\"generate\": {\"type\": \"gradient\", \"direction\": \"horizontal\"}}");
        assertTrue(FastColor.ARGB32.red(out[0][0]) < FastColor.ARGB32.red(out[0][3]));
        assertEquals(out[0][2], out[3][2]);
    }

    @Test
    void noiseDependsOnlyOnTheSeed() {
        String layer = "{\"generate\": {\"type\": \"noise\", \"seed\": %d, \"scale\": 2}}";
        int[][] a = albedo(new TestPack(), ", \"size\": [8, 8]", layer.formatted(1));
        int[][] b = albedo(new TestPack(), ", \"size\": [8, 8]", layer.formatted(1));
        int[][] c = albedo(new TestPack(), ", \"size\": [8, 8]", layer.formatted(2));
        assertEquals(a[5][3], b[5][3]);
        boolean differs = false;
        for (int y = 0; y < 8; y++) {
            for (int x = 0; x < 8; x++) {
                assertEquals(a[y][x], b[y][x]);
                differs |= a[y][x] != c[y][x];
            }
        }
        assertTrue(differs);
    }

    @Test
    void outlineGoesAroundWhatIsBelow() {
        int[][] out = albedo(dot(), "", "{\"texture\": \"minecraft:block/base\"}, {\"generate\": {\"type\": \"outline\", \"color\": \"#0000FF\"}}");
        assertEquals(RED, out[1][1]);
        assertEquals(BLUE, out[0][1]);
        assertEquals(BLUE, out[1][0]);
        assertEquals(BLUE, out[2][1]);
        assertEquals(BLUE, out[1][2]);
        assertEquals(0, FastColor.ARGB32.alpha(out[0][0]));
        assertEquals(0, FastColor.ARGB32.alpha(out[3][3]));
    }

    @Test
    void shadowSitsUnderAndShifted() {
        int[][] out = albedo(dot(), "", "{\"texture\": \"minecraft:block/base\"}, {\"generate\": {\"type\": \"shadow\"}, \"opacity\": 0.5}");
        assertEquals(RED, out[1][1]);
        assertEquals(128, FastColor.ARGB32.alpha(out[2][2]));
        assertEquals(0, FastColor.ARGB32.alpha(out[2][1]));
    }

    @Test
    void laterLayersSeeTheOutline() {
        int[][] out = albedo(dot(), "", "{\"texture\": \"minecraft:block/base\"}, {\"generate\": {\"type\": \"outline\", \"color\": \"#0000FF\"}}, "
                + "{\"generate\": {\"type\": \"shadow\"}}");
        assertEquals(0xFF000000, out[2][3]);
        assertEquals(BLUE, out[1][2]);
    }

    @Test
    void textureAndGenerateAreExclusive() {
        String both = "{\"sprite\": \"veneer:block/out\", \"layers\": [{\"texture\": \"minecraft:block/base\", \"generate\": {\"type\": \"solid\"}}]}";
        String neither = "{\"sprite\": \"veneer:block/out\", \"layers\": [{\"blend\": \"multiply\"}]}";
        assertTrue(CompositeSpriteSource.CODEC.codec().parse(JsonOps.INSTANCE, JsonParser.parseString(both)).isError());
        assertTrue(CompositeSpriteSource.CODEC.codec().parse(JsonOps.INSTANCE, JsonParser.parseString(neither)).isError());
    }

    @Test
    void bevelDefaultsToWhiteTopLeftAndBlackBottomRight() {
        int[][] out = albedo(new TestPack(), ", \"size\": [4, 4]", "{\"generate\": {\"type\": \"bevel\"}}");
        int white = 0xFFFFFFFF;
        int black = 0xFF000000;
        assertEquals(white, out[0][0]);
        assertEquals(white, out[0][2]);
        assertEquals(white, out[2][0]);
        assertEquals(black, out[3][1]);
        assertEquals(black, out[1][3]);
        assertEquals(black, out[3][3]);
        assertEquals(0, FastColor.ARGB32.alpha(out[1][1]));
        assertEquals(0, FastColor.ARGB32.alpha(out[1][2]));
        assertEquals(0, FastColor.ARGB32.alpha(out[2][2]));
    }

    @Test
    void bevelSplitsTheTopRightAndBottomLeftCorners() {
        int[][] out = albedo(new TestPack(), ", \"size\": [8, 8]", "{\"generate\": {\"type\": \"bevel\", \"width\": 2}}");
        assertEquals(0xFFFFFFFF, out[0][7]);
        assertEquals(0xFFFFFFFF, out[0][6]);
        assertEquals(0xFFFFFFFF, out[1][6]);
        assertEquals(0xFF000000, out[1][7]);
        assertEquals(0xFFFFFFFF, out[7][0]);
        assertEquals(0xFFFFFFFF, out[6][0]);
        assertEquals(0xFFFFFFFF, out[6][1]);
        assertEquals(0xFF000000, out[7][1]);
        assertEquals(0, FastColor.ARGB32.alpha(out[2][2]));
        assertEquals(0, FastColor.ARGB32.alpha(out[5][5]));
    }

    @Test
    void bevelUsesColorAndShade() {
        int[][] out = albedo(new TestPack(), ", \"size\": [4, 4]",
                "{\"generate\": {\"type\": \"bevel\", \"color\": \"#FF0000\", \"shade\": \"#0000FF\"}}");
        assertEquals(RED, out[0][0]);
        assertEquals(RED, out[2][0]);
        assertEquals(BLUE, out[3][2]);
        assertEquals(BLUE, out[2][3]);
    }

    @Test
    void bevelLayerOpacityControlsStrength() {
        int[][] out = albedo(new TestPack(), ", \"size\": [4, 4]", "{\"generate\": {\"type\": \"bevel\"}, \"opacity\": 0.5}");
        assertEquals(128, FastColor.ARGB32.alpha(out[0][0]));
        assertEquals(128, FastColor.ARGB32.alpha(out[3][3]));
        assertEquals(0, FastColor.ARGB32.alpha(out[1][1]));
    }

    @Test
    void bevelBlendsOverTheLayersBelow() {
        int[][] out = albedo(new TestPack().png(BASE, 4, 4, (x, y) -> 0xFF808080), "",
                "{\"texture\": \"minecraft:block/base\"}, {\"generate\": {\"type\": \"bevel\"}, \"blend\": \"multiply\"}");
        assertEquals(0xFF808080, out[0][0]);
        assertEquals(0xFF000000, out[3][3]);
        assertEquals(0xFF808080, out[1][1]);
    }

    @Test
    void badBevelFieldsFailToParse() {
        for (String fields : new String[]{"\"shade\": \"red\"", "\"width\": -1"}) {
            String json = "{\"sprite\": \"veneer:block/out\", \"size\": [4, 4], \"layers\": [{\"generate\": {\"type\": \"bevel\", " + fields + "}}]}";
            assertTrue(CompositeSpriteSource.CODEC.codec().parse(JsonOps.INSTANCE, JsonParser.parseString(json)).isError(), fields);
        }
    }

    @Test
    void generatedLayersCoverPbrWithNeutral() {
        TestPack pack = new TestPack()
                .png(BASE, 4, 4, (x, y) -> RED)
                .png(ResourceLocation.parse("minecraft:textures/block/base_s.png"), 4, 4, (x, y) -> 0xFF112233);
        CompositeSpriteSource.PbrImage pbr = parse("", "{\"texture\": \"minecraft:block/base\"}, {\"generate\": {\"type\": \"solid\"}}")
                .compositePbr(pack, PbrType.SPECULAR);
        try {
            assertEquals(PixelMath.swap(PbrType.SPECULAR.neutralAbgr()), PixelMath.argb(pbr.image(), 2, 2));
        } finally {
            pbr.image().close();
        }
    }
}
