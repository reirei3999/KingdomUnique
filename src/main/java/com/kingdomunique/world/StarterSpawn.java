package com.kingdomunique.world;

import com.kingdomunique.KingdomUniqueMod;
import com.kingdomunique.kingdom.KingdomData;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.minecraft.network.packet.s2c.play.PositionFlag;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.network.ServerPlayerEntity;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.text.Text;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.ChunkPos;
import net.minecraft.world.ForcedChunkState;
import net.minecraft.world.Heightmap;
import net.minecraft.world.World;

import java.util.ArrayDeque;
import java.util.HashMap;
import java.util.Map;
import java.util.Queue;
import java.util.UUID;
import java.util.concurrent.ThreadLocalRandom;
import java.util.stream.Stream;

/** 初回ログイン時の 4000x4000 ランダムスポーンと初期村生成。 */
public final class StarterSpawn {

    private static final int RANGE = 2000;
    private static final int MIN_DISTANCE = 500;
    private static final int MAX_ATTEMPTS = 256;
    private static final int SPAWN_SEARCH_RADIUS = 8;
    static final int VILLAGE_CHUNK_RADIUS = VillageBuilder.MAX_VILLAGE_RADIUS + SPAWN_SEARCH_RADIUS;

    /** 次ティックで処理するプレイヤー（JOIN 契機に加え、毎ティックの検出でも積む）。 */
    private static final Queue<UUID> PENDING = new ArrayDeque<>();
    private static final Map<UUID, Long> RETRY_AFTER = new HashMap<>();
    private static PendingVillage active;

    private record PendingVillage(UUID owner, boolean randomSpawn, StarterVillageSearch search) {
    }

    private StarterSpawn() {
    }

    public static void register() {
        ServerLifecycleEvents.SERVER_STARTED.register(server -> restoreVillageChunks(server.getOverworld()));
        ServerLifecycleEvents.SERVER_STOPPING.register(server -> {
            clearActive();
            PENDING.clear();
            RETRY_AFTER.clear();
        });
        ServerTickEvents.END_SERVER_TICK.register(StarterSpawn::onServerTick);
    }

    private static void restoreVillageChunks(ServerWorld world) {
        PlayerSpawnData spawns = PlayerSpawnData.getOrCreate(world);
        KingdomData.getOrCreate(world).all().forEach((owner, info) -> {
            if (info.villageGenerated()) {
                BlockPos spawn = spawns.get(owner);
                keepVillageLoaded(world, spawn != null ? spawn : new BlockPos(info.centerX(), 0, info.centerZ()));
            }
        });
    }

    static void registerVillage(ServerWorld world, KingdomData data, UUID owner, KingdomData.KingdomInfo village) {
        data.put(owner, village);
        keepVillageLoaded(world, new BlockPos(village.centerX(), 0, village.centerZ()));
    }

    private static void keepVillageLoaded(ServerWorld world, BlockPos spawn) {
        int radius = VILLAGE_CHUNK_RADIUS;
        ForcedChunkState forcedChunks = world.getPersistentStateManager().getOrCreate(
                ForcedChunkState.getPersistentStateType(), ForcedChunkState.CHUNKS_KEY);
        for (int x = (spawn.getX() - radius) >> 4; x <= (spawn.getX() + radius) >> 4; x++) {
            for (int z = (spawn.getZ() - radius) >> 4; z <= (spawn.getZ() + radius) >> 4; z++) {
                if (forcedChunks.getChunks().add(ChunkPos.toLong(x, z))) {
                    forcedChunks.markDirty();
                    world.getChunkManager().setChunkForced(new ChunkPos(x, z), true);
                }
            }
        }
    }

    /** 接続直後: 村が未生成なら次ティックの処理を予約する。 */
    public static void onJoin(ServerPlayerEntity player, MinecraftServer server) {
        ServerWorld world = server.getWorld(World.OVERWORLD);
        if (world == null) {
            return;
        }
        KingdomData data = KingdomData.getOrCreate(world);
        KingdomData.KingdomInfo info = data.get(player.getUuid());
        if (info != null && info.villageGenerated()) {
            return;
        }
        enqueue(player.getUuid());
    }

    private static void enqueue(UUID uuid) {
        if ((active == null || !active.owner().equals(uuid)) && !PENDING.contains(uuid)) {
            PENDING.add(uuid);
        }
    }

    private static void clearActive() {
        if (active != null) {
            active.search().releaseChunks();
            active = null;
        }
    }

