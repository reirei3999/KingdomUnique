package com.kingdomunique.item.unique;

import net.minecraft.entity.effect.StatusEffectInstance;
import net.minecraft.entity.effect.StatusEffects;
import net.minecraft.entity.player.PlayerEntity;
import net.minecraft.item.ItemStack;
import net.minecraft.item.SwordItem;
import net.minecraft.item.ToolMaterial;
import net.minecraft.server.network.ServerPlayerEntity;
import net.minecraft.util.Hand;
import net.minecraft.util.TypedActionResult;
import net.minecraft.world.World;

public final class OriflammeItem extends SwordItem implements UniqueWeapon {
    public OriflammeItem(ToolMaterial material, Settings settings) {
        super(material, settings);
    }

    @Override
    public String getUniqueId() {
        return "oriflamme";
    }

    @Override
    public TypedActionResult<ItemStack> use(World world, PlayerEntity user, Hand hand) {
        ItemStack stack = user.getStackInHand(hand);
        if (user.getItemCooldownManager().isCoolingDown(this)) {
            return TypedActionResult.fail(stack);
        }
        if (user instanceof ServerPlayerEntity holder) {
            KingdomWeaponTargets.citizens(holder, 24, true).forEach(soldier -> {
                soldier.addStatusEffect(new StatusEffectInstance(StatusEffects.SPEED, 200, 0));
                soldier.addStatusEffect(new StatusEffectInstance(StatusEffects.STRENGTH, 200, 0));
            });
            holder.getItemCooldownManager().set(this, 1200);
        }
        return TypedActionResult.success(stack, world.isClient());
    }
}
