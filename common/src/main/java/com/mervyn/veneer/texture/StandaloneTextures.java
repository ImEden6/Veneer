package com.mervyn.veneer.texture;

import com.google.gson.JsonParser;
import com.mervyn.veneer.VeneerConstants;
import com.mervyn.veneer.atlas.CompositeSpriteSource;
import com.mervyn.veneer.composite.PbrType;
import com.mervyn.veneer.pbr.VeneerPbrRegistry;
import com.mervyn.veneer.pbr.VirtualPackResources;
import com.mervyn.veneer.pbr.VirtualPbrResource;
import com.mojang.blaze3d.platform.NativeImage;
import com.mojang.serialization.JsonOps;
import net.minecraft.client.renderer.texture.atlas.SpriteSource;
import net.minecraft.client.resources.metadata.animation.AnimationMetadataSection;
import net.minecraft.client.resources.metadata.texture.TextureMetadataSection;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.packs.resources.Resource;
import net.minecraft.server.packs.resources.ResourceManager;
import net.minecraft.server.packs.resources.ResourceMetadata;
import org.jetbrains.annotations.Nullable;

import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.io.Reader;
import java.util.Collections;
import java.util.Map;
import java.util.Optional;
import java.util.WeakHashMap;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Supplier;
import java.util.stream.Collectors;

public final class StandaloneTextures {
    private static final Map<ResourceManager, Definitions> DEFINITIONS = Collections.synchronizedMap(new WeakHashMap<>());
    private static final Map<ResourceLocation, Animation> ANIMATIONS = new ConcurrentHashMap<>();

    private StandaloneTextures() {
    }

    public static Optional<Resource> find(ResourceLocation location, boolean exists, ResourceManager resourceManager) {
        String path = location.getPath();
        if (!path.startsWith("textures/") || !path.endsWith(".png")) {
            return Optional.empty();
        }
        Definitions definitions = DEFINITIONS.computeIfAbsent(resourceManager, Definitions::new);
        if (definitions.files.isEmpty()) {
            return Optional.empty();
        }

        ResourceLocation texture = SpriteSource.TEXTURE_ID_CONVERTER.fileToId(location);
        TextureDefinition definition = definitions.get(texture);
        if (definition != null) {
            if (exists && definition.settings().skipIfExists()) {
                return Optional.empty();
            }
            return definitions.build(location, () -> albedo(location, definition.source(texture), resourceManager));
        }
        if (exists) {
            return Optional.empty();
        }
        for (PbrType type : PbrType.values()) {
            if (texture.getPath().endsWith(type.suffix())) {
                ResourceLocation base = texture.withPath(texture.getPath().substring(0, texture.getPath().length() - type.suffix().length()));
                TextureDefinition baseDefinition = definitions.get(base);
                if (baseDefinition != null && !(baseDefinition.settings().skipIfExists() && VeneerPbrRegistry.resolve(() ->
                        resourceManager.getResource(SpriteSource.TEXTURE_ID_CONVERTER.idToFile(base)).isPresent()))) {
                    return definitions.build(location, () -> pbr(baseDefinition.source(base), type, resourceManager));
                }
            }
        }
        return Optional.empty();
    }

    @Nullable
    public static Animation animation(ResourceLocation location) {
        return ANIMATIONS.get(location);
    }

    public static void clear() {
        ANIMATIONS.clear();
    }

    @Nullable
    private static Resource albedo(ResourceLocation location, CompositeSpriteSource source, ResourceManager resourceManager) {
        CompositeSpriteSource.Albedo albedo = source.compositeAlbedo(resourceManager);
        if (albedo == null) {
            return null;
        }
        try {
            if (albedo.animation() != null) {
                ANIMATIONS.put(location, new Animation(VirtualPbrResource.encode(albedo.image(), albedo.image().getHeight()),
                        albedo.width(), albedo.height(), albedo.animation()));
            }
            ResourceMetadata metadata = albedo.metadata().getSection(TextureMetadataSection.SERIALIZER)
                    .map(section -> new ResourceMetadata.Builder().put(TextureMetadataSection.SERIALIZER, section).build())
                    .orElse(ResourceMetadata.EMPTY);
            return resource(albedo.image(), albedo.height(), metadata);
        } catch (IOException e) {
            VeneerConstants.LOGGER.error("Failed to encode {}", source.sprite(), e);
            return null;
        } finally {
            albedo.image().close();
        }
    }

    @Nullable
    private static Resource pbr(CompositeSpriteSource source, PbrType type, ResourceManager resourceManager) {
        if (!source.hasPbr(resourceManager, type)) {
            return null;
        }
        CompositeSpriteSource.PbrImage pbr = source.compositePbr(resourceManager, type);
        if (pbr == null) {
            return null;
        }
        try {
            int height = pbr.animation() == null ? pbr.image().getHeight()
                    : pbr.animation().calculateFrameSize(pbr.image().getWidth(), pbr.image().getHeight()).height();
            return resource(pbr.image(), height, ResourceMetadata.EMPTY);
        } catch (IOException e) {
            VeneerConstants.LOGGER.error("Failed to encode {} companion of {}", type, source.sprite(), e);
            return null;
        } finally {
            pbr.image().close();
        }
    }

    private static Resource resource(NativeImage image, int height, ResourceMetadata metadata) throws IOException {
        byte[] png = VirtualPbrResource.encode(image, height);
        return new Resource(VirtualPackResources.INSTANCE, () -> new ByteArrayInputStream(png), () -> metadata);
    }

    public record Animation(byte[] png, int frameWidth, int frameHeight, AnimationMetadataSection metadata) {
    }

    private static final class Definitions {
        private final Map<ResourceLocation, Resource> files;
        private final Map<ResourceLocation, Optional<TextureDefinition>> parsed = new ConcurrentHashMap<>();
        private final Map<ResourceLocation, Optional<Resource>> built = new ConcurrentHashMap<>();

        Definitions(ResourceManager resourceManager) {
            files = TextureDefinition.FILES.listMatchingResources(resourceManager).entrySet().stream()
                    .collect(Collectors.toUnmodifiableMap(entry -> TextureDefinition.FILES.fileToId(entry.getKey()), Map.Entry::getValue));
            if (!files.isEmpty()) {
                VeneerConstants.LOGGER.info("Found {} standalone texture definition(s)", files.size());
            }
        }

        @Nullable
        TextureDefinition get(ResourceLocation texture) {
            Resource file = files.get(texture);
            if (file == null) {
                return null;
            }
            Optional<TextureDefinition> definition = parsed.get(texture);
            if (definition == null) {
                definition = parse(texture, file);
                parsed.put(texture, definition);
            }
            return definition.orElse(null);
        }

        Optional<Resource> build(ResourceLocation location, Supplier<Resource> builder) {
            Optional<Resource> resource = built.get(location);
            if (resource == null) {
                resource = Optional.ofNullable(VeneerPbrRegistry.resolve(builder));
                built.put(location, resource);
            }
            return resource;
        }

        private static Optional<TextureDefinition> parse(ResourceLocation texture, Resource file) {
            try (Reader reader = file.openAsReader()) {
                return TextureDefinition.CODEC.parse(JsonOps.INSTANCE, JsonParser.parseReader(reader))
                        .resultOrPartial(error -> VeneerConstants.LOGGER.error("Bad texture definition for {}: {}", texture, error));
            } catch (Exception e) {
                VeneerConstants.LOGGER.error("Failed to read texture definition for {}", texture, e);
                return Optional.empty();
            }
        }
    }
}
