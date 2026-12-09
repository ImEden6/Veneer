package com.mervyn.veneer.composite;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import net.minecraft.util.ExtraCodecs;

public record NormalFromHeight(float strength) {
    public static final Codec<NormalFromHeight> CODEC = RecordCodecBuilder.create(instance -> instance.group(
            ExtraCodecs.POSITIVE_FLOAT.optionalFieldOf("strength", 1.0F).forGetter(NormalFromHeight::strength)
    ).apply(instance, NormalFromHeight::new));
}
