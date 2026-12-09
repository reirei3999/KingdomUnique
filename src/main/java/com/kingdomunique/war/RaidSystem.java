package com.kingdomunique.war;

import com.kingdomunique.entity.CitizenVillager;
import com.kingdomunique.item.unique.UniqueWeaponTriggers;
import com.kingdomunique.kingdom.KingdomData;
import com.kingdomunique.kingdom.KingdomManager;
import com.kingdomunique.kingdom.PolicyData;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerEntityEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.minecraft.entity.Entity;
import net.minecraft.entity.EntityType;
import net.minecraft.entity.SpawnReason;
import net.minecraft.entity.attribute.EntityAttributes;
import net.minecraft.entity.mob.MobEntity;
import net.minecraft.entity.passive.VillagerEntity;
import net.minecraft.item.ItemStack;
import net.minecraft.item.Items;
import net.minecraft.registry.tag.BlockTags;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.network.ServerPlayerEntity;
import net.minecraft.server.world.ChunkTicketType;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.text.Text;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Box;
import net.minecraft.util.math.ChunkPos;
import net.minecraft.util.math.MathHelper;
import net.minecraft.world.Heightmap;
import net.minecraft.world.World;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/** 7日目の夜に王国領土へ迫る大襲撃と、朝の防衛褒賞。 */
public final class RaidSystem {

    private static final long DAY_TICKS = 24000L;
    private static final long NIGHT_START = 12500L;
    private static final long NIGHT_END = 23000L;
    private static final long MORNING_END = 2000L;
    /** 出現直後の敵をエンティティとして登録させるため、国境のチャンクを短時間だけ読み込んでおく。 */
    private static final ChunkTicketType<ChunkPos> RAID_SPAWN_TICKET =
            ChunkTicketType.create("kingdomunique_raid_spawn", Comparator.comparingLong(ChunkPos::toLong), 200);
    /** 進軍中の敵の周囲を動ける状態で読み込んでおく。進軍の更新ごとに延長される。 */
    private static final ChunkTicketType<ChunkPos> RAID_MARCH_TICKET =
            ChunkTicketType.create("kingdomunique_raid_march", Comparator.comparingLong(ChunkPos::toLong), 60);
    private static final int MARCH_INTERVAL = 20;
    /** 半径3で、敵のいるチャンクと隣接チャンクがエンティティ処理される。 */
    private static final int MARCH_TICKET_RADIUS = 3;
    private static final double MARCH_STEP = 16.0D;
    private static final double MARCH_ARRIVE_DISTANCE = 12.0D;
    /** この回数の進軍更新（1回20tick）のあいだ中心へ近づけなかった敵は、先の地表へ移す。 */
    private static final int MARCH_STALL_LIMIT = 8;
    private static final double MARCH_PROGRESS = 1.0D;
    /** 敵ごとの中心への最短距離と、それ以来近づけていない進軍更新の回数。 */
    private static final Map<UUID, Map<UUID, MarchProgress>> MARCH_PROGRESS_BY_OWNER = new HashMap<>();

    private record MarchProgress(double bestDistance, int stalled) {
    }

    private RaidSystem() {
    }

    public static void register() {
        ServerTickEvents.END_SERVER_TICK.register(RaidSystem::onTick);
        ServerEntityEvents.ENTITY_UNLOAD.register(RaidSystem::onEntityUnload);
        ServerLifecycleEvents.SERVER_STOPPING.register(RaidSystem::onServerStopping);
    }

    /** 停止時のアンロードは保存の後に起きるので、読み込まれている敵の位置を保存前に記録する（王の不在中に動いた敵も含む）。 */
    private static void onServerStopping(MinecraftServer server) {
        ServerWorld overworld = server.getOverworld();
        if (overworld == null) {
            return;
        }
        PolicyData data = PolicyData.getOrCreate(overworld);
        if (!data.hasTrackedRaiders()) {
            return;
        }
        for (Entity entity : overworld.iterateEntities()) {
            if (hasRaidTag(entity)) {
                data.setRaiderChunk(entity.getUuid(), entity.getChunkPos());
            }
        }
    }

