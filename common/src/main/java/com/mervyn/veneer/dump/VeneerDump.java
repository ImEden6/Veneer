package com.mervyn.veneer.dump;

import com.google.gson.GsonBuilder;
import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.mervyn.veneer.VeneerConstants;
import com.mervyn.veneer.atlas.CompositeSpriteSource;
import com.mervyn.veneer.composite.PbrType;
import com.mervyn.veneer.pbr.VeneerPbrRegistry;
import com.mervyn.veneer.pbr.VirtualPbrResource;
import com.mervyn.veneer.texture.TextureDefinition;
import com.mojang.blaze3d.platform.NativeImage;
import com.mojang.serialization.JsonOps;
import net.minecraft.ChatFormatting;
import net.minecraft.Util;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.texture.atlas.SpriteSource;
import net.minecraft.client.resources.metadata.animation.AnimationMetadataSection;
import net.minecraft.client.resources.metadata.animation.FrameSize;
import net.minecraft.client.resources.metadata.texture.TextureMetadataSection;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.packs.metadata.MetadataSectionType;
import net.minecraft.server.packs.resources.Resource;
import net.minecraft.server.packs.resources.ResourceManager;
import net.minecraft.server.packs.resources.ResourceMetadata;
import net.minecraft.util.ExtraCodecs;
import org.jetbrains.annotations.Nullable;

import java.io.IOException;
import java.io.InputStream;
import java.io.Reader;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.function.Consumer;
import java.util.stream.Stream;

public final class VeneerDump {
    private static final Map<ResourceLocation, CompositeSpriteSource> COMPOSITES = new ConcurrentHashMap<>();
    private static final MetadataSectionType<JsonElement> FUSION = MetadataSectionType.fromCodec("fusion", ExtraCodecs.JSON);
    private static final AtomicBoolean RUNNING = new AtomicBoolean();

    private VeneerDump() {
    }

    public static void record(CompositeSpriteSource source) {
        COMPOSITES.put(source.sprite(), source);
    }

    public static void clear() {
        COMPOSITES.clear();
    }

    public static List<ResourceLocation> ids(ResourceManager resourceManager) {
        Set<ResourceLocation> ids = new TreeSet<>(COMPOSITES.keySet());
        standalone(resourceManager).forEach(source -> ids.add(source.sprite()));
        return List.copyOf(ids);
    }

    @Nullable
    public static CompositeSpriteSource find(ResourceManager resourceManager, ResourceLocation sprite) {
        CompositeSpriteSource recorded = COMPOSITES.get(sprite);
        if (recorded != null) {
            return recorded;
        }
        return standalone(resourceManager).stream().filter(source -> source.sprite().equals(sprite)).findFirst().orElse(null);
    }

    public static void preview(ResourceLocation sprite, Consumer<Component> feedback) {
        Minecraft minecraft = Minecraft.getInstance();
        ResourceManager resourceManager = minecraft.getResourceManager();
        feedback.accept(Component.literal("Building " + sprite + "..."));
        Util.backgroundExecutor().execute(() -> {
            CompositeSpriteSource source = find(resourceManager, sprite);
            CompositeSpriteSource.Albedo albedo = source == null ? null : VeneerPbrRegistry.resolve(() -> source.compositeAlbedo(resourceManager));
            if (albedo == null) {
                Component message = Component.literal(source == null ? "No Veneer texture " + sprite : "Failed to build " + sprite + ", see the log")
                        .withStyle(ChatFormatting.RED);
                minecraft.execute(() -> feedback.accept(message));
                return;
            }
            CompositeSpriteSource.PbrImage[] maps = new CompositeSpriteSource.PbrImage[PbrType.values().length];
            for (PbrType type : PbrType.values()) {
                if (VeneerPbrRegistry.resolve(() -> source.hasPbr(resourceManager, type))) {
                    maps[type.ordinal()] = VeneerPbrRegistry.resolve(() -> source.compositePbr(resourceManager, type));
                }
            }
            minecraft.execute(() -> minecraft.setScreen(new PreviewScreen(sprite, albedo, maps[PbrType.NORMAL.ordinal()], maps[PbrType.SPECULAR.ordinal()])));
        });
    }

