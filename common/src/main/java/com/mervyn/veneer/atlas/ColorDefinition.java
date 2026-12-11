package com.mervyn.veneer.atlas;

import com.mervyn.veneer.composite.ColorOps;
import com.mojang.datafixers.util.Either;
import com.mojang.serialization.Codec;
import com.mojang.serialization.DataResult;
import com.mojang.serialization.MapCodec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.ExtraCodecs;

import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.function.Function;
import java.util.function.UnaryOperator;
import java.util.stream.Stream;

public record ColorDefinition(Optional<Palette> palette, Optional<Gradient> gradientMap, Optional<ColorOps.Hsv> hsv,
                              Optional<Levels> levels, Optional<Float> contrast, Optional<Integer> posterize,
                              Optional<ColorOps.Dither> dither) {
    public static final ColorDefinition NONE = new ColorDefinition(Optional.empty(), Optional.empty(), Optional.empty(),
            Optional.empty(), Optional.empty(), Optional.empty(), Optional.empty());

    private static final Codec<ColorOps.Hsv> HSV_CODEC = RecordCodecBuilder.create(instance -> instance.group(
            Codec.FLOAT.optionalFieldOf("hue", 0.0F).forGetter(ColorOps.Hsv::hue),
            Codec.floatRange(0.0F, Float.MAX_VALUE).optionalFieldOf("saturation", 1.0F).forGetter(ColorOps.Hsv::saturation),
            Codec.floatRange(0.0F, Float.MAX_VALUE).optionalFieldOf("value", 1.0F).forGetter(ColorOps.Hsv::value)
    ).apply(instance, ColorOps.Hsv::new));

    private static final Codec<ColorOps.Dither> DITHER_CODEC = RecordCodecBuilder.create(instance -> instance.group(
            Codec.intRange(2, 256).fieldOf("levels").forGetter(ColorOps.Dither::levels),
            Codec.INT.validate(size -> size == 2 || size == 4 || size == 8
                            ? DataResult.success(size)
                            : DataResult.error(() -> "dither matrix has to be 2, 4 or 8, got " + size))
                    .optionalFieldOf("matrix", 4).forGetter(ColorOps.Dither::matrix)
    ).apply(instance, ColorOps.Dither::new));

    public static final MapCodec<ColorDefinition> CODEC = codec(ResourceLocation.CODEC);

    static MapCodec<ColorDefinition> codec(Codec<ResourceLocation> textureCodec) {
        return RecordCodecBuilder.mapCodec(instance -> instance.group(
                Palette.codec(textureCodec).optionalFieldOf("palette").forGetter(ColorDefinition::palette),
                Gradient.codec(textureCodec).optionalFieldOf("gradient_map").forGetter(ColorDefinition::gradientMap),
                HSV_CODEC.optionalFieldOf("hsv").forGetter(ColorDefinition::hsv),
                Levels.CODEC.optionalFieldOf("levels").forGetter(ColorDefinition::levels),
                Codec.floatRange(0.0F, Float.MAX_VALUE).optionalFieldOf("contrast").forGetter(ColorDefinition::contrast),
                Codec.intRange(2, 256).optionalFieldOf("posterize").forGetter(ColorDefinition::posterize),
                DITHER_CODEC.optionalFieldOf("dither").forGetter(ColorDefinition::dither)
        ).apply(instance, ColorDefinition::new));
    }

    ColorDefinition mapTextures(UnaryOperator<ResourceLocation> mapper) {
        return new ColorDefinition(palette.map(palette -> new Palette(mapper.apply(palette.key()), mapper.apply(palette.target()))),
                gradientMap.map(gradient -> new Gradient(gradient.texture().map(mapper), gradient.stops())), hsv, levels, contrast, posterize, dither);
    }

    public List<ResourceLocation> textures() {
        return Stream.concat(
                palette.stream().flatMap(palette -> Stream.of(palette.key(), palette.target())),
                gradientMap.flatMap(Gradient::texture).stream()).toList();
    }

    public DataResult<ColorOps> resolve(Function<ResourceLocation, Pixels> pixels) {
        Map<Integer, Integer> paletteMap = null;
        if (palette.isPresent()) {
            Pixels key = pixels.apply(palette.get().key());
            Pixels target = pixels.apply(palette.get().target());
            if (key.abgr().length != target.abgr().length) {
                return DataResult.error(() -> "Palette " + palette.get().key() + " and " + palette.get().target()
                        + " have different sizes");
            }
            paletteMap = new HashMap<>();
            for (int i = 0; i < key.abgr().length; i++) {
                if (key.abgr()[i] >>> 24 != 0) {
                    paletteMap.putIfAbsent(key.abgr()[i] & 0xFFFFFF, target.abgr()[i] & 0xFFFFFF);
                }
            }
        }

        int[] table = null;
        if (gradientMap.isPresent()) {
            Gradient gradient = gradientMap.get();
            if (gradient.texture().isPresent()) {
                Pixels row = pixels.apply(gradient.texture().get());
                float[] at = new float[row.width()];
                int[] bgr = new int[row.width()];
                for (int x = 0; x < row.width(); x++) {
                    at[x] = row.width() == 1 ? 0.0F : x / (row.width() - 1.0F);
                    bgr[x] = row.abgr()[x] & 0xFFFFFF;
                }
                table = ColorOps.gradientTable(at, bgr);
            } else {
                table = table(gradient.stops());
            }
        }
        int[] curve = levels.isEmpty() && contrast.isEmpty() && posterize.isEmpty() ? null
                : levels.orElse(Levels.NONE).curve(contrast.orElse(1.0F), posterize.orElse(256));
        return DataResult.success(new ColorOps(paletteMap, table, hsv.orElse(null), curve, dither.orElse(null)));
    }

    static int[] table(List<Stop> unsorted) {
        List<Stop> stops = unsorted.stream().sorted(Comparator.comparingDouble(Stop::at)).toList();
        float[] at = new float[stops.size()];
        int[] bgr = new int[stops.size()];
        for (int i = 0; i < stops.size(); i++) {
            at[i] = stops.get(i).at();
            int rgb = stops.get(i).color();
            bgr[i] = (rgb & 0xFF) << 16 | rgb & 0xFF00 | rgb >> 16 & 0xFF;
        }
        return ColorOps.gradientTable(at, bgr);
    }

    public record Levels(int inBlack, int inWhite, float gamma, int outBlack, int outWhite) {
        static final Levels NONE = new Levels(0, 255, 1.0F, 0, 255);
        private static final Codec<List<Integer>> RANGE = Codec.intRange(0, 255).listOf().validate(range -> range.size() == 2
                ? DataResult.success(range)
                : DataResult.error(() -> "expected [low, high] from 0 to 255, got " + range));

        static final Codec<Levels> CODEC = RecordCodecBuilder.<Levels>create(instance -> instance.group(
                RANGE.optionalFieldOf("input", List.of(0, 255)).forGetter(levels -> List.of(levels.inBlack, levels.inWhite)),
                Codec.floatRange(0.01F, 10.0F).optionalFieldOf("gamma", 1.0F).forGetter(Levels::gamma),
                RANGE.optionalFieldOf("output", List.of(0, 255)).forGetter(levels -> List.of(levels.outBlack, levels.outWhite))
        ).apply(instance, (input, gamma, output) -> new Levels(input.get(0), input.get(1), gamma, output.get(0), output.get(1))))
                .validate(levels -> levels.inBlack < levels.inWhite
                        ? DataResult.success(levels)
                        : DataResult.error(() -> "levels input low has to be below high"));

        int[] curve(float contrast, int posterize) {
            return ColorOps.curve(inBlack, inWhite, gamma, outBlack, outWhite, contrast, posterize);
        }
    }

    public record Pixels(int width, int[] abgr) {
    }

    public record Palette(ResourceLocation key, ResourceLocation target) {
        static Codec<Palette> codec(Codec<ResourceLocation> textureCodec) {
            return RecordCodecBuilder.create(instance -> instance.group(
                    textureCodec.fieldOf("key").forGetter(Palette::key),
                    textureCodec.fieldOf("target").forGetter(Palette::target)
            ).apply(instance, Palette::new));
        }
    }

    public record Stop(float at, int color) {
        static final Codec<Stop> CODEC = RecordCodecBuilder.create(instance -> instance.group(
                Codec.floatRange(0.0F, 1.0F).fieldOf("at").forGetter(Stop::at),
                LayerDefinition.TINT_CODEC.fieldOf("color").forGetter(Stop::color)
        ).apply(instance, Stop::new));
    }

    public record Gradient(Optional<ResourceLocation> texture, List<Stop> stops) {
        static Codec<Gradient> codec(Codec<ResourceLocation> textureCodec) {
            return Codec.either(textureCodec, ExtraCodecs.nonEmptyList(Stop.CODEC.listOf()))
                    .xmap(either -> either.map(texture -> new Gradient(Optional.of(texture), List.of()),
                                    stops -> new Gradient(Optional.empty(), stops)),
                            gradient -> gradient.texture().<Either<ResourceLocation, List<Stop>>>map(Either::left)
                                    .orElseGet(() -> Either.right(gradient.stops())));
        }
    }
}
