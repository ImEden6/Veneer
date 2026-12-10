package com.mervyn.veneer.texture;

import com.mervyn.veneer.composite.PixelMath;
import com.mojang.blaze3d.platform.NativeImage;
import net.minecraft.client.resources.metadata.animation.AnimationMetadataSection;
import org.jetbrains.annotations.Nullable;

import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.util.ArrayList;
import java.util.List;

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
        List<int[]> listed = new ArrayList<>();
        metadata.forEachFrame((index, time) -> {
            if (index >= 0 && index < count) {
                listed.add(new int[]{index, Math.max(1, time)});
            }
        });
        if (listed.isEmpty()) {
            for (int i = 0; i < count; i++) {
                listed.add(new int[]{i, Math.max(1, metadata.getDefaultFrameTime())});
            }
        }
        int[][] frames = listed.toArray(int[][]::new);
        indices = new int[frames.length];
        times = new int[frames.length];
        for (int i = 0; i < frames.length; i++) {
            indices[i] = frames[i][0];
            times[i] = frames[i][1];
        }
        interpolate = metadata.isInterpolatedFrames() && frames.length > 1;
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

    public boolean fits(NativeImage image) {
        return image.getWidth() == width && image.getHeight() == height;
    }

    public void tick(boolean blur, boolean clamp) {
        boolean changed = step();
        if (interpolate || changed) {
            show(blur, clamp);
        }
    }

    public void show(boolean blur, boolean clamp) {
        if (interpolate) {
            blended().upload(0, 0, 0, 0, 0, width, height, blur, clamp);
        } else {
            strip.upload(0, 0, 0, 0, frame() * height, width, height, blur, clamp);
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
                PixelMath.setArgb(blend, x, y, PixelMath.lerpChannelsIndependent(PixelMath.argb(strip, x, from + y), PixelMath.argb(strip, x, to + y), t));
            }
        }
        return blend;
    }

    @Override
    public void close() {
        strip.close();
        if (blend != null) {
            blend.close();
        }
    }
}