    /** チャンクごと保存された敵は記録に残し、倒された・離脱した・味方化した敵だけを外す。 */
    private static void onEntityUnload(Entity entity, ServerWorld world) {
        ServerWorld overworld = world.getServer().getOverworld();
        if (overworld == null) {
            return;
        }
        PolicyData data = PolicyData.getOrCreate(overworld);
        if (!data.hasTrackedRaiders()) {
            return;
        }
        // チャンクの追跡終了時は削除理由が null のまま呼ばれるので、生きたまま保存される敵として扱う。
        Entity.RemovalReason reason = entity.getRemovalReason();
        boolean stillInWorld = reason == null
                || reason == Entity.RemovalReason.UNLOADED_TO_CHUNK
                || reason == Entity.RemovalReason.UNLOADED_WITH_PLAYER;
        if (!stillInWorld || !hasRaidTag(entity)) {
            data.removeRaider(entity.getUuid());
            return;
        }
        // 王の不在中に他のプレイヤーの近くで保存された場合も、その位置から読み込み直せるようにする。
        data.setRaiderChunk(entity.getUuid(), entity.getChunkPos());
    }

    private static boolean hasRaidTag(Entity entity) {
        return entity.getCommandTags().stream().anyMatch(t -> t.startsWith("ku_raid_"))
                && !com.kingdomunique.ability.AlliedMobManager.isAlly(entity);
    }

    private static void onTick(MinecraftServer server) {
        ServerWorld world = server.getWorld(World.OVERWORLD);
        if (world == null) {
            return;
        }
        long time = world.getTimeOfDay();
        long day = time / DAY_TICKS;
        long timeOfDay = time % DAY_TICKS;

        for (ServerPlayerEntity king : server.getPlayerManager().getPlayerList()) {
            PolicyData data = PolicyData.getOrCreate(world);
            PolicyData.PolicyState state = data.getOrCreate(king.getUuid());
            boolean night = timeOfDay >= NIGHT_START && timeOfDay < NIGHT_END;
            boolean raidDay = day > 0 && day % 7L == 0L;

            if (raidDay && night && state.lastRaidDay() != (int) day && !state.raidActive()) {
                spawnRaid(world, king, (int) day, data, state);
                continue;
            }
            if (state.raidActive() && world.getTime() % MARCH_INTERVAL == 0L) {
                marchRaiders(world, king.getUuid());
            }
            if (state.raidActive() && timeOfDay < MORNING_END && !hasLivingRaiders(world, king.getUuid())) {
                grantReward(world, king, data, state);
            }
        }
    }

    private static String raidTag(UUID owner) {
        return "ku_raid_" + owner.toString();
    }

    public static void onCitizenDeath(ServerWorld world, VillagerEntity villager) {
        UUID owner = KingdomWarTargetHelper.getOwnerUuid(villager);
        if (!(villager instanceof CitizenVillager citizen)
                || owner == null || !owner.toString().equals(citizen.ku$getOwnerUuid())) {
            return;
        }
        PolicyData data = PolicyData.getOrCreate(world.getServer().getOverworld());
        PolicyData.PolicyState state = data.get(owner);
        if (state != null && state.raidActive() && state.casualtyFreeRaid()) {
            data.put(owner, state.withRaidCasualty());
        }
    }

