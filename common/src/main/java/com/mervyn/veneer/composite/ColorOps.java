package com.mervyn.veneer.composite;

import org.jetbrains.annotations.Nullable;

import java.awt.Color;
import java.util.Map;

public record ColorOps(@Nullable Map<Integer, Integer> palette, int @Nullable [] gradient, @Nullable Hsv hsv,
                       int @Nullable [] curve, @Nullable Dither dither) {
    public static final ColorOps NONE = new ColorOps(null, null, null, null, null);

    public boolean isNone() {
        return palette == null && gradient == null && hsv == null && curve == null && dither == null;
    }

    public int apply(int abgr, int x, int y) {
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
        if (curve != null) {
            bgr = curve[bgr >> 16 & 0xFF] << 16 | curve[bgr >> 8 & 0xFF] << 8 | curve[bgr & 0xFF];
        }
        if (dither != null) {
            bgr = dither.apply(bgr, x, y);
        }
        return alpha | bgr;
    }

    public static int[] curve(int inBlack, int inWhite, float gamma, int outBlack, int outWhite, float contrast,
                              int posterize) {
        int[] curve = new int[256];
        for (int i = 0; i < 256; i++) {
            float t = Math.clamp((i - inBlack) / (float) (inWhite - inBlack), 0.0F, 1.0F);
            t = (float) Math.pow(t, 1.0 / gamma);
            t = (outBlack + t * (outWhite - outBlack)) / 255.0F;
            t = Math.clamp((t - 0.5F) * contrast + 0.5F, 0.0F, 1.0F);
            t = Math.min(posterize - 1, (int) (t * posterize)) / (posterize - 1.0F);
            curve[i] = Math.round(t * 255.0F);
        }
        return curve;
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

    public record Dither(int levels, int matrix) {
        int apply(int bgr, int x, int y) {
            float threshold = (bayer(x, y) + 0.5F) / (matrix * matrix);
            return quantize(PixelMath.blue(bgr), threshold) << 16 | quantize(PixelMath.green(bgr), threshold) << 8
                    | quantize(PixelMath.red(bgr), threshold);
        }

        private int quantize(int channel, float threshold) {
            int step = (int) Math.floor(channel / 255.0F * (levels - 1) + threshold);
            return Math.round(Math.min(step, levels - 1) * 255.0F / (levels - 1));
        }

        private int bayer(int x, int y) {
            int value = 0;
            for (int bit = 1; bit < matrix; bit <<= 1) {
                int xBit = x / bit & 1;
                int yBit = y / bit & 1;
                value = value << 2 | (xBit ^ yBit) << 1 | yBit;
            }
            return value;
        }
    }
}
