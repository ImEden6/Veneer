package com.mervyn.veneer.composite;

import com.google.gson.JsonParser;
import com.mervyn.veneer.atlas.ColorDefinition;
import com.mervyn.veneer.atlas.LayerDefinition;
import com.mojang.serialization.JsonOps;
import net.minecraft.resources.ResourceLocation;
import org.junit.jupiter.api.Test;

import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class ColorOpsTest {
    private static final ResourceLocation KEY = ResourceLocation.parse("mypack:palette/key");
    private static final ResourceLocation TARGET = ResourceLocation.parse("mypack:palette/red");
    private static final ResourceLocation RAMP = ResourceLocation.parse("mypack:palette/ramp");

    private static ColorDefinition parse(String fields) {
        return LayerDefinition.CODEC.parse(JsonOps.INSTANCE, JsonParser.parseString(
                "{\"texture\": \"minecraft:block/stone\"" + fields + "}")).getOrThrow().color();
    }

    private static ColorOps resolve(ColorDefinition definition, Map<ResourceLocation, ColorDefinition.Pixels> pixels) {
        return definition.resolve(pixels::get).getOrThrow();
    }

    @Test
    void noOpsLeavesPixelsAlone() {
        ColorOps ops = resolve(parse(""), Map.of());
        assertTrue(ops.isNone());
        assertEquals(0x80123456, ops.apply(0x80123456, 0, 0));
    }

    @Test
    void hueShiftsAroundTheWheel() {
        ColorOps ops = resolve(parse(", \"hsv\": {\"hue\": 120}"), Map.of());
        assertEquals(0xFF00FF00, ops.apply(0xFF0000FF, 0, 0));
        assertEquals(0x80FF0000, resolve(parse(", \"hsv\": {\"hue\": -120}"), Map.of()).apply(0x800000FF, 0, 0));
    }

    @Test
    void zeroSaturationGoesGrayAndValueScales() {
        assertEquals(0xFFFFFFFF, resolve(parse(", \"hsv\": {\"saturation\": 0}"), Map.of()).apply(0xFF0000FF, 0, 0));
        assertEquals(0xFF000080, resolve(parse(", \"hsv\": {\"value\": 0.5}"), Map.of()).apply(0xFF0000FF, 0, 0));
    }

    @Test
    void gradientMapsLuminanceAndKeepsAlpha() {
        ColorOps ops = resolve(parse(", \"gradient_map\": [{\"at\": 1.0, \"color\": \"#FF0000\"}, {\"at\": 0.0, \"color\": \"#000000\"}]"),
                Map.of());
        assertEquals(0x800000FF, ops.apply(0x80FFFFFF, 0, 0));
        assertEquals(0xFF000000, ops.apply(0xFF000000, 0, 0));
        assertEquals(0xFF000080, ops.apply(0xFF808080, 0, 0));
    }

    @Test
    void gradientFromTextureSpreadsPixelsEvenly() {
        ColorOps ops = resolve(parse(", \"gradient_map\": \"mypack:palette/ramp\""),
                Map.of(RAMP, new ColorDefinition.Pixels(3, new int[]{0xFF000000, 0xFF00FF00, 0xFFFFFFFF})));
        assertEquals(0xFF000000, ops.apply(0xFF000000, 0, 0));
        assertEquals(0xFFFFFFFF, ops.apply(0xFFFFFFFF, 0, 0));
        int middle = ops.apply(colorWithLuminance(128), 0, 0);
        assertTrue(PixelMath.green(middle) > 250 && PixelMath.red(middle) < 5 && PixelMath.blue(middle) < 5);
    }

    @Test
    void paletteSwapsExactMatchesOnly() {
        ColorOps ops = resolve(parse(", \"palette\": {\"key\": \"mypack:palette/key\", \"target\": \"mypack:palette/red\"}"), Map.of(
                KEY, new ColorDefinition.Pixels(2, new int[]{0xFF111111, 0xFF222222}),
                TARGET, new ColorDefinition.Pixels(2, new int[]{0xFF0000AA, 0xFF0000BB})));
        assertEquals(0xFF0000AA, ops.apply(0xFF111111, 0, 0));
        assertEquals(0x400000BB, ops.apply(0x40222222, 0, 0));
        assertEquals(0xFF333333, ops.apply(0xFF333333, 0, 0));
    }

    @Test
    void paletteSizesMustMatch() {
        ColorDefinition definition = parse(", \"palette\": {\"key\": \"mypack:palette/key\", \"target\": \"mypack:palette/red\"}");
        assertTrue(definition.resolve(Map.of(
                KEY, new ColorDefinition.Pixels(2, new int[]{0xFF111111, 0xFF222222}),
                TARGET, new ColorDefinition.Pixels(1, new int[]{0xFF0000AA}))::get).isError());
    }

    @Test
    void paletteRunsBeforeGradientBeforeHsv() {
        ColorOps ops = resolve(parse(", \"palette\": {\"key\": \"mypack:palette/key\", \"target\": \"mypack:palette/red\"}"
                        + ", \"gradient_map\": [{\"at\": 0.0, \"color\": \"#000000\"}, {\"at\": 1.0, \"color\": \"#FF0000\"}]"
                        + ", \"hsv\": {\"hue\": 120}"),
                Map.of(KEY, new ColorDefinition.Pixels(1, new int[]{0xFF000000}),
                        TARGET, new ColorDefinition.Pixels(1, new int[]{0xFFFFFFFF})));
        assertEquals(0xFF00FF00, ops.apply(0xFF000000, 0, 0));
    }

    @Test
    void stopsOutOfRangeAreRejected() {
        assertTrue(LayerDefinition.CODEC.parse(JsonOps.INSTANCE, JsonParser.parseString(
                "{\"texture\": \"minecraft:block/stone\", \"gradient_map\": [{\"at\": 1.5, \"color\": \"#000000\"}]}")).isError());
    }

    private static int colorWithLuminance(int luminance) {
        return 0xFF000000 | luminance << 16 | luminance << 8 | luminance;
    }

    @Test
    void levelsStretchTheInputRange() {
        ColorOps ops = resolve(parse(", \"levels\": {\"input\": [64, 192]}"), Map.of());
        assertEquals(0xFF000000, ops.apply(0xFF303030, 0, 0));
        assertEquals(0xFF808080, ops.apply(0xFF808080, 0, 0));
        assertEquals(0x80FFFFFF, ops.apply(0x80D0D0D0, 0, 0));
    }

    @Test
    void levelsOutputAndGamma() {
        ColorOps output = resolve(parse(", \"levels\": {\"output\": [100, 200]}"), Map.of());
        assertEquals(0xFF6464C8, output.apply(0xFF0000FF, 0, 0));
        ColorOps brighter = resolve(parse(", \"levels\": {\"gamma\": 2.0}"), Map.of());
        assertTrue((brighter.apply(0xFF404040, 0, 0) & 0xFF) > 0x40);
    }

    @Test
    void contrastPushesAwayFromMiddleGray() {
        ColorOps ops = resolve(parse(", \"contrast\": 2.0"), Map.of());
        assertEquals(0xFF000000, ops.apply(0xFF3F3F3F, 0, 0));
        assertEquals(0xFFFFFFFF, ops.apply(0xFFC0C0C0, 0, 0));
        assertEquals(0xFF808080, resolve(parse(", \"contrast\": 0.0"), Map.of()).apply(0xFF123456, 0, 0));
    }

    @Test
    void badLevelsFailToParse() {
        assertTrue(LayerDefinition.CODEC.parse(JsonOps.INSTANCE, JsonParser.parseString(
                "{\"texture\": \"minecraft:block/stone\", \"levels\": {\"input\": [200, 100]}}")).isError());
        assertTrue(LayerDefinition.CODEC.parse(JsonOps.INSTANCE, JsonParser.parseString(
                "{\"texture\": \"minecraft:block/stone\", \"levels\": {\"output\": [0, 300]}}")).isError());
    }

    @Test
    void posterizeSnapsToEvenLevels() {
        ColorOps ops = resolve(parse(", \"posterize\": 4"), Map.of());
        assertEquals(0xFF555555, ops.apply(0xFF505050, 0, 0));
        assertEquals(0x80AAAAAA, ops.apply(0x80B0B0B0, 0, 0));
        assertEquals(0xFFFFFFFF, ops.apply(0xFFFFFFFF, 0, 0));
        assertEquals(0xFF000000, ops.apply(0xFF101010, 0, 0));
    }

    @Test
    void posterizeSplitsTheRangeIntoEqualBins() {
        ColorOps ops = resolve(parse(", \"posterize\": 3"), Map.of());
        assertEquals(0xFF000000, ops.apply(0xFF525252, 0, 0));
        assertEquals(0xFF808080, ops.apply(0xFF888888, 0, 0));
        assertEquals(0xFFFFFFFF, ops.apply(0xFFB5B5B5, 0, 0));
    }

    @Test
    void posterizeRunsAfterContrast() {
        ColorOps ops = resolve(parse(", \"contrast\": 2.0, \"posterize\": 2"), Map.of());
        assertEquals(0xFF000000, ops.apply(0xFF7F7F7F, 0, 0));
        assertEquals(0xFFFFFFFF, ops.apply(0xFF909090, 0, 0));
    }

    @Test
    void ditherFollowsTheBayerMatrix() {
        ColorOps ops = resolve(parse(", \"dither\": {\"levels\": 2, \"matrix\": 2}"), Map.of());
        assertEquals(0xFF000000, ops.apply(0xFF808080, 0, 0));
        assertEquals(0xFFFFFFFF, ops.apply(0xFF808080, 1, 0));
        assertEquals(0xFFFFFFFF, ops.apply(0xFF808080, 0, 1));
        assertEquals(0xFF000000, ops.apply(0xFF808080, 1, 1));
        assertEquals(0xFF000000, ops.apply(0xFF808080, 2, 2));
        assertEquals(0xFFFFFFFF, ops.apply(0xFF808080, 3, 2));
    }

    @Test
    void ditherMatrixDefaultsToFour() {
        ColorOps two = resolve(parse(", \"dither\": {\"levels\": 2, \"matrix\": 2}"), Map.of());
        ColorOps defaulted = resolve(parse(", \"dither\": {\"levels\": 2}"), Map.of());
        assertEquals(0xFFFFFFFF, two.apply(0xFF303030, 0, 1));
        assertEquals(0xFF000000, defaulted.apply(0xFF303030, 0, 1));
        assertEquals(0xFFFFFFFF, defaulted.apply(0xFFC0C0C0, 1, 0));
    }

    @Test
    void ditherKeepsAlphaAndSkipsTransparent() {
        ColorOps ops = resolve(parse(", \"dither\": {\"levels\": 2, \"matrix\": 2}"), Map.of());
        assertEquals(0x80FFFFFF, ops.apply(0x80808080, 1, 0));
        assertEquals(0x00808080, ops.apply(0x00808080, 1, 0));
    }

    @Test
    void ditherRunsAfterTheCurve() {
        ColorOps ops = resolve(parse(", \"contrast\": 0.0, \"dither\": {\"levels\": 2, \"matrix\": 2}"), Map.of());
        assertEquals(0xFF000000, ops.apply(0xFFFFFFFF, 0, 0));
        assertEquals(0xFFFFFFFF, ops.apply(0xFFFFFFFF, 1, 0));
    }

    @Test
    void badPosterizeAndDitherFailToParse() {
        for (String fields : new String[]{"\"posterize\": 1", "\"posterize\": 257", "\"dither\": {\"levels\": 1}",
                "\"dither\": {\"levels\": 4, \"matrix\": 3}", "\"dither\": {\"matrix\": 4}"}) {
            assertTrue(LayerDefinition.CODEC.parse(JsonOps.INSTANCE, JsonParser.parseString(
                    "{\"texture\": \"minecraft:block/stone\", " + fields + "}")).isError(), fields);
        }
    }
}