    private static void spawnRaid(ServerWorld world, ServerPlayerEntity king, int day,
                                  PolicyData data, PolicyData.PolicyState state) {
        BlockPos center = KingdomManager.centerOf(world, king.getUuid());
        if (center == null) {
            return;
        }
        KingdomData.KingdomInfo info = KingdomData.getOrCreate(world).get(king.getUuid());
        int citizens = info == null ? 0 : info.population();
        int count = Math.min(24, 4 + citizens / 2);
        int radius = KingdomManager.territoryRadius(world, king.getUuid()) + 4;
        String tag = raidTag(king.getUuid());

        EntityType<?>[] types = {
                EntityType.ZOMBIE, EntityType.SKELETON, EntityType.PILLAGER,
                EntityType.VINDICATOR, EntityType.RAVAGER
        };
        double power = 1.0D + Math.min(2.0D, citizens * 0.05D);
        int spawned = 0;
        List<UUID> raiderIds = new ArrayList<>();
        List<MobEntity> raiders = new ArrayList<>();

        for (int i = 0; i < count; i++) {
            double angle = i * 2.0D * Math.PI / count;
            int x = center.getX() + (int) Math.round(Math.cos(angle) * radius);
            int z = center.getZ() + (int) Math.round(Math.sin(angle) * radius);
            // 未ロードのチャンクでは高さマップが最下層を返すため、先に地形を読み込んでから地表を求める。
            ChunkPos chunk = new ChunkPos(x >> 4, z >> 4);
            world.getChunkManager().addTicket(RAID_SPAWN_TICKET, chunk, 1, chunk);
            world.getChunk(chunk.x, chunk.z);
            int y = world.getTopY(Heightmap.Type.MOTION_BLOCKING_NO_LEAVES, x, z);

            Entity entity = types[i % types.length].create(world);
            if (!(entity instanceof MobEntity mob)) {
                continue;
            }
            mob.refreshPositionAndAngles(x + 0.5D, y, z + 0.5D,
                    (float) (angle + Math.PI), 0.0F);
            // 高さマップは葉を無視するので、低い枝などに埋まる場合は空きのある高さまで持ち上げる。
            for (int lift = 1; lift <= 16 && !world.isSpaceEmpty(mob); lift++) {
                mob.refreshPositionAndAngles(x + 0.5D, y + lift, z + 0.5D,
                        (float) (angle + Math.PI), 0.0F);
            }
            // 武器などの初期装備を付ける（クロスボウのないピリジャーは村人を見つけても攻撃できず立ち止まる）。
            mob.initialize(world, world.getLocalDifficulty(mob.getBlockPos()), SpawnReason.EVENT, null);
            // 増援は襲撃軍として記録されないので、呼ばせない（初期化前と同じく増援なし）。
            var reinforcements = mob.getAttributeInstance(EntityAttributes.ZOMBIE_SPAWN_REINFORCEMENTS);
            if (reinforcements != null) {
                reinforcements.clearModifiers();
                reinforcements.setBaseValue(0.0D);
            }
            mob.addCommandTag(tag);
            mob.setPersistent();
            strengthen(mob, power);
            if (world.spawnEntity(mob)) {
                raiderIds.add(mob.getUuid());
                raiders.add(mob);
                spawned++;
            }
        }

        data.setRaiders(king.getUuid(), raiderIds);
        // サーバー停止時のアンロードは保存の後に起きるので、出現位置を先に永続化しておく（再起動後の進軍再開用）。
        for (MobEntity raider : raiders) {
            data.setRaiderChunk(raider.getUuid(), raider.getChunkPos());
        }
        var started = state.withRaid(true, day);
        data.put(king.getUuid(), spawned == 0 ? started.withRaidCasualty() : started);
        world.getServer().getPlayerManager().broadcast(
                Text.literal("§c§l【大襲撃】§r 第" + day + "日、"
                        + king.getName().getString() + " の王国の国境へ襲撃軍（" + spawned
                        + "体）が迫っている！"), false);
        king.sendMessage(Text.literal("§c[大襲撃] 襲撃軍が国境から王国の中心へ進軍してくる。敵を全滅させ、朝まで持ちこたえよ！"), false);
    }

