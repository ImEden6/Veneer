package com.mervyn.veneer.texture;

import com.mervyn.veneer.atlas.CompositeSettings;
import com.mervyn.veneer.atlas.CompositeSpriteSource;
import com.mervyn.veneer.atlas.LayerDefinition;
import com.mervyn.veneer.atlas.TemplateCall;
import com.mojang.datafixers.util.Either;
import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import net.minecraft.resources.FileToIdConverter;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.ExtraCodecs;

import java.util.List;

public record TextureDefinition(List<Either<LayerDefinition, TemplateCall>> layers, CompositeSettings settings) {
    public static final FileToIdConverter FILES = FileToIdConverter.json("veneer/textures");

    public static final Codec<TextureDefinition> CODEC = RecordCodecBuilder.create(instance -> instance.group(
            ExtraCodecs.nonEmptyList(TemplateCall.entry(LayerDefinition.CODEC).listOf()).fieldOf("layers").forGetter(TextureDefinition::layers),
            CompositeSettings.CODEC.forGetter(TextureDefinition::settings)
    ).apply(instance, TextureDefinition::new));

    public CompositeSpriteSource source(ResourceLocation texture) {
        return new CompositeSpriteSource(texture, layers, settings);
    }
}
