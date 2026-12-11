package com.mervyn.veneer.atlas;

import com.mervyn.veneer.composite.BlendMode;
import com.mervyn.veneer.composite.Geometry;
import com.mervyn.veneer.composite.PixelMath;
import com.mojang.blaze3d.platform.NativeImage;
import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import net.minecraft.util.ExtraCodecs;
import net.minecraft.util.FastColor;
import net.minecraft.util.StringRepresentable;
import org.jetbrains.annotations.Nullable;

import java.util.List;
import java.util.Locale;
import java.util.Optional;
import java.util.Random;

public record Generate(Kind type, Optional<Integer> color, Optional<Integer> shade, List<ColorDefinition.Stop> stops,
                       Direction direction, long seed, int scale, Optional<Integer> width, Optional<Geometry.Offset> offset) {
    private static final List<ColorDefinition.Stop> BLACK_TO_WHITE =
            List.of(new ColorDefinition.Stop(0.0F, 0x000000), new ColorDefinition.Stop(1.0F, 0xFFFFFF));

    public static final Codec<Generate> CODEC = RecordCodecBuilder.create(instance -> instance.group(
            Kind.CODEC.fieldOf("type").forGetter(Generate::type),
            LayerDefinition.TINT_CODEC.optionalFieldOf("color").forGetter(Generate::color),
            LayerDefinition.TINT_CODEC.optionalFieldOf("shade").forGetter(Generate::shade),
            ExtraCodecs.nonEmptyList(ColorDefinition.Stop.CODEC.listOf()).optionalFieldOf("stops", BLACK_TO_WHITE)
                    .forGetter(Generate::stops),
            Direction.CODEC.optionalFieldOf("direction", Direction.VERTICAL).forGetter(Generate::direction),
            Codec.LONG.optionalFieldOf("seed", 0L).forGetter(Generate::seed),
            ExtraCodecs.POSITIVE_INT.optionalFieldOf("scale", 1).forGetter(Generate::scale),
            ExtraCodecs.NON_NEGATIVE_INT.optionalFieldOf("width").forGetter(Generate::width),
            Geometry.Offset.CODEC.optionalFieldOf("offset").forGetter(Generate::offset)
    ).apply(instance, Generate::new));

    public boolean readsBelow() {
        return type == Kind.OUTLINE || type == Kind.SHADOW;
    }

    public NativeImage render(int w, int h) {
        int[] table = ColorDefinition.table(stops);
        float[] grid = type == Kind.NOISE ? grid(w, h) : null;
        int light = color.orElse(type == Kind.BEVEL ? 0xFFFFFF : 0x000000);
        int dark = shade.orElse(0x000000);
        int strip = width.orElse(1);
        NativeImage image = new NativeImage(w, h, true);
        for (int y = 0; y < h; y++) {
            for (int x = 0; x < w; x++) {
                int argb = switch (type) {
                    case GRADIENT -> 0xFF000000 | abgrToRgb(table[Math.round(gradientAt(x, y, w, h) * 255.0F)]);
                    case NOISE -> 0xFF000000 | abgrToRgb(table[Math.round(noiseAt(grid, x, y, w, h) * 255.0F)]);
                    case BEVEL -> bevelAt(x, y, w, h, strip, light, dark);
                    default -> 0xFF000000 | light;
                };
                PixelMath.setArgb(image, x, y, argb);
            }
        }
        return image;
    }

    public void drawUnder(NativeImage dst, int yOffset, int w, int h, float opacity,
                          @Nullable NativeImage mask, boolean invertMask) {
        int reach = width.orElse(type == Kind.OUTLINE ? 1 : 0);
        Geometry.Offset shift = offset.orElse(type == Kind.SHADOW ? new Geometry.Offset(1, 1) : new Geometry.Offset(0, 0));
        int[] alpha = new int[w * h];
        for (int y = 0; y < h; y++) {
            for (int x = 0; x < w; x++) {
                alpha[y * w + x] = FastColor.ARGB32.alpha(PixelMath.argb(dst, x, yOffset + y));
            }
        }
        int rgb = color.orElse(0x000000);
        int abgr = PixelMath.pack(0, rgb & 0xFF, rgb >> 8 & 0xFF, rgb >> 16 & 0xFF);
        for (int y = 0; y < h; y++) {
            for (int x = 0; x < w; x++) {
                int strongest = 0;
                for (int dy = -reach; dy <= reach; dy++) {
                    int sy = y - shift.y() + dy;
                    if (sy < 0 || sy >= h) {
                        continue;
                    }
                    int spread = reach - Math.abs(dy);
                    for (int dx = -spread; dx <= spread; dx++) {
                        int sx = x - shift.x() + dx;
                        if (sx >= 0 && sx < w) {
                            strongest = Math.max(strongest, alpha[sy * w + sx]);
                        }
                    }
                }
                if (strongest == 0) {
                    continue;
                }
                int pixel = abgr | strongest << 24;
                if (mask != null) {
                    int maskPixel = PixelMath.swap(PixelMath.argb(mask, x * mask.getWidth() / w, y * mask.getHeight() / h));
                    pixel = PixelMath.applyMask(pixel, maskPixel, invertMask);
                }
                pixel = PixelMath.applyOpacity(pixel, opacity);
                int existing = PixelMath.swap(PixelMath.argb(dst, x, yOffset + y));
                PixelMath.setArgb(dst, x, yOffset + y, PixelMath.swap(BlendMode.NORMAL.blend(pixel, existing)));
            }
        }
    }

    private static int bevelAt(int x, int y, int w, int h, int strip, int light, int dark) {
        int fromLight = Math.min(x, y);
        int fromDark = Math.min(w - 1 - x, h - 1 - y);
        if (Math.min(fromLight, fromDark) >= strip) {
            return 0;
        }
        return 0xFF000000 | (fromLight <= fromDark ? light : dark);
    }

    private float gradientAt(int x, int y, int w, int h) {
        float u = (x + 0.5F) / w;
        float v = (y + 0.5F) / h;
        return switch (direction) {
            case VERTICAL -> v;
            case HORIZONTAL -> u;
            case DIAGONAL -> (u + v) / 2.0F;
            case RADIAL -> Math.min(1.0F, (float) Math.hypot(u - 0.5F, v - 0.5F) * 2.0F);
        };
    }

    private float[] grid(int w, int h) {
        int cellsX = Math.ceilDiv(w, scale);
        int cellsY = Math.ceilDiv(h, scale);
        float[] grid = new float[cellsX * cellsY];
        Random random = new Random(seed);
        for (int i = 0; i < grid.length; i++) {
            grid[i] = random.nextFloat();
        }
        return grid;
    }

    // value noise that wraps at the sprite edges, so it tiles on blocks
    private float noiseAt(float[] grid, int x, int y, int w, int h) {
        int cellsX = Math.ceilDiv(w, scale);
        int cellsY = Math.ceilDiv(h, scale);
        float gx = (float) x / scale;
        float gy = (float) y / scale;
        int x0 = (int) gx;
        int y0 = (int) gy;
        float tx = smooth(gx - x0);
        float ty = smooth(gy - y0);
        int x1 = (x0 + 1) % cellsX;
        int y1 = (y0 + 1) % cellsY;
        float top = grid[y0 * cellsX + x0] * (1 - tx) + grid[y0 * cellsX + x1] * tx;
        float bottom = grid[y1 * cellsX + x0] * (1 - tx) + grid[y1 * cellsX + x1] * tx;
        return top * (1 - ty) + bottom * ty;
    }

    private static float smooth(float t) {
        return t * t * (3 - 2 * t);
    }

    private static int abgrToRgb(int bgr) {
        return (bgr & 0xFF) << 16 | bgr & 0xFF00 | bgr >> 16 & 0xFF;
    }

    public enum Kind implements StringRepresentable {
        SOLID,
        GRADIENT,
        NOISE,
        OUTLINE,
        SHADOW,
        BEVEL;

        static final Codec<Kind> CODEC = StringRepresentable.fromEnum(Kind::values);

        @Override
        public String getSerializedName() {
            return name().toLowerCase(Locale.ROOT);
        }
    }

    public enum Direction implements StringRepresentable {
        VERTICAL,
        HORIZONTAL,
        DIAGONAL,
        RADIAL;

        static final Codec<Direction> CODEC = StringRepresentable.fromEnum(Direction::values);

        @Override
        public String getSerializedName() {
            return name().toLowerCase(Locale.ROOT);
        }
    }
}
