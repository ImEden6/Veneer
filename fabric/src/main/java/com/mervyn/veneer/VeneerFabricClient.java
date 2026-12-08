package com.mervyn.veneer;

import com.mervyn.veneer.atlas.CompositeSpriteSource;
import com.mervyn.veneer.atlas.Condition;
import com.mervyn.veneer.atlas.CtmSpriteSource;
import com.mervyn.veneer.atlas.VariantsSpriteSource;
import com.mervyn.veneer.dump.VeneerDump;
import com.mervyn.veneer.mixin.SpriteSourcesAccessor;
import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.command.v2.ClientCommandManager;
import net.fabricmc.fabric.api.client.command.v2.ClientCommandRegistrationCallback;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.client.renderer.texture.atlas.SpriteSourceType;

public class VeneerFabricClient implements ClientModInitializer {
    @Override
    public void onInitializeClient() {
        Condition.setModList(FabricLoader.getInstance()::isModLoaded);
        ClientCommandRegistrationCallback.EVENT.register((dispatcher, context) -> dispatcher.register(ClientCommandManager.literal("veneer")
                .then(ClientCommandManager.literal("dump").executes(command -> {
                    VeneerDump.start(command.getSource()::sendFeedback);
                    return 1;
                }))));
        CompositeSpriteSource.TYPE = new SpriteSourceType(CompositeSpriteSource.CODEC);
        SpriteSourcesAccessor.veneer$getTypes().put(VeneerConstants.id("composite"), CompositeSpriteSource.TYPE);
        VariantsSpriteSource.TYPE = new SpriteSourceType(VariantsSpriteSource.CODEC);
        SpriteSourcesAccessor.veneer$getTypes().put(VeneerConstants.id("variants"), VariantsSpriteSource.TYPE);
        CtmSpriteSource.TYPE = new SpriteSourceType(CtmSpriteSource.CODEC);
        SpriteSourcesAccessor.veneer$getTypes().put(VeneerConstants.id("ctm"), CtmSpriteSource.TYPE);
    }
}