    /** 国境に出た襲撃軍を王国の中心へ進軍させる。標的を見つけた敵はそのまま戦わせる。 */
    private static void marchRaiders(ServerWorld world, UUID owner) {
        BlockPos center = KingdomManager.centerOf(world, owner);
        PolicyData data = PolicyData.getOrCreate(world);
        var tracked = data.raiders(owner);
        Map<UUID, MarchProgress> progress = MARCH_PROGRESS_BY_OWNER.computeIfAbsent(owner, k -> new HashMap<>());
        progress.keySet().retainAll(tracked);
        if (center == null || tracked.isEmpty()) {
            MARCH_PROGRESS_BY_OWNER.remove(owner);
            return;
        }
        String tag = raidTag(owner);
        for (UUID id : tracked) {
            Entity entity = world.getEntity(id);
            if (entity == null) {
                ChunkPos last = data.raiderChunk(id);
                if (last != null) {
                    world.getChunkManager().addTicket(RAID_MARCH_TICKET, last, MARCH_TICKET_RADIUS, last);
                }
                continue;
            }
            if (!(entity instanceof MobEntity mob) || !mob.isAlive() || !mob.getCommandTags().contains(tag)) {
                continue;
            }
            ChunkPos chunk = mob.getChunkPos();
            data.setRaiderChunk(id, chunk);
            world.getChunkManager().addTicket(RAID_MARCH_TICKET, chunk, MARCH_TICKET_RADIUS, chunk);
            if (mob.getTarget() != null) {
                progress.remove(id);
                continue;
            }
            double dx = center.getX() + 0.5D - mob.getX();
            double dz = center.getZ() + 0.5D - mob.getZ();
            double distance = Math.sqrt(dx * dx + dz * dz);
            if (distance <= MARCH_ARRIVE_DISTANCE) {
                progress.remove(id);
                continue;
            }
            // 木の上や建物の前など経路が見つからない場所で止まった敵は、先の地表へ移して進軍を続けさせる。
            MarchProgress last = progress.get(id);
            if (last == null || distance < last.bestDistance() - MARCH_PROGRESS) {
                progress.put(id, new MarchProgress(distance, 0));
            } else if (last.stalled() + 1 >= MARCH_STALL_LIMIT) {
                progress.remove(id);
                if (moveAhead(world, mob, dx / distance, dz / distance, distance)) {
                    continue;
                }
            } else {
                progress.put(id, new MarchProgress(last.bestDistance(), last.stalled() + 1));
            }
            // 経路探索の届く距離に収まるよう、中心へ向かう少し先の地表を目的地にする。
            double step = Math.min(MARCH_STEP, distance);
            int tx = MathHelper.floor(mob.getX() + dx / distance * step);
            int tz = MathHelper.floor(mob.getZ() + dz / distance * step);
            int ty = world.isChunkLoaded(tx >> 4, tz >> 4)
                    ? world.getTopY(Heightmap.Type.MOTION_BLOCKING_NO_LEAVES, tx, tz)
                    : mob.getBlockY();
            mob.getNavigation().startMovingTo(tx + 0.5D, ty, tz + 0.5D, 1.0D);
        }
    }

