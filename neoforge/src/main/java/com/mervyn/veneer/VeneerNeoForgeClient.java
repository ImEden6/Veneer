package com.mervyn.veneer;

import com.mervyn.veneer.atlas.CompositeSpriteSource;
import com.mervyn.veneer.atlas.Condition;
import com.mervyn.veneer.atlas.CtmSpriteSource;
import com.mervyn.veneer.atlas.VariantsSpriteSource;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.fml.ModList;
import net.neoforged.fml.common.Mod;
import net.neoforged.neoforge.client.event.RegisterSpriteSourcesEvent;

@Mod(value = VeneerConstants.MOD_ID, dist = Dist.CLIENT)
public class VeneerNeoForgeClient {
    public VeneerNeoForgeClient(IEventBus modBus) {
        Condition.setModList(ModList.get()::isLoaded);
        modBus.addListener(RegisterSpriteSourcesEvent.class, event -> {
            event.register(VeneerConstants.id("composite"), CompositeSpriteSource.CODEC);
            event.register(VeneerConstants.id("variants"), VariantsSpriteSource.CODEC);
            event.register(VeneerConstants.id("ctm"), CtmSpriteSource.CODEC);
        });
    }
}
