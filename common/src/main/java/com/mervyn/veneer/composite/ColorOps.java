package com.mervyn.veneer.composite;

import org.jetbrains.annotations.Nullable;

import java.awt.Color;
import java.util.Map;

public record ColorOps(@Nullable Map<Integer, Integer> palette, int @Nullable [] gradient, @Nullable Hsv hsv) {
    public static final ColorOps NONE = new ColorOps(null, null, null);

    public boolean isNone() {
        return palette == null && gradient == null && hsv == null;
    }

    public int apply(int abgr) {
        if (PixelMath.alpha(abgr) == 0) {
            return abgr;
        }
        int alpha = abgr & 0xFF000000;
        int bgr = abgr & 0xFFFFFF;
        if (palette != null) {
            bgr = palette.getOrDefault(bgr, bgr);
        }
        if (gradient != null) {
            bgr = gradient[luminance(bgr)];
        }
        if (hsv != null) {
            bgr = hsv.apply(bgr);
        }
        return alpha | bgr;
    }

    public static int luminance(int bgr) {
        return Math.round(0.2126F * PixelMath.red(bgr) + 0.7152F * PixelMath.green(bgr) + 0.0722F * PixelMath.blue(bgr));
    }

    public static int[] gradientTable(float[] at, int[] bgr) {
        int[] table = new int[256];
        for (int i = 0; i < 256; i++) {
            float t = i / 255.0F;
            int upper = 0;
            while (upper < at.length && at[upper] < t) {
                upper++;
            }
            if (upper == 0) {
                table[i] = bgr[0];
            } else if (upper == at.length) {
                table[i] = bgr[at.length - 1];
            } else {
                float span = at[upper] - at[upper - 1];
                float weight = span <= 0.0F ? 1.0F : (t - at[upper - 1]) / span;
                table[i] = PixelMath.lerpChannelsIndependent(bgr[upper - 1], bgr[upper], weight) & 0xFFFFFF;
            }
        }
        return table;
    }

    public record Hsv(float hue, float saturation, float value) {
        int apply(int bgr) {
            float[] hsb = Color.RGBtoHSB(PixelMath.red(bgr), PixelMath.green(bgr), PixelMath.blue(bgr), null);
            float hue = hsb[0] + this.hue / 360.0F;
            float saturation = Math.min(1.0F, hsb[1] * this.saturation);
            float value = Math.min(1.0F, hsb[2] * this.value);
            int rgb = Color.HSBtoRGB(hue - (float) Math.floor(hue), saturation, value);
            return PixelMath.pack(0, rgb & 0xFF, rgb >> 8 & 0xFF, rgb >> 16 & 0xFF);
        }
    }
}
