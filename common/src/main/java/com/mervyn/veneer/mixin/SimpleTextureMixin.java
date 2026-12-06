package com.mervyn.veneer.mixin;

import com.mervyn.veneer.VeneerConstants;
import com.mervyn.veneer.texture.StandaloneTextures;
import com.mervyn.veneer.texture.TextureAnimation;
import net.minecraft.client.renderer.texture.ReloadableTexture;
import net.minecraft.client.renderer.texture.SimpleTexture;
import net.minecraft.client.renderer.texture.TextureContents;
import net.minecraft.client.renderer.texture.TickableTexture;
import net.minecraft.resources.Identifier;
import net.minecraft.server.packs.resources.ResourceManager;
import org.jetbrains.annotations.Nullable;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

import java.io.IOException;

@Mixin(SimpleTexture.class)
public abstract class SimpleTextureMixin extends ReloadableTexture implements TickableTexture {
    @Unique
    @Nullable
    private TextureAnimation veneer$pending;
    @Unique
    @Nullable
    private TextureAnimation veneer$animation;

    SimpleTextureMixin(Identifier id) {
        super(id);
    }

    @Inject(method = "loadContents", at = @At("RETURN"))
    private void veneer$loadAnimation(ResourceManager resourceManager, CallbackInfoReturnable<TextureContents> cir) {
        StandaloneTextures.Animation animation = StandaloneTextures.animation(resourceId());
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
            VeneerConstants.LOGGER.error("Failed to load the animation of {}", resourceId(), e);
        }
    }

    @Override
    public void apply(TextureContents contents) {
        super.apply(contents);
        veneer$animation = veneer$pending;
        veneer$pending = null;
        if (veneer$animation != null && !veneer$animation.fits(texture)) {
            VeneerConstants.LOGGER.error("Animation of {} doesn't match its {}x{} texture, keeping it still", resourceId(),
                    texture.getWidth(0), texture.getHeight(0));
            veneer$animation.close();
            veneer$animation = null;
        }
    }

    @Override
    public void tick() {
        if (veneer$animation != null && texture != null) {
            try {
                veneer$animation.tick(texture);
            } catch (RuntimeException e) {
                VeneerConstants.LOGGER.error("Stopping the animation of {}", resourceId(), e);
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
