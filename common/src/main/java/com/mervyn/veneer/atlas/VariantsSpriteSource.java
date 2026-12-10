package com.mervyn.veneer.atlas;

import com.mervyn.veneer.VeneerConstants;
import com.mervyn.veneer.composite.PbrType;
import com.mojang.datafixers.util.Either;
import com.mojang.serialization.Codec;
import com.mojang.serialization.DataResult;
import com.mojang.serialization.MapCodec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import net.minecraft.client.renderer.texture.atlas.SpriteSource;
import net.minecraft.client.renderer.texture.atlas.SpriteSourceType;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.packs.resources.Resource;
import net.minecraft.server.packs.resources.ResourceManager;
import net.minecraft.util.ExtraCodecs;

import java.io.DataInputStream;
import java.io.IOException;
import java.util.Arrays;
import java.util.Collection;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.regex.Pattern;

public record VariantsSpriteSource(String suffix, Optional<Match> sources, List<ResourceLocation> sprites,
                                   List<ResourceLocation> exclude, int maxSprites, List<Either<LayerDefinition, TemplateCall>> layers,
                                   CompositeSettings settings) implements SpriteSource {
    public static SpriteSourceType TYPE;

    public static final ResourceLocation SELF = VeneerConstants.id("variants/self");
    private static final long WARN_PIXELS = 2048L * 2048L;
    private static final Pattern SUFFIX = Pattern.compile("[a-z0-9_.-]+");

    private static final Codec<ResourceLocation> SELF_OR_ID = Codec.STRING.comapFlatMap(
            value -> value.equals("$self") ? DataResult.success(SELF) : ResourceLocation.read(value),
            id -> id.equals(SELF) ? "$self" : id.toString());

    public static final MapCodec<VariantsSpriteSource> CODEC = RecordCodecBuilder.<VariantsSpriteSource>mapCodec(instance -> instance.group(
            Codec.STRING.validate(VariantsSpriteSource::checkSuffix).fieldOf("suffix").forGetter(VariantsSpriteSource::suffix),
            Match.CODEC.optionalFieldOf("sources").forGetter(VariantsSpriteSource::sources),
            ResourceLocation.CODEC.listOf().optionalFieldOf("sprites", List.of()).forGetter(VariantsSpriteSource::sprites),
            ResourceLocation.CODEC.listOf().optionalFieldOf("exclude", List.of()).forGetter(VariantsSpriteSource::exclude),
            ExtraCodecs.POSITIVE_INT.optionalFieldOf("max_sprites", 512).forGetter(VariantsSpriteSource::maxSprites),
            ExtraCodecs.nonEmptyList(TemplateCall.entry(LayerDefinition.codec(SELF_OR_ID)).listOf()).fieldOf("layers")
                    .forGetter(VariantsSpriteSource::layers),
            CompositeSettings.CODEC.forGetter(VariantsSpriteSource::settings)
    ).apply(instance, VariantsSpriteSource::new)).validate(source -> source.sources.isEmpty() && source.sprites.isEmpty()
            ? DataResult.error(() -> "veneer:variants needs either sources or sprites")
            : DataResult.success(source));

    @Override
    public void run(ResourceManager resourceManager, Output output) {
        Set<ResourceLocation> matched = matches(sources.map(match -> resourceManager.listResources(match.directory(),
                path -> path.getPath().endsWith(".png")).keySet()).orElse(Set.of()));

        if (matched.size() > maxSprites) {
            VeneerConstants.LOGGER.error("Variants '{}' matched {} sprites, over max_sprites {}. Nothing was added, narrow the match or raise the cap",
                    suffix, matched.size(), maxSprites);
            return;
        }

        long pixels = matched.stream().mapToLong(sprite -> pixels(resourceManager, sprite)).sum();
        if (pixels > WARN_PIXELS) {
            VeneerConstants.LOGGER.warn("Variants '{}' adds {} sprites with {} pixels in total, that's a lot of atlas space",
                    suffix, matched.size(), pixels);
        } else {
            VeneerConstants.LOGGER.info("Variants '{}' adds {} sprites with {} pixels in total", suffix, matched.size(), pixels);
        }

        for (ResourceLocation sprite : matched) {
            expand(sprite).run(resourceManager, output);
        }
    }

    public Set<ResourceLocation> matches(Collection<ResourceLocation> listed) {
        Set<ResourceLocation> matched = new LinkedHashSet<>();
        sources.ifPresent(match -> matched.addAll(match.filter(listed)));
        matched.addAll(sprites);
        exclude.forEach(matched::remove);
        return matched;
    }

    public CompositeSpriteSource expand(ResourceLocation sprite) {
        List<Either<LayerDefinition, TemplateCall>> resolved = layers.stream()
                .map(entry -> entry.mapBoth(layer -> new LayerDefinition(layer.texture().map(texture -> self(texture, sprite)), layer.blend(), layer.tint(),
                        layer.mask().map(mask -> self(mask, sprite)), layer.invertMask(), layer.optional(),
                        layer.opacity(), layer.rotate(), layer.flipX(), layer.flipY(), layer.color().mapTextures(texture -> self(texture, sprite)), layer.animate(), layer.geometry(), layer.generate(), layer.when(), layer.normalFromHeight()),
                        call -> call.withSelf(sprite)))
                .toList();
        return new CompositeSpriteSource(sprite.withPath(sprite.getPath() + "_" + suffix), resolved, settings);
    }

    private static ResourceLocation self(ResourceLocation texture, ResourceLocation sprite) {
        return texture.equals(SELF) ? sprite : texture;
    }

    private static long pixels(ResourceManager resourceManager, ResourceLocation sprite) {
        Optional<Resource> resource = resourceManager.getResource(TEXTURE_ID_CONVERTER.idToFile(sprite));
        if (resource.isEmpty()) {
            return 0;
        }
        try (DataInputStream stream = new DataInputStream(resource.get().open())) {
            stream.skipNBytes(16);
            return (long) stream.readInt() * stream.readInt();
        } catch (IOException e) {
            return 0;
        }
    }

    private static DataResult<String> checkSuffix(String suffix) {
        return SUFFIX.matcher(suffix).matches()
                ? DataResult.success(suffix)
                : DataResult.error(() -> "Invalid suffix '" + suffix + "': only a-z, 0-9, '_', '.' and '-'");
    }

    @Override
    public SpriteSourceType type() {
        return TYPE;
    }

    public record Match(Optional<String> namespace, String prefix) {
        public static final Codec<Match> CODEC = RecordCodecBuilder.create(instance -> instance.group(
                Codec.STRING.optionalFieldOf("namespace").forGetter(Match::namespace),
                Codec.STRING.optionalFieldOf("prefix", "").forGetter(Match::prefix)
        ).apply(instance, Match::new));

        String directory() {
            String path = "textures/" + prefix;
            int slash = path.lastIndexOf('/');
            return path.substring(0, slash);
        }

        public List<ResourceLocation> filter(Collection<ResourceLocation> files) {
            return files.stream()
                    .filter(file -> namespace.map(file.getNamespace()::equals).orElse(true))
                    .filter(file -> file.getPath().startsWith("textures/" + prefix))
                    .map(TEXTURE_ID_CONVERTER::fileToId)
                    .filter(sprite -> Arrays.stream(PbrType.values()).noneMatch(type -> sprite.getPath().endsWith(type.suffix())))
                    .sorted()
                    .toList();
        }
    }
}
