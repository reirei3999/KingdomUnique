package com.kingdomunique.item.unique;

import com.kingdomunique.item.unique.awakening.MythicAwakening;
import com.kingdomunique.war.Warfare;
import net.minecraft.entity.Entity;
import net.minecraft.entity.EntityType;
import net.minecraft.entity.LivingEntity;
import net.minecraft.entity.damage.DamageSource;
import net.minecraft.entity.player.PlayerEntity;
import net.minecraft.entity.projectile.TridentEntity;
import net.minecraft.item.ItemStack;
import net.minecraft.particle.ParticleTypes;
import net.minecraft.server.network.ServerPlayerEntity;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.util.hit.EntityHitResult;
import net.minecraft.world.World;

/** 拾えず、命中／着弾で消滅する魔槍の projectile。 */
public final class GaeBolgEntity extends TridentEntity {

    private int awakeningStage;

    public GaeBolgEntity(World world, LivingEntity owner, ItemStack stack) {
        super(world, owner, stack);
        this.pickupType = PickupPermission.DISALLOWED;
        this.awakeningStage = MythicAwakening.getStage(stack);
        this.setDamage(MythicAwakening.scale(24.0D, 0.20D, this.awakeningStage));
    }

    @SuppressWarnings("unused")
    public GaeBolgEntity(EntityType<? extends TridentEntity> type, World world) {
        super(type, world);
        this.pickupType = PickupPermission.DISALLOWED;
    }

    public int getAwakeningStage() {
        return this.awakeningStage;
    }

    @Override
    protected boolean tryPickup(PlayerEntity player) {
        return false;
    }

    @Override
    public void onPlayerCollision(PlayerEntity player) {
        // 何もしない（拾わせない）。
    }

    @Override
    protected void onEntityHit(EntityHitResult hitResult) {
        super.onEntityHit(hitResult);
        if (awakeningStage >= MythicAwakening.MAX_STAGE && this.getWorld() instanceof ServerWorld world) {
            Entity primary = hitResult.getEntity();
            Entity owner = this.getOwner();
            ServerPlayerEntity caster = owner instanceof ServerPlayerEntity sp ? sp : null;
            float shockDamage = (float) (this.getDamage() * 0.5D);
            for (LivingEntity nearby : world.getEntitiesByClass(LivingEntity.class,
                    primary.getBoundingBox().expand(4.0D),
                    e -> e != primary && e != owner && e.isAlive() && !e.isSpectator() && e.isAttackable())) {
                if (caster != null && (caster.isTeammate(nearby) || Warfare.isFriendly(world.getServer(), caster, nearby))) {
                    continue;
                }
                DamageSource src = caster != null
                        ? world.getDamageSources().playerAttack(caster)
                        : world.getDamageSources().trident(this, owner);
                nearby.damage(src, shockDamage);
            }
            world.spawnParticles(ParticleTypes.CRIT,
                    primary.getX(), primary.getBodyY(0.5), primary.getZ(), 20, 1.5, 0.5, 1.5, 0.15);
        }
        this.discard();
    }

    @Override
    protected void onBlockHit(net.minecraft.util.hit.BlockHitResult hitResult) {
        super.onBlockHit(hitResult);
        this.discard();
    }

    @Override
    public boolean damage(DamageSource source, float amount) {
        this.discard();
        return true;
    }

    @Override
    public void tick() {
        super.tick();
        if (this.age > 100) {
            this.discard();
        }
    }
}
