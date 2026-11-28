package com.mervyn.veneer.atlas;

import com.mojang.serialization.Codec;
import com.mojang.serialization.MapCodec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import net.minecraft.util.ExtraCodecs;

public record CompositeSettings(int metadataSource, int maxFrames, boolean pbr, InterpolationMode interpolation,
                                int interpolationStep, boolean skipIfExists) {
    public static final MapCodec<CompositeSettings> CODEC = RecordCodecBuilder.mapCodec(instance -> instance.group(
            ExtraCodecs.NON_NEGATIVE_INT.optionalFieldOf("metadata_source", 0).forGetter(CompositeSettings::metadataSource),
            ExtraCodecs.POSITIVE_INT.optionalFieldOf("max_frames", 64).forGetter(CompositeSettings::maxFrames),
            Codec.BOOL.optionalFieldOf("pbr", true).forGetter(CompositeSettings::pbr),
            InterpolationMode.CODEC.optionalFieldOf("interpolation", InterpolationMode.AUTO)
                    .forGetter(CompositeSettings::interpolation),
            ExtraCodecs.POSITIVE_INT.optionalFieldOf("interpolation_step", 1).forGetter(CompositeSettings::interpolationStep),
            Codec.BOOL.optionalFieldOf("skip_if_exists", false).forGetter(CompositeSettings::skipIfExists)
    ).apply(instance, CompositeSettings::new));
}
