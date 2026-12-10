package com.mervyn.veneer.dump;

import com.google.gson.JsonParser;
import com.mervyn.veneer.TestPack;
import com.mervyn.veneer.atlas.CompositeSpriteSource;
import com.mervyn.veneer.atlas.CtmSpriteSource;
import com.mervyn.veneer.pbr.VeneerPbrRegistry;
import com.mojang.serialization.JsonOps;
import net.minecraft.client.renderer.texture.atlas.SpriteSource;
import net.minecraft.resources.ResourceLocation;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import javax.imageio.ImageIO;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.function.Predicate;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class VeneerDumpTest {
    private static final SpriteSource.Output OUTPUT = new SpriteSource.Output() {
        @Override
        public void add(ResourceLocation id, SpriteSource.SpriteSupplier loader) {
        }

        @Override
        public void removeAll(Predicate<ResourceLocation> predicate) {
        }
    };

    @TempDir
    Path dir;

    @BeforeEach
    void reset() {
        VeneerDump.clear();
        VeneerPbrRegistry.clear();
    }

    private static TestPack pack() {
        return new TestPack()
                .png(ResourceLocation.parse("minecraft:textures/block/stone.png"), 0xFF808080)
                .png(ResourceLocation.parse("minecraft:textures/block/stone_n.png"), 0xFF8080FF)
                .png(ResourceLocation.parse("mypack:textures/block/border.png"), 0xFFFFFFFF);
    }

    private static CompositeSpriteSource composite(String json) {
        return CompositeSpriteSource.CODEC.codec().parse(JsonOps.INSTANCE, JsonParser.parseString(json)).getOrThrow();
    }

    private static CtmSpriteSource ctm(String format) {
        return CtmSpriteSource.CODEC.codec().parse(JsonOps.INSTANCE, JsonParser.parseString(
                "{\"format\": \"" + format + "\", \"sprite\": \"mypack:block/glass\", \"base\": \"minecraft:block/stone\", \"border\": \"mypack:block/border\"}"))
                .getOrThrow();
    }

    @Test
    void compositesAndTheirMapsAreWritten() throws IOException {
        TestPack pack = pack();
        composite("""
                {"sprite": "mypack:block/red_stone", "layers": [{"texture": "minecraft:block/stone", "tint": "#FF0000"}]}""").run(pack, OUTPUT);
        VeneerDump.Result result = VeneerDump.write(pack, dir);

        Path albedo = dir.resolve("assets/mypack/textures/block/red_stone.png");
        assertEquals(0xFF800000, ImageIO.read(albedo.toFile()).getRGB(0, 0));
        assertTrue(Files.exists(dir.resolve("assets/mypack/textures/block/red_stone_n.png")));
        assertFalse(Files.exists(dir.resolve("assets/mypack/textures/block/red_stone_s.png")));
        assertFalse(Files.exists(dir.resolve("assets/mypack/textures/block/red_stone.png.mcmeta")));
        assertEquals(2, result.files());
        assertEquals(0, result.failed());
    }

    @Test
    void animatedCompositesGetAnMcmeta() throws IOException {
        TestPack pack = pack();
        composite("""
                {"sprite": "mypack:block/pulse", "pbr": false, "layers": [{"texture": "minecraft:block/stone", "animate": {"type": "pulse", "frames": 4}}]}""")
                .run(pack, OUTPUT);
        VeneerDump.write(pack, dir);
        String meta = Files.readString(dir.resolve("assets/mypack/textures/block/pulse.png.mcmeta"));
        assertTrue(JsonParser.parseString(meta).getAsJsonObject().has("animation"));
    }

    @Test
    void standaloneTexturesAreWritten() throws IOException {
        TestPack pack = pack().json(ResourceLocation.parse("mypack:veneer/textures/entity/thing.json"), """
                {"layers": [{"texture": "minecraft:block/stone"}]}""");
        VeneerDump.write(pack, dir);
        assertTrue(Files.exists(dir.resolve("assets/mypack/textures/entity/thing.png")));
        assertTrue(Files.exists(dir.resolve("assets/mypack/textures/entity/thing_n.png")));
    }

    @Test
    void ctmTilesAndSheetsAreWritten() throws IOException {
        TestPack pack = pack();
        ctm("athena").run(pack, OUTPUT);
        ctm("fusion_compact").run(pack, OUTPUT);
        CtmSpriteSource.CODEC.codec().parse(JsonOps.INSTANCE, JsonParser.parseString("""
                {"format": "continuity_compact", "sprite": "mypack:optifine/ctm/glass", "base": "minecraft:block/stone", "border": "mypack:block/border"}"""))
                .getOrThrow().run(pack, OUTPUT);
        VeneerDump.write(pack, dir);

        assertTrue(Files.exists(dir.resolve("assets/mypack/textures/block/glass_vertical.png")));
        assertTrue(Files.exists(dir.resolve("assets/mypack/textures/block/glass_vertical_n.png")));
        String meta = Files.readString(dir.resolve("assets/mypack/textures/block/glass.png.mcmeta"));
        assertEquals("compact", JsonParser.parseString(meta).getAsJsonObject().getAsJsonObject("fusion").get("layout").getAsString());
        assertTrue(Files.exists(dir.resolve("assets/mypack/optifine/ctm/glass/4.png")));
        assertTrue(Files.exists(dir.resolve("assets/mypack/optifine/ctm/glass/4_n.png")));
    }

    @Test
    void idsListRecordedAndStandaloneComposites() {
        TestPack pack = pack().json(ResourceLocation.parse("mypack:veneer/textures/entity/thing.json"), """
                {"layers": [{"texture": "minecraft:block/stone"}]}""");
        composite("""
                {"sprite": "mypack:block/red_stone", "layers": [{"texture": "minecraft:block/stone", "tint": "#FF0000"}]}""").run(pack, OUTPUT);
        assertEquals(java.util.List.of(ResourceLocation.parse("mypack:block/red_stone"), ResourceLocation.parse("mypack:entity/thing")), VeneerDump.ids(pack));
        assertEquals(ResourceLocation.parse("mypack:entity/thing"), VeneerDump.find(pack, ResourceLocation.parse("mypack:entity/thing")).sprite());
        assertEquals(null, VeneerDump.find(pack, ResourceLocation.parse("mypack:block/nope")));
    }

    @Test
    void oldDumpsAreCleared() throws IOException {
        Path stale = dir.resolve("assets/old/textures/gone.png");
        Files.createDirectories(stale.getParent());
        Files.writeString(stale, "x");
        VeneerDump.write(pack(), dir);
        assertFalse(Files.exists(stale));
    }
}
