package com.mervyn.veneer;

import com.mervyn.veneer.atlas.CompositeSpriteSource;
import com.mervyn.veneer.atlas.Condition;
import com.mervyn.veneer.atlas.CtmSpriteSource;
import com.mervyn.veneer.atlas.VariantsSpriteSource;
import com.mervyn.veneer.dump.VeneerDump;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.texture.atlas.SpriteSourceType;
import net.minecraft.commands.Commands;
import net.minecraft.commands.SharedSuggestionProvider;
import net.minecraft.commands.arguments.ResourceLocationArgument;
import net.minecraft.resources.ResourceLocation;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.fml.ModList;
import net.neoforged.fml.common.Mod;
import net.neoforged.neoforge.client.event.RegisterClientCommandsEvent;
import net.neoforged.neoforge.client.event.RegisterSpriteSourceTypesEvent;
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
                .then(Commands.literal("preview").then(Commands.argument("sprite", ResourceLocationArgument.id())
                        .suggests((command, builder) -> SharedSuggestionProvider.suggestResource(VeneerDump.ids(Minecraft.getInstance().getResourceManager()), builder))
                        .executes(command -> {
                            VeneerDump.preview(command.getArgument("sprite", ResourceLocation.class), message -> command.getSource().sendSuccess(() -> message, false));
                            return 1;
                        })))));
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
