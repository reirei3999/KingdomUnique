package com.kingdomunique.mixin.client;

import com.kingdomunique.client.render.UniqueArmorTextures;
import net.minecraft.client.render.VertexConsumerProvider;
import net.minecraft.client.render.entity.feature.ArmorFeatureRenderer;
import net.minecraft.client.render.entity.model.BipedEntityModel;
import net.minecraft.client.util.math.MatrixStack;
import net.minecraft.entity.EquipmentSlot;
import net.minecraft.entity.LivingEntity;
import net.minecraft.item.ArmorMaterial;
import net.minecraft.util.Identifier;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Redirect;

/** プレイヤー・防具立て・村人で同じ専用外観を使い、装飾と光沢を保つ。 */
@Mixin(ArmorFeatureRenderer.class)
public abstract class UniqueArmorTextureMixin {
    @Redirect(method = "renderArmor", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/item/ArmorMaterial$Layer;getTexture(Z)Lnet/minecraft/util/Identifier;"))
    private Identifier kingdomUnique$armorTexture(ArmorMaterial.Layer layer, boolean inner,
            MatrixStack matrices, VertexConsumerProvider vertices, LivingEntity wearer,
            EquipmentSlot slot, int light, BipedEntityModel<?> model) {
        return UniqueArmorTextures.forStack(wearer.getEquippedStack(slot), layer.getTexture(inner));
    }
}
