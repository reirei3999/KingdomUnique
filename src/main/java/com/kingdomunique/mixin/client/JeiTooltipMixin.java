package com.kingdomunique.mixin.client;

import com.kingdomunique.client.MythicWeaponTooltip;
import com.kingdomunique.item.unique.awakening.MythicAwakening;
import com.mojang.datafixers.util.Either;
import net.minecraft.client.font.TextRenderer;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.item.ItemStack;
import net.minecraft.item.tooltip.TooltipData;
import net.minecraft.text.StringVisitable;
import net.minecraft.text.Style;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.ModifyVariable;

import java.util.ArrayList;
import java.util.List;

@Pseudo
@Mixin(targets = "mezz.jei.fabric.platform.RenderHelper", remap = false)
public abstract class JeiTooltipMixin {
    @ModifyVariable(method = "renderTooltip", at = @At("HEAD"), argsOnly = true)
    private List<Either<StringVisitable, TooltipData>> kingdomUnique$wrapMythicTooltip(
            List<Either<StringVisitable, TooltipData>> value, DrawContext context,
            List<Either<StringVisitable, TooltipData>> elements, int x, int y, TextRenderer font, ItemStack stack) {
        if (!MythicAwakening.isMythicWeapon(stack)) {
            return value;
        }

        int maxWidth = MythicWeaponTooltip.maxWidth(context.getScaledWindowWidth());
        List<Either<StringVisitable, TooltipData>> result = new ArrayList<>(value.size());
        for (var element : value) {
            var text = element.left();
            if (text.isPresent() && font.getWidth(text.get()) > maxWidth) {
                for (StringVisitable line : font.getTextHandler().wrapLines(text.get(), maxWidth, Style.EMPTY)) {
                    result.add(Either.left(line));
                }
            } else {
                result.add(element);
            }
        }
        return result;
    }
}
