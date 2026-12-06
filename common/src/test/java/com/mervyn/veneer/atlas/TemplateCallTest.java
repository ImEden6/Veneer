package com.mervyn.veneer.atlas;

import com.google.gson.JsonParser;
import com.mervyn.veneer.TestPack;
import com.mojang.serialization.JsonOps;
import net.minecraft.client.resources.metadata.texture.TextureMetadataSection;
import net.minecraft.resources.Identifier;
import org.junit.jupiter.api.Test;

import java.io.IOException;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

class TemplateCallTest {
    private static final int GRAY = 0xFF808080;
    private static final int RED = 0xFFFF0000;
    private static final int GREEN = 0xFF00FF00;
    private static final Identifier ORE = Identifier.parse("mypack:veneer/templates/ore.json");

    private static TestPack pack() {
        return new TestPack()
                .png(Identifier.parse("minecraft:textures/block/stone.png"), GRAY)
                .png(Identifier.parse("mypack:textures/block/ore_gold.png"), 0xFFFFFFFF)
                .json(ORE, """
                        {"defaults": {"color": "#00FF00", "kind": "gold"},
                         "layers": [{"texture": "$base"}, {"texture": "mypack:block/ore_$kind", "tint": "$color"}]}""");
    }

    private static CompositeSpriteSource parse(String layers) {
        return CompositeSpriteSource.CODEC.codec().parse(JsonOps.INSTANCE, JsonParser.parseString(
                "{\"sprite\": \"mypack:block/out\", \"layers\": [" + layers + "]}")).getOrThrow();
    }

    private static int pixel(TestPack pack, CompositeSpriteSource source) {
        CompositeSpriteSource.Albedo albedo = source.compositeAlbedo(pack);
        try {
            return albedo.image().getPixel(0, 0);
        } finally {
            albedo.image().close();
        }
    }

    @Test
    void argsFillThePlaceholders() {
        assertEquals(RED, pixel(pack(), parse("{\"template\": \"mypack:ore\", \"args\": {\"base\": \"minecraft:block/stone\", \"color\": \"#FF0000\"}}")));
    }

    @Test
    void defaultsCoverMissingArgs() {
        assertEquals(GREEN, pixel(pack(), parse("{\"template\": \"mypack:ore\", \"args\": {\"base\": \"minecraft:block/stone\"}}")));
    }

    @Test
    void templateLayersMixWithPlainOnes() {
        TestPack pack = pack().png(Identifier.parse("mypack:textures/block/shade.png"), 0x80000000);
        int pixel = pixel(pack, parse("{\"template\": \"mypack:ore\", \"args\": {\"base\": \"minecraft:block/stone\", \"color\": \"#FF0000\"}}, "
                + "{\"texture\": \"mypack:block/shade\"}"));
        assertEquals(0xFF7F0000, pixel);
    }

    @Test
    void missingArgFails() {
        assertNull(parse("{\"template\": \"mypack:ore\"}").compositeAlbedo(pack()));
    }

    @Test
    void unknownArgFails() {
        assertNull(parse("{\"template\": \"mypack:ore\", \"args\": {\"base\": \"minecraft:block/stone\", \"colour\": \"#FF0000\"}}")
                .compositeAlbedo(pack()));
    }

    @Test
    void missingTemplateFails() {
        assertNull(parse("{\"template\": \"mypack:nope\"}").compositeAlbedo(pack()));
    }

    @Test
    void templatesCanCallTemplates() {
        TestPack pack = pack().json(Identifier.parse("mypack:veneer/templates/red_ore.json"), """
                {"layers": [{"template": "mypack:ore", "args": {"base": "$base", "color": "#FF0000"}}]}""");
        assertEquals(RED, pixel(pack, parse("{\"template\": \"mypack:red_ore\", \"args\": {\"base\": \"minecraft:block/stone\"}}")));
    }

    @Test
    void aTemplateCallingItselfStops() {
        TestPack pack = pack().json(Identifier.parse("mypack:veneer/templates/loop.json"), """
                {"layers": [{"template": "mypack:loop"}]}""");
        assertNull(parse("{\"template\": \"mypack:loop\"}").compositeAlbedo(pack));
    }

    @Test
    void variantsHandSelfToTemplates() throws IOException {
        TestPack pack = pack().json(Identifier.parse("mypack:veneer/templates/frost.json"), """
                {"layers": [{"texture": "$self"}, {"texture": "mypack:block/ore_gold", "tint": "$color", "opacity": 0.0}]}""");
        VariantsSpriteSource variants = VariantsSpriteSource.CODEC.codec().parse(JsonOps.INSTANCE, JsonParser.parseString("""
                {"suffix": "frosted", "sprites": ["minecraft:block/stone"],
                 "layers": [{"template": "mypack:frost", "args": {"color": "#0000FF"}}]}""")).getOrThrow();
        assertEquals(GRAY, pixel(pack, variants.expand(Identifier.parse("minecraft:block/stone"))));
    }

    @Test
    void standaloneTexturesUseTemplates() throws IOException {
        TestPack pack = pack().json(Identifier.parse("mypack:veneer/textures/entity/thing.json"), """
                {"layers": [{"template": "mypack:ore", "args": {"base": "minecraft:block/stone", "color": "#FF0000"}}]}""");
        assertEquals(RED, TestPack.pixel(pack.getResource(Identifier.parse("mypack:textures/entity/thing.png")).orElseThrow(), 0, 0));
    }

    @Test
    void metadataSourceCountsEntriesNotExpandedLayers() {
        TestPack pack = pack().png(Identifier.parse("mypack:textures/block/shade.png"), 0x80000000);
        pack.mcmeta(Identifier.parse("mypack:textures/block/shade.png"), "{\"texture\": {\"blur\": true}}");
        CompositeSpriteSource source = CompositeSpriteSource.CODEC.codec().parse(JsonOps.INSTANCE, JsonParser.parseString("""
                {"sprite": "mypack:block/out", "metadata_source": 1, "layers": [
                  {"template": "mypack:ore", "args": {"base": "minecraft:block/stone"}}, {"texture": "mypack:block/shade"}]}""")).getOrThrow();
        CompositeSpriteSource.Albedo albedo = source.compositeAlbedo(pack);
        albedo.image().close();
        assertTrue(albedo.metadata().getSection(TextureMetadataSection.TYPE).orElseThrow().blur());
    }

    @Test
    void badSelfArgIsAnErrorNotACrash() {
        TestPack pack = pack().json(Identifier.parse("mypack:veneer/templates/outer.json"), """
                {"layers": [{"template": "mypack:ore", "args": {"base": "minecraft:block/stone"}}]}""");
        assertNull(parse("{\"template\": \"mypack:outer\", \"args\": {\"self\": \"Bad Name\"}}").compositeAlbedo(pack));
        assertNull(parse("{\"template\": \"mypack:outer\", \"args\": {\"self\": {}}}").compositeAlbedo(pack));
    }
}
