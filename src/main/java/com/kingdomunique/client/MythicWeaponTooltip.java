package com.kingdomunique.client;

import net.minecraft.client.font.TextRenderer;
import net.minecraft.text.MutableText;
import net.minecraft.text.StringVisitable;
import net.minecraft.text.Style;
import net.minecraft.text.Text;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

public final class MythicWeaponTooltip {
    private static final int HORIZONTAL_MARGIN = 16;

    private MythicWeaponTooltip() {
    }

    public static int maxWidth(int scaledWindowWidth) {
        return Math.max(1, scaledWindowWidth - HORIZONTAL_MARGIN);
    }

    public static List<Text> wrap(List<Text> lines, TextRenderer font, int maxWidth) {
        List<Text> result = new ArrayList<>(lines.size());
        for (Text line : lines) {
            if (font.getWidth(line) <= maxWidth) {
                result.add(line);
                continue;
            }

            for (StringVisitable part : font.getTextHandler().wrapLines(line, maxWidth, Style.EMPTY)) {
                MutableText wrapped = Text.empty();
                part.visit((style, text) -> {
                    wrapped.append(Text.literal(text).setStyle(style));
                    return Optional.empty();
                }, Style.EMPTY);
                result.add(wrapped);
            }
        }
        return result;
    }
}
