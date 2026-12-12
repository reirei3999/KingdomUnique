package com.kingdomunique.mixin.client;

import com.kingdomunique.client.MythicWeaponTooltip;
import com.kingdomunique.item.unique.awakening.MythicAwakening;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.font.TextRenderer;
import net.minecraft.client.gui.screen.ingame.HandledScreen;
import net.minecraft.item.tooltip.TooltipData;
import net.minecraft.screen.slot.Slot;
import net.minecraft.text.Text;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.ModifyArg;

import java.util.List;
import java.util.Optional;

@Mixin(HandledScreen.class)
public abstract class HandledScreenTooltipMixin {
    @Shadow
    protected Slot focusedSlot;

    @ModifyArg(method = "drawMouseoverTooltip", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/client/gui/DrawContext;drawTooltip(Lnet/minecraft/client/font/TextRenderer;"
                    + "Ljava/util/List;Ljava/util/Optional;II)V"), index = 1)
    private List<Text> kingdomUnique$wrapMythicTooltip(TextRenderer font, List<Text> lines,
                                                     Optional<TooltipData> data, int x, int y) {
        if (!MythicAwakening.isMythicWeapon(focusedSlot.getStack())) {
            return lines;
        }
        int width = MinecraftClient.getInstance().getWindow().getScaledWidth();
        return MythicWeaponTooltip.wrap(lines, font, MythicWeaponTooltip.maxWidth(width));
    }
}
