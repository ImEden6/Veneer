package com.mervyn.veneer.texture;

import com.google.gson.JsonParser;
import com.mervyn.veneer.TestPack;
import com.mervyn.veneer.atlas.CompositeSpriteSource;
import com.mojang.serialization.JsonOps;
import net.minecraft.client.renderer.texture.atlas.SpriteSource;
import net.minecraft.client.resources.metadata.animation.AnimationMetadataSection;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.packs.resources.Resource;
import org.junit.jupiter.api.Test;

import java.io.IOException;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;

class StandaloneTexturesTest {
    private static final ResourceLocation ZOMBIE = ResourceLocation.parse("minecraft:textures/entity/zombie/zombie.png");
    private static final ResourceLocation ZOMBIE_DEFINITION = ResourceLocation.parse("minecraft:veneer/textures/entity/zombie/zombie.json");

    @Test
    void definitionPathMapsToTexturePath() {
        assertEquals(ZOMBIE, SpriteSource.TEXTURE_ID_CONVERTER.idToFile(TextureDefinition.FILES.fileToId(ZOMBIE_DEFINITION)));
    }

    @Test
    void overridesExistingTextureAndReadsTheOriginalUnderneath() throws IOException {
        TestPack pack = new TestPack()
                .png(ZOMBIE, 0xFF808080)
                .json(ZOMBIE_DEFINITION, """
                        {"layers": [{"texture": "minecraft:entity/zombie/zombie"}, {"texture": "minecraft:entity/zombie/zombie", "tint": "#FF0000", "blend": "multiply"}]}""");
        assertEquals(0xFF400000, TestPack.pixel(pack.getResource(ZOMBIE).orElseThrow(), 0, 0));
    }

    @Test
    void missingOptionalLayerIsSkipped() throws IOException {
        ResourceLocation target = ResourceLocation.parse("mypack:textures/entity/thing.png");
        TestPack pack = new TestPack()
                .png(ResourceLocation.parse("minecraft:textures/block/stone.png"), 0xFF123456)
                .json(ResourceLocation.parse("mypack:veneer/textures/entity/thing.json"), """
                        {"layers": [{"texture": "minecraft:block/stone"}, {"texture": "othermod:block/nope", "optional": true}]}""");
        assertEquals(0xFF123456, TestPack.pixel(pack.getResource(target).orElseThrow(), 0, 0));
    }

    @Test
    void skipIfExistsKeepsThePackTexture() {
        TestPack pack = new TestPack()
                .png(ZOMBIE, 0xFF808080)
                .json(ZOMBIE_DEFINITION, """
                        {"skip_if_exists": true, "layers": [{"texture": "minecraft:entity/zombie/zombie", "tint": "#FF0000"}]}""");
        Resource original = pack.raw(ZOMBIE).orElseThrow();
        assertSame(original, pack.getResource(ZOMBIE).orElseThrow());
    }

    @Test
    void paletteTexturesLoadFromThePack() throws IOException {
        ResourceLocation target = ResourceLocation.parse("mypack:textures/entity/thing.png");
        TestPack pack = new TestPack()
                .png(ResourceLocation.parse("minecraft:textures/block/stone.png"), 0xFF111111)
                .png(ResourceLocation.parse("mypack:textures/palette/key.png"), 0xFF111111)
                .png(ResourceLocation.parse("mypack:textures/palette/red.png"), 0xFFAA0000)
                .json(ResourceLocation.parse("mypack:veneer/textures/entity/thing.json"), """
                        {"layers": [{"texture": "minecraft:block/stone", "palette": {"key": "mypack:palette/key", "target": "mypack:palette/red"}}]}""");
        assertEquals(0xFFAA0000, TestPack.pixel(pack.getResource(target).orElseThrow(), 0, 0));
    }

    @Test
    void missingPaletteTextureFailsTheComposite() {
        ResourceLocation target = ResourceLocation.parse("mypack:textures/entity/thing.png");
        TestPack pack = new TestPack()
                .png(ResourceLocation.parse("minecraft:textures/block/stone.png"), 0xFF111111)
                .json(ResourceLocation.parse("mypack:veneer/textures/entity/thing.json"), """
                        {"layers": [{"texture": "minecraft:block/stone", "palette": {"key": "mypack:palette/key", "target": "mypack:palette/red"}}]}""");
        assertTrue(pack.getResource(target).isEmpty());
    }

    @Test
    void animatedLayerBecomesAStripWithMetadata() {
        TestPack pack = new TestPack().png(ResourceLocation.parse("minecraft:textures/block/stone.png"), 0xFF808080);
        TextureDefinition definition = TextureDefinition.CODEC.parse(JsonOps.INSTANCE, JsonParser.parseString("""
                {"layers": [{"texture": "minecraft:block/stone", "animate": {"type": "pulse", "frames": 4, "frametime": 3}}]}""")).getOrThrow();
        CompositeSpriteSource.Albedo albedo = definition.source(ResourceLocation.parse("mypack:entity/thing")).compositeAlbedo(pack);
        try {
            assertEquals(2, albedo.height());
            AnimationMetadataSection animation = albedo.animation();
            int frames = albedo.image().getHeight() / albedo.height();
            int[] ticks = {0};
            animation.forEachFrame((index, time) -> ticks[0] += time);
            assertEquals(12, ticks[0] == 0 ? frames * animation.getDefaultFrameTime() : ticks[0]);
        } finally {
            albedo.image().close();
        }
    }

    @Test
    void animateOnAnAnimatedTextureFails() {
        TestPack pack = new TestPack().png(ResourceLocation.parse("minecraft:textures/block/stone.png"), 0xFF808080);
        pack.mcmeta(ResourceLocation.parse("minecraft:textures/block/stone.png"), "{\"animation\": {}}");
        TextureDefinition definition = TextureDefinition.CODEC.parse(JsonOps.INSTANCE, JsonParser.parseString("""
                {"layers": [{"texture": "minecraft:block/stone", "animate": {"type": "pulse"}}]}""")).getOrThrow();
        assertNull(definition.source(ResourceLocation.parse("mypack:entity/thing")).compositeAlbedo(pack));
    }

    @Test
    void pbrMapIsBuiltFromLayers() {
        TestPack pack = new TestPack()
                .png(ResourceLocation.parse("minecraft:textures/block/stone.png"), 0xFF808080)
                .png(ResourceLocation.parse("minecraft:textures/block/stone_n.png"), 0xFF8080FF)
                .json(ResourceLocation.parse("mypack:veneer/textures/entity/thing.json"), """
                        {"layers": [{"texture": "minecraft:block/stone"}]}""");
        assertTrue(pack.getResource(ResourceLocation.parse("mypack:textures/entity/thing_n.png")).isPresent());
        assertTrue(pack.getResource(ResourceLocation.parse("mypack:textures/entity/thing_s.png")).isEmpty());
    }

    @Test
    void skipIfExistsAlsoSkipsTheMaps() {
        TestPack pack = new TestPack()
                .png(ZOMBIE, 0xFF808080)
                .png(ResourceLocation.parse("minecraft:textures/block/stone.png"), 0xFF808080)
                .png(ResourceLocation.parse("minecraft:textures/block/stone_n.png"), 0xFF8080FF)
                .json(ZOMBIE_DEFINITION, """
                        {"skip_if_exists": true, "layers": [{"texture": "minecraft:block/stone"}]}""");
        assertTrue(pack.getResource(ResourceLocation.parse("minecraft:textures/entity/zombie/zombie_n.png")).isEmpty());
    }
}