    public static void start(Consumer<Component> feedback) {
        if (!RUNNING.compareAndSet(false, true)) {
            feedback.accept(Component.literal("A dump is already running").withStyle(ChatFormatting.RED));
            return;
        }
        Minecraft minecraft = Minecraft.getInstance();
        Path dir = minecraft.gameDirectory.toPath().resolve("veneer-dump");
        feedback.accept(Component.literal("Dumping Veneer textures..."));
        Util.backgroundExecutor().execute(() -> {
            Component message;
            try {
                Result result = write(minecraft.getResourceManager(), dir);
                message = Component.literal("Dumped " + result.files + " file(s) to " + dir
                        + (result.failed == 0 ? "" : ", " + result.failed + " failed, see the log"));
            } catch (IOException | RuntimeException e) {
                VeneerConstants.LOGGER.error("Veneer dump failed", e);
                message = Component.literal("Dump failed: " + e.getMessage()).withStyle(ChatFormatting.RED);
            } finally {
                RUNNING.set(false);
            }
            Component done = message;
            minecraft.execute(() -> feedback.accept(done));
        });
    }

    public static Result write(ResourceManager resourceManager, Path dir) throws IOException {
        if (Files.exists(dir)) {
            try (Stream<Path> old = Files.walk(dir)) {
                for (Path path : old.sorted(Comparator.reverseOrder()).toList()) {
                    Files.delete(path);
                }
            }
        }
        Result result = new Result();
        List<CompositeSpriteSource> sources = new ArrayList<>(COMPOSITES.values());
        sources.addAll(standalone(resourceManager));
        for (CompositeSpriteSource source : sources) {
            composite(resourceManager, dir, source, result);
        }

        VeneerPbrRegistry.recipes().forEach((path, recipe) -> {
            if (recipe instanceof VeneerPbrRegistry.PbrRecipe) {
                return;
            }
            Resource resource = VeneerPbrRegistry.resolve(() -> recipe.build(resourceManager));
            if (resource == null) {
                result.failed++;
                return;
            }
            try (InputStream stream = resource.open()) {
                Path file = file(dir, path);
                Files.createDirectories(file.getParent());
                Files.write(file, stream.readAllBytes());
                result.files++;
                meta(file, sections(resource.metadata(), true), result);
            } catch (IOException e) {
                VeneerConstants.LOGGER.error("Failed to dump {}", path, e);
                result.failed++;
            }
        });
        VeneerConstants.LOGGER.info("Dumped {} file(s) to {}, {} failed", result.files, dir, result.failed);
        return result;
    }

    private static List<CompositeSpriteSource> standalone(ResourceManager resourceManager) {
        List<CompositeSpriteSource> sources = new ArrayList<>();
        TextureDefinition.FILES.listMatchingResources(resourceManager).forEach((file, resource) -> {
            ResourceLocation texture = TextureDefinition.FILES.fileToId(file);
            try (Reader reader = resource.openAsReader()) {
                TextureDefinition.CODEC.parse(JsonOps.INSTANCE, JsonParser.parseReader(reader)).result()
                        .filter(definition -> !definition.settings().skipIfExists() || VeneerPbrRegistry.resolve(() ->
                                resourceManager.getResource(SpriteSource.TEXTURE_ID_CONVERTER.idToFile(texture)).isEmpty()))
                        .ifPresent(definition -> sources.add(definition.source(texture)));
            } catch (IOException | RuntimeException e) {
                VeneerConstants.LOGGER.error("Failed to read texture definition {}", file, e);
            }
        });
        return sources;
    }

