package com.crabmod.hotbath.buckettest;

import com.crabmod.hotbath.HotBath;
import com.crabmod.hotbath.dirtiness.DirtinessData;
import com.mojang.authlib.GameProfile;
import com.mojang.brigadier.CommandDispatcher;
import com.mojang.brigadier.exceptions.CommandSyntaxException;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.players.PlayerList;
import com.crabmod.hotbath.dirtiness.DirtinessCapability;
import net.minecraftforge.common.util.FakePlayerFactory;
import net.minecraftforge.gametest.GameTestHolder;
import net.minecraftforge.gametest.PrefixGameTestTemplate;

import java.util.List;
import java.util.UUID;

@GameTestHolder("hotbath_bucket_capabilities")
@PrefixGameTestTemplate(false)
public final class DirtinessCommandTest {
    @GameTest(template = "empty_1x1", batch = "dirtiness_commands")
    public static void dirtinessCanTargetAnotherPlayer(GameTestHelper helper) throws CommandSyntaxException {
        var level = helper.getLevel();
        var server = level.getServer();
        var dispatcher = server.getCommands().getDispatcher();
        var console = server.createCommandSourceStack().withSuppressedOutput();
        var operator = FakePlayerFactory.get(level, new GameProfile(UUID.randomUUID(), "BathTestOp"));
        var target = FakePlayerFactory.get(level, new GameProfile(UUID.randomUUID(), "BathTestTarget"));
        var source = console.withEntity(operator).withPermission(2);
        var players = onlinePlayerFixture(server.getPlayerList());
        players.add(target);
        try {
            for (String prefix : List.of("dirtiness get ", "dirtiness set 0.75 ",
                    "dirtiness clean ", "dirtiness flies ")) {
                for (String input : List.of(prefix, prefix + "BathTestTa")) {
                    var suggestions = dispatcher.getCompletionSuggestions(dispatcher.parse(input, source)).join();
                    check(suggestions.getList().stream().anyMatch(suggestion ->
                        suggestion.getText().equals("BathTestTarget")), "Missing online player completion for " + input);
                }
            }

            var ownData = dirtiness(operator);
            var targetData = dirtiness(target);
            long time = level.getGameTime();

            check(dispatcher.execute("dirtiness set 0.25", source) == 25, "Legacy self-set failed");
            check(dispatcher.execute("dirtiness get", source) == 25, "Legacy self-get failed");
            check(dispatcher.execute("dirtiness set 0.75 BathTestTarget", source) == 75, "Targeted set failed");
            check(targetData.getDirtiness(time) == 0.75f, "Target dirtiness was not changed");
            check(ownData.getDirtiness(time) == 0.25f, "Targeted set changed the operator");
            check(dispatcher.execute("dirtiness get BathTestTarget", console) == 75, "Console could not query the target");
            checkRejected(dispatcher, "dirtiness set 0.5 BathTestTarget", source.withPermission(1));
            checkRejected(dispatcher, "dirtiness set 1.01 BathTestTarget", console);
            checkRejected(dispatcher, "dirtiness clean BathTestOffline", console);
            check(targetData.getDirtiness(time) == 0.75f, "Rejected command changed the target");

            check(dispatcher.execute("dirtiness flies BathTestTarget", source) == 1, "Targeted flies command failed");
            check(targetData.shouldSpawnFlies(time), "Target did not gain flies");
            check(!ownData.shouldSpawnFlies(time), "Targeted flies command affected the operator");
            check(dispatcher.execute("dirtiness clean BathTestTarget", console) == 1, "Console could not clean the target");
            check(targetData.getDirtiness(time) == 0f && !targetData.shouldSpawnFlies(time), "Target was not clean");
            check(ownData.getDirtiness(time) == 0.25f, "Targeted clean changed the operator");
        } finally {
            players.remove(target);
            operator.discard();
            target.discard();
        }
        helper.succeed();
        HotBath.LOGGER.info("Hot Bath targeted dirtiness GameTest passed");
    }

    @SuppressWarnings("unchecked")
    private static List<ServerPlayer> onlinePlayerFixture(PlayerList playerList) {
        // The public list is read-only. Insert the isolated fake player into the real roster
        // for Brigadier name resolution and suggestions, without creating an actual login.
        try {
            var field = PlayerList.class.getDeclaredField("players");
            field.setAccessible(true);
            return (List<ServerPlayer>) field.get(playerList);
        } catch (ReflectiveOperationException e) {
            throw new IllegalStateException("Cannot arrange the GameTest online player roster", e);
        }
    }

    private static DirtinessData dirtiness(ServerPlayer player) {
        return DirtinessCapability.get(player).orElseThrow(IllegalStateException::new);
    }

    private static void checkRejected(CommandDispatcher<CommandSourceStack> dispatcher,
                                      String command, CommandSourceStack source) {
        try {
            dispatcher.execute(command, source);
        } catch (CommandSyntaxException expected) {
            return;
        }
        throw new IllegalStateException("Unexpectedly accepted command: " + command);
    }

    private static void check(boolean condition, String message) {
        if (!condition) {
            throw new IllegalStateException(message);
        }
    }
}
