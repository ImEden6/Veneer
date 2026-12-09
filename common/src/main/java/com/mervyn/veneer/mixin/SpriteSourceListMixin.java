package com.mervyn.veneer.mixin;

import com.mervyn.veneer.atlas.CtmSpriteSource;
import net.minecraft.client.renderer.texture.SpriteContents;
import net.minecraft.client.renderer.texture.atlas.SpriteResourceLoader;
import net.minecraft.client.renderer.texture.atlas.SpriteSource;
import net.minecraft.client.renderer.texture.atlas.SpriteSourceList;
import net.minecraft.server.packs.resources.ResourceManager;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

import java.util.List;
import java.util.function.Function;

@Mixin(SpriteSourceList.class)
public class SpriteSourceListMixin {
    @Shadow
    @Final
    private List<SpriteSource> sources;

    // Continuity puts its tiles in as single sources ahead of ours, so they have to exist before any source runs
    @Inject(method = "list", at = @At("HEAD"))
    private void veneer$registerCtmTiles(ResourceManager resourceManager, CallbackInfoReturnable<List<Function<SpriteResourceLoader, SpriteContents>>> cir) {
        for (SpriteSource source : sources) {
            if (source instanceof CtmSpriteSource ctm) {
                ctm.prepare(resourceManager);
            }
        }
    }
}
