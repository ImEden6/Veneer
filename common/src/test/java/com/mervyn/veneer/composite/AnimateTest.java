package com.mervyn.veneer.composite;

import com.google.gson.JsonParser;
import com.mojang.blaze3d.platform.NativeImage;
import com.mojang.serialization.JsonOps;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class AnimateTest {
    private static Animate parse(String json) {
        return Animate.CODEC.parse(JsonOps.INSTANCE, JsonParser.parseString(json)).getOrThrow();
    }

    @Test
    void scrollLoopsWhenThePatternRepeats() {
        assertEquals(16, parse("{\"type\": \"scroll\", \"dx\": 1}").frameCount(16, 16));
        assertEquals(4, parse("{\"type\": \"scroll\", \"dx\": -4}").frameCount(16, 16));
        assertEquals(16, parse("{\"type\": \"scroll\", \"dx\": 3, \"dy\": 2}").frameCount(16, 16));
        assertEquals(5, parse("{\"type\": \"scroll\", \"dx\": 1, \"frames\": 5}").frameCount(16, 16));
        assertEquals(16, parse("{\"type\": \"pulse\"}").frameCount(16, 16));
    }

    @Test
    void scrollNeedsAShift() {
        assertTrue(Animate.CODEC.parse(JsonOps.INSTANCE, JsonParser.parseString("{\"type\": \"scroll\"}")).isError());
    }

    @Test
    void scrollMovesPixelsAndWraps() {
        try (NativeImage frame = new NativeImage(4, 1, true)) {
            PixelMath.setArgb(frame, 3, 0, 0xFFFF0000);
            Animate animate = parse("{\"type\": \"scroll\", \"dx\": 1}");
            try (NativeImage strip = animate.strip(frame, 4, 4, 1)) {
                assertEquals(4, strip.getHeight());
                assertEquals(0xFFFF0000, PixelMath.argb(strip, 3, 0));
                assertEquals(0xFFFF0000, PixelMath.argb(strip, 0, 1));
                assertEquals(0xFFFF0000, PixelMath.argb(strip, 1, 2));
            }
        }
    }

    @Test
    void scrollScalesToALargerCompanion() {
        try (NativeImage frame = new NativeImage(8, 1, true)) {
            PixelMath.setArgb(frame, 0, 0, 0xFFFFFFFF);
            try (NativeImage strip = parse("{\"type\": \"scroll\", \"dx\": 1}").strip(frame, 2, 4, 1)) {
                assertEquals(0xFFFFFFFF, PixelMath.argb(strip, 2, 1));
            }
        }
    }

    @Test
    void pulseStartsAtMinAndPeaksHalfway() {
        float[] values = parse("{\"type\": \"pulse\", \"min\": 0.2, \"max\": 0.8}").values(4);
        assertArrayEquals(new float[]{0.2F, 0.5F, 0.8F, 0.5F}, values, 1.0E-5F);
    }

    @Test
    void flickerIsSeededAndInRange() {
        float[] a = parse("{\"type\": \"flicker\", \"seed\": 7, \"min\": 0.5}").values(32);
        float[] b = parse("{\"type\": \"flicker\", \"seed\": 7, \"min\": 0.5}").values(32);
        assertArrayEquals(a, b);
        for (float value : a) {
            assertTrue(value >= 0.5F && value <= 1.0F);
        }
    }

    @Test
    void brightnessScalesColorAndClamps() {
        try (NativeImage frame = new NativeImage(1, 1, true)) {
            PixelMath.setArgb(frame, 0, 0, 0x80804020);
            try (NativeImage strip = parse("{\"type\": \"pulse\", \"channel\": \"brightness\", \"min\": 2.0, \"max\": 2.0}").strip(frame, 1, 1, 1)) {
                assertEquals(0x80FF8040, PixelMath.argb(strip, 0, 0));
            }
            try (NativeImage strip = parse("{\"type\": \"pulse\", \"min\": 0.5, \"max\": 0.5}").strip(frame, 1, 1, 1)) {
                assertEquals(0x40804020, PixelMath.argb(strip, 0, 0));
            }
        }
    }
}
