package com.mervyn.veneer.atlas;

import com.mervyn.veneer.VeneerConstants;
import com.mervyn.veneer.composite.CtmTiles;
import com.mervyn.veneer.pbr.VirtualPackResources;
import com.mervyn.veneer.pbr.VirtualPbrResource;
import com.mojang.blaze3d.platform.NativeImage;
import com.mojang.serialization.Codec;
import com.mojang.serialization.MapCodec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import net.minecraft.client.renderer.texture.SpriteContents;
import net.minecraft.client.renderer.texture.atlas.SpriteSource;
import net.minecraft.client.renderer.texture.atlas.SpriteSourceType;
import net.minecraft.client.resources.metadata.animation.AnimationMetadataSection;
import net.minecraft.client.resources.metadata.animation.FrameSize;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.packs.resources.Resource;
import net.minecraft.server.packs.resources.ResourceManager;
import net.minecraft.server.packs.resources.ResourceMetadata;
import net.minecraft.util.ExtraCodecs;
import net.minecraft.util.StringRepresentable;
import org.jetbrains.annotations.Nullable;

import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;

public record CtmSpriteSource(Format format, ResourceLocation sprite, ResourceLocation base, ResourceLocation border, Optional<ResourceLocation> corner,
                              Optional<Integer> borderWidth) implements SpriteSource {
    public static SpriteSourceType TYPE;

    public static final MapCodec<CtmSpriteSource> CODEC = RecordCodecBuilder.mapCodec(instance -> instance.group(
            Format.CODEC.fieldOf("format").forGetter(CtmSpriteSource::format),
            ResourceLocation.CODEC.fieldOf("sprite").forGetter(CtmSpriteSource::sprite),
            ResourceLocation.CODEC.fieldOf("base").forGetter(CtmSpriteSource::base),
            ResourceLocation.CODEC.fieldOf("border").forGetter(CtmSpriteSource::border),
            ResourceLocation.CODEC.optionalFieldOf("corner").forGetter(CtmSpriteSource::corner),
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

        if (format == Format.ATHENA) {
            ATHENA.forEach((name, connection) -> {
                ResourceLocation id = sprite.withPath(sprite.getPath() + "_" + name);
                output.add(id, loader -> tile(id, base.get(), border.get(), corner.orElse(null), connection));
            });
            return;
        }
        byte[] metadata = ("{\"fusion\": {\"type\": \"connecting\", \"layout\": \"" + format.fusionLayout + "\"}}")
                .getBytes(StandardCharsets.UTF_8);
        output.add(sprite, new Resource(VirtualPackResources.INSTANCE,
                () -> new ByteArrayInputStream(sheet(base.get(), border.get(), corner.orElse(null))),
                () -> ResourceMetadata.fromJsonStream(new ByteArrayInputStream(metadata))));
    }

    @Nullable
    private SpriteContents tile(ResourceLocation id, Resource base, Resource border, @Nullable Resource corner,
                                CtmTiles.Connection connection) {
        try (Inputs inputs = open(base, border, corner)) {
            if (inputs == null) {
                return null;
            }
            NativeImage tile = CtmTiles.tile(inputs.base, inputs.border, inputs.corner, inputs.borderWidth, connection);
            return new SpriteContents(id, new FrameSize(tile.getWidth(), tile.getHeight()), tile, ResourceMetadata.EMPTY);
        } catch (Exception e) {
            VeneerConstants.LOGGER.error("Failed to build CTM tile {}", id, e);
            return null;
        }
    }

    private byte[] sheet(Resource base, Resource border, @Nullable Resource corner) throws IOException {
        try (Inputs inputs = open(base, border, corner)) {
            if (inputs == null) {
                throw new IOException("Could not build CTM sheet " + sprite + ", see the errors above");
            }
            try (NativeImage sheet = CtmTiles.sheet(inputs.base, inputs.border, inputs.corner, inputs.borderWidth,
                    format.columns, format.cells)) {
                VeneerConstants.LOGGER.info("Built {} CTM sheet {} at {}x{}", format.getSerializedName(), sprite,
                        sheet.getWidth(), sheet.getHeight());
                return VirtualPbrResource.encode(sheet, sheet.getHeight());
            }
        }
    }

    @Nullable
    private Inputs open(Resource base, Resource border, @Nullable Resource corner) throws IOException {
        Inputs inputs = new Inputs(read(base, this.base), read(border, this.border),
                corner == null ? null : read(corner, this.corner.get()), 1);
        if (inputs.base == null || inputs.border == null || (corner != null && inputs.corner == null)) {
            inputs.close();
            return null;
        }
        int w = inputs.base.getWidth();
        int h = inputs.base.getHeight();
        if (!sameSize(inputs.border, w, h) || (inputs.corner != null && !sameSize(inputs.corner, w, h))) {
            VeneerConstants.LOGGER.error("CTM {}: base, border and corner have to be the same size", sprite);
            inputs.close();
            return null;
        }
        return new Inputs(inputs.base, inputs.border, inputs.corner, borderWidth.orElse(Math.max(1, w / 16)));
    }

    @Nullable
    private NativeImage read(Resource resource, ResourceLocation texture) throws IOException {
        if (resource.metadata().getSection(AnimationMetadataSection.SERIALIZER).isPresent()) {
            VeneerConstants.LOGGER.error("CTM {}: {} is animated, CTM inputs have to be static", sprite, texture);
            return null;
        }
        try (InputStream stream = resource.open()) {
            return NativeImage.read(stream);
        }
    }

    private static boolean sameSize(NativeImage image, int width, int height) {
        return image.getWidth() == width && image.getHeight() == height;
    }

    @Override
    public SpriteSourceType type() {
        return TYPE;
    }

    private record Inputs(@Nullable NativeImage base, @Nullable NativeImage border, @Nullable NativeImage corner,
                          int borderWidth) implements AutoCloseable {
        @Override
        public void close() {
            if (base != null) {
                base.close();
            }
            if (border != null) {
                border.close();
            }
            if (corner != null) {
                corner.close();
            }
        }
    }

    public enum Format implements StringRepresentable {
        ATHENA(null, 0, new int[0]),
        FUSION_FULL("full", 8, new int[]{
                0x00, 0x04, 0x44, 0x40, 0x14, 0x50, 0x15, 0x54,
                0x10, 0x1C, 0x7C, 0x70, 0x05, 0x41, 0x45, 0x51,
                0x11, 0x1F, 0xFF, 0xF1, 0x17, 0x5C, 0x1D, 0x74,
                0x01, 0x07, 0xC7, 0xC1, 0xC5, 0x71, 0x47, 0xD1,
                0x77, 0x55, 0x5F, 0x7D, 0x5D, 0x75, 0xF7, 0xDF,
                0xDD, -1, 0xD7, 0xF5, 0x57, 0xD5, 0xFD, 0x7F}),
        FUSION_COMPACT("compact", 5, new int[]{0x00, 0xFF, 0x11, 0x44, 0x55});

        static final Codec<Format> CODEC = StringRepresentable.fromEnum(Format::values);

        final String fusionLayout;
        final int columns;
        final int[] cells;

        Format(@Nullable String fusionLayout, int columns, int[] cells) {
            this.fusionLayout = fusionLayout;
            this.columns = columns;
            this.cells = cells;
        }

        @Override
        public String getSerializedName() {
            return name().toLowerCase(Locale.ROOT);
        }
    }
}
