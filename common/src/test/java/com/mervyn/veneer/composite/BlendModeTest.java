package com.mervyn.veneer.composite;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;

import static org.junit.jupiter.api.Assertions.assertEquals;

class BlendModeTest {
    private static final int RED = 0xFF0000FF;
    private static final int BLUE = 0xFFFF0000;

    @Test
    void normalOpaqueReplaces() {
        assertEquals(BLUE, BlendMode.NORMAL.blend(RED, BLUE));
    }

    @Test
    void normalHalfAlphaMixes() {
        assertEquals(0xFF80007F, BlendMode.NORMAL.blend(RED, 0x80FF0000));
    }

    @Test
    void normalHalfOverHalfIsStraightAlpha() {
        assertEquals(0xC0AA0055, BlendMode.NORMAL.blend(0x800000FF, 0x80FF0000));
    }

    @ParameterizedTest
    @EnumSource(BlendMode.class)
    void transparentSourceKeepsDestination(BlendMode mode) {
        assertEquals(RED, mode.blend(RED, 0x00FF0000));
        assertEquals(0x00123456, mode.blend(0x00123456, 0x00FF0000));
    }

    @ParameterizedTest
    @EnumSource(value = BlendMode.class, names = "MULTIPLY", mode = EnumSource.Mode.EXCLUDE)
    void transparentDestinationTakesSource(BlendMode mode) {
        assertEquals(0x80FF0000, mode.blend(0x000000FF, 0x80FF0000));
    }

    @Test
    void multiplyOverTransparentIsEmpty() {
        assertEquals(0, BlendMode.MULTIPLY.blend(0x00FFFFFF, BLUE));
    }

    @Test
    void multiply() {
        assertEquals(0xFF204080, BlendMode.MULTIPLY.blend(0xFF4080FF, 0xFF808080));
    }

    @Test
    void addClamps() {
        assertEquals(0xFFFFC0FF, BlendMode.ADD.blend(0xFFC080C0, 0xFF804080));
    }

    @Test
    void screen() {
        assertEquals(0xFFA0C0FF, BlendMode.SCREEN.blend(0xFF4080FF, 0xFF808080));
    }

    @Test
    void codecNames() {
        for (BlendMode mode : BlendMode.values()) {
            assertEquals(mode, BlendMode.CODEC.byName(mode.getSerializedName()));
        }
        assertEquals("multiply", BlendMode.MULTIPLY.getSerializedName());
    }

    @Test
    void overlayDarkensDarkAndBrightensBright() {
        int dark = BlendMode.OVERLAY.blend(0xFF404040, 0xFF404040);
        assertEquals(0xFF202020, dark);
        int bright = BlendMode.OVERLAY.blend(0xFFC0C0C0, 0xFFC0C0C0);
        assertEquals(0xFFE0E0E0, bright);
    }

    @Test
    void darkenAndLightenPickPerChannel() {
        assertEquals(0xFF102010, BlendMode.DARKEN.blend(0xFF104010, 0xFF802080));
        assertEquals(0xFF804080, BlendMode.LIGHTEN.blend(0xFF104010, 0xFF802080));
    }

    @Test
    void differenceIsAbsolute() {
        assertEquals(0xFF40007F, BlendMode.DIFFERENCE.blend(0xFF4080FF, 0xFF808080));
        assertEquals(0xFF808080, BlendMode.DIFFERENCE.blend(0xFF404040, 0xFFC0C0C0));
    }

    @Test
    void subtractClampsAtZero() {
        assertEquals(0xFF00007F, BlendMode.SUBTRACT.blend(0xFF4080FF, 0xFF808080));
    }

    @Test
    void hardLightKeysOffTheSource() {
        assertEquals(0xFF202020, BlendMode.HARD_LIGHT.blend(0xFF404040, 0xFF404040));
        assertEquals(0xFFA1A1A1, BlendMode.HARD_LIGHT.blend(0xFF404040, 0xFFC0C0C0));
    }

    @Test
    void softLightFollowsTheW3cCurve() {
        assertEquals(0xFF606060, BlendMode.SOFT_LIGHT.blend(0xFF808080, 0xFF404040));
        assertEquals(0xFF9B9B9B, BlendMode.SOFT_LIGHT.blend(0xFF808080, 0xFFC0C0C0));
        assertEquals(0xFF5F5F5F, BlendMode.SOFT_LIGHT.blend(0xFF3F3F3F, 0xFFC0C0C0));
    }

    @Test
    void hueTakesSourceHueWithDestinationSaturationAndLightness() {
        assertEquals(0xFF6868E7, BlendMode.HUE.blend(0xFFFF8080, 0xFF0000FF));
    }

    @Test
    void colorTakesSourceHueAndSaturationWithDestinationLightness() {
        assertEquals(0xFFD7D7FF, BlendMode.COLOR.blend(0xFF00FFFF, 0xFF4040C0));
    }

    @Test
    void graySourceDesaturatesUnderHue() {
        assertEquals(0xFF8E8E8E, BlendMode.HUE.blend(0xFFFF8080, 0xFF808080));
        assertEquals(0xFF404040, BlendMode.HUE.blend(0xFF404040, 0xFF0000FF));
    }

    @Test
    void colorMixesWithPartialAlpha() {
        assertEquals(0xFF6CEBFF, BlendMode.COLOR.blend(0xFF00FFFF, 0x804040C0));
    }
}
