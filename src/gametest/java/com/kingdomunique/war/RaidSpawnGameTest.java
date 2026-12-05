package com.kingdomunique.war;

import com.kingdomunique.kingdom.KingdomData;
import com.kingdomunique.kingdom.PolicyData;
import com.mojang.authlib.GameProfile;
import net.fabricmc.fabric.api.gametest.v1.FabricGameTest;
import net.minecraft.entity.Entity;
import net.minecraft.network.ClientConnection;
import net.minecraft.network.NetworkSide;
import net.minecraft.network.packet.c2s.common.SyncedClientOptions;
import net.minecraft.server.network.ConnectedClientData;
import net.minecraft.server.network.ServerPlayNetworkHandler;
import net.minecraft.server.network.ServerPlayerEntity;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.test.GameTest;
import net.minecraft.test.TestContext;
import net.minecraft.text.Text;
import net.minecraft.util.math.BlockPos;
import net.minecraft.world.Heightmap;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

public final class RaidSpawnGameTest {

    @GameTest(templateName = FabricGameTest.EMPTY_STRUCTURE, batchId = "raid_spawn", tickLimit = 600)
    public void raidersSpawnOnSurfaceAndBlockCompletionWhileUnloaded(TestContext context) throws Exception {
        ServerWorld world = context.getWorld();
        ServerPlayerEntity king = player(world);
        BlockPos origin = context.getAbsolutePos(BlockPos.ORIGIN);
        int centerX = origin.getX() + 6000;
        int centerZ = origin.getZ() + 6000;
        context.assertFalse(world.isChunkLoaded(centerX >> 4, centerZ >> 4),
                "The raid border must start in unloaded chunks");

        KingdomData kingdoms = KingdomData.getOrCreate(world);
        kingdoms.put(king.getUuid(), new KingdomData.KingdomInfo(
                centerX, centerZ, 0, 10, 0, false, 0, true, 100, true, ""));
        PolicyData policies = PolicyData.getOrCreate(world);
        List<Entity> raiders = new ArrayList<>();
        java.util.Map<UUID, Entity> spawnedRaiders = new java.util.HashMap<>();
        try {
            var spawn = RaidSystem.class.getDeclaredMethod("spawnRaid", ServerWorld.class,
                    ServerPlayerEntity.class, int.class, PolicyData.class, PolicyData.PolicyState.class);
            spawn.setAccessible(true);
            spawn.invoke(null, world, king, 7, policies, policies.getOrCreate(king.getUuid()));

            context.assertTrue(policies.raiders(king.getUuid()).size() == 4,
                    "Expected 4 tracked raiders, got " + policies.raiders(king.getUuid()).size());
            for (UUID id : policies.raiders(king.getUuid())) {
                spawnedRaiders.put(id, world.getEntity(id));
            }
        } catch (Exception e) {
            cleanup(policies, kingdoms, king, raiders);
            throw e;
        }
        context.waitAndRun(20L, () -> {
            try {
                for (UUID id : policies.raiders(king.getUuid())) {
                    Entity raider = world.getEntity(id);
                    Entity spawnedRaider = spawnedRaiders.get(id);
                    context.assertTrue(raider != null, "Every tracked raider must be in the world: "
                            + (spawnedRaider == null ? "not found after spawning"
                            : spawnedRaider.getType() + " at " + spawnedRaider.getBlockPos()
                            + " removed=" + spawnedRaider.getRemovalReason()
                            + " chunkLoaded=" + world.isChunkLoaded(spawnedRaider.getChunkPos().x,
                                    spawnedRaider.getChunkPos().z)
                            + " vehicle=" + spawnedRaider.getVehicle()));
                    raiders.add(raider);
                }
                for (Entity raider : raiders) {
                    int surface = world.getTopY(Heightmap.Type.MOTION_BLOCKING_NO_LEAVES,
                            raider.getBlockX(), raider.getBlockZ());
                    context.assertTrue(raider.getY() > world.getBottomY() + 1 && raider.getBlockY() >= surface - 1,
                            "Raider spawned underground at Y=" + raider.getY() + " (surface " + surface + ")");
                    context.assertTrue(world.isSpaceEmpty(raider),
                            "Raider spawned inside blocks at " + raider.getBlockPos());
                }

                var remaining = RaidSystem.class.getDeclaredMethod("hasLivingRaiders", ServerWorld.class, UUID.class);
                remaining.setAccessible(true);
                context.assertTrue((boolean) remaining.invoke(null, world, king.getUuid()),
                        "Living raiders must block completion");

                raiders.get(1).discard();
                context.assertTrue(policies.raiders(king.getUuid()).size() == 3,
                        "A discarded raider must stop being tracked");
            } catch (ReflectiveOperationException e) {
                cleanup(policies, kingdoms, king, raiders);
                throw new RuntimeException(e);
            }
        });
        // 出現用チケットが切れて国境のチャンクがアンロードされた後も、生きた敵として残ること。
        context.waitAndRun(420L, () -> {
            try {
                Entity stored = raiders.get(0);
                context.assertTrue(world.getEntity(stored.getUuid()) == null,
                        "The border chunk should have been unloaded with its raider");
                context.assertTrue(policies.raiders(king.getUuid()).size() == 3,
                        "Raiders saved with their chunk must stay tracked, got "
                                + policies.raiders(king.getUuid()).size());
                var remaining = RaidSystem.class.getDeclaredMethod("hasLivingRaiders", ServerWorld.class, UUID.class);
                remaining.setAccessible(true);
                context.assertTrue((boolean) remaining.invoke(null, world, king.getUuid()),
                        "Raiders in unloaded chunks must still block completion");

                policies.setRaiders(king.getUuid(), List.of());
                context.assertFalse((boolean) remaining.invoke(null, world, king.getUuid()),
                        "Completion must be possible once every raider is gone");
            } catch (ReflectiveOperationException e) {
                throw new RuntimeException(e);
            } finally {
                cleanup(policies, kingdoms, king, raiders);
            }
            context.complete();
        });
    }

