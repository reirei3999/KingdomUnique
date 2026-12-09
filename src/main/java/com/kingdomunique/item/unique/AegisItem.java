package com.kingdomunique.item.unique;

import com.kingdomunique.item.unique.awakening.MythicAwakening;
import net.minecraft.entity.effect.StatusEffectInstance;
import net.minecraft.entity.effect.StatusEffects;
import net.minecraft.item.ItemStack;
import net.minecraft.item.ShieldItem;
import net.minecraft.item.tooltip.TooltipType;
import net.minecraft.server.network.ServerPlayerEntity;
import net.minecraft.text.Text;

import java.util.List;
import java.util.Map;
import java.util.WeakHashMap;

public final class AegisItem extends ShieldItem implements UniqueWeapon {
    private final Map<ServerPlayerEntity, Long> nextRally = new WeakHashMap<>();

    public AegisItem(Settings settings) {
        super(settings);
    }

    @Override
    public String getUniqueId() {
        return "aegis";
    }

    @Override
    public void appendTooltip(ItemStack stack, TooltipContext context, List<Text> tooltip, TooltipType type) {
        super.appendTooltip(stack, context, tooltip, type);
        UniqueWeapons.appendKingdomWeaponTooltip(tooltip, getUniqueId());
    }

    public void onBlock(ServerPlayerEntity holder) {
        long now = holder.getServer().getOverworld().getTime();
        if (now < nextRally.getOrDefault(holder, Long.MIN_VALUE)) {
            return;
        }
        ItemStack stack = holder.getActiveItem().isOf(this)
                ? holder.getActiveItem() : UniqueWeaponManager.findWeapon(holder, getUniqueId());
        int stage = MythicAwakening.getStage(stack);
        double range = 8 + 2 * stage;
        int duration = 60 + 20 * stage;
        var citizens = KingdomWeaponTargets.citizens(holder, range, false);
        citizens.forEach(citizen -> {
            citizen.addStatusEffect(new StatusEffectInstance(StatusEffects.RESISTANCE, duration, 0));
            if (stage >= MythicAwakening.MAX_STAGE) {
                citizen.addStatusEffect(new StatusEffectInstance(StatusEffects.REGENERATION, 80, 0));
            }
        });
        if (!stack.isEmpty() && !citizens.isEmpty()) {
            MythicAwakening.addProgress(holder, stack, 1);
        }
        nextRally.put(holder, now + Math.max(100, 400 - 60 * stage));
    }
}
