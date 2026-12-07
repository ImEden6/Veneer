package com.mervyn.veneer.texture;

import com.google.gson.JsonParser;
import com.mervyn.veneer.atlas.CompositeSpriteSource;
import com.mervyn.veneer.pbr.VeneerPbrRegistry;
import com.mervyn.veneer.pbr.VirtualPackResources;
import com.mojang.serialization.JsonOps;
import net.minecraft.client.renderer.texture.atlas.SpriteSource;
import net.minecraft.client.resources.metadata.animation.AnimationMetadataSection;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.packs.PackResources;
import net.minecraft.server.packs.resources.Resource;
import net.minecraft.server.packs.resources.ResourceManager;
import net.minecraft.server.packs.resources.ResourceMetadata;
import org.junit.jupiter.api.Test;

import javax.imageio.ImageIO;
import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.function.Predicate;
import java.util.stream.Collectors;
import java.util.stream.Stream;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;

class StandaloneTexturesTest {
    private static final ResourceLocation ZOMBIE = ResourceLocation.parse("minecraft:textures/entity/zombie/zombie.png");
    private static final ResourceLocation ZOMBIE_DEFINITION = ResourceLocation.parse("minecraft:veneer/textures/entity/zombie/zombie.json");

    @Test
    void definitionPathMapsToTexturePath() {
        assertEquals(ZOMBIE, SpriteSource.TEXTURE_ID_CONVERTER.idToFile(TextureDefinition.FILES.fileToId(ZOMBIE_DEFINITION)));
    }

    @Test
    void overridesExistingTextureAndReadsTheOriginalUnderneath() throws IOException {
        Pack pack = new Pack()
                .png(ZOMBIE, 0xFF808080)
                .json(ZOMBIE_DEFINITION, """
                        {"layers": [{"texture": "minecraft:entity/zombie/zombie"}, {"texture": "minecraft:entity/zombie/zombie", "tint": "#FF0000", "blend": "multiply"}]}""");
        assertEquals(0xFF400000, pixel(pack.getResource(ZOMBIE).orElseThrow()));
    }

    @Test
    void missingOptionalLayerIsSkipped() throws IOException {
        ResourceLocation target = ResourceLocation.parse("mypack:textures/entity/thing.png");
        Pack pack = new Pack()
                .png(ResourceLocation.parse("minecraft:textures/block/stone.png"), 0xFF123456)
                .json(ResourceLocation.parse("mypack:veneer/textures/entity/thing.json"), """
                        {"layers": [{"texture": "minecraft:block/stone"}, {"texture": "othermod:block/nope", "optional": true}]}""");
        assertEquals(0xFF123456, pixel(pack.getResource(target).orElseThrow()));
    }

    @Test
    void skipIfExistsKeepsThePackTexture() {
        Pack pack = new Pack()
                .png(ZOMBIE, 0xFF808080)
                .json(ZOMBIE_DEFINITION, """
                        {"skip_if_exists": true, "layers": [{"texture": "minecraft:entity/zombie/zombie", "tint": "#FF0000"}]}""");
        Resource original = pack.raw(ZOMBIE).orElseThrow();
        assertSame(original, pack.getResource(ZOMBIE).orElseThrow());
    }

    @Test
    void paletteTexturesLoadFromThePack() throws IOException {
        ResourceLocation target = ResourceLocation.parse("mypack:textures/entity/thing.png");
        Pack pack = new Pack()
                .png(ResourceLocation.parse("minecraft:textures/block/stone.png"), 0xFF111111)
                .png(ResourceLocation.parse("mypack:textures/palette/key.png"), 0xFF111111)
                .png(ResourceLocation.parse("mypack:textures/palette/red.png"), 0xFFAA0000)
                .json(ResourceLocation.parse("mypack:veneer/textures/entity/thing.json"), """
                        {"layers": [{"texture": "minecraft:block/stone", "palette": {"key": "mypack:palette/key", "target": "mypack:palette/red"}}]}""");
        assertEquals(0xFFAA0000, pixel(pack.getResource(target).orElseThrow()));
    }

    @Test
    void missingPaletteTextureFailsTheComposite() {
        ResourceLocation target = ResourceLocation.parse("mypack:textures/entity/thing.png");
        Pack pack = new Pack()
                .png(ResourceLocation.parse("minecraft:textures/block/stone.png"), 0xFF111111)
                .json(ResourceLocation.parse("mypack:veneer/textures/entity/thing.json"), """
                        {"layers": [{"texture": "minecraft:block/stone", "palette": {"key": "mypack:palette/key", "target": "mypack:palette/red"}}]}""");
        assertTrue(pack.getResource(target).isEmpty());
    }

