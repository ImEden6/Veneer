package com.mervyn.veneer.atlas;

import com.mervyn.veneer.pbr.VeneerPbrRegistry;
import com.mojang.datafixers.util.Either;
import com.mojang.serialization.Codec;
import com.mojang.serialization.DataResult;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import net.minecraft.client.renderer.texture.atlas.SpriteSource;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.packs.resources.ResourceManager;

import java.util.List;
import java.util.Optional;
import java.util.function.Predicate;

public record Condition(List<String> modLoaded, List<ResourceLocation> textureExists, Optional<Condition> not, List<Condition> anyOf) {
    private static Predicate<String> modList = id -> false;

    public static final Codec<Condition> CODEC = Codec.recursive("condition", self -> RecordCodecBuilder.<Condition>create(instance -> instance.group(
            compact(Codec.STRING).optionalFieldOf("mod_loaded", List.of()).forGetter(Condition::modLoaded),
            compact(ResourceLocation.CODEC).optionalFieldOf("texture_exists", List.of()).forGetter(Condition::textureExists),
            self.optionalFieldOf("not").forGetter(Condition::not),
            self.listOf().optionalFieldOf("any_of", List.of()).forGetter(Condition::anyOf)
    ).apply(instance, Condition::new)).validate(condition -> condition.modLoaded.isEmpty() && condition.textureExists.isEmpty()
            && condition.not.isEmpty() && condition.anyOf.isEmpty()
            ? DataResult.error(() -> "empty condition, needs mod_loaded, texture_exists, not or any_of")
            : DataResult.success(condition)));

    public static void setModList(Predicate<String> loaded) {
        modList = loaded;
    }

    public static boolean holds(Optional<Condition> condition, ResourceManager resourceManager) {
        return condition.map(c -> c.test(resourceManager)).orElse(true);
    }

    public boolean test(ResourceManager resourceManager) {
        return modLoaded.stream().allMatch(modList)
                && textureExists.stream().allMatch(texture -> VeneerPbrRegistry.resolve(() ->
                        resourceManager.getResource(SpriteSource.TEXTURE_ID_CONVERTER.idToFile(texture)).isPresent()))
                && not.map(inner -> !inner.test(resourceManager)).orElse(true)
                && (anyOf.isEmpty() || anyOf.stream().anyMatch(inner -> inner.test(resourceManager)));
    }

    private static <T> Codec<List<T>> compact(Codec<T> codec) {
        return Codec.either(codec.listOf(), codec).xmap(either -> either.map(list -> list, List::of),
                list -> list.size() == 1 ? Either.right(list.get(0)) : Either.left(list));
    }
}
