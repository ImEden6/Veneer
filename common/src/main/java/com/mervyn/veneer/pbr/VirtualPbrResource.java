package com.mervyn.veneer.pbr;

import com.mervyn.veneer.VeneerConstants;
import com.mervyn.veneer.atlas.CompositeSpriteSource;
import com.mervyn.veneer.composite.PixelMath;
import com.mojang.blaze3d.platform.NativeImage;
import net.minecraft.client.resources.metadata.animation.AnimationMetadataSection;
import net.minecraft.server.packs.resources.Resource;
import net.minecraft.server.packs.resources.ResourceManager;
import net.minecraft.server.packs.resources.ResourceMetadata;
import org.jetbrains.annotations.Nullable;

import javax.imageio.ImageIO;
import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;

public final class VirtualPbrResource {
    private VirtualPbrResource() {
    }

    @Nullable
    public static Resource create(VeneerPbrRegistry.PbrRecipe recipe, ResourceManager resourceManager) {
        CompositeSpriteSource.PbrImage composite = recipe.source().compositePbr(resourceManager, recipe.type());
        if (composite == null) {
            return null;
        }

        byte[] png;
        try {
            png = encode(composite.image(), composite.image().getHeight());
        } catch (IOException e) {
            VeneerConstants.LOGGER.error("Failed to encode {} companion of {}", recipe.type(), recipe.source().sprite(), e);
            return null;
        } finally {
            composite.image().close();
        }

        ResourceMetadata metadata = composite.animation() == null ? ResourceMetadata.EMPTY
                : new ResourceMetadata.Builder().put(AnimationMetadataSection.SERIALIZER, composite.animation()).build();
        return new Resource(VirtualPackResources.INSTANCE, () -> new ByteArrayInputStream(png), () -> metadata);
    }

    public static byte[] encode(NativeImage image, int height) throws IOException {
        BufferedImage buffered = new BufferedImage(image.getWidth(), height, BufferedImage.TYPE_INT_ARGB);
        for (int y = 0; y < height; y++) {
            for (int x = 0; x < image.getWidth(); x++) {
                buffered.setRGB(x, y, PixelMath.argb(image, x, y));
            }
        }
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        ImageIO.write(buffered, "png", out);
        return out.toByteArray();
    }
}
