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
import net.minecraft.client.Minecraft;
import net.minecraft.commands.SharedSuggestionProvider;
import net.minecraft.commands.arguments.IdentifierArgument;
import net.minecraft.resources.Identifier;

public class VeneerFabricClient implements ClientModInitializer {
    @Override
    public void onInitializeClient() {
        Condition.setModList(FabricLoader.getInstance()::isModLoaded);
        ClientCommandRegistrationCallback.EVENT.register((dispatcher, context) -> dispatcher.register(ClientCommands.literal("veneer")
                .then(ClientCommands.literal("dump").executes(command -> {
                    VeneerDump.start(command.getSource()::sendFeedback);
                    return 1;
                }))
                .then(ClientCommands.literal("preview").then(ClientCommands.argument("sprite", IdentifierArgument.id())
                        .suggests((command, builder) -> SharedSuggestionProvider.suggestResource(VeneerDump.ids(Minecraft.getInstance().getResourceManager()), builder))
                        .executes(command -> {
                            VeneerDump.preview(command.getArgument("sprite", Identifier.class), command.getSource()::sendFeedback);
                            return 1;
                        })))));
        SpriteSourcesAccessor.veneer$getIdMapper().put(VeneerConstants.id("composite"), CompositeSpriteSource.CODEC);
        SpriteSourcesAccessor.veneer$getIdMapper().put(VeneerConstants.id("variants"), VariantsSpriteSource.CODEC);
        SpriteSourcesAccessor.veneer$getIdMapper().put(VeneerConstants.id("ctm"), CtmSpriteSource.CODEC);
    }
}
