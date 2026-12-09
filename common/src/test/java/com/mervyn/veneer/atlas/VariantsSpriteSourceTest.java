package com.mervyn.veneer.atlas;

import com.google.gson.JsonParser;
import com.mojang.serialization.JsonOps;
import net.minecraft.resources.ResourceLocation;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class VariantsSpriteSourceTest {
    private static final ResourceLocation STONE = ResourceLocation.parse("minecraft:block/stone");

    private static VariantsSpriteSource parse(String json) {
        return VariantsSpriteSource.CODEC.codec().parse(JsonOps.INSTANCE, JsonParser.parseString(json)).getOrThrow();
    }

    @Test
    void selfIsSwappedInTextureAndMask() {
        VariantsSpriteSource source = parse("""
                {"suffix": "frozen", "sprites": ["minecraft:block/stone"], "layers": [
                  {"texture": "$self"},
                  {"texture": "mypack:effect/frost", "mask": "$self", "blend": "screen"}
                ]}""");
        CompositeSpriteSource expanded = source.expand(STONE);
        assertEquals(ResourceLocation.parse("minecraft:block/stone_frozen"), expanded.sprite());
        assertEquals(STONE, expanded.layers().get(0).left().orElseThrow().texture().orElseThrow());
        assertEquals(ResourceLocation.parse("mypack:effect/frost"), expanded.layers().get(1).left().orElseThrow().texture().orElseThrow());
        assertEquals(Optional.of(STONE), expanded.layers().get(1).left().orElseThrow().mask());
    }

    @Test
    void selfRoundTrips() {
        VariantsSpriteSource source = parse("""
                {"suffix": "frozen", "sprites": ["minecraft:block/stone"], "layers": [{"texture": "$self"}]}""");
        String json = VariantsSpriteSource.CODEC.codec().encodeStart(JsonOps.INSTANCE, source).getOrThrow().toString();
        assertTrue(json.contains("\"$self\""), json);
    }

    @Test
    void needsSourcesOrSprites() {
        assertTrue(VariantsSpriteSource.CODEC.codec().parse(JsonOps.INSTANCE, JsonParser.parseString("""
                {"suffix": "frozen", "layers": [{"texture": "$self"}]}""")).isError());
    }

    @Test
    void rejectsBadSuffix() {
        assertTrue(VariantsSpriteSource.CODEC.codec().parse(JsonOps.INSTANCE, JsonParser.parseString("""
                {"suffix": "Frozen!", "sprites": ["minecraft:block/stone"], "layers": [{"texture": "$self"}]}""")).isError());
    }

    @Test
    void maxSpritesDefaultsTo512() {
        assertEquals(512, parse("""
                {"suffix": "frozen", "sprites": ["minecraft:block/stone"], "layers": [{"texture": "$self"}]}""").maxSprites());
    }

    @Test
    void listingSkipsPbrMapsAndOtherNamespacesAndPrefixes() {
        VariantsSpriteSource.Match match = new VariantsSpriteSource.Match(Optional.of("minecraft"), "block/");
        List<ResourceLocation> sprites = match.filter(List.of(
                ResourceLocation.parse("minecraft:textures/block/stone.png"),
                ResourceLocation.parse("minecraft:textures/block/stone_n.png"),
                ResourceLocation.parse("minecraft:textures/block/stone_s.png"),
                ResourceLocation.parse("minecraft:textures/block/dirt.png"),
                ResourceLocation.parse("minecraft:textures/item/apple.png"),
                ResourceLocation.parse("mypack:textures/block/ruby.png")));
        assertEquals(List.of(ResourceLocation.parse("minecraft:block/dirt"), STONE), sprites);
    }

    @Test
    void explicitSpritesAddToListingAndExcludeWins() {
        VariantsSpriteSource source = parse("""
                {"suffix": "frozen", "sources": {"namespace": "minecraft", "prefix": "block/"},
                 "sprites": ["minecraft:item/apple"], "exclude": ["minecraft:block/dirt"],
                 "layers": [{"texture": "$self"}]}""");
        assertEquals(List.of(STONE, ResourceLocation.parse("minecraft:item/apple")), List.copyOf(source.matches(List.of(
                ResourceLocation.parse("minecraft:textures/block/stone.png"),
                ResourceLocation.parse("minecraft:textures/block/dirt.png")))));
    }

    @Test
    void partialPrefixListsItsDirectory() {
        assertEquals("textures/block", new VariantsSpriteSource.Match(Optional.empty(), "block/stone").directory());
        assertEquals("textures/block", new VariantsSpriteSource.Match(Optional.empty(), "block/").directory());
        assertEquals("textures", new VariantsSpriteSource.Match(Optional.empty(), "").directory());
    }

    @Test
    void selfIsSwappedInColorTextures() {
        VariantsSpriteSource source = parse("""
                {"suffix": "dyed", "sprites": ["minecraft:block/stone"], "layers": [
                  {"texture": "$self", "palette": {"key": "$self", "target": "mypack:palette/red"}, "gradient_map": "$self"}
                ]}""");
        ColorDefinition color = source.expand(STONE).layers().get(0).left().orElseThrow().color();
        assertEquals(STONE, color.palette().orElseThrow().key());
        assertEquals(ResourceLocation.parse("mypack:palette/red"), color.palette().orElseThrow().target());
        assertEquals(Optional.of(STONE), color.gradientMap().orElseThrow().texture());
    }
}
