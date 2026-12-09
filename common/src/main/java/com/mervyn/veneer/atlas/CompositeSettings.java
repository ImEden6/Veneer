package com.mervyn.veneer.atlas;

import com.mojang.serialization.Codec;
import com.mojang.serialization.DataResult;
import com.mojang.serialization.MapCodec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import net.minecraft.client.resources.metadata.animation.FrameSize;
import net.minecraft.util.ExtraCodecs;
import net.minecraft.util.Mth;

import java.util.List;
import java.util.Optional;

public record CompositeSettings(int metadataSource, int maxFrames, boolean pbr, InterpolationMode interpolation,
                                int interpolationStep, boolean skipIfExists, Optional<FrameSize> size,
                                Optional<Condition> when) {
    private static final Codec<FrameSize> SIZE_CODEC = Codec.INT.listOf().comapFlatMap(
            values -> values.size() == 2 && values.get(0) > 0 && values.get(1) > 0
                    && Mth.isPowerOfTwo(values.get(0)) && Mth.isPowerOfTwo(values.get(1))
                    ? DataResult.success(new FrameSize(values.get(0), values.get(1)))
                    : DataResult.error(() -> "size needs [width, height] as powers of two, got " + values),
            size -> List.of(size.width(), size.height()));

    public static final MapCodec<CompositeSettings> CODEC = RecordCodecBuilder.mapCodec(instance -> instance.group(
            ExtraCodecs.NON_NEGATIVE_INT.optionalFieldOf("metadata_source", 0).forGetter(CompositeSettings::metadataSource),
            ExtraCodecs.POSITIVE_INT.optionalFieldOf("max_frames", 64).forGetter(CompositeSettings::maxFrames),
            Codec.BOOL.optionalFieldOf("pbr", true).forGetter(CompositeSettings::pbr),
            InterpolationMode.CODEC.optionalFieldOf("interpolation", InterpolationMode.AUTO)
                    .forGetter(CompositeSettings::interpolation),
            ExtraCodecs.POSITIVE_INT.optionalFieldOf("interpolation_step", 1).forGetter(CompositeSettings::interpolationStep),
            Codec.BOOL.optionalFieldOf("skip_if_exists", false).forGetter(CompositeSettings::skipIfExists),
            SIZE_CODEC.optionalFieldOf("size").forGetter(CompositeSettings::size),
            Condition.CODEC.optionalFieldOf("when").forGetter(CompositeSettings::when)
    ).apply(instance, CompositeSettings::new));
}
