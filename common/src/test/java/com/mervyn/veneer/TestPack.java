package com.mervyn.veneer;

import com.mervyn.veneer.pbr.VeneerPbrRegistry;
import com.mervyn.veneer.pbr.VirtualPackResources;
import com.mervyn.veneer.texture.StandaloneTextures;
import net.minecraft.resources.Identifier;
import net.minecraft.server.packs.PackResources;
import net.minecraft.server.packs.resources.Resource;
import net.minecraft.server.packs.resources.ResourceManager;
import net.minecraft.server.packs.resources.ResourceMetadata;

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
import java.util.function.IntBinaryOperator;
import java.util.function.Predicate;
import java.util.stream.Collectors;
import java.util.stream.Stream;

public final class TestPack implements ResourceManager {
    private final Map<Identifier, Resource> files = new HashMap<>();
    private final Map<Identifier, byte[]> bytes = new HashMap<>();

    public TestPack png(Identifier path, int argb) {
        return png(path, 2, 2, (x, y) -> argb);
    }

    public TestPack png(Identifier path, int width, int height, IntBinaryOperator argbAt) {
        BufferedImage image = new BufferedImage(width, height, BufferedImage.TYPE_INT_ARGB);
        for (int y = 0; y < height; y++) {
            for (int x = 0; x < width; x++) {
                image.setRGB(x, y, argbAt.applyAsInt(x, y));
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

    public TestPack json(Identifier path, String json) {
        return put(path, json.getBytes(StandardCharsets.UTF_8));
    }

    private TestPack put(Identifier path, byte[] data) {
        bytes.put(path, data);
        files.put(path, new Resource(VirtualPackResources.INSTANCE, () -> new ByteArrayInputStream(data),
                ResourceMetadata.EMPTY_SUPPLIER));
        return this;
    }

    public void mcmeta(Identifier path, String json) {
        byte[] data = bytes.get(path);
        files.put(path, new Resource(VirtualPackResources.INSTANCE, () -> new ByteArrayInputStream(data),
                () -> ResourceMetadata.fromJsonStream(new ByteArrayInputStream(json.getBytes(StandardCharsets.UTF_8)))));
    }

    public Optional<Resource> raw(Identifier location) {
        return Optional.ofNullable(files.get(location));
    }

    public static int pixel(Resource resource, int x, int y) throws IOException {
        try (InputStream stream = resource.open()) {
            return ImageIO.read(stream).getRGB(x, y);
        }
    }

    @Override
    public Optional<Resource> getResource(Identifier location) {
        Optional<Resource> found = raw(location);
        if (VeneerPbrRegistry.isResolving()) {
            return found;
        }
        Optional<Resource> standalone = StandaloneTextures.find(location, found.isPresent(), this);
        if (standalone.isPresent() || found.isPresent()) {
            return standalone.isPresent() ? standalone : found;
        }
        VeneerPbrRegistry.Recipe recipe = VeneerPbrRegistry.get(location);
        return recipe == null ? found : VeneerPbrRegistry.build(location, recipe, this);
    }

    @Override
    public Set<String> getNamespaces() {
        return files.keySet().stream().map(Identifier::getNamespace).collect(Collectors.toSet());
    }

    @Override
    public List<Resource> getResourceStack(Identifier location) {
        return raw(location).stream().toList();
    }

    @Override
    public Map<Identifier, Resource> listResources(String path, Predicate<Identifier> filter) {
        return files.entrySet().stream()
                .filter(entry -> entry.getKey().getPath().startsWith(path + "/") && filter.test(entry.getKey()))
                .collect(Collectors.toMap(Map.Entry::getKey, Map.Entry::getValue));
    }

    @Override
    public Map<Identifier, List<Resource>> listResourceStacks(String path, Predicate<Identifier> filter) {
        return listResources(path, filter).entrySet().stream()
                .collect(Collectors.toMap(Map.Entry::getKey, entry -> List.of(entry.getValue())));
    }

    @Override
    public Stream<PackResources> listPacks() {
        return Stream.empty();
    }
}
