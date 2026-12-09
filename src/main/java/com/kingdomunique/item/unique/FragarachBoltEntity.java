package com.kingdomunique.item.unique;

import com.kingdomunique.mixin.LivingEntityAccessor;
import net.minecraft.entity.Entity;
import net.minecraft.entity.EntityType;
import net.minecraft.entity.LivingEntity;
import net.minecraft.entity.projectile.thrown.ThrownItemEntity;
import net.minecraft.item.Item;
import net.minecraft.item.Items;
import net.minecraft.server.network.ServerPlayerEntity;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.util.hit.EntityHitResult;
import net.minecraft.util.hit.HitResult;
import net.minecraft.util.math.Vec3d;
import net.minecraft.world.World;

public final class FragarachBoltEntity extends ThrownItemEntity {
    private LivingEntity target;
    private Vec3d launchPosition;

    public FragarachBoltEntity(EntityType<? extends FragarachBoltEntity> type, World world) {
        super(type, world);
        setNoGravity(true);
    }

    void setTarget(LivingEntity target) {
        this.target = target;
    }

    @Override
    protected Item getDefaultItem() {
        return Items.GLOWSTONE_DUST;
    }

    @Override
    public void tick() {
        if (getWorld() instanceof ServerWorld && getOwner() instanceof ServerPlayerEntity holder) {
            if (launchPosition == null) {
                launchPosition = getPos();
            }
            if (age >= 20 || holder.getWorld() != getWorld()
                    || getPos().squaredDistanceTo(launchPosition) >= FragarachItem.RANGE * FragarachItem.RANGE) {
                discard();
                return;
            }
            if (target != null && target.getWorld() == getWorld() && KingdomWeaponTargets.isEnemy(holder, target)) {
                Vec3d desired = target.getBoundingBox().getCenter().subtract(getPos()).normalize();
                setVelocity(desired.multiply(0.85));
            }
        } else if (getWorld() instanceof ServerWorld) {
            discard();
            return;
        }
        super.tick();
    }

    @Override
    protected boolean canHit(Entity entity) {
        return super.canHit(entity) && getOwner() instanceof ServerPlayerEntity holder
                && entity instanceof LivingEntity living && KingdomWeaponTargets.isEnemy(holder, living);
    }

    @Override
    protected void onEntityHit(EntityHitResult hit) {
        if (getWorld() instanceof ServerWorld && hit.getEntity() instanceof LivingEntity living) {
            LivingEntityAccessor damageState = (LivingEntityAccessor) living;
            int cooldown = living.timeUntilRegen;
            float lastDamage = damageState.ku$lastDamageTaken();
            living.timeUntilRegen = 0;
            try {
                living.damage(getDamageSources().thrown(this, getOwner()), 2);
            } finally {
                living.timeUntilRegen = cooldown;
                damageState.ku$setLastDamageTaken(lastDamage);
            }
        }
    }

    @Override
    protected void onCollision(HitResult hit) {
        super.onCollision(hit);
        if (!getWorld().isClient()) {
            discard();
        }
    }
}
