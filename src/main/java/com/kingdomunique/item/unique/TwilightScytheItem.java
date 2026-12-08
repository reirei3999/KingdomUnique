package com.kingdomunique.item.unique;

import com.kingdomunique.item.unique.awakening.MythicAwakening;
import net.minecraft.entity.Entity;
import net.minecraft.entity.LivingEntity;
import net.minecraft.entity.damage.DamageSource;
import net.minecraft.item.SwordItem;
import net.minecraft.item.ToolMaterial;
import net.minecraft.server.network.ServerPlayerEntity;

public final class TwilightScytheItem extends SwordItem implements UniqueWeapon {
    public TwilightScytheItem(ToolMaterial material, Settings settings) {
        super(material, settings);
    }

    @Override
    public String getUniqueId() {
        return "twilight_scythe";
    }

    public boolean hit(ServerPlayerEntity player, Entity hitbox, LivingEntity target, DamageSource source, float amount) {
        int stage = MythicAwakening.getStage(player.getMainHandStack());
        float healthBefore = target.getHealth();
        float absorptionBefore = target.getAbsorptionAmount();
        float percentRatio = 0.05F + 0.01F * stage;
        if (stage >= MythicAwakening.MAX_STAGE && healthBefore <= target.getMaxHealth() * 0.25F) {
            percentRatio *= 2.0F;
        }
        boolean damaged = hitbox.damage(source, amount + target.getMaxHealth() * percentRatio);
        if (damaged && UniqueWeaponTriggers.isOverworldNight(player.getWorld())) {
            float dealt = healthBefore - target.getHealth() + absorptionBefore - target.getAbsorptionAmount();
            if (dealt > 0) {
                player.heal(dealt * (0.10F + 0.02F * stage));
            }
        }
        return damaged;
    }
}
