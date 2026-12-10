package com.mervyn.veneer.atlas;

import com.google.gson.JsonParser;
import com.mervyn.veneer.TestPack;
import com.mervyn.veneer.composite.PixelMath;
import com.mervyn.veneer.pbr.VeneerPbrRegistry;
import com.mojang.serialization.JsonOps;
import net.minecraft.client.renderer.texture.atlas.SpriteSource;
import net.minecraft.resources.ResourceLocation;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.function.Predicate;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

class ConditionTest {
    private static final int GRAY = 0xFF808080;
    private static final int RED = 0xFFFF0000;
    private static final ResourceLocation STONE = ResourceLocation.parse("minecraft:textures/block/stone.png");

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
    void loadCreate() {
        Condition.setModList(id -> id.equals("create"));
        VeneerPbrRegistry.clear();
    }

    @AfterEach
    void reset() {
        Condition.setModList(id -> false);
        Condition.setToday(LocalDate::now);
    }

    private static TestPack pack() {
        return new TestPack()
                .png(STONE, GRAY)
                .png(ResourceLocation.parse("mypack:textures/block/red.png"), RED);
    }

    private static Condition condition(String json) {
        return Condition.CODEC.parse(JsonOps.INSTANCE, JsonParser.parseString(json)).getOrThrow();
    }

    private static CompositeSpriteSource parse(String json) {
        return CompositeSpriteSource.CODEC.codec().parse(JsonOps.INSTANCE, JsonParser.parseString(json)).getOrThrow();
    }

    private static int pixel(TestPack pack, CompositeSpriteSource source) {
        CompositeSpriteSource.Albedo albedo = source.compositeAlbedo(pack);
        try {
            return PixelMath.argb(albedo.image(), 0, 0);
        } finally {
            albedo.image().close();
        }
    }

    private static String overlay(String when) {
        return "{\"sprite\": \"mypack:block/out\", \"layers\": [{\"texture\": \"minecraft:block/stone\"}, "
                + "{\"texture\": \"mypack:block/red\", \"when\": " + when + "}]}";
    }

    @Test
    void modLoadedTakesOneOrMany() {
        TestPack pack = pack();
        assertTrue(condition("{\"mod_loaded\": \"create\"}").test(pack));
        assertFalse(condition("{\"mod_loaded\": [\"create\", \"sodium\"]}").test(pack));
    }

    @Test
    void textureExistsLooksAtFiles() {
        TestPack pack = pack();
        assertTrue(condition("{\"texture_exists\": \"minecraft:block/stone\"}").test(pack));
        assertFalse(condition("{\"texture_exists\": \"minecraft:block/nope\"}").test(pack));
    }

    @Test
    void notAndAnyOf() {
        TestPack pack = pack();
        assertTrue(condition("{\"not\": {\"mod_loaded\": \"sodium\"}}").test(pack));
        assertTrue(condition("{\"any_of\": [{\"mod_loaded\": \"sodium\"}, {\"mod_loaded\": \"create\"}]}").test(pack));
        assertFalse(condition("{\"mod_loaded\": \"create\", \"not\": {\"texture_exists\": \"minecraft:block/stone\"}}").test(pack));
    }

    private static boolean on(String date, String json) {
        Condition.setToday(() -> LocalDate.parse("2025-" + date));
        return condition(json).test(pack());
    }

    @Test
    void dateIsInclusiveOnBothEnds() {
        String range = "{\"date\": {\"from\": \"12-01\", \"to\": \"12-25\"}}";
        assertTrue(on("12-01", range));
        assertTrue(on("12-13", range));
        assertTrue(on("12-25", range));
        assertFalse(on("11-30", range));
        assertFalse(on("12-26", range));
        assertFalse(on("06-15", range));
    }

    @Test
    void dateWrapsOverTheNewYear() {
        String range = "{\"date\": {\"from\": \"12-20\", \"to\": \"01-05\"}}";
        assertTrue(on("12-20", range));
        assertTrue(on("12-31", range));
        assertTrue(on("01-01", range));
        assertTrue(on("01-05", range));
        assertFalse(on("01-06", range));
        assertFalse(on("12-19", range));
        assertFalse(on("07-04", range));
    }

