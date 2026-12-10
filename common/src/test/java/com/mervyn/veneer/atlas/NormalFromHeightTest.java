package com.mervyn.veneer.atlas;

import com.google.gson.JsonParser;
import com.mervyn.veneer.TestPack;
import com.mervyn.veneer.composite.PbrType;
import com.mervyn.veneer.composite.PixelMath;
import com.mervyn.veneer.pbr.VeneerPbrRegistry;
import com.mojang.serialization.JsonOps;
import net.minecraft.client.renderer.texture.atlas.SpriteSource;
import net.minecraft.resources.ResourceLocation;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import javax.imageio.ImageIO;
import java.awt.image.BufferedImage;
import java.io.IOException;
import java.io.InputStream;
import java.util.function.Predicate;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class NormalFromHeightTest {
    private static final ResourceLocation TEXTURE = ResourceLocation.parse("mypack:textures/block/a.png");
    private static final ResourceLocation NORMAL = ResourceLocation.parse("mypack:textures/block/a_n.png");
    private static final ResourceLocation OUT_NORMAL = ResourceLocation.parse("mypack:textures/block/out_n.png");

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

    private static TestPack step() {
        return new TestPack().png(TEXTURE, 4, 4, (x, y) -> x < 2 ? 0xFF000000 : 0xFFFFFFFF);
    }

    private void run(TestPack pack, String json) {
        CompositeSpriteSource.CODEC.codec().parse(JsonOps.INSTANCE, JsonParser.parseString(json)).getOrThrow().run(pack, output);
    }

    private BufferedImage normals(TestPack pack, String layerFields) throws IOException {
        VeneerPbrRegistry.clear();
        run(pack, "{\"sprite\": \"mypack:block/out\", \"layers\": [{\"texture\": \"mypack:block/a\"" + layerFields + "}]}");
        try (InputStream stream = pack.getResource(OUT_NORMAL).orElseThrow().open()) {
            return ImageIO.read(stream);
        }
    }

    private static int red(BufferedImage image, int x, int y) {
        return image.getRGB(x, y) >> 16 & 0xFF;
    }

    private static int green(BufferedImage image, int x, int y) {
        return image.getRGB(x, y) >> 8 & 0xFF;
    }

    @Test
    void flatTextureGivesTheNeutralNormal() throws IOException {
        TestPack pack = new TestPack().png(TEXTURE, 4, 4, (x, y) -> 0xFFFFFFFF);
        BufferedImage image = normals(pack, ", \"normal_from_height\": {}");
        for (int y = 0; y < 4; y++) {
            for (int x = 0; x < 4; x++) {
                assertEquals(PixelMath.swap(PbrType.NORMAL.neutralAbgr()), image.getRGB(x, y));
            }
        }
    }

    @Test
    void heightGoesInAlphaAndAoStaysFull() throws IOException {
        TestPack pack = new TestPack().png(TEXTURE, 4, 4, (x, y) -> 0xFF808080);
        BufferedImage image = normals(pack, ", \"normal_from_height\": {}");
        assertEquals(128, image.getRGB(1, 1) >>> 24);
        assertEquals(255, image.getRGB(1, 1) & 0xFF);
    }

    @Test
    void risingHeightTiltsXTowardsNegative() throws IOException {
        BufferedImage image = normals(step(), ", \"normal_from_height\": {}");
        assertTrue(red(image, 1, 1) < 128);
        assertTrue(red(image, 2, 1) < 128);
        assertEquals(128, green(image, 1, 1));
    }

    @Test
    void strengthScalesTheTilt() throws IOException {
        int weak = red(normals(step(), ", \"normal_from_height\": {\"strength\": 0.5}"), 1, 1);
        int normal = red(normals(step(), ", \"normal_from_height\": {}"), 1, 1);
        int strong = red(normals(step(), ", \"normal_from_height\": {\"strength\": 3.0}"), 1, 1);
        assertTrue(weak > normal);
        assertTrue(normal > strong);
        assertTrue(weak < 128);
    }

    @Test
    void edgesWrapAround() throws IOException {
        BufferedImage image = normals(step(), ", \"normal_from_height\": {}");
        assertTrue(red(image, 0, 1) > 128);
        assertTrue(red(image, 3, 1) > 128);
    }

    @Test
    void realNormalMapWins() throws IOException {
        TestPack pack = step().png(NORMAL, 4, 4, (x, y) -> 0xFF102030);
        BufferedImage image = normals(pack, ", \"normal_from_height\": {}");
        assertEquals(0xFF102030, image.getRGB(1, 1));
        assertEquals(0xFF102030, image.getRGB(0, 1));
    }

    @Test
    void rotateTurnsTheGeneratedNormal() throws IOException {
        BufferedImage image = normals(step(), ", \"rotate\": 90, \"normal_from_height\": {}");
        assertEquals(127, red(image, 1, 1));
        assertNotEquals(128, green(image, 1, 1));
    }

    @Test
    void generatedNormalAloneStillMakesTheMap() {
        TestPack pack = step();
        run(pack, "{\"sprite\": \"mypack:block/out\", \"layers\": [{\"texture\": \"mypack:block/a\", \"normal_from_height\": {}}]}");
        assertTrue(pack.getResource(OUT_NORMAL).isPresent());
        assertTrue(pack.getResource(ResourceLocation.parse("mypack:textures/block/out_s.png")).isEmpty());
    }

    @Test
    void noFieldMeansNoNormalMap() {
        TestPack pack = step();
        run(pack, "{\"sprite\": \"mypack:block/out\", \"layers\": [{\"texture\": \"mypack:block/a\"}]}");
        assertTrue(pack.getResource(OUT_NORMAL).isEmpty());
    }

    @Test
    void generatedLayersCanUseIt() throws IOException {
        TestPack pack = new TestPack();
        run(pack, """
                {"sprite": "mypack:block/out", "size": [4, 4], "layers": [{"generate": {"type": "gradient", "direction": "horizontal"},
                "normal_from_height": {}}]}""");
        try (InputStream stream = pack.getResource(OUT_NORMAL).orElseThrow().open()) {
            assertTrue(red(ImageIO.read(stream), 1, 1) < 128);
        }
    }
}