    @GameTest(templateName = FabricGameTest.EMPTY_STRUCTURE, batchId = "raid_march", tickLimit = 700)
    public void raidersMarchFromBorderTowardKingdomCenter(TestContext context) throws Exception {
        ServerWorld world = context.getWorld();
        ServerPlayerEntity king = player(world);
        BlockPos origin = context.getAbsolutePos(BlockPos.ORIGIN);
        int centerX = origin.getX() - 6000;
        int centerZ = origin.getZ() + 6000;
        context.assertFalse(world.isChunkLoaded(centerX >> 4, centerZ >> 4),
                "The raid border must start in unloaded chunks");

        KingdomData kingdoms = KingdomData.getOrCreate(world);
        kingdoms.put(king.getUuid(), new KingdomData.KingdomInfo(
                centerX, centerZ, 0, 10, 0, false, 0, true, 100, true, ""));
        PolicyData policies = PolicyData.getOrCreate(world);
        List<Entity> raiders = new ArrayList<>();
        var march = RaidSystem.class.getDeclaredMethod("marchRaiders", ServerWorld.class, UUID.class);
        march.setAccessible(true);
        try {
            var spawn = RaidSystem.class.getDeclaredMethod("spawnRaid", ServerWorld.class,
                    ServerPlayerEntity.class, int.class, PolicyData.class, PolicyData.PolicyState.class);
            spawn.setAccessible(true);
            spawn.invoke(null, world, king, 7, policies, policies.getOrCreate(king.getUuid()));
        } catch (Exception e) {
            cleanup(policies, kingdoms, king, raiders);
            throw e;
        }
        // 王がオンラインの間の進軍更新（20tickごと）を再現する。
        context.runAtEveryTick(() -> {
            if (world.getTime() % 20L == 0L) {
                try {
                    march.invoke(null, world, king.getUuid());
                } catch (ReflectiveOperationException e) {
                    throw new RuntimeException(e);
                }
            }
        });
        // 出現用チケットが切れた後も進軍チケットで動き続け、国境（半径104）から中心へ近づくこと。
        context.waitAndRun(600L, () -> {
            try {
                for (UUID id : policies.raiders(king.getUuid())) {
                    Entity raider = world.getEntity(id);
                    context.assertTrue(raider != null, "A marching raider must stay loaded");
                    raiders.add(raider);
                }
                int checked = 0;
                for (Entity raider : raiders) {
                    if (!(raider instanceof net.minecraft.entity.mob.IllagerEntity)) {
                        continue; // 日光で燃える・日陰へ逃げるアンデッドは除く
                    }
                    context.assertFalse(((net.minecraft.entity.mob.IllagerEntity) raider).getMainHandStack().isEmpty(),
                            raider.getType().getUntranslatedName() + " must spawn with its weapon");
                    double distance = Math.sqrt(raider.squaredDistanceTo(centerX + 0.5D, raider.getY(), centerZ + 0.5D));
                    context.assertTrue(distance < 74.0D,
                            raider.getType().getUntranslatedName() + " did not march toward the center, still "
                                    + Math.round(distance) + " blocks away");
                    checked++;
                }
                context.assertTrue(checked > 0, "Expected marching illagers, got " + raiders.size() + " raiders");
            } finally {
                cleanup(policies, kingdoms, king, raiders);
            }
            context.complete();
        });
    }

    private static void cleanup(PolicyData policies, KingdomData kingdoms, ServerPlayerEntity king, List<Entity> raiders) {
        raiders.forEach(Entity::discard);
        policies.setRaiders(king.getUuid(), List.of());
        policies.put(king.getUuid(), policies.getOrCreate(king.getUuid()).withReward());
        kingdoms.remove(king.getUuid());
    }

    private static ServerPlayerEntity player(ServerWorld world) {
        var player = new ServerPlayerEntity(world.getServer(), world,
                new GameProfile(UUID.randomUUID(), "raid_test"), SyncedClientOptions.createDefault()) {
            @Override
            public void sendMessage(Text message, boolean overlay) {
            }
        };
        var client = ConnectedClientData.createDefault(player.getGameProfile(), false);
        new ServerPlayNetworkHandler(world.getServer(), new ClientConnection(NetworkSide.SERVERBOUND), player, client);
        return player;
    }
}
