package com.kingdomunique.mixin;

import com.kingdomunique.item.unique.GleipnirItem;
import net.minecraft.entity.Entity;
import net.minecraft.entity.LivingEntity;
import net.minecraft.util.math.Vec3d;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.ModifyVariable;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(Entity.class)
public abstract class GleipnirMovementMixin {
    @ModifyVariable(method = "move", at = @At("HEAD"), argsOnly = true)
    private Vec3d kingdomUnique$boundMovement(Vec3d movement) {
        if ((Object) this instanceof LivingEntity living && living.hasStatusEffect(GleipnirItem.BOUND)) {
            return new Vec3d(0, Math.min(0, movement.y), 0);
        }
        return movement;
    }

    @Inject(method = "startRiding(Lnet/minecraft/entity/Entity;Z)Z", at = @At("HEAD"), cancellable = true)
    private void kingdomUnique$boundMount(Entity vehicle, boolean force, CallbackInfoReturnable<Boolean> cir) {
        if ((Object) this instanceof LivingEntity living && living.hasStatusEffect(GleipnirItem.BOUND)) {
            cir.setReturnValue(false);
        }
    }
}