    /** 中心へ向かう先で、葉や水の上でなく体の収まる地表へ敵を移す。移せたら true。 */
    private static boolean moveAhead(ServerWorld world, MobEntity mob, double dirX, double dirZ, double distance) {
        double maxStep = Math.min(MARCH_STEP, distance - MARCH_ARRIVE_DISTANCE / 2.0D);
        for (double step = maxStep; step >= 4.0D; step -= 4.0D) {
            for (double side : new double[] {0.0D, 4.0D, -4.0D, 8.0D, -8.0D}) {
                int x = MathHelper.floor(mob.getX() + dirX * step - dirZ * side);
                int z = MathHelper.floor(mob.getZ() + dirZ * step + dirX * side);
                if (!world.isChunkLoaded(x >> 4, z >> 4)) {
                    continue;
                }
                int y = world.getTopY(Heightmap.Type.MOTION_BLOCKING_NO_LEAVES, x, z);
                BlockPos ground = new BlockPos(x, y - 1, z);
                var below = world.getBlockState(ground);
                if (below.isIn(BlockTags.LEAVES) || !below.getFluidState().isEmpty()
                        || !below.isSideSolidFullSquare(world, ground, net.minecraft.util.math.Direction.UP)) {
                    continue;
                }
                double fromX = mob.getX();
                double fromY = mob.getY();
                double fromZ = mob.getZ();
                mob.refreshPositionAndAngles(x + 0.5D, y, z + 0.5D, mob.getYaw(), mob.getPitch());
                if (world.isSpaceEmpty(mob)) {
                    mob.getNavigation().stop();
                    mob.fallDistance = 0.0F;
                    return true;
                }
                mob.refreshPositionAndAngles(fromX, fromY, fromZ, mob.getYaw(), mob.getPitch());
            }
        }
        return false;
    }

    private static void strengthen(MobEntity mob, double power) {
        var health = mob.getAttributeInstance(EntityAttributes.GENERIC_MAX_HEALTH);
        if (health != null) {
            double value = health.getBaseValue() * power;
            health.setBaseValue(value);
            mob.setHealth((float) value);
        }
        var damage = mob.getAttributeInstance(EntityAttributes.GENERIC_ATTACK_DAMAGE);
        if (damage != null) {
            damage.setBaseValue(damage.getBaseValue() * power);
        }
    }

    private static boolean hasLivingRaiders(ServerWorld world, UUID owner) {
        BlockPos center = KingdomManager.centerOf(world, owner);
        if (center == null) {
            return false;
        }
        int radius = KingdomManager.territoryRadius(world, owner) + 32;
        String tag = raidTag(owner);
        Box box = new Box(center.getX() - radius, world.getBottomY(), center.getZ() - radius,
                center.getX() + radius, world.getTopY(), center.getZ() + radius);
        if (!world.getEntitiesByClass(MobEntity.class, box,
                mob -> mob.isAlive() && mob.getCommandTags().contains(tag)
                        && !com.kingdomunique.ability.AlliedMobManager.isAlly(mob)).isEmpty()) {
            return true;
        }
        // 未ロードのチャンクにいる敵は検索に掛からないので、記録で残存を判定する。
        PolicyData data = PolicyData.getOrCreate(world);
        for (UUID id : data.raiders(owner)) {
            Entity entity = world.getEntity(id);
            if (entity != null && !(entity.isAlive() && hasRaidTag(entity)
                    && entity.getCommandTags().contains(tag))) {
                data.removeRaider(id);
            }
        }
        return !data.raiders(owner).isEmpty();
    }

    private static void grantReward(ServerWorld world, ServerPlayerEntity king,
                                    PolicyData data, PolicyData.PolicyState state) {
        KingdomData.KingdomInfo info = KingdomData.getOrCreate(world).get(king.getUuid());
        int citizens = info == null ? 0 : info.population();
        int diamonds = 2 + citizens / 4;
        int emeralds = 1 + citizens / 5;
        int books = citizens / 10;

        king.giveItemStack(new ItemStack(Items.DIAMOND, diamonds));
        king.giveItemStack(new ItemStack(Items.EMERALD, emeralds));
        if (books > 0) {
            king.giveItemStack(new ItemStack(Items.ENCHANTED_BOOK, books));
        }
        data.put(king.getUuid(), state.withReward());
        if (state.casualtyFreeRaid()) {
            UniqueWeaponTriggers.onCasualtyFreeGreatRaidWon(king);
        }

        world.getServer().getPlayerManager().broadcast(
                Text.literal("§6§l【防衛成功】§r " + king.getName().getString()
                        + " が大襲撃を退けた！ ダイヤモンド" + diamonds
                        + "・エメラルド" + emeralds + " が褒賞として授与された。"), false);
    }
}
