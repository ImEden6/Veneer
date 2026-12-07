package com.mervyn.veneer.composite;

import com.mojang.blaze3d.platform.NativeImage;
import com.mojang.serialization.Codec;
import com.mojang.serialization.DataResult;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import net.minecraft.util.ExtraCodecs;
import net.minecraft.util.StringRepresentable;

import java.util.Locale;
import java.util.Optional;
import java.util.Random;

public record Animate(Kind kind, Optional<Integer> frames, int frametime, boolean interpolate, int dx, int dy,
                      Channel channel, float min, float max, long seed) {
    private static final int DEFAULT_FRAMES = 16;

    public static final Codec<Animate> CODEC = RecordCodecBuilder.<Animate>create(instance -> instance.group(
            Kind.CODEC.fieldOf("type").forGetter(Animate::kind),
            ExtraCodecs.POSITIVE_INT.optionalFieldOf("frames").forGetter(Animate::frames),
            ExtraCodecs.POSITIVE_INT.optionalFieldOf("frametime", 1).forGetter(Animate::frametime),
            Codec.BOOL.optionalFieldOf("interpolate", false).forGetter(Animate::interpolate),
            Codec.INT.optionalFieldOf("dx", 0).forGetter(Animate::dx),
            Codec.INT.optionalFieldOf("dy", 0).forGetter(Animate::dy),
            Channel.CODEC.optionalFieldOf("channel", Channel.OPACITY).forGetter(Animate::channel),
            Codec.floatRange(0.0F, Float.MAX_VALUE).optionalFieldOf("min", 0.0F).forGetter(Animate::min),
            Codec.floatRange(0.0F, Float.MAX_VALUE).optionalFieldOf("max", 1.0F).forGetter(Animate::max),
            Codec.LONG.optionalFieldOf("seed", 0L).forGetter(Animate::seed)
    ).apply(instance, Animate::new)).validate(animate -> animate.kind == Kind.SCROLL && animate.dx == 0 && animate.dy == 0
            ? DataResult.error(() -> "scroll needs dx or dy")
            : DataResult.success(animate));

    public int frameCount(int width, int height) {
        if (frames.isPresent()) {
            return frames.get();
        }
        if (kind != Kind.SCROLL) {
            return DEFAULT_FRAMES;
        }
        int loopX = dx == 0 ? 1 : width / gcd(width, Math.abs(dx));
        int loopY = dy == 0 ? 1 : height / gcd(height, Math.abs(dy));
        return loopX / gcd(loopX, loopY) * loopY;
    }

    public boolean movesPixels() {
        return kind == Kind.SCROLL;
    }

    public NativeImage strip(NativeImage frame, int count, int layerWidth, int layerHeight) {
        int w = frame.getWidth();
        int h = frame.getHeight();
        float[] values = values(count);
        NativeImage strip = new NativeImage(w, h * count, true);
        for (int i = 0; i < count; i++) {
            int shiftX = Math.round((float) i * dx * w / layerWidth);
            int shiftY = Math.round((float) i * dy * h / layerHeight);
            for (int y = 0; y < h; y++) {
                for (int x = 0; x < w; x++) {
                    int argb = switch (kind) {
                        case SCROLL -> PixelMath.argb(frame, Math.floorMod(x - shiftX, w), Math.floorMod(y - shiftY, h));
                        case PULSE, FLICKER -> channel.apply(PixelMath.argb(frame, x, y), values[i]);
                    };
                    PixelMath.setArgb(strip, x, i * h + y, argb);
                }
            }
        }
        return strip;
    }

    float[] values(int count) {
        float[] values = new float[count];
        Random random = new Random(seed);
        for (int i = 0; i < count; i++) {
            float t = switch (kind) {
                case SCROLL -> 1.0F;
                case PULSE -> (1.0F - (float) Math.cos(2.0 * Math.PI * i / count)) / 2.0F;
                case FLICKER -> random.nextFloat();
            };
            values[i] = min + (max - min) * t;
        }
        return values;
    }

    private static int gcd(int a, int b) {
        return b == 0 ? a : gcd(b, a % b);
    }

    public enum Kind implements StringRepresentable {
        SCROLL,
        PULSE,
        FLICKER;

        static final Codec<Kind> CODEC = StringRepresentable.fromEnum(Kind::values);

        @Override
        public String getSerializedName() {
            return name().toLowerCase(Locale.ROOT);
        }
    }

    public enum Channel implements StringRepresentable {
        OPACITY,
        BRIGHTNESS;

        static final Codec<Channel> CODEC = StringRepresentable.fromEnum(Channel::values);

        int apply(int argb, float value) {
            if (this == OPACITY) {
                return PixelMath.applyOpacity(argb, Math.min(1.0F, value));
            }
            int r = Math.min(255, Math.round((argb >> 16 & 0xFF) * value));
            int g = Math.min(255, Math.round((argb >> 8 & 0xFF) * value));
            int b = Math.min(255, Math.round((argb & 0xFF) * value));
            return argb & 0xFF000000 | r << 16 | g << 8 | b;
        }

        @Override
        public String getSerializedName() {
            return name().toLowerCase(Locale.ROOT);
        }
    }
}
