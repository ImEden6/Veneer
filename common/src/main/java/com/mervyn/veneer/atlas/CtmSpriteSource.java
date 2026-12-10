package com.mervyn.veneer.atlas;

import com.mervyn.veneer.VeneerConstants;
import com.mervyn.veneer.composite.CtmTiles;
import com.mervyn.veneer.composite.PbrType;
import com.mervyn.veneer.composite.PixelMath;
import com.mervyn.veneer.pbr.VeneerPbrRegistry;
import com.mervyn.veneer.pbr.VirtualPackResources;
import com.mervyn.veneer.pbr.VirtualPbrResource;
import com.mojang.blaze3d.platform.NativeImage;
import com.google.gson.JsonObject;
import com.mojang.serialization.Codec;
import com.mojang.serialization.DataResult;
import com.mojang.serialization.MapCodec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import net.minecraft.client.renderer.texture.SpriteContents;
import net.minecraft.client.renderer.texture.atlas.SpriteSource;
import net.minecraft.client.renderer.texture.atlas.SpriteSourceType;
import net.minecraft.client.resources.metadata.animation.AnimationMetadataSection;
import net.minecraft.client.resources.metadata.animation.FrameSize;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.packs.resources.IoSupplier;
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
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.function.Function;
import java.util.stream.Stream;

