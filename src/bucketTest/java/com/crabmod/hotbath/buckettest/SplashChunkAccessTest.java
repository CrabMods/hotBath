package com.crabmod.hotbath.buckettest;

import com.crabmod.hotbath.api.BathFluidProperties;
import com.crabmod.hotbath.custom_fluid.CustomFluidBlockEntity;
import com.crabmod.hotbath.custom_fluid.DynamicFluidRegistry;
import com.crabmod.hotbath.events.SplashSyncHandler;
import com.crabmod.hotbath.registers.FluidsRegister;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.block.Blocks;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import net.neoforged.neoforge.event.tick.EntityTickEvent;

@GameTestHolder("hotbath_bucket_capabilities")
@PrefixGameTestTemplate(false)
public final class SplashChunkAccessTest {
    @GameTest(template = "empty_1x1", batch = "splash_chunk_access")
    public static void coldChunkStaysUnloaded(GameTestHelper helper) {
        var level = helper.getLevel();
        var pos = helper.absolutePos(BlockPos.ZERO).offset(4096, 3, 4096);
        var chunk = new ChunkPos(pos);
        var pig = EntityType.PIG.create(level);
        pig.setPos(pos.getX() + 0.5, pos.getY(), pos.getZ() + 0.5);
        try {
            check(level.getChunkSource().getChunkNow(chunk.x, chunk.z) == null, "cold chunk fixture was loaded");
            tick(pig);
            check(level.getChunkSource().getChunkNow(chunk.x, chunk.z) == null, "splash detection loaded a cold chunk");
            check(state(pig) == null, "cold position created a bath entry");
        } finally {
            SplashSyncHandler.onEntityRemoved(pig.getId());
            pig.discard();
        }
        helper.succeed();
    }

    @GameTest(template = "empty_1x1", batch = "splash_chunk_access")
    public static void reportedContactOnColdChunk(GameTestHelper helper) {
        var level = helper.getLevel();
        var pos = helper.absolutePos(BlockPos.ZERO).offset(-4096, 3, -4096);
        var chunk = new ChunkPos(pos);
        var pig = EntityType.PIG.create(level);
        pig.setPos(pos.getX() + 0.5, pos.getY(), pos.getZ() + 0.5);
        try {
            check(level.getChunkSource().getChunkNow(chunk.x, chunk.z) == null, "reported contact fixture was loaded");
            var properties = new BathFluidProperties(38, 1000, 1000, 0, true, false, false, true, false);
            SplashSyncHandler.reportContact(pig, properties, pos.getY() + 0.75);
            var contact = contact(pig);
            check(contact != null && (double) access(contact, "surfaceY") == pos.getY() + 0.75
                    && !(boolean) access(contact, "splash") && (boolean) access(contact, "bubbles"),
                    "external contact lost its level or particle flags");
            tick(pig);
            check(state(pig) != null && (boolean) access(state(pig), "wasInBath"), "reported contact did not enter bath");
            check(level.getChunkSource().getChunkNow(chunk.x, chunk.z) == null, "reported contact loaded a cold chunk");
        } finally {
            SplashSyncHandler.onEntityRemoved(pig.getId());
            pig.discard();
        }
        helper.succeed();
    }

    @GameTest(template = "empty_1x1", batch = "splash_chunk_access")
    public static void loadedBathAndCustomContact(GameTestHelper helper) {
        var level = helper.getLevel();
        var foot = helper.absolutePos(new BlockPos(0, 3, 0));
        var below = foot.below();
        var originalFoot = level.getBlockState(foot);
        var originalBelow = level.getBlockState(below);
        var pig = EntityType.PIG.create(level);
        pig.setPos(foot.getX() + 0.5, foot.getY(), foot.getZ() + 0.5);
        try {
            level.setBlock(foot, Blocks.WATER.defaultBlockState(), 2);
            check(contact(pig) == null, "vanilla water was treated as a bath");
            level.setBlock(foot, FluidsRegister.HERBAL_BATH_FLUID.get().defaultFluidState().createLegacyBlock(), 2);
            var atFeet = contact(pig);
            check(atFeet != null && (double) access(atFeet, "surfaceY") == foot.getY() + 1.0, "bath at feet was missed");
            tick(pig);
            check(state(pig) != null && (boolean) access(state(pig), "wasInBath"), "loaded bath did not enter splash state");
            level.setBlock(foot, Blocks.AIR.defaultBlockState(), 2);
            level.setBlock(below, DynamicFluidRegistry.DYNAMIC_FLUID_STILL.get().defaultFluidState().createLegacyBlock(), 2);
            var custom = (CustomFluidBlockEntity) level.getBlockEntity(below);
            custom.setFluidId(ResourceLocation.parse("hotbath:slime_bath"));
            var definition = custom.getFluidDefinition().orElseThrow();
            var underFeet = contact(pig);
            check(underFeet != null && (double) access(underFeet, "surfaceY") == foot.getY()
                    && (boolean) access(underFeet, "splash") == definition.showParticles()
                    && (boolean) access(underFeet, "bubbles") == definition.showBubbles(),
                    "custom bath below feet lost block entity properties");
            level.setBlock(below, Blocks.AIR.defaultBlockState(), 2);
            for (int i = 0; i < 5; i++) tick(pig);
            check(state(pig) != null && !(boolean) access(state(pig), "wasInBath"), "exit grace period did not finish");
        } finally {
            level.setBlock(foot, originalFoot, 2);
            level.setBlock(below, originalBelow, 2);
            SplashSyncHandler.onEntityRemoved(pig.getId());
            pig.discard();
        }
        helper.succeed();
    }

    private static void tick(LivingEntity entity) {
        SplashSyncHandler.onEntityTick(new EntityTickEvent.Post(entity));
    }

    private static Object contact(LivingEntity entity) {
        try {
            var method = SplashSyncHandler.class.getDeclaredMethod("contactAt", net.minecraft.world.entity.Entity.class);
            method.setAccessible(true);
            return method.invoke(null, entity);
        } catch (ReflectiveOperationException e) {
            throw new AssertionError(e);
        }
    }

    private static Object state(LivingEntity entity) {
        try {
            var field = SplashSyncHandler.class.getDeclaredField("ENTITY_BATH_STATES");
            field.setAccessible(true);
            return ((java.util.Map<?, ?>) field.get(null)).get(entity);
        } catch (ReflectiveOperationException e) {
            throw new AssertionError(e);
        }
    }

    private static Object access(Object target, String name) {
        try {
            var method = target.getClass().getDeclaredMethod(name);
            method.setAccessible(true);
            return method.invoke(target);
        } catch (ReflectiveOperationException e) {
            throw new AssertionError(e);
        }
    }

    private static void check(boolean value, String message) {
        if (!value) throw new AssertionError(message);
    }
}
