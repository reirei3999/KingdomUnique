package com.kingdomunique.client.render;

import com.kingdomunique.item.unique.UniqueArmors;
import net.minecraft.item.Item;
import net.minecraft.item.ItemStack;
import net.minecraft.util.Identifier;

import java.util.Map;

/** 専用外観だけを差し替え、防御値・修理素材・装飾の扱いはバニラに任せる。 */
public final class UniqueArmorTextures {
    public static final Identifier DRAGONSCALE_WINGS = texture("dragonscale_wings");

    private static final Map<Item, Identifier> ARMOR = Map.of(
            UniqueArmors.HADES_HELMET, texture("hades_helmet_layer_1"),
            UniqueArmors.MIMIR_HELMET, texture("mimir_helmet_layer_1"),
            UniqueArmors.DRAGONSCALE_WINGPLATE, texture("dragonscale_wingplate_layer_1"),
            UniqueArmors.NEMEAN_LION_HIDE, texture("nemean_lion_hide_layer_1"),
            UniqueArmors.JOTUN_LEGGINGS, texture("jotun_leggings_layer_2"),
            UniqueArmors.HERMES_TALARIA, texture("hermes_talaria_layer_1"),
            UniqueArmors.SALAMANDER_BOOTS, texture("salamander_boots_layer_1"));

    private UniqueArmorTextures() {
    }

    public static Identifier forStack(ItemStack stack, Identifier fallback) {
        return ARMOR.getOrDefault(stack.getItem(), fallback);
    }

    private static Identifier texture(String name) {
        return Identifier.of("kingdomunique", "textures/models/armor/" + name + ".png");
    }
}
