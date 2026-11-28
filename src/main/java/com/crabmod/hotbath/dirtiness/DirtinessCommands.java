package com.crabmod.hotbath.dirtiness;

import com.crabmod.hotbath.HotBath;
import com.crabmod.hotbath.util.AdvancementHelper;
import com.mojang.brigadier.arguments.FloatArgumentType;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.commands.arguments.EntityArgument;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraftforge.event.RegisterCommandsEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

/**
 * Operator commands for testing dirtiness. An omitted player targets the command source.
 */
@Mod.EventBusSubscriber(modid = HotBath.MOD_ID)
public class DirtinessCommands {
    private static final String KEY_GET = "commands.hotbath.dirtiness.get";
    private static final String KEY_GET_FLIES = "commands.hotbath.dirtiness.get.flies_active";
    private static final String KEY_GET_MAX_DIRTY = "commands.hotbath.dirtiness.get.max_dirty";
    private static final String KEY_SET = "commands.hotbath.dirtiness.set";
    private static final String KEY_CLEAN = "commands.hotbath.dirtiness.clean";
    private static final String KEY_FLIES = "commands.hotbath.dirtiness.flies";

    @SubscribeEvent
    public static void onRegisterCommands(RegisterCommandsEvent event) {
        event.getDispatcher().register(Commands.literal("dirtiness")
            .requires(source -> source.hasPermission(2))
            .then(Commands.literal("get")
                .executes(context -> getDirtiness(context.getSource(), context.getSource().getPlayerOrException()))
                .then(Commands.argument("player", EntityArgument.player())
                    .executes(context -> getDirtiness(context.getSource(), EntityArgument.getPlayer(context, "player")))))
            .then(Commands.literal("set")
                .then(Commands.argument("value", FloatArgumentType.floatArg(0.0f, 1.0f))
                    .executes(context -> setDirtiness(context.getSource(), context.getSource().getPlayerOrException(),
                        FloatArgumentType.getFloat(context, "value")))
                    .then(Commands.argument("player", EntityArgument.player())
                        .executes(context -> setDirtiness(context.getSource(), EntityArgument.getPlayer(context, "player"),
                            FloatArgumentType.getFloat(context, "value"))))))
            .then(Commands.literal("clean")
                .executes(context -> clean(context.getSource(), context.getSource().getPlayerOrException()))
                .then(Commands.argument("player", EntityArgument.player())
                    .executes(context -> clean(context.getSource(), EntityArgument.getPlayer(context, "player")))))
            .then(Commands.literal("flies")
                .executes(context -> enableFlies(context.getSource(), context.getSource().getPlayerOrException()))
                .then(Commands.argument("player", EntityArgument.player())
                    .executes(context -> enableFlies(context.getSource(), EntityArgument.getPlayer(context, "player"))))));
    }

    private static int getDirtiness(CommandSourceStack source, ServerPlayer player) {
        return DirtinessCapability.get(player).map(data -> {
            long gameTime = player.level().getGameTime();
            float dirtiness = data.getDirtiness(gameTime);
            long ticksAtMax = data.getTicksAtMaxDirty(gameTime);
            var message = Component.translatable(KEY_GET, String.format("%.1f", dirtiness * 100),
                String.format("%.3f", dirtiness));
            if (data.shouldSpawnFlies(gameTime)) {
                message.append(Component.translatable(KEY_GET_FLIES));
            } else if (ticksAtMax > 0) {
                message.append(Component.translatable(KEY_GET_MAX_DIRTY, ticksAtMax, DirtinessData.TICKS_AT_MAX_FOR_FLIES));
            }
            source.sendSuccess(() -> withTarget(source, player, message), false);
            return (int) (dirtiness * 100);
        }).orElse(0);
    }

    private static int setDirtiness(CommandSourceStack source, ServerPlayer player, float value) {
        return DirtinessCapability.get(player).map(data -> {
            data.setDirtinessDebug(player.level().getGameTime(), value);
            DirtinessNetworking.syncToClient(player);
            source.sendSuccess(() -> withTarget(source, player,
                Component.translatable(KEY_SET, String.format("%.1f", value * 100))), true);
            return (int) (value * 100);
        }).orElse(0);
    }

    private static int clean(CommandSourceStack source, ServerPlayer player) {
        return DirtinessCapability.get(player).map(data -> {
            data.takeBath(player.level().getGameTime());
            DirtinessNetworking.syncToClient(player);
            source.sendSuccess(() -> source.getEntity() == player
                ? Component.translatable(KEY_CLEAN)
                : Component.translatable(KEY_CLEAN + ".target", player.getDisplayName()), true);
            return 1;
        }).orElse(0);
    }

    private static int enableFlies(CommandSourceStack source, ServerPlayer player) {
        return DirtinessCapability.get(player).map(data -> {
            data.setDirtinessDebugWithFlies(player.level().getGameTime());
            DirtinessNetworking.syncToClient(player);
            AdvancementHelper.tryAwardAdvancement(player, "hotbath:something_smells", "code_triggered");
            source.sendSuccess(() -> source.getEntity() == player
                ? Component.translatable(KEY_FLIES)
                : Component.translatable(KEY_FLIES + ".target", player.getDisplayName()), true);
            return 1;
        }).orElse(0);
    }

    private static Component withTarget(CommandSourceStack source, ServerPlayer player, Component message) {
        if (source.getEntity() == player) {
            return message;
        }
        return Component.empty().append(player.getDisplayName()).append(": ").append(message);
    }
}
