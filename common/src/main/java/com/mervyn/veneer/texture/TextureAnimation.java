package com.mervyn.veneer.texture;

import com.mervyn.veneer.composite.PixelMath;
import com.mojang.blaze3d.platform.NativeImage;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.textures.GpuTexture;
import net.minecraft.client.resources.metadata.animation.AnimationMetadataSection;
import org.jetbrains.annotations.Nullable;

import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.io.InputStream;

public final class TextureAnimation implements AutoCloseable {
    private final NativeImage strip;
    private final int width;
    private final int height;
    private final int[] indices;
    private final int[] times;
    private final boolean interpolate;
    @Nullable
    private NativeImage blend;
    private int current;
    private int ticks;

    public TextureAnimation(NativeImage strip, int width, int height, AnimationMetadataSection metadata) {
        this.strip = strip;
        this.width = width;
        this.height = height;
        int count = strip.getHeight() / height;
        if (count == 0) {
            throw new IllegalArgumentException("strip is shorter than one " + width + "x" + height + " frame");
        }
        int[][] frames = metadata.frames()
                .map(list -> list.stream()
                        .filter(frame -> frame.index() >= 0 && frame.index() < count)
                        .map(frame -> new int[]{frame.index(), Math.max(1, frame.timeOr(metadata.defaultFrameTime()))})
                        .toArray(int[][]::new))
                .filter(list -> list.length > 0)
                .orElseGet(() -> {
                    int[][] all = new int[count][];
                    for (int i = 0; i < count; i++) {
                        all[i] = new int[]{i, Math.max(1, metadata.defaultFrameTime())};
                    }
                    return all;
                });
        indices = new int[frames.length];
        times = new int[frames.length];
        for (int i = 0; i < frames.length; i++) {
            indices[i] = frames[i][0];
            times[i] = frames[i][1];
        }
        interpolate = metadata.interpolatedFrames() && frames.length > 1;
    }

    public static TextureAnimation load(StandaloneTextures.Animation animation) throws IOException {
        NativeImage strip;
        try (InputStream stream = new ByteArrayInputStream(animation.png())) {
            strip = NativeImage.read(stream);
        }
        try {
            return new TextureAnimation(strip, animation.frameWidth(), animation.frameHeight(), animation.metadata());
        } catch (RuntimeException e) {
            strip.close();
            throw e;
        }
    }

    public boolean fits(GpuTexture texture) {
        return texture.getWidth(0) == width && texture.getHeight(0) == height;
    }

    public void tick(GpuTexture texture) {
        boolean changed = step();
        if (interpolate || changed) {
            show(texture);
        }
    }

    public void show(GpuTexture texture) {
        if (interpolate) {
            upload(texture, blended(), 0);
        } else {
            upload(texture, strip, frame() * height);
        }
    }

    boolean step() {
        if (++ticks < times[current]) {
            return false;
        }
        ticks = 0;
        current = (current + 1) % indices.length;
        return true;
    }

    int frame() {
        return indices[current];
    }

    int nextFrame() {
        return indices[(current + 1) % indices.length];
    }

    float progress() {
        return (float) ticks / times[current];
    }

    NativeImage blended() {
        if (blend == null) {
            blend = new NativeImage(width, height, false);
        }
        float t = progress();
        int from = frame() * height;
        int to = nextFrame() * height;
        for (int y = 0; y < height; y++) {
            for (int x = 0; x < width; x++) {
                blend.setPixel(x, y, PixelMath.lerpChannelsIndependent(strip.getPixel(x, from + y), strip.getPixel(x, to + y), t));
            }
        }
        return blend;
    }

    private void upload(GpuTexture texture, NativeImage source, int sourceY) {
        RenderSystem.getDevice().createCommandEncoder().writeToTexture(texture, source, 0, 0, 0, 0, width, height, 0, sourceY);
    }

    @Override
    public void close() {
        strip.close();
        if (blend != null) {
            blend.close();
        }
    }
}
