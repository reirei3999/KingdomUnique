package com.kingdomunique.mixin;

import com.kingdomunique.item.unique.UniqueWeapons;
import net.minecraft.entity.Entity;
import net.minecraft.entity.LivingEntity;
import net.minecraft.entity.boss.dragon.EnderDragonPart;
import net.minecraft.entity.damage.DamageSource;
import net.minecraft.entity.player.PlayerEntity;
import net.minecraft.entity.player.ItemCooldownManager;
import net.minecraft.item.Item;
import net.minecraft.server.network.ServerPlayerEntity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.Redirect;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(PlayerEntity.class)
public abstract class WeaponAttackMixin {
    @Redirect(method = "disableShield", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/entity/player/ItemCooldownManager;set(Lnet/minecraft/item/Item;I)V"))
    private void kingdomUnique$disableAegis(ItemCooldownManager manager, Item vanillaShield, int ticks) {
        PlayerEntity player = (PlayerEntity) (Object) this;
        manager.set(player.getActiveItem().isOf(UniqueWeapons.AEGIS) ? UniqueWeapons.AEGIS : vanillaShield, ticks);
    }

    @Inject(method = "attack", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/entity/player/PlayerEntity;resetLastAttackedTicks()V"))
    private void kingdomUnique$fragarachShot(Entity target, CallbackInfo ci) {
        if ((Object) this instanceof ServerPlayerEntity player && player.getMainHandStack().isOf(UniqueWeapons.FRAGARACH)
                && player.getAttackCooldownProgress(0.5F) >= 1.0F) {
            UniqueWeapons.FRAGARACH.fire(player, target);
        }
    }

    @Redirect(method = "attack", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/entity/Entity;damage(Lnet/minecraft/entity/damage/DamageSource;F)Z"))
    private boolean kingdomUnique$twilightScythe(Entity target, DamageSource source, float amount) {
        if ((Object) this instanceof ServerPlayerEntity player && player.getMainHandStack().isOf(UniqueWeapons.TWILIGHT_SCYTHE)) {
            if (target instanceof LivingEntity living) {
                return UniqueWeapons.TWILIGHT_SCYTHE.hit(player, target, living, source, amount);
            }
            if (target instanceof EnderDragonPart part) {
                return UniqueWeapons.TWILIGHT_SCYTHE.hit(player, part, part.owner, source, amount);
            }
        }
        return target.damage(source, amount);
    }
}
