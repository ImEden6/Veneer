package com.mervyn.veneer.atlas;

import com.mervyn.veneer.VeneerConstants;
import com.mervyn.veneer.composite.Animate;
import com.mervyn.veneer.composite.PixelMath;
import com.mervyn.veneer.dump.VeneerDump;
import com.mervyn.veneer.composite.AnimationMerger;
import com.mervyn.veneer.composite.ColorOps;
import com.mervyn.veneer.composite.FrameLayerSpec;
import com.mervyn.veneer.composite.ImageCompositor;
import com.mervyn.veneer.composite.PbrFrameLayerSpec;
import com.mervyn.veneer.composite.PbrType;
import com.mervyn.veneer.pbr.VeneerPbrRegistry;
import com.mojang.blaze3d.platform.NativeImage;
import com.mojang.datafixers.util.Either;
import com.mojang.serialization.DataResult;
import com.mojang.serialization.MapCodec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import net.minecraft.client.renderer.texture.SpriteContents;
import net.minecraft.client.renderer.texture.atlas.SpriteSource;
import net.minecraft.client.renderer.texture.atlas.SpriteSourceType;
import net.minecraft.client.resources.metadata.animation.AnimationMetadataSection;
import net.minecraft.client.resources.metadata.animation.FrameSize;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.packs.metadata.MetadataSectionSerializer;
import net.minecraft.server.packs.resources.Resource;
import net.minecraft.server.packs.resources.ResourceManager;
import net.minecraft.server.packs.resources.ResourceMetadata;
import net.minecraft.util.FastColor;
import net.minecraft.util.ExtraCodecs;
import org.jetbrains.annotations.Nullable;

import java.io.IOException;
import java.io.InputStream;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.stream.Collectors;
import java.util.stream.IntStream;

