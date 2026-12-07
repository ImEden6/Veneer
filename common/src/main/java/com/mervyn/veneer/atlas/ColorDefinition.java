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
import java.util.stream.Stream;

public record ColorDefinition(Optional<Palette> palette, Optional<Gradient> gradientMap, Optional<ColorOps.Hsv> hsv) {
    public static final ColorDefinition NONE = new ColorDefinition(Optional.empty(), Optional.empty(), Optional.empty());

    private static final Codec<ColorOps.Hsv> HSV_CODEC = RecordCodecBuilder.create(instance -> instance.group(
            Codec.FLOAT.optionalFieldOf("hue", 0.0F).forGetter(ColorOps.Hsv::hue),
            Codec.floatRange(0.0F, Float.MAX_VALUE).optionalFieldOf("saturation", 1.0F).forGetter(ColorOps.Hsv::saturation),
            Codec.floatRange(0.0F, Float.MAX_VALUE).optionalFieldOf("value", 1.0F).forGetter(ColorOps.Hsv::value)
    ).apply(instance, ColorOps.Hsv::new));

    public static final MapCodec<ColorDefinition> CODEC = RecordCodecBuilder.mapCodec(instance -> instance.group(
            Palette.CODEC.optionalFieldOf("palette").forGetter(ColorDefinition::palette),
            Gradient.CODEC.optionalFieldOf("gradient_map").forGetter(ColorDefinition::gradientMap),
            HSV_CODEC.optionalFieldOf("hsv").forGetter(ColorDefinition::hsv)
    ).apply(instance, ColorDefinition::new));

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
        return DataResult.success(new ColorOps(paletteMap, table, hsv.orElse(null)));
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

    public record Pixels(int width, int[] abgr) {
    }

    public record Palette(ResourceLocation key, ResourceLocation target) {
        static final Codec<Palette> CODEC = RecordCodecBuilder.create(instance -> instance.group(
                ResourceLocation.CODEC.fieldOf("key").forGetter(Palette::key),
                ResourceLocation.CODEC.fieldOf("target").forGetter(Palette::target)
        ).apply(instance, Palette::new));
    }

    public record Stop(float at, int color) {
        static final Codec<Stop> CODEC = RecordCodecBuilder.create(instance -> instance.group(
                Codec.floatRange(0.0F, 1.0F).fieldOf("at").forGetter(Stop::at),
                LayerDefinition.TINT_CODEC.fieldOf("color").forGetter(Stop::color)
        ).apply(instance, Stop::new));
    }

    public record Gradient(Optional<ResourceLocation> texture, List<Stop> stops) {
        static final Codec<Gradient> CODEC = Codec.either(ResourceLocation.CODEC, ExtraCodecs.nonEmptyList(Stop.CODEC.listOf()))
                .xmap(either -> either.map(texture -> new Gradient(Optional.of(texture), List.of()),
                                stops -> new Gradient(Optional.empty(), stops)),
                        gradient -> gradient.texture().<Either<ResourceLocation, List<Stop>>>map(Either::left)
                                .orElseGet(() -> Either.right(gradient.stops())));
    }
}
