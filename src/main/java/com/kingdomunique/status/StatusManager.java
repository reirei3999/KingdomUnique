package com.kingdomunique.status;

import com.kingdomunique.ability.AbilityState;
import com.kingdomunique.ability.PlayerAbilityState;
import com.kingdomunique.building.BuildData;
import com.kingdomunique.building.BuildingManager;
import com.kingdomunique.building.BuildingValidator;
import com.kingdomunique.building.KingdomBuildingState;
import com.kingdomunique.building.StructureRotationUtil;
import com.kingdomunique.data.WorldUniqueData;
import com.kingdomunique.kingdom.KingdomManager;
import com.kingdomunique.network.BuildingBoxesSyncPayload;
import com.kingdomunique.network.KingdomPopulationSyncPayload;
import com.kingdomunique.network.GuideProgressPayload;
import com.kingdomunique.network.RequestStatusPayload;
import com.kingdomunique.network.SyncPlayerStatusPayload;
import com.kingdomunique.registry.UniqueContentRegistry;
import com.mojang.brigadier.builder.LiteralArgumentBuilder;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.server.command.CommandManager;
import net.minecraft.server.command.ServerCommandSource;
import net.minecraft.server.network.ServerPlayerEntity;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.util.math.BlockBox;
import net.minecraft.world.World;

import java.util.ArrayList;
import java.util.List;

/** 所持ステータスの同期・確認画面表示・コマンド登録。 */
public final class StatusManager {

    private StatusManager() {
    }

    public static void register() {
        BuildingBoxesSyncPayload.initialize();
        // Initialize the guide's separate codec before players join.
        GuideProgressPayload.initialize();
        ServerPlayNetworking.registerGlobalReceiver(RequestStatusPayload.ID,
                (payload, context) -> {
                    // K already opened the screen locally. A late response must not reopen it after K/Esc.
                    sendStatus(context.player(), false);
                    syncPopulationToPlayer(context.player(), context.server().getOverworld());
                });
        ServerTickEvents.END_SERVER_TICK.register(StatusManager::onTick);
    }

    public static void registerCommands(LiteralArgumentBuilder<ServerCommandSource> ku) {
        ku.then(CommandManager.literal("info").executes(context -> {
            ServerPlayerEntity player = context.getSource().getPlayer();
            if (player == null) {
                return 0;
            }
            sendStatus(player, true);
            return 1;
        }));
        ku.then(CommandManager.literal("status").executes(context -> {
            ServerPlayerEntity player = context.getSource().getPlayer();
            if (player == null) {
                return 0;
            }
            sendStatus(player, true);
            return 1;
        }));
    }

    private static long tick = 0L;

    /** HUD用に10ティックごと同期する（モータスを開く指示は false）。 */
    private static void onTick(net.minecraft.server.MinecraftServer server) {
        if (++tick % 10L != 0L) {
            return;
        }
        for (ServerPlayerEntity player : server.getPlayerManager().getPlayerList()) {
            sendStatus(player, false);
        }
        // 建築物の占有範囲・王国人口は1秒ごとに同期（プレビュー判定とHUD表示用）。
        if (tick % 20L == 0L) {
            for (ServerWorld world : server.getWorlds()) {
                syncBuildingBoxesToWorld(world);
            }
            ServerWorld overworld = server.getWorld(World.OVERWORLD);
            if (overworld != null) {
                for (ServerPlayerEntity player : server.getPlayerManager().getPlayerList()) {
                    syncPopulationToPlayer(player, overworld);
                }
            }
        }
    }

    /** 王国の現在人口・上限をクライアントへ同期する。 */
    public static void syncPopulationToPlayer(ServerPlayerEntity player, ServerWorld world) {
        boolean populationSupported = ServerPlayNetworking.canSend(player, KingdomPopulationSyncPayload.ID);
        boolean guideSupported = ServerPlayNetworking.canSend(player, GuideProgressPayload.ID);
        if (!populationSupported && !guideSupported) {
            return;
        }
        var population = populationPayload(player, world);
        if (populationSupported) ServerPlayNetworking.send(player, population);
        if (guideSupported) ServerPlayNetworking.send(player, GuideProgress.snapshot(player, world, population));
    }

    public static KingdomPopulationSyncPayload populationPayload(ServerPlayerEntity player, ServerWorld world) {
        java.util.UUID kingId = player.getUuid();
        var info = KingdomManager.getOrCreate(player);
        int emeralds = com.kingdomunique.world.KingdomTreasuryUtil.countTreasuryItem(
                world, kingId, net.minecraft.item.Items.EMERALD);
        int bread = com.kingdomunique.world.KingdomTreasuryUtil.countTreasuryItem(
                world, kingId, net.minecraft.item.Items.BREAD);
        return new KingdomPopulationSyncPayload(info.population(), info.populationCap(), emeralds, bread);
    }

    /** 建築開始・完了時に即座に占有範囲を同期する（10tick待ちを不要にする）。 */
    public static void syncBuildingBoxesToWorld(ServerWorld world) {
        if (world == null) {
            return;
        }
        List<BlockBox> boxes = collectBuildingBoxes(world);
        for (ServerPlayerEntity player : world.getPlayers()) {
            if (ServerPlayNetworking.canSend(player, BuildingBoxesSyncPayload.ID)) {
                ServerPlayNetworking.send(player, new BuildingBoxesSyncPayload(world.getRegistryKey().getValue(),
                        boxes, BuildingValidator.restrictedTypes(world, player.getUuid())));
            }
        }
    }

    /** 完成済み＋建築中の BlockBox を収集してパケットを作る。 */
    private static List<BlockBox> collectBuildingBoxes(ServerWorld world) {
        List<BlockBox> boxes = new ArrayList<>();
        for (KingdomBuildingState.CompletedBuilding entry : KingdomBuildingState.get(world).entries()) {
            boxes.add(entry.boundingBox);
        }
        for (BuildData.BuildSite site : BuildData.getOrCreate(world).sites()) {
            boxes.add(StructureRotationUtil.computeBoundingBox(site.pos(), site.type(), site.facing()));
        }
        return boxes;
    }

    public static void sendStatus(ServerPlayerEntity player, boolean openScreen) {
        if (!ServerPlayNetworking.canSend(player, SyncPlayerStatusPayload.ID)) {
            return;
        }
        WorldUniqueData data = WorldUniqueData.getOrCreate(
                player.getServer().getWorld(World.OVERWORLD));
        List<String> owned = new ArrayList<>(data.getClaimedIds(player.getUuid()));

        String abilityId = UniqueContentRegistry.getActiveAbility(player);
        if (abilityId == null) {
            abilityId = UniqueContentRegistry.getAbility(player);
        }
        PlayerAbilityState state = AbilityState.get(player.getUuid());
        long now = player.getServerWorld().getTime();
        int cooldown = 0;
        if (abilityId != null) {
            long ready = state.getReadyTick(abilityId);
            if (ready > now) {
                cooldown = (int) (ready - now);
            }
        }
        ServerPlayNetworking.send(player, new SyncPlayerStatusPayload(
                owned, abilityId == null ? "" : abilityId, cooldown,
                state.getMiningRange(), openScreen, BuildingManager.costMultiplier(player)));
    }
}
