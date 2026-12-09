package com.kingdomunique.item.unique;

import com.kingdomunique.KingdomUniqueMod;
import net.minecraft.entity.LivingEntity;
import net.minecraft.entity.effect.StatusEffect;
import net.minecraft.entity.effect.StatusEffectCategory;
import net.minecraft.entity.effect.StatusEffectInstance;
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
            Vec3d start = holder.getEyePos();
            Vec3d reach = holder.getRotationVector().multiply(12);
            Vec3d end = world.raycast(new RaycastContext(start, start.add(reach), RaycastContext.ShapeType.COLLIDER,
                    RaycastContext.FluidHandling.NONE, holder)).getPos();
            EntityHitResult hit = ProjectileUtil.raycast(holder, start, end,
                    holder.getBoundingBox().stretch(reach).expand(1),
                    entity -> entity instanceof LivingEntity living && KingdomWeaponTargets.isEnemy(holder, living),
                    start.squaredDistanceTo(end));
            if (hit == null || !(hit.getEntity() instanceof LivingEntity target)) {
                return TypedActionResult.pass(stack);
            }
            if (!target.addStatusEffect(new StatusEffectInstance(BOUND, target instanceof PlayerEntity ? 30 : 60, 0))) {
                return TypedActionResult.pass(stack);
            }
            target.stopRiding();
            target.setVelocity(0, Math.min(0, target.getVelocity().y), 0);
            target.velocityModified = true;
            holder.getItemCooldownManager().set(this, 600);
        }
        return TypedActionResult.success(stack, world.isClient());
    }

    private static final class BoundEffect extends StatusEffect {
        private BoundEffect() {
            super(StatusEffectCategory.HARMFUL, 0xA38B67);
        }
    }
}
