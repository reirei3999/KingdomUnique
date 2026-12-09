package com.kingdomunique.item.unique;

import com.kingdomunique.KingdomUniqueMod;
import com.kingdomunique.item.unique.awakening.MythicAwakening;
import net.minecraft.enchantment.EnchantmentHelper;
import net.minecraft.entity.LivingEntity;
import net.minecraft.entity.attribute.EntityAttribute;
import net.minecraft.entity.attribute.EntityAttributeModifier;
import net.minecraft.entity.attribute.EntityAttributes;
import net.minecraft.entity.effect.StatusEffectInstance;
import net.minecraft.entity.effect.StatusEffects;
import net.minecraft.item.Item;
import net.minecraft.item.ItemStack;
import net.minecraft.item.TridentItem;
import net.minecraft.registry.entry.RegistryEntry;
import net.minecraft.server.network.ServerPlayerEntity;
import net.minecraft.util.Identifier;
import net.minecraft.world.World;

public final class PoseidonTridentItem extends TridentItem implements UniqueWeapon {
    private static final int COOLDOWN = 400;
    private static final Identifier UNDERWATER_ID = Identifier.of(KingdomUniqueMod.MOD_ID, "poseidon_underwater");

    public PoseidonTridentItem(Item.Settings settings) {
        super(settings);
    }

    @Override
    public String getUniqueId() {
        return "poseidon_trident";
    }

    @Override
    public void onStoppedUsing(ItemStack stack, World world, LivingEntity user, int remainingUseTicks) {
        if (user instanceof ServerPlayerEntity player && player.getItemCooldownManager().isCoolingDown(this)) {
            return;
        }
        boolean throwing = user instanceof ServerPlayerEntity
                && getMaxUseTime(stack, user) - remainingUseTicks >= 10
                && stack.getDamage() < stack.getMaxDamage() - 1
                && EnchantmentHelper.getTridentSpinAttackStrength(stack, user) == 0;
        super.onStoppedUsing(stack, world, user, remainingUseTicks);
        if (throwing && user instanceof ServerPlayerEntity player) {
            player.getItemCooldownManager().set(this, COOLDOWN);
        }
    }

    public void tickHolder(ServerPlayerEntity player) {
        ItemStack held = player.getMainHandStack().isOf(this) ? player.getMainHandStack()
                : player.getOffHandStack().isOf(this) ? player.getOffHandStack() : ItemStack.EMPTY;
        boolean active = !player.isSpectator() && player.isSubmergedInWater() && !held.isEmpty();
        int stage = MythicAwakening.getStage(held);
        updateModifier(player, EntityAttributes.GENERIC_WATER_MOVEMENT_EFFICIENCY, 0.5,
                EntityAttributeModifier.Operation.ADD_VALUE, active);
        updateModifier(player, EntityAttributes.GENERIC_ATTACK_SPEED, 0.25 + 0.05 * stage,
                EntityAttributeModifier.Operation.ADD_MULTIPLIED_TOTAL, active);
        if (active && stage >= MythicAwakening.MAX_STAGE) {
            player.addStatusEffect(new StatusEffectInstance(StatusEffects.WATER_BREATHING, 40, 0, true, false));
        }
    }

    private static void updateModifier(ServerPlayerEntity player, RegistryEntry<EntityAttribute> attribute,
                                       double amount, EntityAttributeModifier.Operation operation, boolean active) {
        var instance = player.getAttributeInstance(attribute);
        if (instance == null) {
            return;
        }
        if (active) {
            EntityAttributeModifier existing = instance.getModifier(UNDERWATER_ID);
            if (existing == null || Double.compare(existing.value(), amount) != 0) {
                instance.removeModifier(UNDERWATER_ID);
                instance.addTemporaryModifier(new EntityAttributeModifier(UNDERWATER_ID, amount, operation));
            }
        } else {
            instance.removeModifier(UNDERWATER_ID);
        }
    }
}
