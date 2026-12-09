package com.kingdomunique.mixin;

import com.kingdomunique.item.unique.UniqueWeaponManager;
import com.kingdomunique.item.unique.UniqueWeapons;
import com.kingdomunique.item.unique.GleipnirItem;
import com.kingdomunique.item.unique.awakening.MythicAwakening;
import net.minecraft.entity.LivingEntity;
import net.minecraft.entity.damage.DamageSource;
import net.minecraft.item.ItemStack;
import net.minecraft.server.network.ServerPlayerEntity;
import net.minecraft.util.Hand;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.ModifyVariable;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** 一点モノ武器のダメージ・回復・時間停止ギミック。 */
@Mixin(LivingEntity.class)
public abstract class UniqueWeaponMixin {

    @Inject(method = "damage", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/entity/LivingEntity;damageShield(F)V"))
    private void kingdomUnique$aegisBlock(DamageSource source, float amount, CallbackInfoReturnable<Boolean> cir) {
        if ((Object) this instanceof ServerPlayerEntity player && player.getActiveItem().isOf(UniqueWeapons.AEGIS)) {
            UniqueWeapons.AEGIS.onBlock(player);
        }
    }

    @Inject(method = "jump", at = @At("HEAD"), cancellable = true)
    private void kingdomUnique$boundJump(CallbackInfo ci) {
        if (((LivingEntity) (Object) this).hasStatusEffect(GleipnirItem.BOUND)) {
            ci.cancel();
        }
    }

    @Inject(method = "swingHand(Lnet/minecraft/util/Hand;Z)V", at = @At("TAIL"))
    private void kingdomUnique$windSlash(Hand hand, boolean fromServerPlayer, CallbackInfo ci) {
        if (hand == Hand.MAIN_HAND && (Object) this instanceof ServerPlayerEntity player
                && player.getMainHandStack().isOf(UniqueWeapons.KUSANAGI)) {
            UniqueWeapons.KUSANAGI.slash(player);
        }
    }

    @ModifyVariable(method = "damage", at = @At("HEAD"), argsOnly = true)
    private float kingdomUnique$uniqueWeaponDamage(float amount, DamageSource source) {
        if (source.getSource() instanceof com.kingdomunique.item.unique.GaeBolgEntity gaeBolg) {
            return amount * (2.5F + 0.30F * gaeBolg.getAwakeningStage());
        }
        LivingEntity self = (LivingEntity) (Object) this;
        LivingEntity attacker = source.getAttacker() instanceof LivingEntity living ? living : null;

        if (attacker instanceof ServerPlayerEntity holder
                && UniqueWeaponManager.held(holder, "excalibur")
                && com.kingdomunique.kingdom.KingdomManager.isInTerritory(holder)) {
            int stage = MythicAwakening.getStage(holder.getMainHandStack());
            amount *= 1.8F + 0.25F * stage;
        }

        if (attacker instanceof ServerPlayerEntity player) {
            ItemStack held = player.getMainHandStack();
            if (UniqueWeaponManager.held(player, "gae_bolg")) {
                int stage = MythicAwakening.getStage(held);
                amount *= 2.5F + 0.30F * stage;
            }
            if (UniqueWeaponManager.held(player, "muramasa")) {
                int stage = MythicAwakening.getStage(held);
                player.heal(amount * (0.20F + 0.04F * stage));
                player.addExhaustion(stage >= MythicAwakening.MAX_STAGE ? 0.01F : 0.02F);
            }
            if (UniqueWeaponManager.held(player, "chronos_dagger")) {
                int stage = MythicAwakening.getStage(held);
                if (stage >= MythicAwakening.MAX_STAGE && UniqueWeaponManager.isFrozen(self)) {
                    amount *= 1.35F;
                }
                if (player.getRandom().nextFloat() < 0.20F + 0.04F * stage) {
                    UniqueWeaponManager.freeze(self, 500L + 100L * stage);
                    MythicAwakening.addProgress(player, held, 1);
                }
            }
        }
        return amount;
    }
}
