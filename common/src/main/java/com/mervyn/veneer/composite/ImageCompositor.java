package com.mervyn.veneer.composite;

import com.mojang.blaze3d.platform.NativeImage;
import net.minecraft.util.ARGB;

import java.util.ArrayList;
import java.util.List;

public final class ImageCompositor {
    private ImageCompositor() {
    }

    public static NativeImage composite(List<LayerSpec> layers) {
        if (layers.isEmpty()) {
            throw new IllegalArgumentException("Cannot composite an empty layer list");
        }

        List<NativeImage> inputs = new ArrayList<>();
        for (LayerSpec layer : layers) {
            inputs.add(layer.image());
            if (layer.mask() != null) {
                inputs.add(layer.mask());
            }
        }
        int width = inputs.stream().mapToInt(NativeImage::getWidth).max().getAsInt();
        int height = inputs.stream().mapToInt(NativeImage::getHeight).max().getAsInt();
        for (NativeImage input : inputs) {
            ImageScaler.validate(input.getWidth(), input.getHeight(), width, height);
        }
        for (LayerSpec layer : layers) {
            layer.transform().validate(layer.image().getWidth(), layer.image().getHeight());
        }

        NativeImage canvas = new NativeImage(width, height, true);
        compositeInto(canvas, 0, width, height, layers.stream()
                .map(layer -> new FrameLayerSpec(layer.image(), 0, layer.image().getWidth(), layer.image().getHeight(),
                        layer.blendMode(), layer.tintRgb(), layer.mask(), layer.invertMask(),
                        0, 0, layer.opacity(), layer.transform(), ColorOps.NONE, Geometry.NONE))
                .toList());
        return canvas;
    }

    public static void compositeInto(NativeImage dst, int dstYOffset, int targetFrameW, int targetFrameH, List<FrameLayerSpec> layers) {
        for (FrameLayerSpec layer : layers) {
            layer.geometry().validate(layer.srcFrameW(), layer.srcFrameH(), targetFrameW, targetFrameH, layer.transform());
            if (layer.mask() != null) {
                ImageScaler.validate(layer.mask().getWidth(), layer.mask().getHeight(), targetFrameW, targetFrameH);
            }
        }

        int[] src = new int[2];
        for (FrameLayerSpec layer : layers) {
            NativeImage mask = layer.mask();
            Geometry geometry = layer.geometry();
            for (int y = 0; y < targetFrameH; y++) {
                int dstY = dstYOffset + y;
                for (int x = 0; x < targetFrameW; x++) {
                    if (!geometry.locate(x, y, targetFrameW, targetFrameH, layer.srcFrameW(), layer.srcFrameH(),
                            layer.srcFrameW(), layer.srcFrameH(), layer.transform(), src)) {
                        continue;
                    }
                    int srcX = src[0];
                    int srcY = src[1];
                    int pixel = abgr(layer.image(), srcX, layer.srcYOffset() + srcY);
                    if (layer.interpWeight255() > 0) {
                        pixel = PixelMath.lerpAbgr(pixel, abgr(layer.image(), srcX, layer.nextSrcYOffset() + srcY),
                                layer.interpWeight255() / 255.0F);
                    }
                    pixel = layer.color().apply(pixel, x, y);
                    if (layer.tintRgb().isPresent()) {
                        pixel = PixelMath.applyTint(pixel, layer.tintRgb().getAsInt());
                    }
                    if (mask != null) {
                        int maskPixel = abgr(mask, x * mask.getWidth() / targetFrameW, y * mask.getHeight() / targetFrameH);
                        pixel = PixelMath.applyMask(pixel, maskPixel, layer.invertMask());
                    }
                    pixel = PixelMath.applyOpacity(pixel, layer.opacity());
                    setAbgr(dst, x, dstY, layer.blendMode().blend(abgr(dst, x, dstY), pixel));
                }
            }
        }
    }

    public static void compositePbrInto(NativeImage dst, int dstYOffset, int targetFrameW, int targetFrameH, PbrType pbrType,
                                        List<PbrFrameLayerSpec> layers) {
        for (PbrFrameLayerSpec layer : layers) {
            layer.geometry().validate(layer.albedoFrameW(), layer.albedoFrameH(), targetFrameW, targetFrameH, layer.transform());
            if (layer.mask() != null) {
                ImageScaler.validate(layer.mask().getWidth(), layer.mask().getHeight(), targetFrameW, targetFrameH);
            }
            if (layer.pbrImage() != null) {
                ImageScaler.validateResample(layer.pbrFrameW(), layer.pbrFrameH(), layer.albedoFrameW(), layer.albedoFrameH());
            }
        }

        dst.fillRect(0, dstYOffset, targetFrameW, targetFrameH, ARGB.fromABGR(pbrType.neutralAbgr()));
        int[] src = new int[2];
        for (PbrFrameLayerSpec layer : layers) {
            NativeImage mask = layer.mask();
            NativeImage pbr = layer.pbrImage();
            Transform transform = layer.transform();
            Geometry geometry = layer.geometry();
            boolean turnNormals = pbrType == PbrType.NORMAL && !transform.isIdentity();
            for (int y = 0; y < targetFrameH; y++) {
                float weight = layer.interpWeight255() / 255.0F;
                int dstY = dstYOffset + y;
                for (int x = 0; x < targetFrameW; x++) {
                    if (!geometry.locate(x, y, targetFrameW, targetFrameH, layer.albedoFrameW(), layer.albedoFrameH(),
                            layer.albedoFrameW(), layer.albedoFrameH(), transform, src)) {
                        continue;
                    }
                    int albedoX = src[0];
                    int albedoY = src[1];
                    int albedo = abgr(layer.albedo(), albedoX, layer.albedoYOffset() + albedoY);
                    if (layer.interpWeight255() > 0) {
                        albedo = PixelMath.lerpAbgr(albedo,
                                abgr(layer.albedo(), albedoX, layer.nextAlbedoYOffset() + albedoY), weight);
                    }
                    if (mask != null) {
                        int maskPixel = abgr(mask, x * mask.getWidth() / targetFrameW, y * mask.getHeight() / targetFrameH);
                        albedo = PixelMath.applyMask(albedo, maskPixel, layer.invertMask());
                    }
                    albedo = PixelMath.applyOpacity(albedo, layer.opacity());
                    int source = pbrType.neutralAbgr();
                    if (pbr != null) {
                        geometry.locate(x, y, targetFrameW, targetFrameH, layer.albedoFrameW(), layer.albedoFrameH(),
                                layer.pbrFrameW(), layer.pbrFrameH(), transform, src);
                        int pbrX = src[0];
                        int pbrY = src[1];
                        source = abgr(pbr, pbrX, layer.pbrYOffset() + pbrY);
                        if (layer.interpWeight255() > 0) {
                            source = pbrType.lerp(source, abgr(pbr, pbrX, layer.nextPbrYOffset() + pbrY), weight);
                        }
                        if (turnNormals) {
                            source = PbrMath.transformNormal(source, transform.rotate(), transform.flipX(), transform.flipY());
                        }
                    }
                    setAbgr(dst, x, dstY, pbrType.blend(abgr(dst, x, dstY), source, PixelMath.alpha(albedo)));
                }
            }
        }
    }

    private static int abgr(NativeImage image, int x, int y) {
        return ARGB.toABGR(image.getPixel(x, y));
    }

    private static void setAbgr(NativeImage image, int x, int y, int abgr) {
        image.setPixel(x, y, ARGB.fromABGR(abgr));
    }
}
