package com.kingdomunique.client;

import com.kingdomunique.item.unique.awakening.MythicAwakening;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.font.TextRenderer;
import net.minecraft.item.Item;
import net.minecraft.item.ItemStack;
import net.minecraft.item.tooltip.TooltipType;
import net.minecraft.text.MutableText;
import net.minecraft.text.StringVisitable;
import net.minecraft.text.Style;
import net.minecraft.text.Text;

import java.util.List;
import java.util.Optional;

public final class MythicWeaponTooltip {
    private static final int HORIZONTAL_MARGIN = 16;

    private MythicWeaponTooltip() {
    }

    public static void wrap(ItemStack stack, Item.TooltipContext context, TooltipType type, List<Text> lines) {
        if (!MythicAwakening.isMythicWeapon(stack)) {
            return;
        }

        MinecraftClient client = MinecraftClient.getInstance();
        TextRenderer font = client.textRenderer;
        int maxWidth = Math.max(1, client.getWindow().getScaledWidth() - HORIZONTAL_MARGIN);
        var iterator = lines.listIterator();
        while (iterator.hasNext()) {
            Text line = iterator.next();
            if (font.getWidth(line) <= maxWidth) {
                continue;
            }

            iterator.remove();
            for (StringVisitable part : font.getTextHandler().wrapLines(line, maxWidth, Style.EMPTY)) {
                MutableText wrapped = Text.empty();
                part.visit((style, text) -> {
                    wrapped.append(Text.literal(text).setStyle(style));
                    return Optional.empty();
                }, Style.EMPTY);
                iterator.add(wrapped);
            }
        }
    }
}
