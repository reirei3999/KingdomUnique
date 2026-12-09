package com.kingdomunique.item.unique;

import com.kingdomunique.entity.ModEntities;
import com.kingdomunique.item.unique.awakening.MythicAwakening;
import net.minecraft.entity.Entity;
import net.minecraft.entity.LivingEntity;
import net.minecraft.item.ItemStack;
import net.minecraft.item.SwordItem;
import net.minecraft.item.ToolMaterial;
import net.minecraft.server.network.ServerPlayerEntity;

import java.util.Comparator;

public final class FragarachItem extends SwordItem implements UniqueWeapon {
    static final double RANGE = 12;

    public FragarachItem(ToolMaterial material, Settings settings) {
        super(material, settings);
    }

    @Override
    public String getUniqueId() {
        return "fragarach";
    }

    public void fire(ServerPlayerEntity holder, Entity meleeTarget) {
        var world = holder.getServerWorld();
        ItemStack stack = holder.getMainHandStack().isOf(this)
                ? holder.getMainHandStack() : UniqueWeaponManager.findWeapon(holder, getUniqueId());
        int stage = MythicAwakening.getStage(stack);
        double range = RANGE + 2 * stage;
        LivingEntity target = world.getEntitiesByClass(LivingEntity.class, holder.getBoundingBox().expand(range),
                        living -> living.canBeHitByProjectile() && holder.squaredDistanceTo(living) <= range * range
                                && KingdomWeaponTargets.isEnemy(holder, living) && holder.canSee(living))
                .stream().min(Comparator.<LivingEntity, Boolean>comparing(living -> living == meleeTarget)
                        .thenComparingDouble(holder::squaredDistanceTo)).orElse(null);
        FragarachBoltEntity bolt = new FragarachBoltEntity(ModEntities.FRAGARACH_BOLT, world);
        bolt.setOwner(holder);
        bolt.setPosition(holder.getEyePos().subtract(0, 0.2, 0));
        bolt.setVelocity(holder.getRotationVector().multiply(0.85));
        bolt.setTarget(target);
        bolt.setAwakeningStage(stage);
        world.spawnEntity(bolt);
    }
}
