package com.mervyn.veneer.composite;

import com.mojang.blaze3d.platform.NativeImage;
import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import net.minecraft.util.ExtraCodecs;

public record NormalFromHeight(float strength) {
    public static final Codec<NormalFromHeight> CODEC = RecordCodecBuilder.create(instance -> instance.group(
            ExtraCodecs.POSITIVE_FLOAT.optionalFieldOf("strength", 1.0F).forGetter(NormalFromHeight::strength)
    ).apply(instance, NormalFromHeight::new));

    public NativeImage strip(NativeImage albedo, int frameWidth, int frameHeight, Geometry geometry) {
        int rx = geometry.region().map(Geometry.Region::x).orElse(0);
        int ry = geometry.region().map(Geometry.Region::y).orElse(0);
        int w = geometry.width(frameWidth);
        int h = geometry.height(frameHeight);
        NativeImage normals = new NativeImage(albedo.getWidth(), albedo.getHeight(), true);
        normals.fillRect(0, 0, normals.getWidth(), normals.getHeight(), PixelMath.swap(PixelMath.swap(PbrType.NORMAL.neutralAbgr())));
        float[] height = new float[w * h];
        for (int top = 0; top + frameHeight <= albedo.getHeight(); top += frameHeight) {
            for (int y = 0; y < h; y++) {
                for (int x = 0; x < w; x++) {
                    height[y * w + x] = ColorOps.luminance(PixelMath.swap(PixelMath.argb(albedo, rx + x, top + ry + y))) / 255.0F;
                }
            }
            for (int y = 0; y < h; y++) {
                for (int x = 0; x < w; x++) {
                    int l = Math.floorMod(x - 1, w);
                    int r = (x + 1) % w;
                    int u = Math.floorMod(y - 1, h) * w;
                    int d = (y + 1) % h * w;
                    int row = y * w;
                    float gx = height[u + r] + 2 * height[row + r] + height[d + r]
                            - height[u + l] - 2 * height[row + l] - height[d + l];
                    float gy = height[d + l] + 2 * height[d + x] + height[d + r]
                            - height[u + l] - 2 * height[u + x] - height[u + r];
                    float nx = -gx * strength / 8.0F;
                    float ny = gy * strength / 8.0F;
                    float scale = 1.0F / (float) Math.sqrt(nx * nx + ny * ny + 1.0F);
                    int abgr = PixelMath.pack(Math.round(height[row + x] * 255.0F), 255, channel(ny * scale), channel(nx * scale));
                    PixelMath.setArgb(normals, rx + x, top + ry + y, PixelMath.swap(abgr));
                }
            }
        }
        return normals;
    }

    private static int channel(float component) {
        return Math.round(component * 127.5F + 127.5F);
    }
}
