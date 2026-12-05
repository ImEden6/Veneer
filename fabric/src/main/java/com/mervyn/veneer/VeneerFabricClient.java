package com.mervyn.veneer;

import com.mervyn.veneer.atlas.CompositeSpriteSource;
import com.mervyn.veneer.atlas.Condition;
import com.mervyn.veneer.atlas.CtmSpriteSource;
import com.mervyn.veneer.atlas.VariantsSpriteSource;
import com.mervyn.veneer.dump.VeneerDump;
import com.mervyn.veneer.mixin.SpriteSourcesAccessor;
import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.command.v2.ClientCommandRegistrationCallback;
import net.fabricmc.fabric.api.client.command.v2.ClientCommands;
import net.fabricmc.loader.api.FabricLoader;

public class VeneerFabricClient implements ClientModInitializer {
    @Override
    public void onInitializeClient() {
        Condition.setModList(FabricLoader.getInstance()::isModLoaded);
        ClientCommandRegistrationCallback.EVENT.register((dispatcher, context) -> dispatcher.register(ClientCommands.literal("veneer")
                .then(ClientCommands.literal("dump").executes(command -> {
                    VeneerDump.start(command.getSource()::sendFeedback);
                    return 1;
                }))));
        SpriteSourcesAccessor.veneer$getIdMapper().put(VeneerConstants.id("composite"), CompositeSpriteSource.CODEC);
        SpriteSourcesAccessor.veneer$getIdMapper().put(VeneerConstants.id("variants"), VariantsSpriteSource.CODEC);
        SpriteSourcesAccessor.veneer$getIdMapper().put(VeneerConstants.id("ctm"), CtmSpriteSource.CODEC);
    }
}
