package com.kingdomunique.item.unique;

import com.kingdomunique.item.unique.awakening.MythicAwakening;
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
            int stage = MythicAwakening.getStage(stack);
            double range = 24 + 4 * stage;
            int duration = 200 + 40 * stage;
            var soldiers = KingdomWeaponTargets.citizens(holder, range, true);
            soldiers.forEach(soldier -> {
                soldier.addStatusEffect(new StatusEffectInstance(StatusEffects.SPEED, duration, 0));
                soldier.addStatusEffect(new StatusEffectInstance(StatusEffects.STRENGTH, duration, 0));
                if (stage >= MythicAwakening.MAX_STAGE) {
                    soldier.addStatusEffect(new StatusEffectInstance(StatusEffects.REGENERATION, 120, 0));
                }
            });
            if (stage >= MythicAwakening.MAX_STAGE) {
                holder.addStatusEffect(new StatusEffectInstance(StatusEffects.STRENGTH, 120, 0));
            }
            if (!soldiers.isEmpty()) {
                MythicAwakening.addProgress(holder, stack, soldiers.size());
            }
            holder.getItemCooldownManager().set(this, 1200 - 200 * stage);
        }
        return TypedActionResult.success(stack, world.isClient());
    }
}
