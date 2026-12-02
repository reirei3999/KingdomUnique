package com.kingdomunique.mixin.client;

import com.kingdomunique.client.render.UniqueArmorTextures;
import com.kingdomunique.client.render.DragonWingsModel;
import com.kingdomunique.item.unique.UniqueArmors;
import net.minecraft.client.render.RenderLayer;
import net.minecraft.client.render.VertexConsumerProvider;
import net.minecraft.client.render.entity.feature.ElytraFeatureRenderer;
import net.minecraft.client.render.entity.model.ElytraEntityModel;
import net.minecraft.client.util.math.MatrixStack;
import net.minecraft.entity.LivingEntity;
import net.minecraft.entity.EquipmentSlot;
import net.minecraft.item.Item;
import net.minecraft.item.ItemStack;
import net.minecraft.util.Identifier;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Redirect;

@Mixin(ElytraFeatureRenderer.class)
public abstract class ArmorElytraRendererMixin {
    @Shadow @Final private ElytraEntityModel<LivingEntity> elytra;
    @Unique private ElytraEntityModel<LivingEntity> kingdomUnique$dragonWings;

    @Redirect(method = "render(Lnet/minecraft/client/util/math/MatrixStack;Lnet/minecraft/client/render/VertexConsumerProvider;ILnet/minecraft/entity/LivingEntity;FFFFFF)V",
            at = @At(value = "FIELD", target = "Lnet/minecraft/client/render/entity/feature/ElytraFeatureRenderer;elytra:Lnet/minecraft/client/render/entity/model/ElytraEntityModel;"), require = 3)
    private ElytraEntityModel<LivingEntity> kingdomUnique$wingplateModel(ElytraFeatureRenderer<?, ?> renderer,
            MatrixStack matrices, VertexConsumerProvider vertices, int light, LivingEntity wearer,
            float limbAngle, float limbDistance, float tickDelta, float animationProgress, float headYaw, float headPitch) {
        if (!wearer.getEquippedStack(EquipmentSlot.CHEST).isOf(UniqueArmors.DRAGONSCALE_WINGPLATE)) return elytra;
        if (kingdomUnique$dragonWings == null) kingdomUnique$dragonWings = DragonWingsModel.create();
        // All three accesses use the same model: pose copy, vanilla wing animation, draw.
        return kingdomUnique$dragonWings;
    }

    @Redirect(method = "render(Lnet/minecraft/client/util/math/MatrixStack;Lnet/minecraft/client/render/VertexConsumerProvider;ILnet/minecraft/entity/LivingEntity;FFFFFF)V",
            at = @At(value = "INVOKE", target = "Lnet/minecraft/item/ItemStack;isOf(Lnet/minecraft/item/Item;)Z"))
    private boolean kingdomUnique$renderWingplateWings(ItemStack stack, Item elytra, MatrixStack matrices,
            VertexConsumerProvider vertices, int light, LivingEntity wearer, float limbAngle, float limbDistance,
            float tickDelta, float animationProgress, float headYaw, float headPitch) {
        return stack.isOf(elytra) || (stack.isOf(UniqueArmors.DRAGONSCALE_WINGPLATE) && wearer.isFallFlying());
    }

    @Redirect(method = "render(Lnet/minecraft/client/util/math/MatrixStack;Lnet/minecraft/client/render/VertexConsumerProvider;ILnet/minecraft/entity/LivingEntity;FFFFFF)V",
            at = @At(value = "INVOKE", target = "Lnet/minecraft/client/render/RenderLayer;getArmorCutoutNoCull(Lnet/minecraft/util/Identifier;)Lnet/minecraft/client/render/RenderLayer;"))
    private RenderLayer kingdomUnique$wingplateTexture(Identifier vanillaTexture, MatrixStack matrices,
            VertexConsumerProvider vertices, int light, LivingEntity wearer, float limbAngle,
            float limbDistance, float tickDelta, float animationProgress, float headYaw, float headPitch) {
        Identifier texture = wearer.getEquippedStack(EquipmentSlot.CHEST).isOf(UniqueArmors.DRAGONSCALE_WINGPLATE)
                ? UniqueArmorTextures.DRAGONSCALE_WINGS : vanillaTexture;
        return RenderLayer.getArmorCutoutNoCull(texture);
    }
}
