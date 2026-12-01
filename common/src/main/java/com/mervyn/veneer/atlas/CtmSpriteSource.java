package com.mervyn.veneer.atlas;

import com.mervyn.veneer.VeneerConstants;
import com.mervyn.veneer.composite.CtmTiles;
import com.mojang.blaze3d.platform.NativeImage;
import com.mojang.serialization.Codec;
import com.mojang.serialization.MapCodec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import net.minecraft.client.renderer.texture.SpriteContents;
import net.minecraft.client.renderer.texture.atlas.SpriteSource;
import net.minecraft.client.resources.metadata.animation.AnimationMetadataSection;
import net.minecraft.client.resources.metadata.animation.FrameSize;
import net.minecraft.resources.Identifier;
import net.minecraft.server.packs.resources.Resource;
import net.minecraft.server.packs.resources.ResourceManager;
import net.minecraft.util.ExtraCodecs;
import net.minecraft.util.StringRepresentable;
import org.jetbrains.annotations.Nullable;

import java.io.IOException;
import java.io.InputStream;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;

public record CtmSpriteSource(Format format, Identifier sprite, Identifier base, Identifier border, Optional<Identifier> corner,
                              Optional<Integer> borderWidth) implements SpriteSource {
    public static final MapCodec<CtmSpriteSource> CODEC = RecordCodecBuilder.mapCodec(instance -> instance.group(
            Format.CODEC.fieldOf("format").forGetter(CtmSpriteSource::format),
            Identifier.CODEC.fieldOf("sprite").forGetter(CtmSpriteSource::sprite),
            Identifier.CODEC.fieldOf("base").forGetter(CtmSpriteSource::base),
            Identifier.CODEC.fieldOf("border").forGetter(CtmSpriteSource::border),
            Identifier.CODEC.optionalFieldOf("corner").forGetter(CtmSpriteSource::corner),
            ExtraCodecs.POSITIVE_INT.optionalFieldOf("border_width").forGetter(CtmSpriteSource::borderWidth)
    ).apply(instance, CtmSpriteSource::new));

    private static final Map<String, CtmTiles.Connection> ATHENA = Map.of(
            "particle", CtmTiles.Connection.NONE,
            "vertical", CtmTiles.Connection.VERTICAL,
            "horizontal", CtmTiles.Connection.HORIZONTAL,
            "center", CtmTiles.Connection.INNER_CORNER,
            "empty", CtmTiles.Connection.ALL);

    @Override
    public void run(ResourceManager resourceManager, Output output) {
        Optional<Resource> base = resourceManager.getResource(TEXTURE_ID_CONVERTER.idToFile(this.base));
        Optional<Resource> border = resourceManager.getResource(TEXTURE_ID_CONVERTER.idToFile(this.border));
        Optional<Resource> corner = this.corner.flatMap(id -> resourceManager.getResource(TEXTURE_ID_CONVERTER.idToFile(id)));
        if (base.isEmpty() || border.isEmpty() || (this.corner.isPresent() && corner.isEmpty())) {
            VeneerConstants.LOGGER.error("CTM {}: missing texture, needs {}, {}{}", sprite, this.base, this.border,
                    this.corner.map(id -> " and " + id).orElse(""));
            return;
        }
        ATHENA.forEach((name, connection) -> {
            Identifier id = sprite.withPath(sprite.getPath() + "_" + name);
            output.add(id, loader -> build(id, base.get(), border.get(), corner.orElse(null), connection));
        });
    }

    @Nullable
    private SpriteContents build(Identifier id, Resource base, Resource border, @Nullable Resource corner,
                                 CtmTiles.Connection connection) {
        List<NativeImage> opened = new ArrayList<>();
        try {
            NativeImage baseImage = read(base, this.base, opened);
            NativeImage borderImage = read(border, this.border, opened);
            NativeImage cornerImage = corner == null ? null : read(corner, this.corner.get(), opened);
            if (baseImage == null || borderImage == null || (corner != null && cornerImage == null)) {
                return null;
            }
            int w = baseImage.getWidth();
            int h = baseImage.getHeight();
            if (!sameSize(borderImage, w, h) || (cornerImage != null && !sameSize(cornerImage, w, h))) {
                VeneerConstants.LOGGER.error("CTM {}: base, border and corner have to be the same size", sprite);
                return null;
            }
            int width = borderWidth.orElse(Math.max(1, w / 16));
            NativeImage tile = CtmTiles.tile(baseImage, borderImage, cornerImage, width, connection);
            return new SpriteContents(id, new FrameSize(w, h), tile, Optional.empty(), List.of(), Optional.empty());
        } catch (Exception e) {
            VeneerConstants.LOGGER.error("Failed to build CTM tile {}", id, e);
            return null;
        } finally {
            opened.forEach(NativeImage::close);
        }
    }

    @Nullable
    private NativeImage read(Resource resource, Identifier texture, List<NativeImage> opened) throws IOException {
        if (resource.metadata().getSection(AnimationMetadataSection.TYPE).isPresent()) {
            VeneerConstants.LOGGER.error("CTM {}: {} is animated, CTM inputs have to be static", sprite, texture);
            return null;
        }
        try (InputStream stream = resource.open()) {
            NativeImage image = NativeImage.read(stream);
            opened.add(image);
            return image;
        }
    }

    private static boolean sameSize(NativeImage image, int width, int height) {
        return image.getWidth() == width && image.getHeight() == height;
    }

    @Override
    public MapCodec<CtmSpriteSource> codec() {
        return CODEC;
    }

    public enum Format implements StringRepresentable {
        ATHENA;

        static final Codec<Format> CODEC = StringRepresentable.fromEnum(Format::values);

        @Override
        public String getSerializedName() {
            return name().toLowerCase(Locale.ROOT);
        }
    }
}
