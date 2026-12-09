package com.mervyn.veneer;

import com.mervyn.veneer.atlas.CompositeSpriteSource;
import com.mervyn.veneer.atlas.Condition;
import com.mervyn.veneer.atlas.CtmSpriteSource;
import com.mervyn.veneer.atlas.VariantsSpriteSource;
import com.mervyn.veneer.dump.VeneerDump;
import net.minecraft.client.Minecraft;
import net.minecraft.commands.Commands;
import net.minecraft.commands.SharedSuggestionProvider;
import net.minecraft.commands.arguments.IdentifierArgument;
import net.minecraft.resources.Identifier;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.fml.ModList;
import net.neoforged.fml.common.Mod;
import net.neoforged.neoforge.client.event.RegisterClientCommandsEvent;
import net.neoforged.neoforge.client.event.RegisterSpriteSourcesEvent;
import net.neoforged.neoforge.common.NeoForge;

@Mod(value = VeneerConstants.MOD_ID, dist = Dist.CLIENT)
public class VeneerNeoForgeClient {
    public VeneerNeoForgeClient(IEventBus modBus) {
        Condition.setModList(ModList.get()::isLoaded);
        NeoForge.EVENT_BUS.addListener(RegisterClientCommandsEvent.class, event -> event.getDispatcher().register(Commands.literal("veneer")
                .then(Commands.literal("dump").executes(command -> {
                    VeneerDump.start(message -> command.getSource().sendSuccess(() -> message, false));
                    return 1;
                }))
                .then(Commands.literal("preview").then(Commands.argument("sprite", IdentifierArgument.id())
                        .suggests((command, builder) -> SharedSuggestionProvider.suggestResource(VeneerDump.ids(Minecraft.getInstance().getResourceManager()), builder))
                        .executes(command -> {
                            VeneerDump.preview(command.getArgument("sprite", Identifier.class), message -> command.getSource().sendSuccess(() -> message, false));
                            return 1;
                        })))));
        modBus.addListener(RegisterSpriteSourcesEvent.class, event -> {
            event.register(VeneerConstants.id("composite"), CompositeSpriteSource.CODEC);
            event.register(VeneerConstants.id("variants"), VariantsSpriteSource.CODEC);
            event.register(VeneerConstants.id("ctm"), CtmSpriteSource.CODEC);
        });
    }
}