public record CompositeSpriteSource(ResourceLocation sprite, List<Either<LayerDefinition, TemplateCall>> layers,
                                    CompositeSettings settings) implements SpriteSource {
    public static final MapCodec<CompositeSpriteSource> CODEC = RecordCodecBuilder.mapCodec(instance -> instance.group(
            ResourceLocation.CODEC.fieldOf("sprite").forGetter(CompositeSpriteSource::sprite),
            ExtraCodecs.nonEmptyList(TemplateCall.entry(LayerDefinition.CODEC).listOf()).fieldOf("layers").forGetter(CompositeSpriteSource::layers),
            CompositeSettings.CODEC.forGetter(CompositeSpriteSource::settings)
    ).apply(instance, CompositeSpriteSource::new));

    public static SpriteSourceType TYPE;

    @Override
    public void run(ResourceManager resourceManager, Output output) {
        if (settings.skipIfExists() && resourceManager.getResource(TEXTURE_ID_CONVERTER.idToFile(sprite)).isPresent()) {
            VeneerConstants.LOGGER.debug("Skipping sprite {}: a texture file for it already exists", sprite);
            return;
        }
        List<Input> inputs = inputs(resourceManager);
        if (inputs == null) {
            return;
        }
        if (settings.metadataSource() >= layers.size()) {
            VeneerConstants.LOGGER.warn("Sprite {}: metadata_source {} is out of range for {} layer(s), using the first layer",
                    sprite, settings.metadataSource(), layers.size());
        }
        VeneerDump.record(this);
        for (PbrType type : PbrType.values()) {
            ResourceLocation path = TEXTURE_ID_CONVERTER.idToFile(withSuffix(sprite, type.suffix()));
            if (hasPbr(resourceManager, inputs, type)) {
                VeneerPbrRegistry.register(path, new VeneerPbrRegistry.PbrRecipe(this, type));
            }
        }
        output.add(sprite, loader -> stitch(inputs));
    }

    public boolean hasPbr(ResourceManager resourceManager, PbrType type) {
        List<Input> inputs = inputs(resourceManager);
        return inputs != null && hasPbr(resourceManager, inputs, type);
    }

    private boolean hasPbr(ResourceManager resourceManager, List<Input> inputs, PbrType type) {
        return settings.pbr() && (VeneerPbrRegistry.resolve(() -> companions(resourceManager, inputs, type)).stream()
                .anyMatch(Optional::isPresent) || type == PbrType.NORMAL && inputs.stream().anyMatch(CompositeSpriteSource::generatesNormal));
    }

    private static boolean generatesNormal(Input input) {
        return input.active() && input.layer().normalFromHeight().isPresent()
                && (input.texture().isPresent() || input.layer().generate().filter(generate -> !generate.readsBelow()).isPresent());
    }

    @Nullable
    private List<Input> inputs(ResourceManager resourceManager) {
        if (!Condition.holds(settings.when(), resourceManager)) {
            VeneerConstants.LOGGER.debug("Skipping sprite {}: its when doesn't hold", sprite);
            return null;
        }
        DataResult<List<LayerDefinition>> expanded = TemplateCall.expand(layers, resourceManager);
        if (expanded.isError()) {
            VeneerConstants.LOGGER.error("Sprite {}: {}", sprite, expanded.error().orElseThrow().message());
            return null;
        }
        List<LayerDefinition> expandedLayers = expanded.getOrThrow();
        int metadata = metadataIndex(resourceManager);
        return IntStream.range(0, expandedLayers.size())
                .mapToObj(i -> {
                    LayerDefinition layer = expandedLayers.get(i);
                    return !Condition.holds(layer.when(), resourceManager)
                            ? new Input(layer, false, i == metadata, Optional.empty(), Optional.empty(), Map.of())
                            : new Input(layer, true, i == metadata,
                            layer.texture().flatMap(texture -> resourceManager.getResource(TEXTURE_ID_CONVERTER.idToFile(texture))),
                            layer.mask().flatMap(mask -> resourceManager.getResource(TEXTURE_ID_CONVERTER.idToFile(mask))),
                            layer.color().textures().stream().distinct().collect(Collectors.toMap(id -> id,
                                    id -> resourceManager.getResource(TEXTURE_ID_CONVERTER.idToFile(id)))));
                })
                .toList();
    }

    private int metadataIndex(ResourceManager resourceManager) {
        int entry = settings.metadataSource();
        if (entry >= layers.size()) {
            return 0;
        }
        int start = TemplateCall.expand(layers.subList(0, entry), resourceManager).result().map(List::size).orElse(0);
        int end = TemplateCall.expand(layers.subList(0, entry + 1), resourceManager).result().map(List::size).orElse(0);
        return end > start ? start : 0;
    }

    private static List<Optional<Resource>> companions(ResourceManager resourceManager, List<Input> inputs, PbrType type) {
        return inputs.stream()
                .map(input -> input.texture().flatMap(texture -> resourceManager.getResource(
                        TEXTURE_ID_CONVERTER.idToFile(withSuffix(input.layer().texture().get(), type.suffix())))))
                .toList();
    }

    private static ResourceLocation withSuffix(ResourceLocation id, String suffix) {
        return id.withPath(id.getPath() + suffix);
    }

    @Nullable
    private SpriteContents stitch(List<Input> inputs) {
        Albedo albedo = albedo(inputs);
        if (albedo == null) {
            return null;
        }
        try {
            return new SpriteContents(sprite, new FrameSize(albedo.width(), albedo.height()), albedo.image(),
                    withAnimation(albedo.metadata(), albedo.animation()));
        } catch (Exception e) {
            albedo.image().close();
            VeneerConstants.LOGGER.error("Failed to composite sprite {}", sprite, e);
            return null;
        }
    }

    @Nullable
    public Albedo compositeAlbedo(ResourceManager resourceManager) {
        return albedo(inputs(resourceManager));
    }

    @Nullable
    private Albedo albedo(@Nullable List<Input> inputs) {
        if (inputs == null) {
            return null;
        }
        List<NativeImage> opened = new ArrayList<>();
        NativeImage result = null;
        try {
            List<Source> loaded = loadAll(inputs, opened);
            if (loaded == null) {
                return null;
            }
            FrameSize canvas = canvas(loaded);
            List<Source> sources = render(loaded, canvas, opened);
            int width = canvas.width();
            int height = canvas.height();

            AnimationMerger.Result merged = merge(sources);
            int frameCount = merged.uniqueFrames().size();
            result = new NativeImage(width, height * frameCount, true);
            for (int frame = 0; frame < frameCount; frame++) {
                List<AnimationMerger.LayerSample> samples = merged.uniqueFrames().get(frame);
                List<FrameLayerSpec> specs = new ArrayList<>();
                for (int i = 0; i < sources.size(); i++) {
                    Source source = sources.get(i);
                    LayerDefinition layer = source.layer();
                    AnimationMerger.LayerSample sample = samples.get(i);
                    if (source.image() == null) {
                        ImageCompositor.compositeInto(result, frame * height, width, height, specs);
                        specs.clear();
                        layer.generate().orElseThrow().drawUnder(result, frame * height, width, height, layer.opacity(),
                                source.mask(), layer.invertMask());
                        continue;
                    }
                    specs.add(new FrameLayerSpec(source.image(), sample.frameIndex() * source.size().height(),
                            source.size().width(), source.size().height(),
                            layer.blend(), layer.tint(), source.mask(), layer.invertMask(),
                            sample.nextFrameIndex() * source.size().height(), sample.weight255(),
                            layer.opacity(), layer.transform(), source.color(), layer.geometry()));
                }
                ImageCompositor.compositeInto(result, frame * height, width, height, specs);
            }

            Source base = sources.stream()
                    .filter(source -> inputs.get(source.index()).metadata())
                    .findFirst()
                    .orElse(sources.get(0));
            AnimationMetadataSection animation = merged.isAnimated() ? AnimationMerger.toMetadata(merged, width, height) : null;
            Albedo albedo = new Albedo(result, width, height, animation, base.metadata());
            result = null;
            VeneerConstants.LOGGER.info("Composited {} at {}x{} with {} frame(s)", sprite, width, height, frameCount);
            return albedo;
        } catch (Exception e) {
            VeneerConstants.LOGGER.error("Failed to composite sprite {}", sprite, e);
            return null;
        } finally {
            if (result != null) {
                result.close();
            }
            opened.forEach(NativeImage::close);
        }
    }

    @Nullable
    public PbrImage compositePbr(ResourceManager resourceManager, PbrType type) {
        ResourceLocation name = withSuffix(sprite, type.suffix());
        List<Input> inputs = inputs(resourceManager);
        if (inputs == null) {
            return null;
        }
        List<Optional<Resource>> companions = companions(resourceManager, inputs, type);
        List<NativeImage> opened = new ArrayList<>();
        NativeImage result = null;
        try {
            List<Source> all = loadAll(inputs, opened);
            if (all == null) {
                return null;
            }
            List<Companion> loaded = new ArrayList<>();
            FrameSize canvas = canvas(all);
            List<Source> sources = render(all, canvas, opened);
            int width = canvas.width();
            int height = canvas.height();
            for (int i = 0; i < sources.size(); i++) {
                Source source = sources.get(i);
                Companion companion = null;
                Optional<Resource> resource = companions.get(source.index());
                if (resource.isPresent()) {
                    companion = loadCompanion(resource.get(), source, opened);
                    if (companion == null) {
                        VeneerConstants.LOGGER.error("Sprite {}: {} does not divide into frames of its size",
                                name, withSuffix(source.layer().texture().get(), type.suffix()));
                        return null;
                    }
                    companion = animateCompanion(companion, source, opened);
                } else if (type == PbrType.NORMAL && source.image() != null && source.layer().normalFromHeight().isPresent()) {
                    NativeImage normals = source.layer().normalFromHeight().get().strip(source.image(),
                            source.size().width(), source.size().height(), source.layer().geometry());
                    opened.add(normals);
                    companion = new Companion(normals, source.size());
                }
                loaded.add(companion);
            }

            AnimationMerger.Result merged = merge(sources);
            int frameCount = merged.uniqueFrames().size();
            result = new NativeImage(width, height * frameCount, true);
            for (int frame = 0; frame < frameCount; frame++) {
                List<AnimationMerger.LayerSample> samples = merged.uniqueFrames().get(frame);
                List<PbrFrameLayerSpec> specs = new ArrayList<>();
                for (int i = 0; i < sources.size(); i++) {
                    Source source = sources.get(i);
                    Companion companion = loaded.get(i);
                    AnimationMerger.LayerSample sample = samples.get(i);
                    if (source.image() == null) {
                        continue;
                    }
                    specs.add(new PbrFrameLayerSpec(source.image(), sample.frameIndex() * source.size().height(),
                            source.size().width(), source.size().height(),
                            source.mask(), source.layer().invertMask(),
                            companion == null ? null : companion.image(),
                            companion == null ? 0 : companion.yOffset(sample.frameIndex()),
                            companion == null ? 0 : companion.size().width(),
                            companion == null ? 0 : companion.size().height(),
                            sample.nextFrameIndex() * source.size().height(),
                            companion == null ? 0 : companion.yOffset(sample.nextFrameIndex()),
                            sample.weight255(), source.layer().opacity(), source.layer().transform(),
                            source.layer().geometry()));
                }
                ImageCompositor.compositePbrInto(result, frame * height, width, height, type, specs);
            }

            // vanilla's runtime lerp mixes G and B, which are discrete material flags in LabPBR specular
            AnimationMerger.Result output = type == PbrType.SPECULAR ? merged.stepped() : merged;
            AnimationMetadataSection animation = output.isAnimated() ? AnimationMerger.toMetadata(output, width, height) : null;
            PbrImage composite = new PbrImage(result, animation);
            result = null;
            VeneerConstants.LOGGER.info("Composited {} at {}x{} with {} frame(s)", name, width, height, frameCount);
            return composite;
        } catch (Exception e) {
            VeneerConstants.LOGGER.error("Failed to composite sprite {}", name, e);
            return null;
        } finally {
            if (result != null) {
                result.close();
            }
            opened.forEach(NativeImage::close);
        }
    }

    private FrameSize canvas(List<Source> sources) {
        if (settings.size().isPresent()) {
            return settings.size().get();
        }
        int width = 0;
        int height = 0;
        for (Source source : sources) {
            width = Math.max(width, source.width());
            height = Math.max(height, source.height());
        }
        if (width == 0) {
            for (Source source : sources) {
                if (source.image() != null) {
                    width = Math.max(width, source.layer().geometry().width(source.size().width()));
                    height = Math.max(height, source.layer().geometry().height(source.size().height()));
                }
            }
        }
        if (width == 0) {
            throw new IllegalArgumentException("every layer is generated, so the sprite needs a size");
        }
        return new FrameSize(width, height);
    }

    private static List<Source> render(List<Source> sources, FrameSize canvas, List<NativeImage> opened) {
        List<Source> rendered = new ArrayList<>();
        for (Source source : sources) {
            Optional<Generate> generate = source.layer().generate().filter(g -> !g.readsBelow());
            if (generate.isPresent()) {
                NativeImage image = generate.get().render(canvas.width(), canvas.height());
                opened.add(image);
                source = new Source(source.index(), source.layer(), image, source.mask(), source.metadata(), canvas,
                        source.timeline(), source.color());
            }
            rendered.add(source);
        }
        return rendered;
    }

    private AnimationMerger.Result merge(List<Source> sources) {
        return AnimationMerger.merge(sources.stream().map(Source::timeline).toList(), settings.maxFrames(),
                settings.interpolation(), settings.interpolationStep());
    }

    @Nullable
    private static Companion loadCompanion(Resource resource, Source albedo, List<NativeImage> opened) throws IOException {
        AnimationMetadataSection animation = resource.metadata().getSection(AnimationMetadataSection.SERIALIZER).orElse(null);
        NativeImage image = read(resource, opened);
        FrameSize size;
        if (animation != null) {
            size = animation.calculateFrameSize(image.getWidth(), image.getHeight());
        } else if (albedo.timeline().frames().size() > 1) {
            int frameHeight = image.getWidth() * albedo.size().height() / albedo.size().width();
            size = new FrameSize(image.getWidth(), frameHeight);
        } else {
            size = new FrameSize(image.getWidth(), image.getHeight());
        }
        boolean strip = size.width() == image.getWidth() && size.height() > 0 && image.getHeight() % size.height() == 0
                && image.getHeight() >= size.height();
        return strip ? new Companion(image, size) : null;
    }

    private static Companion animateCompanion(Companion companion, Source albedo, List<NativeImage> opened) {
        Optional<Animate> animate = albedo.layer().animate().filter(Animate::movesPixels);
        if (animate.isEmpty()) {
            return companion;
        }
        NativeImage frame = companion.image();
        if (frame.getHeight() != companion.size().height()) {
            VeneerConstants.LOGGER.warn("{} of a scrolling layer is animated, scrolling its first frame", albedo.layer().name());
            frame = new NativeImage(companion.size().width(), companion.size().height(), true);
            opened.add(frame);
            companion.image().copyRect(frame, 0, 0, 0, 0, frame.getWidth(), frame.getHeight(), false, false);
        }
        NativeImage strip = animate.get().strip(frame, albedo.timeline().frames().size(),
                albedo.size().width(), albedo.size().height());
        opened.add(strip);
        return new Companion(strip, companion.size());
    }

    @Nullable
    private List<Source> loadAll(List<Input> inputs, List<NativeImage> opened) throws IOException {
        List<Source> sources = new ArrayList<>();
        for (int i = 0; i < inputs.size(); i++) {
            Input input = inputs.get(i);
            if (!input.active()) {
                VeneerConstants.LOGGER.debug("Sprite {}: skipping layer {}, its when doesn't hold", sprite, input.layer().name());
                continue;
            }
            if (input.texture().isEmpty() && input.layer().optional() && input.layer().generate().isEmpty()) {
                VeneerConstants.LOGGER.debug("Sprite {}: skipping optional layer {}", sprite, input.layer().name());
                continue;
            }
            Source source = load(i, input, opened);
            if (source == null) {
                return null;
            }
            sources.add(source);
        }
        if (sources.isEmpty()) {
            VeneerConstants.LOGGER.error("Sprite {}: every layer was skipped", sprite);
            return null;
        }
        return sources;
    }

    @Nullable
    private Source load(int index, Input input, List<NativeImage> opened) throws IOException {
        LayerDefinition layer = input.layer();
        if (input.texture().isEmpty() && layer.generate().isEmpty()) {
            VeneerConstants.LOGGER.error("Sprite {}: missing texture {}", sprite, layer.name());
            return null;
        }
        if (layer.mask().isPresent() && input.mask().isEmpty()) {
            VeneerConstants.LOGGER.error("Sprite {}: missing mask {}", sprite, layer.mask().get());
            return null;
        }

        for (Map.Entry<ResourceLocation, Optional<Resource>> entry : input.colorTextures().entrySet()) {
            if (entry.getValue().isEmpty()) {
                VeneerConstants.LOGGER.error("Sprite {}: missing color texture {}", sprite, entry.getKey());
                return null;
            }
        }

        Map<ResourceLocation, ColorDefinition.Pixels> pixels = new HashMap<>();
        for (Map.Entry<ResourceLocation, Optional<Resource>> entry : input.colorTextures().entrySet()) {
            pixels.put(entry.getKey(), pixels(read(entry.getValue().get(), opened)));
        }
        DataResult<ColorOps> color = layer.color().resolve(pixels::get);
        if (color.isError()) {
            VeneerConstants.LOGGER.error("Sprite {}: {}", sprite, color.error().orElseThrow().message());
            return null;
        }

        NativeImage mask = input.mask().isPresent() ? read(input.mask().get(), opened) : null;
        if (layer.generate().isPresent()) {
            return new Source(index, layer, null, mask, ResourceMetadata.EMPTY, new FrameSize(0, 0),
                    new AnimationMerger.Timeline(List.of(new AnimationMerger.Frame(0, 1)), false), color.getOrThrow());
        }
        Resource texture = input.texture().get();
        ResourceMetadata metadata = texture.metadata();
        NativeImage image = read(texture, opened);

        AnimationMetadataSection animation = metadata.getSection(AnimationMetadataSection.SERIALIZER).orElse(null);
        if (animation == null && layer.animate().isPresent()) {
            Animate animate = layer.animate().get();
            int count = animate.frameCount(image.getWidth(), image.getHeight());
            if (count > settings.maxFrames()) {
                VeneerConstants.LOGGER.error("Sprite {}: animating {} needs {} frames, more than max_frames {}. Raise max_frames, set frames or use a bigger dx/dy",
                        sprite, layer.name(), count, settings.maxFrames());
                return null;
            }
            NativeImage strip = animate.strip(image, count, image.getWidth(), image.getHeight());
            opened.add(strip);
            List<AnimationMerger.Frame> frames = IntStream.range(0, count)
                    .mapToObj(i -> new AnimationMerger.Frame(i, animate.frametime()))
                    .toList();
            return new Source(index, layer, strip, mask, metadata, new FrameSize(image.getWidth(), image.getHeight()),
                    new AnimationMerger.Timeline(frames, animate.interpolate() && count > 1), color.getOrThrow());
        }
        if (animation != null && layer.animate().isPresent()) {
            VeneerConstants.LOGGER.error("Sprite {}: {} is already animated, animate only works on static textures",
                    sprite, layer.name());
            return null;
        }
        if (animation == null) {
            return new Source(index, layer, image, mask, metadata, new FrameSize(image.getWidth(), image.getHeight()),
                    new AnimationMerger.Timeline(List.of(new AnimationMerger.Frame(0, 1)), false), color.getOrThrow());
        }

        FrameSize size = animation.calculateFrameSize(image.getWidth(), image.getHeight());
        if (size.width() != image.getWidth() || image.getHeight() % size.height() != 0) {
            VeneerConstants.LOGGER.error("Sprite {}: {} is {}x{}, not a vertical strip of {}x{} frames",
                    sprite, layer.name(), image.getWidth(), image.getHeight(), size.width(), size.height());
            return null;
        }
        List<AnimationMerger.Frame> frames = frames(animation, image.getHeight() / size.height(), layer.texture().get());
        return new Source(index, layer, image, mask, metadata, size,
                new AnimationMerger.Timeline(frames, animation.isInterpolatedFrames() && frames.size() > 1), color.getOrThrow());
    }

    private List<AnimationMerger.Frame> frames(AnimationMetadataSection animation, int frameCount, ResourceLocation texture) {
        List<AnimationMerger.Frame> listed = new ArrayList<>();
        animation.forEachFrame((index, time) -> listed.add(new AnimationMerger.Frame(index, time)));
        if (listed.isEmpty()) {
            for (int i = 0; i < frameCount; i++) {
                listed.add(new AnimationMerger.Frame(i, animation.getDefaultFrameTime()));
            }
        }

        List<AnimationMerger.Frame> valid = listed.stream()
                .filter(frame -> frame.index() >= 0 && frame.index() < frameCount && frame.duration() > 0)
                .toList();
        if (valid.size() != listed.size()) {
            VeneerConstants.LOGGER.warn("Sprite {}: skipping invalid animation frames in {}", sprite, texture);
        }
        return valid.isEmpty() ? List.of(new AnimationMerger.Frame(0, 1)) : valid;
    }

    private static ColorDefinition.Pixels pixels(NativeImage image) {
        int[] abgr = new int[image.getWidth() * image.getHeight()];
        for (int y = 0; y < image.getHeight(); y++) {
            for (int x = 0; x < image.getWidth(); x++) {
                abgr[y * image.getWidth() + x] = PixelMath.swap(PixelMath.argb(image, x, y));
            }
        }
        return new ColorDefinition.Pixels(image.getWidth(), abgr);
    }

    private static NativeImage read(Resource resource, List<NativeImage> opened) throws IOException {
        try (InputStream stream = resource.open()) {
            NativeImage image = NativeImage.read(stream);
            opened.add(image);
            return image;
        }
    }

    private static ResourceMetadata withAnimation(ResourceMetadata base, @Nullable AnimationMetadataSection animation) {
        return new ResourceMetadata() {
            @Override
            @SuppressWarnings("unchecked")
            public <T> Optional<T> getSection(MetadataSectionSerializer<T> serializer) {
                if (serializer == AnimationMetadataSection.SERIALIZER) {
                    return Optional.ofNullable((T) animation);
                }
                return base.getSection(serializer);
            }
        };
    }

    @Override
    public SpriteSourceType type() {
        return TYPE;
    }

    public record Albedo(NativeImage image, int width, int height, @Nullable AnimationMetadataSection animation,
                         ResourceMetadata metadata) {
    }

    public record PbrImage(NativeImage image, @Nullable AnimationMetadataSection animation) {
    }

    private record Input(LayerDefinition layer, boolean active, boolean metadata, Optional<Resource> texture, Optional<Resource> mask,
                         Map<ResourceLocation, Optional<Resource>> colorTextures) {
    }

    private record Source(int index, LayerDefinition layer, @Nullable NativeImage image, @Nullable NativeImage mask,
                          ResourceMetadata metadata, FrameSize size, AnimationMerger.Timeline timeline,
                          ColorOps color) {
        int width() {
            int own = layer.generate().isEmpty() && layer.geometry().fills() ? layer.geometry().width(size.width()) : 0;
            return mask == null ? own : Math.max(own, mask.getWidth());
        }

        int height() {
            int own = layer.generate().isEmpty() && layer.geometry().fills() ? layer.geometry().height(size.height()) : 0;
            return mask == null ? own : Math.max(own, mask.getHeight());
        }
    }

    private record Companion(NativeImage image, FrameSize size) {
        int yOffset(int frameIndex) {
            return frameIndex % (image.getHeight() / size.height()) * size.height();
        }
    }
}