    @Test
    void dateSingleDayAndLeapDay() {
        assertTrue(on("10-31", "{\"date\": {\"from\": \"10-31\", \"to\": \"10-31\"}}"));
        assertFalse(on("11-01", "{\"date\": {\"from\": \"10-31\", \"to\": \"10-31\"}}"));
        assertTrue(on("03-01", "{\"date\": {\"from\": \"02-29\", \"to\": \"03-01\"}}"));
    }

    @Test
    void badDatesAreErrors() {
        for (String range : List.of("{\"from\": \"1-5\", \"to\": \"12-25\"}", "{\"from\": \"13-01\", \"to\": \"12-25\"}",
                "{\"from\": \"02-30\", \"to\": \"12-25\"}", "{\"from\": \"04-31\", \"to\": \"12-25\"}",
                "{\"from\": \"2025-12-01\", \"to\": \"12-25\"}", "{\"from\": \"12-00\", \"to\": \"12-25\"}",
                "{\"from\": \"12-01\"}", "{\"to\": \"12-25\"}")) {
            assertTrue(Condition.CODEC.parse(JsonOps.INSTANCE, JsonParser.parseString("{\"date\": " + range + "}")).isError(), range);
        }
    }

    @Test
    void dateCombinesWithNot() {
        String winter = "{\"not\": {\"date\": {\"from\": \"12-01\", \"to\": \"12-25\"}}}";
        assertFalse(on("12-10", winter));
        assertTrue(on("07-10", winter));
        assertFalse(on("12-10", "{\"mod_loaded\": \"create\", \"date\": {\"from\": \"12-20\", \"to\": \"12-25\"}}"));
        assertTrue(on("12-22", "{\"mod_loaded\": \"create\", \"date\": {\"from\": \"12-20\", \"to\": \"12-25\"}}"));
    }

    @Test
    void emptyConditionIsAnError() {
        assertTrue(Condition.CODEC.parse(JsonOps.INSTANCE, JsonParser.parseString("{}")).isError());
    }

    @Test
    void layerWhenSkipsTheLayer() {
        assertEquals(RED, pixel(pack(), parse(overlay("{\"mod_loaded\": \"create\"}"))));
        assertEquals(GRAY, pixel(pack(), parse(overlay("{\"mod_loaded\": \"sodium\"}"))));
    }

    @Test
    void spriteWhenSkipsTheSprite() {
        TestPack pack = pack();
        CompositeSpriteSource source = parse("""
                {"sprite": "mypack:block/out", "when": {"mod_loaded": "sodium"}, "layers": [{"texture": "minecraft:block/stone"}]}""");
        assertNull(source.compositeAlbedo(pack));
        source.run(pack, output);
        assertTrue(added.isEmpty());
    }

    @Test
    void templateCallWhenSkipsItsLayers() {
        TestPack pack = pack().json(ResourceLocation.parse("mypack:veneer/templates/red.json"), """
                {"layers": [{"texture": "mypack:block/red"}]}""");
        assertEquals(GRAY, pixel(pack, parse("""
                {"sprite": "mypack:block/out", "layers": [{"texture": "minecraft:block/stone"},
                 {"template": "mypack:red", "when": {"mod_loaded": "sodium"}}]}""")));
    }

    @Test
    void standaloneTextureKeepsTheOriginalWhenSkipped() throws IOException {
        TestPack pack = pack().json(ResourceLocation.parse("minecraft:veneer/textures/block/stone.json"), """
                {"when": {"mod_loaded": "sodium"}, "layers": [{"texture": "mypack:block/red"}]}""");
        assertEquals(GRAY, TestPack.pixel(pack.getResource(STONE).orElseThrow(), 0, 0));
    }

    @Test
    void ctmWhenSkipsEverything() {
        TestPack pack = pack();
        CtmSpriteSource.CODEC.codec().parse(JsonOps.INSTANCE, JsonParser.parseString("""
                {"format": "athena", "sprite": "mypack:block/glass", "base": "minecraft:block/stone", "border": "mypack:block/red",
                 "when": {"mod_loaded": "sodium"}}""")).getOrThrow().run(pack, output);
        assertTrue(added.isEmpty());
    }
}
