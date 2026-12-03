package com.kingdomunique.client.render;

import net.minecraft.client.model.Dilation;
import net.minecraft.client.model.ModelData;
import net.minecraft.client.model.ModelPartBuilder;
import net.minecraft.client.model.ModelPartData;
import net.minecraft.client.model.ModelTransform;
import net.minecraft.client.model.TexturedModelData;
import net.minecraft.client.render.entity.model.ArmorEntityModel;
import net.minecraft.client.render.entity.model.BipedEntityModel;
import net.minecraft.entity.LivingEntity;

/** 通常の靴の形は保ち、左右の脚に小さな三枚羽を付ける。 */
public final class TalariaArmorModel {
    private TalariaArmorModel() {}

    public static BipedEntityModel<LivingEntity> create() {
        ModelData data = ArmorEntityModel.getModelData(new Dilation(1.0F));
        addFeathers(data.getRoot().getChild("right_leg"), -1);
        addFeathers(data.getRoot().getChild("left_leg"), 1);
        return new ArmorEntityModel<>(TexturedModelData.of(data, 64, 32).createModel());
    }

    private static void addFeathers(ModelPartData leg, int side) {
        leg.addChild("talaria_fastener", ModelPartBuilder.create().uv(40, 8)
                .cuboid(side < 0 ? -4.0F : 2.8F, 7.0F, -0.7F, 1.2F, 3.5F, 1.6F),
                ModelTransform.NONE);
        for (int i = 0; i < 3; i++) {
            float length = 5.0F - i * 0.8F;
            // The unused upper-right UV island is clear in vanilla armor trims, so
            // feathers receive the normal glint without arbitrary trim fragments.
            ModelPartBuilder feather = ModelPartBuilder.create().uv(40, 0)
                    .cuboid(side < 0 ? -length + 1 : 0, -0.5F, -0.5F, length - 1, 1, 1)
                    .uv(40, 0).cuboid(side < 0 ? -length : length - 1, -0.25F, -0.5F, 1, 0.5F, 1);
            leg.addChild("talaria_feather_" + i, feather,
                    ModelTransform.of(side * 3.4F, 7.5F + i * 1.4F, 0.3F,
                            0, 0, -side * (0.8F - i * 0.3F)));
        }
    }
}
