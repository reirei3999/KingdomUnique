package com.kingdomunique.item.unique;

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
        KingdomWeaponTargets.citizens(holder, 8, false).forEach(citizen ->
                citizen.addStatusEffect(new StatusEffectInstance(StatusEffects.RESISTANCE, 60, 0)));
        nextRally.put(holder, now + 400);
    }
}
