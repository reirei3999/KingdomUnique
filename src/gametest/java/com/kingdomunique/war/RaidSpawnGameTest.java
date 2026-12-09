package com.kingdomunique.war;

import com.kingdomunique.kingdom.KingdomData;
import com.kingdomunique.kingdom.PolicyData;
import com.mojang.authlib.GameProfile;
import net.fabricmc.fabric.api.gametest.v1.FabricGameTest;
import net.minecraft.block.Blocks;
import net.minecraft.entity.Entity;
import net.minecraft.nbt.NbtCompound;
import net.minecraft.entity.EntityType;
import net.minecraft.entity.mob.MobEntity;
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
import java.util.concurrent.atomic.AtomicBoolean;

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
        try {
            var spawn = RaidSystem.class.getDeclaredMethod("spawnRaid", ServerWorld.class,
                    ServerPlayerEntity.class, int.class, PolicyData.class, PolicyData.PolicyState.class);
            spawn.setAccessible(true);
            spawn.invoke(null, world, king, 7, policies, policies.getOrCreate(king.getUuid()));

            context.assertTrue(policies.raiders(king.getUuid()).size() == 4,
                    "Expected 4 tracked raiders, got " + policies.raiders(king.getUuid()).size());
        } catch (Exception e) {
            cleanup(policies, kingdoms, king, raiders);
            throw e;
        }
        // 出現先のチャンクのエンティティ読み込みは非同期なので、敵がワールドに現れるまで待つ（遅いCIでは20tickを超える）。
        whenRaidersLoaded(context, world, policies, king.getUuid(), 150L, () -> {
            try {
                for (UUID id : policies.raiders(king.getUuid())) {
                    raiders.add(world.getEntity(id));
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

    @GameTest(templateName = FabricGameTest.EMPTY_STRUCTURE, batchId = "raid_restart", tickLimit = 1000)
    public void raidersResumeMarchingAfterServerRestart(TestContext context) throws Exception {
        ServerWorld world = context.getWorld();
        ServerPlayerEntity king = player(world);
        BlockPos origin = context.getAbsolutePos(BlockPos.ORIGIN);
        int centerX = origin.getX() + 6000;
        int centerZ = origin.getZ() - 6000;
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
            cleanup(PolicyData.getOrCreate(world), kingdoms, king, raiders);
            throw e;
        }
        // 再起動後、王がオンラインの間の進軍更新（20tickごと）を再現する。
        AtomicBoolean restarted = new AtomicBoolean();
        context.runAtEveryTick(() -> {
            if (restarted.get() && world.getTime() % 20L == 0L) {
                try {
                    march.invoke(null, world, king.getUuid());
                } catch (ReflectiveOperationException e) {
                    throw new RuntimeException(e);
                }
            }
        });
        // 進軍の更新がないまま出現用チケットが切れ、国境の敵がチャンクごと保存された状態で再起動する。
        context.waitAndRun(420L, () -> {
            PolicyData current = PolicyData.getOrCreate(world);
            try {
                var ids = current.raiders(king.getUuid());
                context.assertTrue(ids.size() == 4, "Expected 4 tracked raiders, got " + ids.size());
                for (UUID id : ids) {
                    context.assertTrue(world.getEntity(id) == null,
                            "The border chunks should have been unloaded with their raiders");
                }
                // 再起動を再現する：保存済みの状態だけを読み込み直す。
                PolicyData reloaded = new PolicyData(current.writeNbt(new NbtCompound(), world.getRegistryManager()));
                for (UUID id : ids) {
                    context.assertTrue(reloaded.raiderChunk(id) != null,
                            "The last chunk of every raider must survive a restart");
                }
                world.getPersistentStateManager().set(PolicyData.KEY, reloaded);
                restarted.set(true);
            } catch (RuntimeException e) {
                cleanup(current, kingdoms, king, raiders);
                throw e;
            }
        });
        // 王が近づかなくても、記録したチャンクから敵が読み込み直されて進軍を再開すること。
        context.waitAndRun(900L, () -> {
            PolicyData current = PolicyData.getOrCreate(world);
            try {
                for (UUID id : current.raiders(king.getUuid())) {
                    Entity raider = world.getEntity(id);
                    context.assertTrue(raider != null, "A raider left at the border must be reloaded after a restart");
                    raiders.add(raider);
                }
                int checked = 0;
                for (Entity raider : raiders) {
                    if (!(raider instanceof net.minecraft.entity.mob.IllagerEntity)) {
                        continue; // 日光で燃える・日陰へ逃げるアンデッドは除く
                    }
                    double distance = Math.sqrt(raider.squaredDistanceTo(centerX + 0.5D, raider.getY(), centerZ + 0.5D));
                    context.assertTrue(distance < 94.0D,
                            raider.getType().getUntranslatedName() + " did not resume marching, still "
                                    + Math.round(distance) + " blocks away");
                    checked++;
                }
                context.assertTrue(checked > 0, "Expected marching illagers, got " + raiders.size() + " raiders");
            } finally {
                cleanup(current, kingdoms, king, raiders);
            }
            context.complete();
        });
    }

    @GameTest(templateName = FabricGameTest.EMPTY_STRUCTURE, batchId = "raid_stall", tickLimit = 400)
    public void stalledRaiderIsMovedAheadTowardKingdomCenter(TestContext context) throws Exception {
        ServerWorld world = context.getWorld();
        ServerPlayerEntity king = player(world);
        // 経路の見つからない場所（ガラスの檻）に閉じ込められた敵を再現する。
        for (int x = 0; x <= 2; x++) {
            for (int z = 0; z <= 2; z++) {
                for (int y = 0; y <= 3; y++) {
                    boolean inside = x == 1 && z == 1 && (y == 1 || y == 2);
                    context.setBlockState(new BlockPos(x, y, z), inside ? Blocks.AIR : Blocks.GLASS);
                }
            }
        }
        BlockPos cell = context.getAbsolutePos(new BlockPos(1, 1, 1));
        int centerX = cell.getX() + 48;
        int centerZ = cell.getZ();
        KingdomData kingdoms = KingdomData.getOrCreate(world);
        kingdoms.put(king.getUuid(), new KingdomData.KingdomInfo(
                centerX, centerZ, 0, 10, 0, false, 0, true, 100, true, ""));
        PolicyData policies = PolicyData.getOrCreate(world);
        List<Entity> raiders = new ArrayList<>();
        MobEntity raider = EntityType.VINDICATOR.create(world);
        raider.refreshPositionAndAngles(cell.getX() + 0.5D, cell.getY(), cell.getZ() + 0.5D, 0.0F, 0.0F);
        raider.addCommandTag("ku_raid_" + king.getUuid());
        raider.setPersistent();
        world.spawnEntity(raider);
        raiders.add(raider);
        policies.setRaiders(king.getUuid(), List.of(raider.getUuid()));
        policies.put(king.getUuid(), policies.getOrCreate(king.getUuid()).withRaid(true, 7));
        double start = Math.sqrt(raider.squaredDistanceTo(centerX + 0.5D, raider.getY(), centerZ + 0.5D));

        var march = RaidSystem.class.getDeclaredMethod("marchRaiders", ServerWorld.class, UUID.class);
        march.setAccessible(true);
        context.runAtEveryTick(() -> {
            if (world.getTime() % 20L == 0L) {
                try {
                    march.invoke(null, world, king.getUuid());
                } catch (ReflectiveOperationException e) {
                    throw new RuntimeException(e);
                }
            }
        });
        context.waitAndRun(300L, () -> {
            try {
                double distance = Math.sqrt(raider.squaredDistanceTo(centerX + 0.5D, raider.getY(), centerZ + 0.5D));
                context.assertTrue(raider.isAlive(), "The stalled raider must stay alive");
                context.assertTrue(distance < start - 8.0D,
                        "A stalled raider must be moved toward the center, still " + Math.round(distance)
                                + " of " + Math.round(start) + " blocks away");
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

    private static void whenRaidersLoaded(TestContext context, ServerWorld world, PolicyData policies,
                                          UUID owner, long ticksLeft, Runnable then) {
        boolean loaded = policies.raiders(owner).stream().allMatch(id -> world.getEntity(id) != null);
        if (loaded) {
            then.run();
            return;
        }
        context.assertTrue(ticksLeft > 0L, "Every tracked raider must be in the world");
        context.waitAndRun(1L, () -> whenRaidersLoaded(context, world, policies, owner, ticksLeft - 1L, then));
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
