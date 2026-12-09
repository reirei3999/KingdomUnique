package com.kingdomunique.item.unique;

import com.kingdomunique.KingdomUniqueMod;
import com.kingdomunique.item.unique.awakening.MythicAwakening;
import net.minecraft.entity.LivingEntity;
import net.minecraft.entity.effect.StatusEffect;
import net.minecraft.entity.effect.StatusEffectCategory;
import net.minecraft.entity.effect.StatusEffectInstance;
import net.minecraft.entity.effect.StatusEffects;
import net.minecraft.entity.player.PlayerEntity;
import net.minecraft.entity.projectile.ProjectileUtil;
import net.minecraft.item.ItemStack;
import net.minecraft.item.SwordItem;
import net.minecraft.item.ToolMaterial;
import net.minecraft.registry.Registries;
import net.minecraft.registry.Registry;
import net.minecraft.registry.entry.RegistryEntry;
import net.minecraft.server.network.ServerPlayerEntity;
import net.minecraft.util.Hand;
import net.minecraft.util.Identifier;
import net.minecraft.util.TypedActionResult;
import net.minecraft.util.hit.EntityHitResult;
import net.minecraft.util.math.Vec3d;
import net.minecraft.world.RaycastContext;
import net.minecraft.world.World;

public final class GleipnirItem extends SwordItem implements UniqueWeapon {
    public static final RegistryEntry<StatusEffect> BOUND = Registry.registerReference(Registries.STATUS_EFFECT,
            Identifier.of(KingdomUniqueMod.MOD_ID, "gleipnir_bound"), new BoundEffect());

    public GleipnirItem(ToolMaterial material, Settings settings) {
        super(material, settings);
    }

    @Override
    public String getUniqueId() {
        return "gleipnir";
    }

    @Override
    public TypedActionResult<ItemStack> use(World world, PlayerEntity user, Hand hand) {
        ItemStack stack = user.getStackInHand(hand);
        if (user.getItemCooldownManager().isCoolingDown(this)) {
            return TypedActionResult.fail(stack);
        }
        if (user instanceof ServerPlayerEntity holder) {
            int stage = MythicAwakening.getStage(stack);
            double reachDistance = 12 + 2 * stage;
            Vec3d start = holder.getEyePos();
            Vec3d reach = holder.getRotationVector().multiply(reachDistance);
            Vec3d end = world.raycast(new RaycastContext(start, start.add(reach), RaycastContext.ShapeType.COLLIDER,
                    RaycastContext.FluidHandling.NONE, holder)).getPos();
            EntityHitResult hit = ProjectileUtil.raycast(holder, start, end,
                    holder.getBoundingBox().stretch(reach).expand(1),
                    entity -> entity instanceof LivingEntity living && KingdomWeaponTargets.isEnemy(holder, living),
                    start.squaredDistanceTo(end));
            if (hit == null || !(hit.getEntity() instanceof LivingEntity target)) {
                return TypedActionResult.pass(stack);
            }
            int duration = target instanceof PlayerEntity ? 30 + 5 * stage : 60 + 10 * stage;
            if (!target.addStatusEffect(new StatusEffectInstance(BOUND, duration, 0))) {
                return TypedActionResult.pass(stack);
            }
            if (stage >= MythicAwakening.MAX_STAGE) {
                target.addStatusEffect(new StatusEffectInstance(StatusEffects.WEAKNESS, 100, 0));
                target.addStatusEffect(new StatusEffectInstance(StatusEffects.GLOWING, 100, 0));
            }
            target.stopRiding();
            target.setVelocity(0, Math.min(0, target.getVelocity().y), 0);
            target.velocityModified = true;
            MythicAwakening.addProgress(holder, stack, 1);
            holder.getItemCooldownManager().set(this, 600 - 80 * stage);
        }
        return TypedActionResult.success(stack, world.isClient());
    }

    private static final class BoundEffect extends StatusEffect {
        private BoundEffect() {
            super(StatusEffectCategory.HARMFUL, 0xA38B67);
        }
    }
}
