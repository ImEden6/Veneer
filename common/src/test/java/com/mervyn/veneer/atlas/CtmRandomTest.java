package com.mervyn.veneer.atlas;

import com.google.gson.JsonParser;
import com.mervyn.veneer.TestPack;
import com.mervyn.veneer.composite.PbrMath;
import com.mervyn.veneer.composite.PixelMath;
import com.mervyn.veneer.composite.Transform;
import com.mervyn.veneer.pbr.VeneerPbrRegistry;
import com.mojang.serialization.JsonOps;
import net.minecraft.client.renderer.texture.atlas.SpriteSource;
import net.minecraft.resources.ResourceLocation;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.util.Arrays;
import java.util.List;
import java.util.function.Predicate;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class CtmRandomTest {
    private static final int NORMAL = 0xFFC04080;

    private final SpriteSource.Output output = new SpriteSource.Output() {
        @Override
        public void add(ResourceLocation id, SpriteSource.SpriteSupplier loader) {
        }

        @Override
        public void removeAll(Predicate<ResourceLocation> predicate) {
        }
    };

    @BeforeEach
    void reset() {
        VeneerPbrRegistry.clear();
    }

    private static int baseAt(int x, int y) {
        return 0xFF000000 | (x * 50 + 30) << 16 | (y * 50 + 30) << 8 | (x * 20 + y * 30 + 40);
    }

    private static TestPack pack() {
        return new TestPack()
                .png(ResourceLocation.parse("mypack:textures/block/stone.png"), 4, 4, CtmRandomTest::baseAt)
                .png(ResourceLocation.parse("mypack:textures/block/stone_n.png"), 4, 4, (x, y) -> NORMAL);
    }

    private static CtmSpriteSource parse(String extra) {
        return CtmSpriteSource.CODEC.codec().parse(JsonOps.INSTANCE, JsonParser.parseString("""
                {"format": "continuity_random", "sprite": "mypack:optifine/random/stone", "base": "mypack:block/stone"%s}"""
                .formatted(extra))).getOrThrow();
    }

    private static boolean rejects(String json) {
        return CtmSpriteSource.CODEC.codec().parse(JsonOps.INSTANCE, JsonParser.parseString(json)).isError();
    }

    private TestPack served(String extra) {
        TestPack pack = pack();
        parse(extra).run(pack, output);
        return pack;
    }

    private static int[] tile(TestPack pack, int index, String suffix) throws IOException {
        ResourceLocation id = ResourceLocation.parse("mypack:optifine/random/stone/" + index + suffix + ".png");
        int[] pixels = new int[16];
        for (int i = 0; i < 16; i++) {
            pixels[i] = TestPack.pixel(pack.getResource(id).orElseThrow(), i % 4, i / 4);
        }
        return pixels;
    }

    private static int[][] tiles(TestPack pack, int count) throws IOException {
        int[][] all = new int[count][];
        for (int i = 0; i < count; i++) {
            all[i] = tile(pack, i, "");
        }
        return all;
    }

    private static int[] base() {
        int[] pixels = new int[16];
        for (int i = 0; i < 16; i++) {
            pixels[i] = baseAt(i % 4, i / 4);
        }
        return pixels;
    }

    @Test
    void servesCountTilesAtNumberedPaths() {
        TestPack pack = served(", \"count\": 6");
        assertTrue(pack.getResource(ResourceLocation.parse("mypack:optifine/random/stone/0.png")).isPresent());
        assertTrue(pack.getResource(ResourceLocation.parse("mypack:optifine/random/stone/5.png")).isPresent());
        assertTrue(pack.getResource(ResourceLocation.parse("mypack:optifine/random/stone/6.png")).isEmpty());
    }

    @Test
    void countDefaultsToFour() {
        TestPack pack = served("");
        assertTrue(pack.getResource(ResourceLocation.parse("mypack:optifine/random/stone/3.png")).isPresent());
        assertTrue(pack.getResource(ResourceLocation.parse("mypack:optifine/random/stone/4.png")).isEmpty());
    }

    @Test
    void tileZeroIsTheBase() throws IOException {
        assertArrayEquals(base(), tile(served(", \"seed\": 7, \"jitter\": {\"hue\": 90, \"value\": 0.5}"), 0, ""));
    }

    @Test
    void otherTilesAreVariations() throws IOException {
        int[][] tiles = tiles(served(", \"count\": 16"), 16);
        assertTrue(Arrays.stream(tiles).skip(1).anyMatch(tile -> !Arrays.equals(tile, base())));
    }

    @Test
    void sameSeedGivesTheSameTiles() throws IOException {
        String extra = ", \"count\": 8, \"seed\": 42, \"jitter\": {\"hue\": 30, \"value\": 0.2}";
        int[][] first = tiles(served(extra), 8);
        VeneerPbrRegistry.clear();
        int[][] second = tiles(served(extra), 8);
        for (int i = 0; i < 8; i++) {
            assertArrayEquals(first[i], second[i]);
        }
    }

    @Test
    void anotherSeedGivesOtherTiles() throws IOException {
        int[][] first = tiles(served(", \"count\": 8, \"seed\": 1"), 8);
        VeneerPbrRegistry.clear();
        int[][] second = tiles(served(", \"count\": 8, \"seed\": 2"), 8);
        assertFalse(Arrays.deepEquals(first, second));
    }

    @Test
    void noRotateNoFlipNoJitterKeepsTheBase() throws IOException {
        for (int[] tile : tiles(served(", \"count\": 8, \"seed\": 3, \"rotate\": false, \"flip\": false"), 8)) {
            assertArrayEquals(base(), tile);
        }
    }

    @Test
    void jitterOnlyChangesColors() throws IOException {
        int[][] tiles = tiles(served(", \"count\": 8, \"rotate\": false, \"flip\": false, \"jitter\": {\"hue\": 60}"), 8);
        assertArrayEquals(base(), tiles[0]);
        assertTrue(Arrays.stream(tiles).skip(1).anyMatch(tile -> !Arrays.equals(tile, base())));
    }

    @Test
    void normalsFollowTheRotationButNotTheJitter() throws IOException {
        String plain = ", \"count\": 16, \"seed\": 9, \"flip\": false";
        TestPack turned = served(plain);
        int[][] albedos = tiles(turned, 16);
        int[][] turnedNormals = new int[16][];
        for (int i = 0; i < 16; i++) {
            turnedNormals[i] = tile(turned, i, "_n");
        }
        VeneerPbrRegistry.clear();
        TestPack jittered = served(plain + ", \"jitter\": {\"hue\": 90, \"value\": 0.4}");
        boolean anyTurned = false;
        for (int i = 0; i < 16; i++) {
            int[] albedo = albedos[i];
            int rotation = -1;
            for (int degrees : new int[]{0, 90, 180, 270}) {
                Transform transform = new Transform(degrees, false, false);
                int[] expected = new int[16];
                for (int p = 0; p < 16; p++) {
                    expected[p] = baseAt(transform.sourceX(p % 4, p / 4, 4, 4), transform.sourceY(p % 4, p / 4, 4, 4));
                }
                if (Arrays.equals(albedo, expected)) {
                    rotation = degrees;
                }
            }
            assertNotEquals(-1, rotation);
            int expected = PixelMath.swap(PbrMath.transformNormal(PixelMath.swap(NORMAL), rotation, false, false));
            for (int normal : turnedNormals[i]) {
                assertEquals(expected, normal);
            }
            for (int normal : tile(jittered, i, "_n")) {
                assertEquals(expected, normal);
            }
            anyTurned |= rotation != 0;
        }
        assertTrue(anyTurned);
    }

    @Test
    void borderIsNotNeeded() {
        parse("");
    }

    @Test
    void randomFieldsAreOnlyForContinuityRandom() {
        String base = "\"sprite\": \"mypack:optifine/ctm/glass\", \"base\": \"mypack:block/a\", \"border\": \"mypack:block/b\"";
        for (String field : List.of("\"count\": 4", "\"seed\": 1", "\"rotate\": false", "\"flip\": false", "\"jitter\": {\"hue\": 5}")) {
            assertTrue(rejects("{\"format\": \"continuity\", " + base + ", " + field + "}"), field);
            assertTrue(rejects("{\"format\": \"athena\", " + base + ", " + field + "}"), field);
        }
    }

    @Test
    void badRandomShapesAreErrors() {
        String head = "{\"format\": \"continuity_random\", \"sprite\": \"mypack:optifine/random/stone\"";
        assertTrue(rejects(head + ", \"count\": 4}"));
        assertTrue(rejects(head + ", \"base\": \"mypack:block/a\", \"border\": \"mypack:block/b\"}"));
        assertTrue(rejects(head + ", \"base\": \"mypack:block/a\", \"count\": 0}"));
        assertTrue(rejects(head + ", \"base\": \"mypack:block/a\", \"count\": 65}"));
        assertTrue(rejects(head + ", \"base\": \"mypack:block/a\", \"jitter\": {\"value\": 2}}"));
        assertFalse(rejects(head + ", \"base\": \"mypack:block/a\", \"count\": 64}"));
        assertFalse(rejects(head + ", \"base\": \"mypack:block/a\", \"count\": 1}"));
    }
}
