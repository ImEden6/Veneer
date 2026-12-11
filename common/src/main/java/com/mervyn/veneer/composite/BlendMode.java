package com.mervyn.veneer.composite;

import net.minecraft.util.Mth;
import net.minecraft.util.StringRepresentable;

import java.util.Locale;

public enum BlendMode implements StringRepresentable {
    NORMAL,
    MULTIPLY,
    ADD,
    SCREEN,
    OVERLAY,
    DARKEN,
    LIGHTEN,
    DIFFERENCE,
    SUBTRACT,
    SOFT_LIGHT,
    HARD_LIGHT,
    HUE,
    COLOR;

    public static final StringRepresentable.EnumCodec<BlendMode> CODEC = StringRepresentable.fromEnum(BlendMode::values);

    public int blend(int dstAbgr, int srcAbgr) {
        int srcAlpha = PixelMath.alpha(srcAbgr);
        if (srcAlpha == 0) {
            return dstAbgr;
        }
        int dstAlpha = PixelMath.alpha(dstAbgr);
        if (dstAlpha == 0) {
            return this == MULTIPLY ? 0 : srcAbgr;
        }

        float srcA = srcAlpha / 255.0F;
        float dstWeight = dstAlpha / 255.0F * (1.0F - srcA);
        float outA = srcA + dstWeight;
        int hsl = this == HUE || this == COLOR ? nonSeparable(dstAbgr, srcAbgr) : 0;

        return PixelMath.pack(
                toByte(outA),
                composite(PixelMath.blue(dstAbgr), PixelMath.blue(srcAbgr), PixelMath.blue(hsl), srcA, dstWeight, outA),
                composite(PixelMath.green(dstAbgr), PixelMath.green(srcAbgr), PixelMath.green(hsl), srcA, dstWeight, outA),
                composite(PixelMath.red(dstAbgr), PixelMath.red(srcAbgr), PixelMath.red(hsl), srcA, dstWeight, outA));
    }

    private int composite(int dst, int src, int hsl, float srcA, float dstWeight, float outA) {
        float d = dst / 255.0F;
        float s = src / 255.0F;
        float mixed = switch (this) {
            case NORMAL -> s;
            case MULTIPLY -> d * s;
            case ADD -> Math.min(d + s, 1.0F);
            case SCREEN -> d + s - d * s;
            case OVERLAY -> d < 0.5F ? 2.0F * d * s : 1.0F - 2.0F * (1.0F - d) * (1.0F - s);
            case DARKEN -> Math.min(d, s);
            case LIGHTEN -> Math.max(d, s);
            case DIFFERENCE -> Math.abs(d - s);
            case SUBTRACT -> Math.max(d - s, 0.0F);
            case SOFT_LIGHT -> s <= 0.5F ? d - (1.0F - 2.0F * s) * d * (1.0F - d)
                    : d + (2.0F * s - 1.0F) * ((d <= 0.25F ? ((16.0F * d - 12.0F) * d + 4.0F) * d : (float) Math.sqrt(d)) - d);
            case HARD_LIGHT -> s < 0.5F ? 2.0F * d * s : 1.0F - 2.0F * (1.0F - d) * (1.0F - s);
            case HUE, COLOR -> hsl / 255.0F;
        };
        return toByte((mixed * srcA + d * dstWeight) / outA);
    }

    private int nonSeparable(int dstAbgr, int srcAbgr) {
        float sr = PixelMath.red(srcAbgr) / 255.0F;
        float sg = PixelMath.green(srcAbgr) / 255.0F;
        float sb = PixelMath.blue(srcAbgr) / 255.0F;
        float dr = PixelMath.red(dstAbgr) / 255.0F;
        float dg = PixelMath.green(dstAbgr) / 255.0F;
        float db = PixelMath.blue(dstAbgr) / 255.0F;
        float saturation = this == COLOR ? saturation(sr, sg, sb) : saturation(dr, dg, db);
        return fromHsl(hue(sr, sg, sb), saturation, lightness(dr, dg, db));
    }

    private static float lightness(float r, float g, float b) {
        return (Math.max(r, Math.max(g, b)) + Math.min(r, Math.min(g, b))) / 2.0F;
    }

    private static float saturation(float r, float g, float b) {
        float range = Math.max(r, Math.max(g, b)) - Math.min(r, Math.min(g, b));
        return range == 0.0F ? 0.0F : range / (1.0F - Math.abs(2.0F * lightness(r, g, b) - 1.0F));
    }

    private static float hue(float r, float g, float b) {
        float max = Math.max(r, Math.max(g, b));
        float range = max - Math.min(r, Math.min(g, b));
        if (range == 0.0F) {
            return 0.0F;
        }
        float sector = max == r ? (g - b) / range : max == g ? (b - r) / range + 2.0F : (r - g) / range + 4.0F;
        return sector < 0.0F ? sector * 60.0F + 360.0F : sector * 60.0F;
    }

    private static int fromHsl(float hue, float saturation, float lightness) {
        float chroma = saturation * Math.min(lightness, 1.0F - lightness);
        return PixelMath.pack(0,
                toByte(lightness - chroma * hslFactor(8.0F, hue)),
                toByte(lightness - chroma * hslFactor(4.0F, hue)),
                toByte(lightness - chroma * hslFactor(0.0F, hue)));
    }

    private static float hslFactor(float offset, float hue) {
        float k = (offset + hue / 30.0F) % 12.0F;
        return Math.max(-1.0F, Math.min(1.0F, Math.min(k - 3.0F, 9.0F - k)));
    }

    private static int toByte(float value) {
        return Mth.clamp(Math.round(value * 255.0F), 0, 255);
    }

    @Override
    public String getSerializedName() {
        return name().toLowerCase(Locale.ROOT);
    }
}
