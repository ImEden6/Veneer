package com.mervyn.veneer.atlas;

import com.google.gson.JsonElement;
import com.google.gson.JsonParser;
import com.mervyn.veneer.TestPack;
import com.mervyn.veneer.composite.PbrType;
import com.mervyn.veneer.composite.PixelMath;
import com.mervyn.veneer.pbr.VeneerPbrRegistry;
import com.mojang.serialization.JsonOps;
import net.minecraft.client.renderer.texture.atlas.SpriteSource;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.packs.metadata.MetadataSectionType;
import net.minecraft.server.packs.resources.Resource;
import net.minecraft.util.ExtraCodecs;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import javax.imageio.ImageIO;
import java.awt.image.BufferedImage;
import java.io.IOException;
import java.io.InputStream;
import java.util.ArrayList;
import java.util.List;
import java.util.function.Predicate;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class CtmPbrTest {
    private static final int BASE_NORMAL = 0xFF102030;
    private static final MetadataSectionType<JsonElement> FUSION = MetadataSectionType.fromCodec("fusion", ExtraCodecs.JSON);

    private final List<ResourceLocation> added = new ArrayList<>();
    private final SpriteSource.Output output = new SpriteSource.Output() {
        @Override
        public void add(ResourceLocation id, SpriteSource.SpriteSupplier loader) {
            added.add(id);
        }

        @Override
        public void removeAll(Predicate<ResourceLocation> predicate) {
        }
    };

    @BeforeEach
    void reset() {
        VeneerPbrRegistry.clear();
    }

    private static TestPack pack() {
        return new TestPack()
                .png(ResourceLocation.parse("mypack:textures/block/glass_base.png"), 4, 4, (x, y) -> 0xFF000000)
                .png(ResourceLocation.parse("mypack:textures/block/glass_border.png"), 4, 4, (x, y) -> 0xFFFFFFFF)
                .png(ResourceLocation.parse("mypack:textures/block/glass_base_n.png"), 4, 4, (x, y) -> BASE_NORMAL);
    }

    private static CtmSpriteSource parse(String format) {
        return CtmSpriteSource.CODEC.codec().parse(JsonOps.INSTANCE, JsonParser.parseString("""
                {"format": "%s", "sprite": "mypack:block/glass", "base": "mypack:block/glass_base", "border": "mypack:block/glass_border"}"""
                .formatted(format))).getOrThrow();
    }

    private static BufferedImage image(Resource resource) throws IOException {
        try (InputStream stream = resource.open()) {
            return ImageIO.read(stream);
        }
    }

    @Test
    void athenaTilesGetNormalsFromTheirLayers() throws IOException {
        TestPack pack = pack();
        parse("athena").run(pack, output);
        assertEquals(5, added.size());

        BufferedImage particle = image(pack.getResource(ResourceLocation.parse("mypack:textures/block/glass_particle_n.png")).orElseThrow());
        assertEquals(BASE_NORMAL, particle.getRGB(1, 1));
        assertEquals(PixelMath.swap(PbrType.NORMAL.neutralAbgr()), particle.getRGB(0, 1));
        assertTrue(pack.getResource(ResourceLocation.parse("mypack:textures/block/glass_particle_s.png")).isEmpty());
    }

    @Test
    void noMapsMeansNoRecipes() {
        TestPack pack = new TestPack()
                .png(ResourceLocation.parse("mypack:textures/block/glass_base.png"), 4, 4, (x, y) -> 0xFF000000)
                .png(ResourceLocation.parse("mypack:textures/block/glass_border.png"), 4, 4, (x, y) -> 0xFFFFFFFF);
        parse("athena").run(pack, output);
        assertTrue(pack.getResource(ResourceLocation.parse("mypack:textures/block/glass_empty_n.png")).isEmpty());
    }

    @Test
    void fusionSheetIsServedWithItsMetadataAndMaps() throws IOException {
        TestPack pack = pack();
        parse("fusion_compact").run(pack, output);
        assertEquals(List.of(ResourceLocation.parse("mypack:block/glass")), added);

        Resource sheet = pack.getResource(ResourceLocation.parse("mypack:textures/block/glass.png")).orElseThrow();
        assertEquals("compact", sheet.metadata().getSection(FUSION).orElseThrow().getAsJsonObject().get("layout").getAsString());
        assertEquals(20, image(sheet).getWidth());

        BufferedImage normals = image(pack.getResource(ResourceLocation.parse("mypack:textures/block/glass_n.png")).orElseThrow());
        assertEquals(20, normals.getWidth());
        assertEquals(4, normals.getHeight());
        assertEquals(BASE_NORMAL, normals.getRGB(5, 1));
        assertTrue(pack.getResource(ResourceLocation.parse("mypack:textures/block/glass_s.png")).isEmpty());
    }

    @Test
    void continuityTilesAreServedUnderTheFolder() throws IOException {
        TestPack pack = pack();
        CtmSpriteSource.CODEC.codec().parse(JsonOps.INSTANCE, JsonParser.parseString("""
                {"format": "continuity", "sprite": "mypack:optifine/ctm/glass", "base": "mypack:block/glass_base", "border": "mypack:block/glass_border"}"""))
                .getOrThrow().run(pack, output);
        assertTrue(added.isEmpty());

        BufferedImage lone = image(pack.getResource(ResourceLocation.parse("mypack:optifine/ctm/glass/0.png")).orElseThrow());
        assertEquals(0xFFFFFFFF, lone.getRGB(0, 1));
        BufferedImage full = image(pack.getResource(ResourceLocation.parse("mypack:optifine/ctm/glass/26.png")).orElseThrow());
        assertEquals(0xFF000000, full.getRGB(0, 1));
        assertTrue(pack.getResource(ResourceLocation.parse("mypack:optifine/ctm/glass/46.png")).isPresent());
        assertTrue(pack.getResource(ResourceLocation.parse("mypack:optifine/ctm/glass/47.png")).isEmpty());
        assertEquals(BASE_NORMAL, image(pack.getResource(ResourceLocation.parse("mypack:optifine/ctm/glass/26_n.png")).orElseThrow()).getRGB(1, 1));
        assertTrue(pack.getResource(ResourceLocation.parse("mypack:optifine/ctm/glass/26_s.png")).isEmpty());
    }

    @Test
    void continuityHorizontalServesFourTiles() throws IOException {
        TestPack pack = pack();
        CtmSpriteSource.CODEC.codec().parse(JsonOps.INSTANCE, JsonParser.parseString("""
                {"format": "continuity_horizontal", "sprite": "mypack:optifine/ctm/glass", "base": "mypack:block/glass_base", "border": "mypack:block/glass_border"}"""))
                .getOrThrow().run(pack, output);

        assertEquals(0xFFFFFFFF, image(pack.getResource(ResourceLocation.parse("mypack:optifine/ctm/glass/0.png")).orElseThrow()).getRGB(0, 1));
        BufferedImage middle = image(pack.getResource(ResourceLocation.parse("mypack:optifine/ctm/glass/1.png")).orElseThrow());
        assertEquals(0xFF000000, middle.getRGB(0, 1));
        assertEquals(0xFFFFFFFF, middle.getRGB(1, 0));
        assertTrue(pack.getResource(ResourceLocation.parse("mypack:optifine/ctm/glass/3.png")).isPresent());
        assertTrue(pack.getResource(ResourceLocation.parse("mypack:optifine/ctm/glass/4.png")).isEmpty());
    }

    @Test
    void extraFusionKeysEndUpInTheSheetMetadata() throws IOException {
        TestPack pack = pack();
        CtmSpriteSource.CODEC.codec().parse(JsonOps.INSTANCE, JsonParser.parseString("""
                {"format": "fusion_pieced", "sprite": "mypack:block/glass", "base": "mypack:block/glass_base", "border": "mypack:block/glass_border",
                 "fusion": {"render_type": "cutout", "emissive": true}}"""))
                .getOrThrow().run(pack, output);

        Resource sheet = pack.getResource(ResourceLocation.parse("mypack:textures/block/glass.png")).orElseThrow();
        JsonElement fusion = sheet.metadata().getSection(FUSION).orElseThrow();
        assertEquals("pieced", fusion.getAsJsonObject().get("layout").getAsString());
        assertEquals("cutout", fusion.getAsJsonObject().get("render_type").getAsString());
        assertTrue(fusion.getAsJsonObject().get("emissive").getAsBoolean());
        assertEquals(20, image(sheet).getWidth());
    }

    @Test
    void fusionKeysAreCheckedAgainstTheFormat() {
        String base = "\"sprite\": \"mypack:block/glass\", \"base\": \"mypack:block/a\", \"border\": \"mypack:block/b\"";
        assertTrue(CtmSpriteSource.CODEC.codec().parse(JsonOps.INSTANCE, JsonParser.parseString(
                "{\"format\": \"athena\", " + base + ", \"fusion\": {\"emissive\": true}}")).isError());
        assertTrue(CtmSpriteSource.CODEC.codec().parse(JsonOps.INSTANCE, JsonParser.parseString(
                "{\"format\": \"fusion_full\", " + base + ", \"fusion\": {\"layout\": \"compact\"}}")).isError());
    }

    @Test
    void continuityOverlayServesSeventeenTiles() throws IOException {
        TestPack pack = pack();
        CtmSpriteSource.CODEC.codec().parse(JsonOps.INSTANCE, JsonParser.parseString("""
                {"format": "continuity_overlay", "sprite": "mypack:optifine/ctm/grass", "overlay": "mypack:block/glass_border"}"""))
                .getOrThrow().run(pack, output);

        BufferedImage left = image(pack.getResource(ResourceLocation.parse("mypack:optifine/ctm/grass/9.png")).orElseThrow());
        assertEquals(0xFFFFFFFF, left.getRGB(0, 2));
        assertEquals(0, left.getRGB(3, 2));
        assertTrue(pack.getResource(ResourceLocation.parse("mypack:optifine/ctm/grass/16.png")).isPresent());
        assertTrue(pack.getResource(ResourceLocation.parse("mypack:optifine/ctm/grass/17.png")).isEmpty());
        assertTrue(pack.getResource(ResourceLocation.parse("mypack:optifine/ctm/grass/9_n.png")).isEmpty());
    }

    @Test
    void fusionOverlaySheetIsSixByThree() throws IOException {
        TestPack pack = pack().png(ResourceLocation.parse("mypack:textures/block/glass_border_n.png"), 4, 4, (x, y) -> BASE_NORMAL);
        CtmSpriteSource.CODEC.codec().parse(JsonOps.INSTANCE, JsonParser.parseString("""
                {"format": "fusion_overlay", "sprite": "mypack:block/grass_overlay", "overlay": "mypack:block/glass_border"}"""))
                .getOrThrow().run(pack, output);

        Resource sheet = pack.getResource(ResourceLocation.parse("mypack:textures/block/grass_overlay.png")).orElseThrow();
        assertEquals("overlay", sheet.metadata().getSection(FUSION).orElseThrow().getAsJsonObject().get("layout").getAsString());
        BufferedImage image = image(sheet);
        assertEquals(24, image.getWidth());
        assertEquals(12, image.getHeight());
        assertEquals(0, image.getRGB(5, 5));
        BufferedImage normals = image(pack.getResource(ResourceLocation.parse("mypack:textures/block/grass_overlay_n.png")).orElseThrow());
        assertEquals(BASE_NORMAL, normals.getRGB(16, 4));
        assertEquals(PixelMath.swap(PbrType.NORMAL.neutralAbgr()), normals.getRGB(17, 5));
    }

    @Test
    void sheetWithMismatchedMapsIsNotServed() {
        TestPack pack = pack().png(ResourceLocation.parse("mypack:textures/block/glass_border_n.png"), 8, 8, (x, y) -> BASE_NORMAL);
        parse("fusion_compact").run(pack, output);
        assertTrue(pack.getResource(ResourceLocation.parse("mypack:textures/block/glass_n.png")).isEmpty());
    }

    @Test
    void continuityTilesExistBeforeTheSourceRuns() {
        TestPack pack = pack();
        CtmSpriteSource.CODEC.codec().parse(JsonOps.INSTANCE, JsonParser.parseString("""
                {"format": "continuity_compact", "sprite": "mypack:optifine/ctm/glass", "base": "mypack:block/glass_base", "border": "mypack:block/glass_border"}"""))
                .getOrThrow().prepare(pack);
        assertTrue(pack.getResource(ResourceLocation.parse("mypack:optifine/ctm/glass/4.png")).isPresent());
        assertTrue(pack.getResource(ResourceLocation.parse("mypack:optifine/ctm/glass/4_n.png")).isPresent());
        assertTrue(added.isEmpty());
    }
}