public record CtmSpriteSource(Format format, ResourceLocation sprite, Optional<ResourceLocation> base, Optional<ResourceLocation> border,
                              Optional<ResourceLocation> corner, Optional<ResourceLocation> overlay,
                              Optional<Integer> borderWidth, Optional<Condition> when,
                              Optional<JsonObject> fusion, Optional<Integer> count, Optional<Long> seed,
                              Optional<Boolean> rotate, Optional<Boolean> flip, Optional<Jitter> jitter) implements SpriteSource {
    public static SpriteSourceType TYPE;

    private static final Codec<JsonObject> FUSION_EXTRA = ExtraCodecs.JSON.comapFlatMap(json -> {
        if (!json.isJsonObject()) {
            return DataResult.error(() -> "fusion has to be an object");
        }
        JsonObject object = json.getAsJsonObject();
        return object.has("type") || object.has("layout")
                ? DataResult.error(() -> "fusion can't set type or layout, those come from format")
                : DataResult.success(object);
    }, object -> object);

    public static final MapCodec<CtmSpriteSource> CODEC = RecordCodecBuilder.<CtmSpriteSource>mapCodec(instance -> instance.group(
            Format.CODEC.fieldOf("format").forGetter(CtmSpriteSource::format),
            ResourceLocation.CODEC.fieldOf("sprite").forGetter(CtmSpriteSource::sprite),
            ResourceLocation.CODEC.optionalFieldOf("base").forGetter(CtmSpriteSource::base),
            ResourceLocation.CODEC.optionalFieldOf("border").forGetter(CtmSpriteSource::border),
            ResourceLocation.CODEC.optionalFieldOf("corner").forGetter(CtmSpriteSource::corner),
            ResourceLocation.CODEC.optionalFieldOf("overlay").forGetter(CtmSpriteSource::overlay),
            ExtraCodecs.POSITIVE_INT.optionalFieldOf("border_width").forGetter(CtmSpriteSource::borderWidth),
            Condition.CODEC.optionalFieldOf("when").forGetter(CtmSpriteSource::when),
            FUSION_EXTRA.optionalFieldOf("fusion").forGetter(CtmSpriteSource::fusion),
            Codec.intRange(1, 64).optionalFieldOf("count").forGetter(CtmSpriteSource::count),
            Codec.LONG.optionalFieldOf("seed").forGetter(CtmSpriteSource::seed),
            Codec.BOOL.optionalFieldOf("rotate").forGetter(CtmSpriteSource::rotate),
            Codec.BOOL.optionalFieldOf("flip").forGetter(CtmSpriteSource::flip),
            Jitter.CODEC.optionalFieldOf("jitter").forGetter(CtmSpriteSource::jitter)
    ).apply(instance, CtmSpriteSource::new)).validate(CtmSpriteSource::check);

    private static final Map<String, Integer> ATHENA = Map.of(
            "particle", 0,
            "vertical", CtmTiles.TOP | CtmTiles.BOTTOM,
            "horizontal", CtmTiles.LEFT | CtmTiles.RIGHT,
            "center", CtmTiles.TOP | CtmTiles.RIGHT | CtmTiles.BOTTOM | CtmTiles.LEFT,
            "empty", 0xFF);

    @Override
    public void run(ResourceManager resourceManager, Output output) {
        if (!Condition.holds(when, resourceManager)) {
            VeneerConstants.LOGGER.debug("Skipping CTM {}: its when doesn't hold", sprite);
            return;
        }
        if (inputs().anyMatch(id -> resourceManager.getResource(TEXTURE_ID_CONVERTER.idToFile(id)).isEmpty())) {
            VeneerConstants.LOGGER.error("CTM {}: missing texture, needs {}", sprite,
                    String.join(", ", inputs().map(ResourceLocation::toString).toList()));
            return;
        }

        List<PbrType> pbr = Stream.of(PbrType.values()).filter(type -> hasPbr(resourceManager, type)).toList();
        if (format == Format.ATHENA) {
            ATHENA.forEach((name, bits) -> {
                ResourceLocation id = withSuffix(sprite, "_" + name);
                output.add(id, loader -> tile(resourceManager, id, bits));
                VeneerPbrRegistry.register(TEXTURE_ID_CONVERTER.idToFile(id), new TileRecipe(this, bits, null));
                for (PbrType type : pbr) {
                    VeneerPbrRegistry.register(TEXTURE_ID_CONVERTER.idToFile(withSuffix(id, type.suffix())),
                            new TileRecipe(this, bits, type));
                }
            });
            return;
        }
        if (format.continuity()) {
            registerTiles(pbr);
            VeneerConstants.LOGGER.info("Serving {} Continuity tiles under {}", tileCount(), sprite);
            return;
        }

        SheetRecipe sheet = new SheetRecipe(this, null);
        output.add(sprite, sheet.lazy(resourceManager));
        VeneerPbrRegistry.register(TEXTURE_ID_CONVERTER.idToFile(sprite), sheet);
        for (PbrType type : pbr) {
            VeneerPbrRegistry.register(TEXTURE_ID_CONVERTER.idToFile(withSuffix(sprite, type.suffix())),
                    new SheetRecipe(this, type));
        }
    }

    public void prepare(ResourceManager resourceManager) {
        if (format.continuity() && Condition.holds(when, resourceManager)
                && inputs().allMatch(id -> resourceManager.getResource(TEXTURE_ID_CONVERTER.idToFile(id)).isPresent())) {
            registerTiles(Stream.of(PbrType.values()).filter(type -> hasPbr(resourceManager, type)).toList());
        }
    }

    private void registerTiles(List<PbrType> pbr) {
        for (int i = 0; i < tileCount(); i++) {
            int bits = format.random() ? i : format.cells[i];
            VeneerPbrRegistry.register(withSuffix(sprite, "/" + i + ".png"), new TileRecipe(this, bits, null));
            for (PbrType type : pbr) {
                VeneerPbrRegistry.register(withSuffix(sprite, "/" + i + type.suffix() + ".png"),
                        new TileRecipe(this, bits, type));
            }
        }
    }

    private int tileCount() {
        return format.random() ? count.orElse(4) : format.cells.length;
    }

    private static DataResult<CtmSpriteSource> check(CtmSpriteSource source) {
        if (source.fusion.isPresent() && source.format.fusionLayout == null) {
            return DataResult.error(() -> "fusion only works with the fusion_* formats");
        }
        boolean randomFields = Stream.of(source.count, source.seed, source.rotate, source.flip, source.jitter).anyMatch(Optional::isPresent);
        if (randomFields && !source.format.random()) {
            return DataResult.error(() -> "count, seed, rotate, flip and jitter only work with continuity_random");
        }
        if (source.format.random()) {
            return source.base.isPresent() && source.border.isEmpty() && source.corner.isEmpty() && source.overlay.isEmpty()
                    ? DataResult.success(source)
                    : DataResult.error(() -> "continuity_random takes base, not border, corner or overlay");
        }
        if (source.format.overlay()) {
            return source.overlay.isPresent() && source.base.isEmpty() && source.border.isEmpty() && source.corner.isEmpty()
                    ? DataResult.success(source)
                    : DataResult.error(() -> source.format.getSerializedName() + " takes overlay, not base, border or corner");
        }
        return source.base.isPresent() && source.border.isPresent() && source.overlay.isEmpty()
                ? DataResult.success(source)
                : DataResult.error(() -> source.format.getSerializedName() + " needs base and border, and no overlay");
    }

    private Stream<ResourceLocation> inputs() {
        return Stream.of(base, border, corner, overlay).flatMap(Optional::stream);
    }

    NativeImage drawTile(Inputs inputs, int bits, @Nullable PbrType type) {
        if (format.overlay()) {
            return CtmTiles.overlay(inputs.border, inputs.borderWidth, bits, type == null ? 0 : PixelMath.swap(type.neutralAbgr()));
        }
        if (format.random()) {
            Jitter jitter = this.jitter.orElse(Jitter.NONE);
            return CtmTiles.variant(inputs.base, bits, seed.orElse(0L), rotate.orElse(true), flip.orElse(true),
                    jitter.hue(), jitter.value(), type);
        }
        return CtmTiles.tile(inputs.base, inputs.border, inputs.corner, inputs.borderWidth, bits);
    }

    private boolean hasPbr(ResourceManager resourceManager, PbrType type) {
        return VeneerPbrRegistry.resolve(() -> inputs().anyMatch(id ->
                resourceManager.getResource(TEXTURE_ID_CONVERTER.idToFile(withSuffix(id, type.suffix()))).isPresent()));
    }

    @Nullable
    private SpriteContents tile(ResourceManager resourceManager, ResourceLocation id, int bits) {
        try {
            NativeImage tile = draw(resourceManager, null, inputs -> drawTile(inputs, bits, null));
            if (tile == null) {
                return null;
            }
            return new SpriteContents(id, new FrameSize(tile.getWidth(), tile.getHeight()), tile, ResourceMetadata.EMPTY);
        } catch (Exception e) {
            VeneerConstants.LOGGER.error("Failed to build CTM tile {}", id, e);
            return null;
        }
    }

    @Nullable
    NativeImage draw(ResourceManager resourceManager, @Nullable PbrType type, Function<Inputs, NativeImage> drawing)
            throws IOException {
        try (Inputs inputs = open(resourceManager, type)) {
            return inputs == null ? null : drawing.apply(inputs);
        }
    }

    @Nullable
    private Inputs open(ResourceManager resourceManager, @Nullable PbrType type) throws IOException {
        String suffix = type == null ? "" : type.suffix();
        ResourceLocation edges = this.border.or(() -> overlay).or(() -> this.base).orElseThrow();
        NativeImage base = null;
        NativeImage border = null;
        NativeImage corner = null;
        try {
            base = this.base.isPresent() ? read(resourceManager, withSuffix(this.base.get(), suffix)) : null;
            border = read(resourceManager, withSuffix(edges, suffix));
            corner = this.corner.isPresent() ? read(resourceManager, withSuffix(this.corner.get(), suffix)) : null;
        } catch (IOException | RuntimeException e) {
            new Inputs(base, border, corner, 1).close();
            throw e;
        }
        Inputs inputs = new Inputs(base, border, corner, 1);

        NativeImage any = Stream.of(base, border, corner).filter(image -> image != null).findFirst().orElse(null);
        if (any == null || (type == null && ((this.base.isPresent() && base == null) || border == null
                || (this.corner.isPresent() && corner == null)))) {
            inputs.close();
            return null;
        }
        int w = any.getWidth();
        int h = any.getHeight();
        if (Stream.of(base, border, corner).anyMatch(image -> image != null && (image.getWidth() != w || image.getHeight() != h))) {
            VeneerConstants.LOGGER.error("CTM {}: {}base, border and corner have to be the same size", sprite,
                    type == null ? "" : type.suffix() + " maps for ");
            inputs.close();
            return null;
        }

        int width;
        try {
            width = borderWidth.isPresent()
                    ? Math.max(1, borderWidth.get() * w / (type == null ? w : albedoWidth(resourceManager)))
                    : Math.max(1, w / (format.overlay() ? 4 : 16));
        } catch (IOException | RuntimeException e) {
            inputs.close();
            throw e;
        }
        return new Inputs(base != null || this.base.isEmpty() ? base : neutral(w, h, type), border != null ? border : neutral(w, h, type),
                this.corner.isPresent() && corner == null ? neutral(w, h, type) : corner, width);
    }

    private int albedoWidth(ResourceManager resourceManager) throws IOException {
        ResourceLocation albedo = base.or(() -> overlay).orElseThrow();
        try (NativeImage image = read(resourceManager, albedo)) {
            if (image == null) {
                throw new IOException("CTM " + sprite + ": cannot read " + albedo);
            }
            return image.getWidth();
        }
    }

    private static NativeImage neutral(int width, int height, PbrType type) {
        NativeImage image = new NativeImage(width, height, true);
        image.fillRect(0, 0, width, height, PixelMath.swap(PixelMath.swap(type.neutralAbgr())));
        return image;
    }

    @Nullable
    private NativeImage read(ResourceManager resourceManager, ResourceLocation texture) throws IOException {
        Optional<Resource> resource = resourceManager.getResource(TEXTURE_ID_CONVERTER.idToFile(texture));
        if (resource.isEmpty()) {
            return null;
        }
        if (resource.get().metadata().getSection(AnimationMetadataSection.SERIALIZER).isPresent()) {
            VeneerConstants.LOGGER.error("CTM {}: {} is animated, CTM inputs have to be static", sprite, texture);
            return null;
        }
        try (InputStream stream = resource.get().open()) {
            return NativeImage.read(stream);
        }
    }

    private static ResourceLocation withSuffix(ResourceLocation id, String suffix) {
        return id.withPath(id.getPath() + suffix);
    }

    @Override
    public SpriteSourceType type() {
        return TYPE;
    }

    public record Jitter(float hue, float value) {
        static final Jitter NONE = new Jitter(0.0F, 0.0F);

        static final Codec<Jitter> CODEC = RecordCodecBuilder.create(instance -> instance.group(
                Codec.FLOAT.optionalFieldOf("hue", 0.0F).forGetter(Jitter::hue),
                Codec.floatRange(0.0F, 1.0F).optionalFieldOf("value", 0.0F).forGetter(Jitter::value)
        ).apply(instance, Jitter::new));
    }

    record Inputs(@Nullable NativeImage base, @Nullable NativeImage border, @Nullable NativeImage corner,
                  int borderWidth) implements AutoCloseable {
        @Override
        public void close() {
            Stream.of(base, border, corner).filter(image -> image != null).forEach(NativeImage::close);
        }
    }

    record TileRecipe(CtmSpriteSource source, int bits, @Nullable PbrType type) implements VeneerPbrRegistry.Recipe {
        @Nullable
        @Override
        public Resource build(ResourceManager resourceManager) {
            try (NativeImage tile = source.draw(resourceManager, type, inputs -> source.drawTile(inputs, bits, type))) {
                if (tile == null) {
                    return null;
                }
                byte[] png = VirtualPbrResource.encode(tile, tile.getHeight());
                return new Resource(VirtualPackResources.INSTANCE, () -> new ByteArrayInputStream(png), ResourceMetadata.EMPTY_SUPPLIER);
            } catch (IOException | RuntimeException e) {
                VeneerConstants.LOGGER.error("Failed to build CTM tile {} for {}", bits, source.sprite, e);
                return null;
            }
        }
    }

    record SheetRecipe(CtmSpriteSource source, @Nullable PbrType type) implements VeneerPbrRegistry.Recipe {
        @Nullable
        @Override
        public Resource build(ResourceManager resourceManager) {
            byte[] png;
            try {
                png = png(resourceManager);
            } catch (IOException e) {
                VeneerConstants.LOGGER.error("Failed to build CTM sheet {}", source.sprite, e);
                return null;
            }
            return resource(() -> new ByteArrayInputStream(png));
        }

        Resource lazy(ResourceManager resourceManager) {
            return resource(() -> new ByteArrayInputStream(png(resourceManager)));
        }

        private Resource resource(IoSupplier<InputStream> stream) {
            JsonObject root = new JsonObject();
            if (type == null) {
                JsonObject fusion = new JsonObject();
                fusion.addProperty("type", "connecting");
                fusion.addProperty("layout", source.format.fusionLayout);
                source.fusion.ifPresent(extra -> extra.entrySet().forEach(entry -> fusion.add(entry.getKey(), entry.getValue().deepCopy())));
                root.add("fusion", fusion);
            }
            byte[] metadata = root.toString().getBytes(StandardCharsets.UTF_8);
            return new Resource(VirtualPackResources.INSTANCE, stream,
                    () -> ResourceMetadata.fromJsonStream(new ByteArrayInputStream(metadata)));
        }

        private byte[] png(ResourceManager resourceManager) throws IOException {
            NativeImage sheet = VeneerPbrRegistry.resolve(() -> {
                try {
                    return source.draw(resourceManager, type, inputs -> CtmTiles.sheet(inputs.border.getWidth(),
                            inputs.border.getHeight(), source.format.columns, source.format.cells,
                            bits -> source.drawTile(inputs, bits, type)));
                } catch (IOException | RuntimeException e) {
                    VeneerConstants.LOGGER.error("Failed to build CTM sheet {}", source.sprite, e);
                    return null;
                }
            });
            if (sheet == null) {
                throw new IOException("Could not build CTM sheet " + source.sprite + ", see the errors above");
            }
            try (sheet) {
                VeneerConstants.LOGGER.info("Built {} CTM sheet {}{} at {}x{}", source.format.getSerializedName(), source.sprite,
                        type == null ? "" : type.suffix(), sheet.getWidth(), sheet.getHeight());
                return VirtualPbrResource.encode(sheet, sheet.getHeight());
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
        FUSION_COMPACT("compact", 5, new int[]{0x00, 0xFF, 0x11, 0x44, 0x55}),
        FUSION_PIECED("pieced", 5, new int[]{0x00, 0xFF, 0x11, 0x44, 0x55}),
        FUSION_OVERLAY("overlay", 6, new int[]{
                0x08, 0x10, 0x20, 0x14, 0x54, 0x50,
                0x04, -1, 0x40, 0x15, 0x55, 0x51,
                0x02, 0x01, 0x80, 0x05, 0x45, 0x41}),
        FUSION_HORIZONTAL("horizontal", 4, new int[]{0x00, 0x04, 0x44, 0x40}),
        FUSION_VERTICAL("vertical", 1, new int[]{0x00, 0x10, 0x11, 0x01}),
        FUSION_SIMPLE("simple", 4, new int[]{
                0x00, 0xFF, 0x10, 0x40,
                0x44, 0x11, 0x04, 0x01,
                0x1F, 0x7C, 0x1C, 0x70,
                0xC7, 0xF1, 0x07, 0xC1}),
        CONTINUITY(null, 0, new int[]{
                0x00, 0x04, 0x44, 0x40, 0x14, 0x50, 0x15, 0x54,
                0x57, 0x5D, 0xF5, 0xD7, 0x10, 0x1C, 0x7C, 0x70,
                0x05, 0x41, 0x45, 0x51, 0xD5, 0x75, 0x7D, 0x5F,
                0x11, 0x1F, 0xFF, 0xF1, 0x1D, 0x74, 0x17, 0x5C,
                0xF7, 0xDF, 0x77, 0xDD, 0x01, 0x07, 0xC7, 0xC1,
                0x47, 0xD1, 0xC5, 0x71, 0xFD, 0x7F, 0x55}),
        CONTINUITY_OVERLAY(null, 0, new int[]{
                0x08, 0x10, 0x20, 0x14, 0x50, 0x54, 0x51, 0x04, 0x55,
                0x40, 0x05, 0x41, 0x15, 0x45, 0x02, 0x01, 0x80}),
        CONTINUITY_COMPACT(null, 0, new int[]{0x00, 0xFF, 0x11, 0x44, 0x55}),
        CONTINUITY_HORIZONTAL(null, 0, new int[]{0x04, 0x44, 0x40, 0x00}),
        CONTINUITY_VERTICAL(null, 0, new int[]{0x01, 0x11, 0x10, 0x00}),
        CONTINUITY_HORIZONTAL_VERTICAL(null, 0, new int[]{0x04, 0x44, 0x40, 0x00, 0x01, 0x11, 0x10}),
        CONTINUITY_VERTICAL_HORIZONTAL(null, 0, new int[]{0x01, 0x11, 0x10, 0x00, 0x04, 0x44, 0x40}),
        CONTINUITY_RANDOM(null, 0, new int[0]);

        static final Codec<Format> CODEC = StringRepresentable.fromEnum(Format::values);

        final String fusionLayout;
        final int columns;
        final int[] cells;

        Format(@Nullable String fusionLayout, int columns, int[] cells) {
            this.fusionLayout = fusionLayout;
            this.columns = columns;
            this.cells = cells;
        }

        boolean overlay() {
            return this == FUSION_OVERLAY || this == CONTINUITY_OVERLAY;
        }

        boolean random() {
            return this == CONTINUITY_RANDOM;
        }

        boolean continuity() {
            return this != ATHENA && fusionLayout == null;
        }

        @Override
        public String getSerializedName() {
            return name().toLowerCase(Locale.ROOT);
        }
    }
}
