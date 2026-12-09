package com.kingdomunique;

import com.kingdomunique.building.BuildingManager;
import com.kingdomunique.building.ModBlocks;
import com.kingdomunique.component.ModDataComponents;
import com.kingdomunique.item.unique.GaeBolgEntity;
import com.kingdomunique.item.unique.PoseidonWhirlpool;
import com.kingdomunique.item.unique.TrishulaEntity;
import com.kingdomunique.item.unique.UniqueArmorEffects;
import com.kingdomunique.item.unique.UniqueArmorTriggers;
import com.kingdomunique.item.unique.UniqueWeaponManager;
import com.kingdomunique.item.unique.UniqueWeaponTriggers;
import com.kingdomunique.item.unique.UniqueWeapons;
import com.kingdomunique.item.unique.awakening.MythicAwakening;
import com.kingdomunique.item.unique.awakening.MythicAwakeningRegistry;
import com.kingdomunique.kingdom.KingdomManager;
import com.kingdomunique.war.RaidSystem;
import com.kingdomunique.network.DetonatePayload;
import com.kingdomunique.util.EnhancementUtil;
import net.fabricmc.fabric.api.entity.event.v1.ServerLivingEntityEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.entity.LivingEntity;
import net.minecraft.entity.damage.DamageSource;
import net.minecraft.entity.effect.StatusEffectInstance;
import net.minecraft.entity.effect.StatusEffects;
import net.minecraft.entity.passive.VillagerEntity;
import net.minecraft.entity.player.PlayerEntity;
import net.minecraft.entity.projectile.ArrowEntity;
import net.minecraft.item.ItemStack;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.network.ServerPlayerEntity;
import net.minecraft.server.world.ServerWorld;

/** ステップ6の最終統合イベント登録。 */
public final class FinalEventHandler {

    private FinalEventHandler() {
    }

    public static void register() {
        net.fabricmc.fabric.api.event.player.PlayerBlockBreakEvents.AFTER.register(
                com.kingdomunique.item.unique.UniqueWeaponTriggers::onTrishulaBlockBreak);
        ServerTickEvents.END_SERVER_TICK.register(FinalEventHandler::onTick);

        ServerPlayNetworking.registerGlobalReceiver(DetonatePayload.ID,
                (payload, context) -> UniqueWeaponManager.fireLightArrowWithCooldown(context.player()));

        ServerLivingEntityEvents.AFTER_DEATH.register(FinalEventHandler::onDeath);
        UniqueArmorEffects.register();
    }

    private static void onTick(MinecraftServer server) {
        UniqueWeaponTriggers.onServerTick(server);
        BuildingManager.onServerTick(server);
        UniqueWeaponManager.tick(server);
        UniqueWeaponManager.tickEffects(server);
        UniqueWeaponManager.tickLightArrows(server);
        for (ServerPlayerEntity player : server.getPlayerManager().getPlayerList()) {
            UniqueArmorTriggers.tick(player);
            UniqueArmorEffects.tick(player);
            UniqueWeapons.POSEIDON_TRIDENT.tickHolder(player);
        }
        server.getWorlds().forEach(PoseidonWhirlpool::tick);
    }

