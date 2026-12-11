package com.kingdomunique.mixin.client;

import com.kingdomunique.client.MythicWeaponTooltip;
import com.kingdomunique.item.unique.awakening.MythicAwakening;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.gui.screen.Screen;
import net.minecraft.item.ItemStack;
import net.minecraft.text.Text;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

import java.util.List;

@Mixin(Screen.class)
public abstract class ScreenTooltipMixin {
    @Inject(method = "getTooltipFromItem", at = @At("RETURN"), cancellable = true)
    private static void kingdomUnique$wrapMythicTooltip(MinecraftClient client, ItemStack stack,
                                                       CallbackInfoReturnable<List<Text>> cir) {
        if (MythicAwakening.isMythicWeapon(stack)) {
            int maxWidth = MythicWeaponTooltip.maxWidth(client.getWindow().getScaledWidth());
            cir.setReturnValue(MythicWeaponTooltip.wrap(cir.getReturnValue(), client.textRenderer, maxWidth));
        }
    }
}
