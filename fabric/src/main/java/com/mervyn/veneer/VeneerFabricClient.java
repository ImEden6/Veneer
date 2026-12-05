package com.mervyn.veneer;

import com.mervyn.veneer.atlas.CompositeSpriteSource;
import com.mervyn.veneer.atlas.Condition;
import com.mervyn.veneer.atlas.CtmSpriteSource;
import com.mervyn.veneer.atlas.VariantsSpriteSource;
import com.mervyn.veneer.mixin.SpriteSourcesAccessor;
import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.loader.api.FabricLoader;

public class VeneerFabricClient implements ClientModInitializer {
    @Override
    public void onInitializeClient() {
        Condition.setModList(FabricLoader.getInstance()::isModLoaded);
        SpriteSourcesAccessor.veneer$getIdMapper().put(VeneerConstants.id("composite"), CompositeSpriteSource.CODEC);
        SpriteSourcesAccessor.veneer$getIdMapper().put(VeneerConstants.id("variants"), VariantsSpriteSource.CODEC);
        SpriteSourcesAccessor.veneer$getIdMapper().put(VeneerConstants.id("ctm"), CtmSpriteSource.CODEC);
    }
}