    @Test
    void animatedLayerBecomesAStripWithMetadata() {
        Pack pack = new Pack().png(ResourceLocation.parse("minecraft:textures/block/stone.png"), 0xFF808080);
        TextureDefinition definition = TextureDefinition.CODEC.parse(JsonOps.INSTANCE, JsonParser.parseString("""
                {"layers": [{"texture": "minecraft:block/stone", "animate": {"type": "pulse", "frames": 4, "frametime": 3}}]}""")).getOrThrow();
        CompositeSpriteSource.Albedo albedo = definition.source(ResourceLocation.parse("mypack:entity/thing")).compositeAlbedo(pack);
        try {
            assertEquals(2, albedo.height());
            AnimationMetadataSection animation = albedo.animation();
            int frames = albedo.image().getHeight() / albedo.height();
            int[] ticks = {0};
            animation.forEachFrame((index, time) -> ticks[0] += time);
            assertEquals(12, ticks[0] == 0 ? frames * animation.getDefaultFrameTime() : ticks[0]);
        } finally {
            albedo.image().close();
        }
    }

    @Test
    void animateOnAnAnimatedTextureFails() {
        Pack pack = new Pack().png(ResourceLocation.parse("minecraft:textures/block/stone.png"), 0xFF808080);
        pack.mcmeta(ResourceLocation.parse("minecraft:textures/block/stone.png"), "{\"animation\": {}}");
        TextureDefinition definition = TextureDefinition.CODEC.parse(JsonOps.INSTANCE, JsonParser.parseString("""
                {"layers": [{"texture": "minecraft:block/stone", "animate": {"type": "pulse"}}]}""")).getOrThrow();
        assertNull(definition.source(ResourceLocation.parse("mypack:entity/thing")).compositeAlbedo(pack));
    }

    @Test
    void pbrMapIsBuiltFromLayers() {
        Pack pack = new Pack()
                .png(ResourceLocation.parse("minecraft:textures/block/stone.png"), 0xFF808080)
                .png(ResourceLocation.parse("minecraft:textures/block/stone_n.png"), 0xFF8080FF)
                .json(ResourceLocation.parse("mypack:veneer/textures/entity/thing.json"), """
                        {"layers": [{"texture": "minecraft:block/stone"}]}""");
        assertTrue(pack.getResource(ResourceLocation.parse("mypack:textures/entity/thing_n.png")).isPresent());
        assertTrue(pack.getResource(ResourceLocation.parse("mypack:textures/entity/thing_s.png")).isEmpty());
    }

    private static int pixel(Resource resource) throws IOException {
        try (InputStream stream = resource.open()) {
            return ImageIO.read(stream).getRGB(0, 0);
        }
    }

    private static final class Pack implements ResourceManager {
        private final Map<ResourceLocation, Resource> files = new HashMap<>();
        private final Map<ResourceLocation, byte[]> bytes = new HashMap<>();

        Pack png(ResourceLocation path, int argb) {
            BufferedImage image = new BufferedImage(2, 2, BufferedImage.TYPE_INT_ARGB);
            for (int y = 0; y < 2; y++) {
                for (int x = 0; x < 2; x++) {
                    image.setRGB(x, y, argb);
                }
            }
            ByteArrayOutputStream out = new ByteArrayOutputStream();
            try {
                ImageIO.write(image, "png", out);
            } catch (IOException e) {
                throw new RuntimeException(e);
            }
            return put(path, out.toByteArray());
        }

        Pack json(ResourceLocation path, String json) {
            return put(path, json.getBytes(StandardCharsets.UTF_8));
        }

        private Pack put(ResourceLocation path, byte[] data) {
            bytes.put(path, data);
            files.put(path, new Resource(VirtualPackResources.INSTANCE, () -> new ByteArrayInputStream(data),
                    ResourceMetadata.EMPTY_SUPPLIER));
            return this;
        }

        void mcmeta(ResourceLocation path, String json) {
            byte[] data = bytes.get(path);
            files.put(path, new Resource(VirtualPackResources.INSTANCE, () -> new ByteArrayInputStream(data),
                    () -> ResourceMetadata.fromJsonStream(new ByteArrayInputStream(json.getBytes(StandardCharsets.UTF_8)))));
        }

        Optional<Resource> raw(ResourceLocation location) {
            return Optional.ofNullable(files.get(location));
        }

        @Override
        public Optional<Resource> getResource(ResourceLocation location) {
            Optional<Resource> found = raw(location);
            if (VeneerPbrRegistry.isResolving()) {
                return found;
            }
            Optional<Resource> standalone = StandaloneTextures.find(location, found.isPresent(), this);
            return standalone.isPresent() ? standalone : found;
        }

        @Override
        public Set<String> getNamespaces() {
            return files.keySet().stream().map(ResourceLocation::getNamespace).collect(Collectors.toSet());
        }

        @Override
        public List<Resource> getResourceStack(ResourceLocation location) {
            return raw(location).stream().toList();
        }

        @Override
        public Map<ResourceLocation, Resource> listResources(String path, Predicate<ResourceLocation> filter) {
            return files.entrySet().stream()
                    .filter(entry -> entry.getKey().getPath().startsWith(path + "/") && filter.test(entry.getKey()))
                    .collect(Collectors.toMap(Map.Entry::getKey, Map.Entry::getValue));
        }

        @Override
        public Map<ResourceLocation, List<Resource>> listResourceStacks(String path, Predicate<ResourceLocation> filter) {
            return listResources(path, filter).entrySet().stream()
                    .collect(Collectors.toMap(Map.Entry::getKey, entry -> List.of(entry.getValue())));
        }

        @Override
        public Stream<PackResources> listPacks() {
            return Stream.empty();
        }
    }
}
