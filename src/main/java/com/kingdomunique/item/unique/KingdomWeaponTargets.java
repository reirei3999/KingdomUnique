package com.kingdomunique.item.unique;

import com.kingdomunique.entity.CitizenVillager;
import com.kingdomunique.ability.AlliedMobManager;
import com.kingdomunique.war.KingdomWarTargetHelper;
import com.kingdomunique.war.Warfare;
import net.minecraft.entity.LivingEntity;
import net.minecraft.entity.mob.Monster;
import net.minecraft.entity.passive.VillagerEntity;
import net.minecraft.entity.player.PlayerEntity;
import net.minecraft.server.network.ServerPlayerEntity;

import java.util.List;

final class KingdomWeaponTargets {
    private KingdomWeaponTargets() {
    }

    static List<VillagerEntity> citizens(ServerPlayerEntity holder, double radius, boolean soldiersOnly) {
        return holder.getServerWorld().getEntitiesByClass(VillagerEntity.class, holder.getBoundingBox().expand(radius),
                villager -> villager.isAlive() && holder.squaredDistanceTo(villager) <= radius * radius
                        && villager instanceof CitizenVillager citizen
                        && holder.getUuidAsString().equals(citizen.ku$getOwnerUuid())
                        && (!soldiersOnly || CitizenVillager.ROLE_SOLDIER.equals(citizen.ku$getRole())));
    }

    static boolean isEnemy(ServerPlayerEntity holder, LivingEntity target) {
        if (!target.isAlive() || holder == target || holder.isTeammate(target)
                || Warfare.isFriendly(holder.getServer(), holder, target)
                || target instanceof PlayerEntity player && !holder.shouldDamagePlayer(player)) {
            return false;
        }
        if (target instanceof Monster && KingdomWarTargetHelper.getOwnerUuid(target) == null) {
            return !AlliedMobManager.isAlly(target) && !target.getCommandTags().contains("allied_mob")
                    && !target.getCommandTags().contains("kingdomunique_ally");
        }
        return KingdomWarTargetHelper.isValidEnemy(holder.getServerWorld(), holder, holder.getUuid(), target);
    }
}