    private static void onServerTick(MinecraftServer server) {
        ServerWorld world = server.getWorld(World.OVERWORLD);
        if (world == null) {
            return;
        }
        KingdomData kingdomData = KingdomData.getOrCreate(world);
        RETRY_AFTER.keySet().removeIf(uuid -> server.getPlayerManager().getPlayer(uuid) == null);

        // シングルプレイ（統合サーバー）では JOIN イベントの順番が環境に依存するため、
        // 毎ティック「王国が無い」または「王国はあるが村未生成」のプレイヤーを検出する。
        for (ServerPlayerEntity player : server.getPlayerManager().getPlayerList()) {
            UUID uuid = player.getUuid();
            KingdomData.KingdomInfo info = kingdomData.get(uuid);
            boolean needsVillage = info == null || !info.villageGenerated();
            if (needsVillage && world.getTime() >= RETRY_AFTER.getOrDefault(uuid, 0L)) {
                enqueue(uuid);
            }
        }

        if (active != null) {
            ServerPlayerEntity player = server.getPlayerManager().getPlayer(active.owner());
            KingdomData.KingdomInfo info = kingdomData.get(active.owner());
            if (player == null || (info != null && info.villageGenerated())) {
                clearActive();
            } else if (active.randomSpawn()
                    && !needsRandomSpawn(info, PlayerSpawnData.getOrCreate(world).get(active.owner()))) {
                clearActive();
                enqueue(player.getUuid());
            } else {
                StarterVillageSearch.Status status = active.search().advance();
                if (status != StarterVillageSearch.Status.SEARCHING) {
                    try {
                        if (status == StarterVillageSearch.Status.FOUND) {
                            placeVillage(player, world, kingdomData, active.randomSpawn() ? null : info,
                                    active.search().center());
                        } else {
                            retryVillageLater(player, world);
                        }
                    } finally {
                        clearActive();
                    }
                }
                return;
            }
        }

        while (!PENDING.isEmpty()) {
            UUID uuid = PENDING.remove();
            ServerPlayerEntity player = server.getPlayerManager().getPlayer(uuid);
            KingdomData.KingdomInfo info = kingdomData.get(uuid);
            if (player != null && world.getTime() >= RETRY_AFTER.getOrDefault(uuid, 0L)
                    && (info == null || !info.villageGenerated())) {
                active = startSearch(player, world, kingdomData, info);
                return;
            }
        }
    }

    static boolean needsRandomSpawn(KingdomData.KingdomInfo info, BlockPos savedSpawn) {
        return savedSpawn == null && (info == null || (!info.centerSet() && !info.villageGenerated()));
    }

    private static PendingVillage startSearch(ServerPlayerEntity player, ServerWorld world,
                                              KingdomData kingdomData, KingdomData.KingdomInfo info) {
        BlockPos savedSpawn = PlayerSpawnData.getOrCreate(world).get(player.getUuid());
        boolean randomSpawn = needsRandomSpawn(info, savedSpawn);
        Stream<BlockPos> candidates;
        if (randomSpawn) {
            candidates = Stream.concat(randomCandidates(kingdomData), Stream.generate(player::getBlockPos).limit(1));
        } else {
            if (info == null) {
                info = kingdomData.getOrCreate(player.getUuid(), savedSpawn.getX(), savedSpawn.getZ());
            }
            BlockPos center = info.centerSet()
                    ? new BlockPos(info.centerX(), 0, info.centerZ()) : savedSpawn;
            candidates = VillageSiteFinder.nearbyOffsets(72, 24).stream().map(center::add);
            if (!info.centerSet()) {
                candidates = Stream.concat(candidates, randomCandidates(kingdomData));
            }
        }
        return new PendingVillage(player.getUuid(), randomSpawn,
                new StarterVillageSearch(world, candidates.iterator()));
    }