    /** 撃破時の固有武器ギミック（ムラマサ成長・ゲイボルグクール短縮）。 */
    private static void onDeath(LivingEntity entity, DamageSource source) {
        if (entity instanceof VillagerEntity villager && villager.getWorld() instanceof ServerWorld world) {
            UniqueWeaponTriggers.onVillagerDeath(villager, world);
            RaidSystem.onCitizenDeath(world, villager);
        }
        if (!(source.getAttacker() instanceof ServerPlayerEntity player)) {
            return;
        }
        UniqueArmorTriggers.onKill(player, entity, source);
        UniqueWeaponTriggers.onKill(player, entity);
        UniqueWeaponTriggers.onReflectedFireballKill(player, entity, source);
        ItemStack held = player.getMainHandStack();
        String id = held.get(ModDataComponents.UNIQUE_WEAPON_ID);
        if (id == null && held.isOf(com.kingdomunique.item.ModItems.SLAUGHTER_BLADE)) {
            id = "slaughter_blade";
        }
        // 投擲・光の矢・太陽の矢起爆など飛び道具由来の撃破は該当武器のみへ計上して終了する。
        if (source.getSource() instanceof GaeBolgEntity) {
            ItemStack gae = UniqueWeaponManager.findWeapon(player, "gae_bolg");
            if (!gae.isEmpty()) {
                MythicAwakening.addProgress(player, gae, 1);
            }
            UniqueWeaponManager.onPlayerKill(player);
            return;
        }
        if (source.getSource() instanceof TrishulaEntity) {
            if (!(entity instanceof PlayerEntity)) {
                ItemStack tri = UniqueWeaponManager.findWeapon(player, "trishula");
                if (!tri.isEmpty()) {
                    MythicAwakening.addProgress(player, tri, 1);
                }
            }
            return;
        }
        if (UniqueWeaponManager.isDetonatingApollo(player)
                || (source.getSource() instanceof ArrowEntity arrow && arrow.getCommandTags().contains("ku_light_arrow"))) {
            ItemStack bow = UniqueWeaponManager.findWeapon(player, "apollo_bow");
            if (!bow.isEmpty()) {
                MythicAwakening.addProgress(player, bow, 1);
            }
            return;
        }

        // 近接撃破以外は手持ち武器の偉業に計上しない。
        if (source.getSource() != player || id == null) {
            return;
        }
        if ("gae_bolg".equals(id)) {
            MythicAwakening.addProgress(player, held, 1);
            UniqueWeaponManager.onPlayerKill(player);
        } else if ("trishula".equals(id) && !(entity instanceof PlayerEntity)) {
            MythicAwakening.addProgress(player, held, 1);
        } else if ("excalibur".equals(id) && KingdomManager.isInTerritory(player)) {
            MythicAwakening.addProgress(player, held, 1);
        } else if ("twilight_scythe".equals(id) && UniqueWeaponTriggers.isOverworldNight(player.getWorld())) {
            MythicAwakening.addProgress(player, held, 1);
        } else if ("muramasa".equals(id)) {
            int stage = MythicAwakening.getStage(held);
            float gain = 0.35F + 0.07F * stage;
            float bonus = held.getOrDefault(ModDataComponents.SLAUGHTER_BONUS, 0.0F) + gain;
            held.set(ModDataComponents.SLAUGHTER_BONUS, bonus);
            EnhancementUtil.applySlaughterBonus(held, bonus);
            MythicAwakening.addProgress(player, held, 1);
            if (stage >= MythicAwakening.MAX_STAGE) {
                player.addStatusEffect(new StatusEffectInstance(StatusEffects.SPEED, 60, 1));
            }
        } else if ("slaughter_blade".equals(id) && isSlaughterGrowthTarget(entity)) {
            float bonus = held.getOrDefault(ModDataComponents.SLAUGHTER_BONUS, 0.0F) + 0.05F;
            held.set(ModDataComponents.SLAUGHTER_BONUS, bonus);
            EnhancementUtil.applySlaughterBonus(held, bonus);
        } else if (MythicAwakening.isMythicWeapon(held) && !MythicAwakeningRegistry.hasCustomSpec(id)) {
            MythicAwakening.addProgress(player, held, 1);
        }
    }

    public static boolean isSlaughterGrowthTarget(LivingEntity entity) {
        return entity instanceof net.minecraft.entity.mob.MobEntity
                && (entity.getType().getSpawnGroup() == net.minecraft.entity.SpawnGroup.MONSTER
                || entity instanceof net.minecraft.entity.mob.Angerable
                || entity instanceof net.minecraft.entity.passive.DolphinEntity
                || entity instanceof net.minecraft.entity.passive.LlamaEntity
                || entity instanceof net.minecraft.entity.passive.PandaEntity
                || entity instanceof net.minecraft.entity.passive.GoatEntity);
    }
}