    private static void composite(ResourceManager resourceManager, Path dir, CompositeSpriteSource source, Result result) {
        ResourceLocation sprite = source.sprite();
        CompositeSpriteSource.Albedo albedo = VeneerPbrRegistry.resolve(() -> source.compositeAlbedo(resourceManager));
        if (albedo == null) {
            return;
        }
        try (NativeImage image = albedo.image()) {
            JsonObject meta = sections(albedo.metadata(), false);
            if (albedo.animation() != null) {
                meta.add("animation", animation(albedo.animation()));
            }
            png(file(dir, SpriteSource.TEXTURE_ID_CONVERTER.idToFile(sprite)), image, meta, result);
        }

        for (PbrType type : PbrType.values()) {
            if (!VeneerPbrRegistry.resolve(() -> source.hasPbr(resourceManager, type))) {
                continue;
            }
            CompositeSpriteSource.PbrImage pbr = VeneerPbrRegistry.resolve(() -> source.compositePbr(resourceManager, type));
            if (pbr == null) {
                result.failed++;
                continue;
            }
            try (NativeImage image = pbr.image()) {
                JsonObject meta = new JsonObject();
                if (pbr.animation() != null) {
                    meta.add("animation", animation(pbr.animation()));
                }
                ResourceLocation id = sprite.withPath(sprite.getPath() + type.suffix());
                png(file(dir, SpriteSource.TEXTURE_ID_CONVERTER.idToFile(id)), image, meta, result);
            }
        }
    }

    private static void png(Path file, NativeImage image, JsonObject meta, Result result) {
        try {
            Files.createDirectories(file.getParent());
            Files.write(file, VirtualPbrResource.encode(image, image.getHeight()));
            result.files++;
            meta(file, meta, result);
        } catch (IOException e) {
            VeneerConstants.LOGGER.error("Failed to dump {}", file, e);
            result.failed++;
        }
    }

    private static void meta(Path png, JsonObject meta, Result result) throws IOException {
        if (meta.isEmpty()) {
            return;
        }
        Files.writeString(png.resolveSibling(png.getFileName() + ".mcmeta"),
                new GsonBuilder().setPrettyPrinting().create().toJson(meta), StandardCharsets.UTF_8);
        result.files++;
    }

    private static JsonObject sections(ResourceMetadata metadata, boolean animation) {
        JsonObject json = new JsonObject();
        if (animation) {
            metadata.getSection(AnimationMetadataSection.SERIALIZER).ifPresent(section ->
                    json.add("animation", animation(section)));
        }
        metadata.getSection(TextureMetadataSection.SERIALIZER).ifPresent(section ->
                json.add("texture", texture(section)));
        metadata.getSection(FUSION).ifPresent(section -> json.add("fusion", section));
        return json;
    }

    private static JsonObject animation(AnimationMetadataSection animation) {
        JsonObject json = new JsonObject();
        JsonArray frames = new JsonArray();
        animation.forEachFrame((index, time) -> {
            if (time == animation.getDefaultFrameTime()) {
                frames.add(index);
            } else {
                JsonObject frame = new JsonObject();
                frame.addProperty("index", index);
                frame.addProperty("time", time);
                frames.add(frame);
            }
        });
        if (!frames.isEmpty()) {
            json.add("frames", frames);
        }
        FrameSize size = animation.calculateFrameSize(-1, -1);
        if (size.width() > 0) {
            json.addProperty("width", size.width());
        }
        if (size.height() > 0) {
            json.addProperty("height", size.height());
        }
        if (animation.getDefaultFrameTime() != AnimationMetadataSection.DEFAULT_FRAME_TIME) {
            json.addProperty("frametime", animation.getDefaultFrameTime());
        }
        if (animation.isInterpolatedFrames()) {
            json.addProperty("interpolate", true);
        }
        return json;
    }

    private static JsonObject texture(TextureMetadataSection texture) {
        JsonObject json = new JsonObject();
        json.addProperty("blur", texture.isBlur());
        json.addProperty("clamp", texture.isClamp());
        return json;
    }

    private static Path file(Path dir, ResourceLocation path) {
        return dir.resolve("assets").resolve(path.getNamespace()).resolve(path.getPath());
    }

    public static final class Result {
        int files;
        int failed;

        public int files() {
            return files;
        }

        public int failed() {
            return failed;
        }
    }
}