    static void placeVillage(ServerPlayerEntity player, ServerWorld world, KingdomData kingdomData,
                             KingdomData.KingdomInfo info, BlockPos center) {
        var result = VillageBuilder.generateVillage(world, center.getX(), center.getZ(),
                player.getUuid());
        if (result.placedBuildings() == 0) {
            retryVillageLater(player, world);
            return;
        }
        var starterBuildings = result.buildings();

        BlockPos spawn = findVillageSpawn(world, center);
        if (spawn == null) {
            if (info == null) {
                KingdomUniqueMod.LOGGER.warn("[KingdomUnique] No free spot in village, using center for {}.",
                        player.getName().getString());
            }
            spawn = center.up();
        }
        player.teleport(world, spawn.getX() + 0.5D, spawn.getY(), spawn.getZ() + 0.5D,
                java.util.Set.<PositionFlag>of(), 0.0F, 0.0F);
        player.setSpawnPoint(World.OVERWORLD, spawn, 0.0F, false, false);
        PlayerSpawnData.getOrCreate(world).put(player.getUuid(), spawn);

        KingdomData.KingdomInfo village = info == null
                ? new KingdomData.KingdomInfo(spawn.getX(), spawn.getZ(), 0, 10, 0, false, 0,
                        true, 100, true, "")
                : new KingdomData.KingdomInfo(
                spawn.getX(), spawn.getZ(),
                info.population(), info.populationCap(), info.houses(),
                info.heroSummoned(), info.heroSummonCount(), true, info.territoryRadius(),
                true, info.kingdomName());
        registerVillage(world, kingdomData, player.getUuid(), village);
        VillageBuilder.registerStarterBuildings(world, player, starterBuildings, spawn);
        com.kingdomunique.kingdom.KingdomManager.setPopulation(player,
                com.kingdomunique.kingdom.PopulationManager.countLivingCitizens(world, player.getUuid(), spawn));
        RETRY_AFTER.remove(player.getUuid());
        if (info == null) {
            player.sendMessage(Text.literal("§6[KingdomUnique] この地があなたの王国となった。"
                    + "村の中心に到着した。村人6人が出迎える。"), false);
            KingdomUniqueMod.LOGGER.info("[KingdomUnique] Starter spawn inside village ({}, {}) -> ({}, {}) for {}.",
                    center.getX(), center.getZ(), spawn.getX(), spawn.getZ(), player.getName().getString());
        } else {
            player.sendMessage(Text.literal("§6[KingdomUnique] 王国の村が完成した。村の中心に到着した。"), false);
            KingdomUniqueMod.LOGGER.info("[KingdomUnique] Generated missing village for {} at ({}, {}).",
                    player.getName().getString(), spawn.getX(), spawn.getZ());
        }
        if (village.kingdomName() == null || village.kingdomName().isEmpty()) {
            askKingdomName(player);
        }
    }

    /** 初回建国時に国名入力画面を開かせる。 */
    private static void askKingdomName(ServerPlayerEntity player) {
        if (net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking.canSend(player,
                com.kingdomunique.network.RequestKingdomNamePayload.ID)) {
            net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking.send(player,
                    new com.kingdomunique.network.RequestKingdomNamePayload());
        }
    }
    /** 村の井戸周囲から、足元・頭上が空で地面が固体の安全な立ち位置を探す。 */
    private static BlockPos findVillageSpawn(ServerWorld world, BlockPos center) {
        for (int radius = 2; radius <= SPAWN_SEARCH_RADIUS; radius++) {
            for (int i = 0; i < 16; i++) {
                double angle = i * Math.PI * 2.0D / 16.0D;
                int x = center.getX() + (int) Math.round(Math.cos(angle) * radius);
                int z = center.getZ() + (int) Math.round(Math.sin(angle) * radius);
                int y = world.getTopY(Heightmap.Type.MOTION_BLOCKING_NO_LEAVES, x, z);
                BlockPos feet = new BlockPos(x, y, z);
                net.minecraft.block.BlockState below = world.getBlockState(feet.down());
                if (world.getBlockState(feet).isAir()
                        && world.getBlockState(feet.up()).isAir()
                        && !below.isAir()
                        && below.getFluidState().isEmpty()) {
                    return feet;
                }
            }
        }
        return null;
    }

    private static void retryVillageLater(ServerPlayerEntity player, ServerWorld world) {
        RETRY_AFTER.put(player.getUuid(), world.getTime() + 1200);
        KingdomUniqueMod.LOGGER.warn(
                "[KingdomUnique] No village buildings placed for {}; retrying in 60 seconds.",
                player.getName().getString());
    }

    /** 海・マグマを避け、他プレイヤーの王国から500マス以上離れた地上座標を探す。 */
    private static Stream<BlockPos> randomCandidates(KingdomData kingdomData) {
        return Stream.generate(() -> new BlockPos(ThreadLocalRandom.current().nextInt(-RANGE, RANGE + 1),
                        0, ThreadLocalRandom.current().nextInt(-RANGE, RANGE + 1)))
                .limit(MAX_ATTEMPTS)
                .filter(pos -> kingdomData.all().values().stream().noneMatch(info -> {
                    double dx = info.centerX() - pos.getX();
                    double dz = info.centerZ() - pos.getZ();
                    return dx * dx + dz * dz < MIN_DISTANCE * MIN_DISTANCE;
                }));
    }
}
