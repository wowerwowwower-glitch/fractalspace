package dev.fractalspace.fabric;

import com.mojang.brigadier.CommandDispatcher;
import net.fabricmc.fabric.api.command.v2.CommandRegistrationCallback;
import net.minecraft.commands.CommandBuildContext;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.ItemStack;

/** Server command surface for obtaining the client-side Fractal Anchor. */
public final class FractalCommands {
    private FractalCommands() {}

    public static void register() {
        CommandRegistrationCallback.EVENT.register(FractalCommands::registerCommands);
    }

    private static void registerCommands(CommandDispatcher<CommandSourceStack> dispatcher,
                                         CommandBuildContext registryAccess,
                                         Commands.CommandSelection environment) {
        dispatcher.register(Commands.literal("fractal")
                .then(Commands.literal("give").executes(context -> {
                    ServerPlayer player = context.getSource().getPlayerOrException();
                    ItemStack stack = new ItemStack(FractalBlocks.FRACTAL_ANCHOR_ITEM);
                    if (!player.getInventory().add(stack)) player.drop(stack, false);
                    context.getSource().sendSuccess(
                            () -> Component.literal("Fractal Anchor added. Place it, then walk through it: a finite 3D Mandelbulb volume is created ahead of the anchor."), false);
                    return 1;
                })));
    }
}
