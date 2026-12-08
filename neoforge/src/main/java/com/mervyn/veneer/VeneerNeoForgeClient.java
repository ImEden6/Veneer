package com.mervyn.veneer;

import com.mervyn.veneer.atlas.CompositeSpriteSource;
import com.mervyn.veneer.atlas.Condition;
import com.mervyn.veneer.atlas.CtmSpriteSource;
import com.mervyn.veneer.atlas.VariantsSpriteSource;
import net.minecraft.client.renderer.texture.atlas.SpriteSourceType;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.fml.ModList;
import net.neoforged.fml.common.Mod;
import net.neoforged.neoforge.client.event.RegisterSpriteSourceTypesEvent;

@Mod(value = VeneerConstants.MOD_ID, dist = Dist.CLIENT)
public class VeneerNeoForgeClient {
    public VeneerNeoForgeClient(IEventBus modBus) {
        Condition.setModList(ModList.get()::isLoaded);
        modBus.addListener(RegisterSpriteSourceTypesEvent.class, event -> {
            CompositeSpriteSource.TYPE = new SpriteSourceType(CompositeSpriteSource.CODEC);
            event.register(VeneerConstants.id("composite"), CompositeSpriteSource.TYPE);
            VariantsSpriteSource.TYPE = new SpriteSourceType(VariantsSpriteSource.CODEC);
            event.register(VeneerConstants.id("variants"), VariantsSpriteSource.TYPE);
            CtmSpriteSource.TYPE = new SpriteSourceType(CtmSpriteSource.CODEC);
            event.register(VeneerConstants.id("ctm"), CtmSpriteSource.TYPE);
        });
    }
}
