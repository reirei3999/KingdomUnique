package com.kingdomunique.mixin.client;

import com.kingdomunique.client.render.UniqueArmorTextures;
import com.kingdomunique.client.render.TalariaArmorModel;
import com.kingdomunique.item.unique.UniqueArmors;
import net.minecraft.client.render.VertexConsumerProvider;
import net.minecraft.client.render.entity.feature.ArmorFeatureRenderer;
import net.minecraft.client.render.entity.model.BipedEntityModel;
import net.minecraft.client.util.math.MatrixStack;
import net.minecraft.entity.EquipmentSlot;
import net.minecraft.entity.LivingEntity;
import net.minecraft.item.ArmorMaterial;
import net.minecraft.util.Identifier;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Redirect;
import org.spongepowered.asm.mixin.injection.ModifyArgs;
import org.spongepowered.asm.mixin.injection.invoke.arg.Args;

/** プレイヤー・防具立て・村人で同じ専用外観を使い、装飾と光沢を保つ。 */
@Mixin(ArmorFeatureRenderer.class)
public abstract class UniqueArmorTextureMixin {
    @Unique private BipedEntityModel<LivingEntity> kingdomUnique$talariaModel;

    @ModifyArgs(method = "render(Lnet/minecraft/client/util/math/MatrixStack;Lnet/minecraft/client/render/VertexConsumerProvider;ILnet/minecraft/entity/LivingEntity;FFFFFF)V",
            at = @At(value = "INVOKE", target = "Lnet/minecraft/client/render/entity/feature/ArmorFeatureRenderer;renderArmor(Lnet/minecraft/client/util/math/MatrixStack;Lnet/minecraft/client/render/VertexConsumerProvider;Lnet/minecraft/entity/LivingEntity;Lnet/minecraft/entity/EquipmentSlot;ILnet/minecraft/client/render/entity/model/BipedEntityModel;)V"))
    private void kingdomUnique$talariaFeathers(Args args) {
        EquipmentSlot slot = args.get(3);
        LivingEntity wearer = args.get(2);
        if (slot == EquipmentSlot.FEET && wearer.getEquippedStack(slot).isOf(UniqueArmors.HERMES_TALARIA)) {
            if (kingdomUnique$talariaModel == null) kingdomUnique$talariaModel = TalariaArmorModel.create();
            // renderArmor still copies the wearer's pose and handles slot visibility,
            // child scaling, armor trims and enchantment glint in the usual order.
            args.set(5, kingdomUnique$talariaModel);
        }
    }

    @Redirect(method = "renderArmor", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/item/ArmorMaterial$Layer;getTexture(Z)Lnet/minecraft/util/Identifier;"))
    private Identifier kingdomUnique$armorTexture(ArmorMaterial.Layer layer, boolean inner,
            MatrixStack matrices, VertexConsumerProvider vertices, LivingEntity wearer,
            EquipmentSlot slot, int light, BipedEntityModel<?> model) {
        return UniqueArmorTextures.forStack(wearer.getEquippedStack(slot), layer.getTexture(inner));
    }
}
