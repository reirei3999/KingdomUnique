package com.kingdomunique.item.unique;

import com.kingdomunique.item.unique.awakening.MythicAwakening;
import net.minecraft.entity.LivingEntity;
import net.minecraft.entity.effect.StatusEffectInstance;
import net.minecraft.entity.effect.StatusEffects;
import net.minecraft.item.ItemStack;
import net.minecraft.item.SwordItem;
import net.minecraft.item.ToolMaterial;
import net.minecraft.particle.ParticleTypes;
import net.minecraft.server.network.ServerPlayerEntity;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.sound.SoundEvents;
import net.minecraft.util.math.Vec3d;

public final class KusanagiItem extends SwordItem implements UniqueWeapon {
    private static final int COOLDOWN = 200;
    private static final int STAGE3_COOLDOWN = 140;
    private static final double RANGE = 6.0;
    private static final double CONE = Math.cos(Math.toRadians(45));

    public KusanagiItem(ToolMaterial material, Settings settings) {
        super(material, settings);
    }

    @Override
    public String getUniqueId() {
        return "kusanagi";
    }

    public void slash(ServerPlayerEntity player) {
        if (player.isSpectator() || player.getItemCooldownManager().isCoolingDown(this)) {
            return;
        }
        ItemStack held = player.getMainHandStack();
        int stage = MythicAwakening.getStage(held);
        player.getItemCooldownManager().set(this, stage >= MythicAwakening.MAX_STAGE ? STAGE3_COOLDOWN : COOLDOWN);
        ServerWorld world = player.getServerWorld();
        boolean raining = world.isRaining();
        float damage = MythicAwakening.scale(raining ? 9.0F : 6.0F, 0.20F, stage);
        double range = RANGE + stage;
        Vec3d origin = player.getEyePos();
        Vec3d direction = player.getRotationVec(1.0F);
        int hits = 0;

        for (LivingEntity target : world.getEntitiesByClass(LivingEntity.class,
                player.getBoundingBox().expand(range), target -> target != player && target.isAlive()
                        && !target.isSpectator() && !player.isTeammate(target) && target.isAttackable())) {
            Vec3d offset = target.getBoundingBox().getCenter().subtract(origin);
            if (offset.lengthSquared() > range * range || offset.normalize().dotProduct(direction) < CONE
                    || !player.canSee(target)) {
                continue;
            }
            if (target.damage(world.getDamageSources().playerAttack(player), damage)) {
                hits++;
                target.takeKnockback(raining ? 1.2 : 0.8, -offset.x, -offset.z);
                if (stage >= MythicAwakening.MAX_STAGE) {
                    Vec3d vel = target.getVelocity();
                    target.setVelocity(vel.x, Math.max(vel.y, 0.35), vel.z);
                    target.velocityModified = true;
                    target.addStatusEffect(new StatusEffectInstance(StatusEffects.SLOWNESS, 60, 1));
                }
            }
        }
        if (hits > 0) {
            MythicAwakening.addProgress(player, held, hits);
        }

        for (int i = -3; i <= 3; i++) {
            Vec3d point = origin.add(direction.rotateY(i * 0.17F).multiply(3.0)).subtract(0.0, 0.35, 0.0);
            world.spawnParticles(ParticleTypes.SWEEP_ATTACK, point.x, point.y, point.z, 1, 0, 0, 0, 0);
        }
        world.playSound(null, player.getBlockPos(), SoundEvents.ENTITY_PLAYER_ATTACK_SWEEP,
                player.getSoundCategory(), 1.0F, 0.8F);
    }
}
