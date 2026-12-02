package com.kingdomunique.client.render;

import net.minecraft.client.model.ModelData;
import net.minecraft.client.model.ModelPartBuilder;
import net.minecraft.client.model.ModelPartData;
import net.minecraft.client.model.ModelTransform;
import net.minecraft.client.model.TexturedModelData;
import net.minecraft.client.render.entity.model.ElytraEntityModel;
import net.minecraft.entity.LivingEntity;

/** 切れ込みのある鱗膜と立体の金色の翼骨。開閉の姿勢はバニラのエリトラに任せる。 */
public final class DragonWingsModel {
    private DragonWingsModel() {}

    public static ElytraEntityModel<LivingEntity> create() {
        ModelData data = new ModelData();
        for (int side : new int[]{-1, 1}) {
            ModelPartBuilder membrane = ModelPartBuilder.create().uv(0, 0);
            if (side > 0) membrane.mirrored();
            ModelPartData wing = data.getRoot().addChild(side < 0 ? "left_wing" : "right_wing",
                    membrane.cuboid(side < 0 ? -12 : 0, 0, 0, 12, 23, 1),
                    ModelTransform.of(-side * 5, 0, 0, 0.2617994F, 0, side * 0.2617994F));
            addBone(wing, "leading_root", side, -1, 0, -5, 1);
            addBone(wing, "leading_arch", side, -5, 1, -10, 5);
            addBone(wing, "leading_tip", side, -10, 5, -11, 22);
            addBone(wing, "middle_finger", side, -1, 0, -6, 16);
            addBone(wing, "inner_finger", side, -1, 0, -2, 13);
        }
        return new ElytraEntityModel<>(TexturedModelData.of(data, 64, 32).createModel());
    }

    private static void addBone(ModelPartData wing, String name, int side,
                                float x0, float y0, float x1, float y1) {
        // Coordinates describe the left membrane; mirror both endpoints for the right.
        float mirror = -side;
        float dx = (x1 - x0) * mirror;
        float dy = y1 - y0;
        float length = (float) Math.hypot(dx, dy);
        wing.addChild(name, ModelPartBuilder.create().uv(32, 0)
                        .cuboid(-0.4F, 0, -0.2F, 0.8F, length, 1.4F),
                ModelTransform.of(x0 * mirror, y0, 0, 0, 0, (float) -Math.atan2(dx, dy)));
    }
}
