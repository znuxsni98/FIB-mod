package com.fib.fib.client.model;

import com.fib.fib.FIBMod;
import com.fib.fib.init.entity.custom.FungalCultistEntity;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;
import software.bernie.geckolib.constant.DataTickets;
import software.bernie.geckolib.core.animatable.model.CoreGeoBone;
import software.bernie.geckolib.core.animation.AnimationState;
import software.bernie.geckolib.model.GeoModel;
import software.bernie.geckolib.model.data.EntityModelData;

/**
 * 真菌邪教徒 GeckoLib 模型（.geo.json 高精多方块结构 + 512x512 混合 64x 贴图 + 程序化提灯/挥撬棍骨骼动画）。
 */
public class FungalCultistModel extends GeoModel<FungalCultistEntity> {

    private static final ResourceLocation MODEL =
            new ResourceLocation(FIBMod.MOD_ID, "geo/entity/fungal_cultist.geo.json");
    private static final ResourceLocation TEXTURE =
            new ResourceLocation(FIBMod.MOD_ID, "textures/entity/custom/fungal_cultist.png");
    private static final ResourceLocation ANIMATION =
            new ResourceLocation(FIBMod.MOD_ID, "animations/entity/fungal_cultist.animation.json");

    @Override
    public ResourceLocation getModelResource(FungalCultistEntity animatable) {
        return MODEL;
    }

    @Override
    public ResourceLocation getTextureResource(FungalCultistEntity animatable) {
        return TEXTURE;
    }

    @Override
    public ResourceLocation getAnimationResource(FungalCultistEntity animatable) {
        return ANIMATION;
    }

    @Override
    public void setCustomAnimations(FungalCultistEntity entity, long instanceId,
                                    AnimationState<FungalCultistEntity> state) {
        super.setCustomAnimations(entity, instanceId, state);

        EntityModelData modelData = state.getData(DataTickets.ENTITY_MODEL_DATA);
        float headYawRad = modelData != null ? modelData.netHeadYaw() * Mth.DEG_TO_RAD : 0.0F;
        float headPitchRad = modelData != null ? modelData.headPitch() * Mth.DEG_TO_RAD : 0.0F;

        CoreGeoBone head = getAnimationProcessor().getBone("head");
        if (head != null) {
            head.setRotY(headYawRad);
            head.setRotX(headPitchRad);
        }

        float partialTick = state.getPartialTick();
        float limbSwing = entity.walkAnimation.position(partialTick);
        float limbSwingAmount = entity.walkAnimation.speed(partialTick);
        float ageInTicks = entity.tickCount + partialTick;

        CoreGeoBone rightLeg = getAnimationProcessor().getBone("right_leg");
        CoreGeoBone leftLeg = getAnimationProcessor().getBone("left_leg");
        if (rightLeg != null) {
            rightLeg.setRotX(Mth.cos(limbSwing * 0.6662F) * 0.95F * limbSwingAmount);
        }
        if (leftLeg != null) {
            leftLeg.setRotX(Mth.cos(limbSwing * 0.6662F + Mth.PI) * 0.95F * limbSwingAmount);
        }

        CoreGeoBone rightArm = getAnimationProcessor().getBone("right_arm");
        CoreGeoBone leftArm = getAnimationProcessor().getBone("left_arm");
        CoreGeoBone lantern = getAnimationProcessor().getBone("spore_lantern");

        float rightArmX = Mth.cos(limbSwing * 0.6662F + Mth.PI) * 0.65F * limbSwingAmount;
        if (entity.getSabotageTicks() > 0) {
            rightArmX = 1.35F + Mth.sin(ageInTicks * 0.9F) * 0.75F;
        }
        if (rightArm != null) {
            rightArm.setRotX(rightArmX);
        }

        float leftArmX = 0.62F + Mth.cos(limbSwing * 0.6662F) * 0.22F * limbSwingAmount;
        if (entity.getOfferingTicks() > 0) {
            leftArmX = 1.95F + Mth.sin(ageInTicks * 0.5F) * 0.15F;
        }
        if (leftArm != null) {
            leftArm.setRotX(leftArmX);
        }
        // 孢子提灯受重力自然垂直下垂并轻微晃动
        if (lantern != null) {
            lantern.setRotX(-leftArmX + Mth.sin(ageInTicks * 0.12F) * 0.08F);
        }
    }
}
