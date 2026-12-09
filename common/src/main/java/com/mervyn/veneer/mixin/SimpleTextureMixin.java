package com.mervyn.veneer.mixin;

import com.mervyn.veneer.VeneerConstants;
import com.mervyn.veneer.texture.StandaloneTextures;
import com.mervyn.veneer.texture.TextureAnimation;
import com.mojang.blaze3d.platform.NativeImage;
import net.minecraft.client.renderer.texture.AbstractTexture;
import net.minecraft.client.renderer.texture.SimpleTexture;
import net.minecraft.client.renderer.texture.Tickable;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.packs.resources.ResourceManager;
import org.jetbrains.annotations.Nullable;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import java.io.IOException;

@Mixin(SimpleTexture.class)
public abstract class SimpleTextureMixin extends AbstractTexture implements Tickable {
    @Shadow
    @Final
    protected ResourceLocation location;
    @Unique
    @Nullable
    private TextureAnimation veneer$pending;
    @Unique
    @Nullable
    private TextureAnimation veneer$animation;
    @Unique
    private boolean veneer$blur;
    @Unique
    private boolean veneer$clamp;

    @Inject(method = "load", at = @At(value = "INVOKE", target = "Lnet/minecraft/client/renderer/texture/SimpleTexture;getTextureImage(Lnet/minecraft/server/packs/resources/ResourceManager;)Lnet/minecraft/client/renderer/texture/SimpleTexture$TextureImage;", shift = At.Shift.AFTER))
    private void veneer$loadAnimation(ResourceManager resourceManager, CallbackInfo ci) {
        StandaloneTextures.Animation animation = StandaloneTextures.animation(location);
        if (animation == null) {
            return;
        }
        if (veneer$pending != null) {
            veneer$pending.close();
            veneer$pending = null;
        }
        try {
            veneer$pending = TextureAnimation.load(animation);
        } catch (IOException | RuntimeException e) {
            VeneerConstants.LOGGER.error("Failed to load the animation of {}", location, e);
        }
    }

    @Inject(method = "doLoad", at = @At("HEAD"))
    private void veneer$applyAnimation(NativeImage image, boolean blur, boolean clamp, CallbackInfo ci) {
        if (veneer$animation != null) {
            veneer$animation.close();
        }
        veneer$animation = veneer$pending;
        veneer$pending = null;
        if (veneer$animation != null && !veneer$animation.fits(image)) {
            VeneerConstants.LOGGER.error("Animation of {} doesn't match its {}x{} texture, keeping it still", location,
                    image.getWidth(), image.getHeight());
            veneer$animation.close();
            veneer$animation = null;
        }
        veneer$blur = blur;
        veneer$clamp = clamp;
    }

    @Override
    public void tick() {
        if (veneer$animation != null) {
            try {
                bind();
                veneer$animation.tick(veneer$blur, veneer$clamp);
            } catch (RuntimeException e) {
                VeneerConstants.LOGGER.error("Stopping the animation of {}", location, e);
                veneer$animation.close();
                veneer$animation = null;
            }
        }
    }

    @Override
    public void close() {
        super.close();
        if (veneer$animation != null) {
            veneer$animation.close();
            veneer$animation = null;
        }
    }
}
