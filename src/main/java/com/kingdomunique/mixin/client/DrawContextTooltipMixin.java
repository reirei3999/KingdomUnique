package com.kingdomunique.mixin.client;

import com.kingdomunique.client.MythicWeaponTooltip;
import com.kingdomunique.item.unique.awakening.MythicAwakening;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.llamalad7.mixinextras.sugar.Local;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.font.TextRenderer;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.item.ItemStack;
import net.minecraft.text.Text;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

import java.util.List;

@Mixin(DrawContext.class)
public abstract class DrawContextTooltipMixin {
    @WrapOperation(method = "drawItemTooltip", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/client/gui/screen/Screen;getTooltipFromItem(Lnet/minecraft/client/MinecraftClient;"
                    + "Lnet/minecraft/item/ItemStack;)Ljava/util/List;"))
    private List<Text> kingdomUnique$wrapMythicTooltip(MinecraftClient client, ItemStack stack,
                                                      Operation<List<Text>> original,
                                                      @Local(argsOnly = true) TextRenderer font) {
        List<Text> lines = original.call(client, stack);
        if (!MythicAwakening.isMythicWeapon(stack)) {
            return lines;
        }
        int width = client.getWindow().getScaledWidth();
        return MythicWeaponTooltip.wrap(lines, font, MythicWeaponTooltip.maxWidth(width));
    }
}
