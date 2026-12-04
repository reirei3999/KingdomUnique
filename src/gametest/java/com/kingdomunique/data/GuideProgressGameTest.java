package com.kingdomunique.data;

import com.kingdomunique.building.BuildingType;
import com.kingdomunique.building.KingdomBuildingState;
import com.kingdomunique.network.GuideProgressPayload;
import com.kingdomunique.network.KingdomPopulationSyncPayload;
import com.kingdomunique.registry.ContentRegistry;
import com.kingdomunique.registry.ContentRegistry.Kind;
import com.kingdomunique.status.GuideProgress;
import com.mojang.authlib.GameProfile;
import io.netty.buffer.Unpooled;
import net.fabricmc.fabric.api.gametest.v1.FabricGameTest;
import net.minecraft.nbt.NbtCompound;
import net.minecraft.network.RegistryByteBuf;
import net.minecraft.server.network.ConnectedClientData;
import net.minecraft.server.network.ServerPlayerEntity;
import net.minecraft.test.GameTest;
import net.minecraft.test.TestContext;
import net.minecraft.util.math.BlockBox;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Direction;

import java.util.HashMap;
import java.util.UUID;

public final class GuideProgressGameTest {
    @GameTest(templateName = FabricGameTest.EMPTY_STRUCTURE, batchId = "guide_progress")
    public void onlyTheOwnersNewHousesCount(TestContext context) {
        var world = context.getWorld();
        var player = player(context);
        var buildings = KingdomBuildingState.get(world);
        var other = UUID.randomUUID();
        var owner = player.getUuid();
        var pos = context.getAbsolutePos(BlockPos.ORIGIN);
        var population = new KingdomPopulationSyncPayload(6, 10, 13, 3);
        try {
            buildings.add(owner, BuildingType.HOUSE, pos, Direction.NORTH, new BlockBox(pos), null, true);
            buildings.add(other, BuildingType.HOUSE, pos.east(), Direction.NORTH, new BlockBox(pos.east()), null);
            var initial = GuideProgress.snapshot(player, world, population);
            context.assertEquals(initial.newHouses(), 0, "Starter and foreign houses are not the expansion goal");
            context.assertEquals(initial.population(), 6, "Use saved population, not the currently loaded entity count");
            context.assertEquals(initial.populationCap(), 10, "Preserve the server's population cap");
            context.assertEquals(initial.bread(), 3, "Do not invent a sufficient food stock");
            context.assertEquals(initial.emeralds(), 13, "Reuse the authoritative treasury snapshot");
            buildings.add(owner, BuildingType.HOUSE, pos.west(), Direction.NORTH, new BlockBox(pos.west()), null);
            context.assertEquals(GuideProgress.snapshot(player, world, population).newHouses(), 1,
                    "A newly completed owned house is reflected immediately");
            context.complete();
        } finally {
            buildings.entries().removeIf(b -> b.ownerUuid.equals(owner) || b.ownerUuid.equals(other));
            buildings.markDirty();
        }
    }

    @GameTest(templateName = FabricGameTest.EMPTY_STRUCTURE, batchId = "guide_progress")
    public void readingTheGuideDoesNotConsumeOrCreateTriggers(TestContext context) {
        var world = context.getWorld();
        var player = player(context);
        var owner = player.getUuid();
        var triggers = PendingSelectionState.get(world);
        var lookup = world.getRegistryManager();
        var population = new KingdomPopulationSyncPayload(2, 15, 0, 0);
        context.assertFalse(GuideProgress.snapshot(player, world, population).diamondTriggered(),
                "Unknown progression must not be marked complete");
        context.assertTrue(triggers.recordTrigger(owner, Kind.ABILITY), "Reading did not record the diamond trigger");
        triggers.recordTrigger(owner, Kind.RELIC);
        triggers.recordAncientCityTrigger(owner);
        var before = triggers.writeNbt(new NbtCompound(), lookup).copy();
        var snapshot = GuideProgress.snapshot(player, world, population);
        GuideProgress.snapshot(player, world, population);
        context.assertTrue(snapshot.diamondTriggered(), "Reflect the server's diamond history");
        context.assertTrue(snapshot.populationTriggered(), "Keep the 15-person milestone after population falls");
        context.assertTrue(snapshot.ancientCityTriggered(), "Keep the independent Ancient City history");
        context.assertFalse(snapshot.netherTriggered(), "Do not infer unrelated triggers");
        context.assertEquals(triggers.writeNbt(new NbtCompound(), lookup), before,
                "Repeated reads must not mutate pending selections or trigger records");
        var loaded = PendingSelectionState.fromNbt(before, lookup);
        context.assertTrue(loaded.hasTriggered(owner, Kind.RELIC) && loaded.hasAncientCityTriggered(owner),
                "Guide history survives reconnect/reload and keeps the two relic conditions independent");
        context.assertTrue(loaded.recordTrigger(owner, Kind.CURSE), "Read-only checks must not block future triggers");
        context.complete();
    }

    @GameTest(templateName = FabricGameTest.EMPTY_STRUCTURE, batchId = "guide_progress")
    public void exhaustedWorldPoolIsNotOfferedAsAvailable(TestContext context) {
        var world = context.getWorld();
        var player = player(context);
        var data = WorldUniqueData.getOrCreate(world);
        var previous = new HashMap<String, UUID>();
        var rival = UUID.randomUUID();
        try {
            for (String id : ContentRegistry.ABILITY_IDS) {
                var owner = data.getOwner(id);
                if (owner != null) {
                    previous.put(id, owner);
                    data.releaseId(owner, id);
                }
                data.claimId(rival, id);
            }
            var snapshot = GuideProgress.snapshot(player, world, new KingdomPopulationSyncPayload(6, 10, 0, 0));
            context.assertEquals(snapshot.abilitiesRemaining(), 0, "Report world exhaustion instead of a false reward");
            context.assertFalse(snapshot.diamondTriggered(), "Pool exhaustion does not mean this player met the condition");
            context.complete();
        } finally {
            for (String id : ContentRegistry.ABILITY_IDS) {
                data.releaseId(rival, id);
                if (previous.containsKey(id)) data.claimId(previous.get(id), id);
            }
        }
    }

    @GameTest(templateName = FabricGameTest.EMPTY_STRUCTURE, batchId = "guide_progress")
    public void guidePacketRoundTripPreservesDistinctProgress(TestContext context) {
        var value = new GuideProgressPayload(6, 15, 3, 11, 1, true, false, true, false, true, 2, 0, 4, true);
        var buffer = new RegistryByteBuf(Unpooled.buffer(), context.getWorld().getRegistryManager());
        try {
            GuideProgressPayload.CODEC.encode(buffer, value);
            context.assertEquals(GuideProgressPayload.CODEC.decode(buffer), value,
                    "Network sync must preserve stock, trigger history, exhausted pools and raid state");
            context.complete();
        } finally {
            buffer.release();
        }
    }

    private static ServerPlayerEntity player(TestContext context) {
        var profile = new GameProfile(UUID.randomUUID(), "guide_test");
        var client = ConnectedClientData.createDefault(profile, false);
        return new ServerPlayerEntity(context.getWorld().getServer(), context.getWorld(), profile, client.syncedOptions());
    }
}
