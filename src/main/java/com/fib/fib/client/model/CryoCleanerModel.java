package com.fib.fib.client.model;

import com.fib.fib.FIBMod;
import com.fib.fib.init.entity.custom.CryoCleanerEntity;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;
import software.bernie.geckolib.constant.DataTickets;
import software.bernie.geckolib.core.animatable.model.CoreGeoBone;
import software.bernie.geckolib.core.animation.AnimationState;
import software.bernie.geckolib.model.GeoModel;
import software.bernie.geckolib.model.data.EntityModelData;

/**
 * 清理者 GeckoLib 模型（.geo.json 高精多方块结构 + 512x512 混合 64x 贴图 + 程序化战斗/持枪骨骼动画）。
 */
public class CryoCleanerModel extends GeoModel<CryoCleanerEntity> {

    private static final ResourceLocation MODEL =
            new ResourceLocation(FIBMod.MOD_ID, "geo/entity/cryo_cleaner.geo.json");
    private static final ResourceLocation TEXTURE =
            new ResourceLocation(FIBMod.MOD_ID, "textures/entity/custom/cryo_cleaner.png");
    private static final ResourceLocation ANIMATION =
            new ResourceLocation(FIBMod.MOD_ID, "animations/entity/cryo_cleaner.animation.json");

    @Override
    public ResourceLocation getModelResource(CryoCleanerEntity animatable) {
        return MODEL;
    }

    @Override
    public ResourceLocation getTextureResource(CryoCleanerEntity animatable) {
        return TEXTURE;
    }

    @Override
    public ResourceLocation getAnimationResource(CryoCleanerEntity animatable) {
        return ANIMATION;
    }

    @Override
    public void setCustomAnimations(CryoCleanerEntity entity, long instanceId,
                                    AnimationState<CryoCleanerEntity> state) {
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
            rightLeg.setRotX(Mth.cos(limbSwing * 0.6662F) * 1.0F * limbSwingAmount);
        }
        if (leftLeg != null) {
            leftLeg.setRotX(Mth.cos(limbSwing * 0.6662F + Mth.PI) * 1.0F * limbSwingAmount);
        }

        CoreGeoBone rightArm = getAnimationProcessor().getBone("right_arm");
        CoreGeoBone leftArm = getAnimationProcessor().getBone("left_arm");
        CoreGeoBone gun = getAnimationProcessor().getBone("cryo_thrower");

        boolean aiming = entity.isSpraying() || entity.isCleaning();
        float rightArmX;
        if (aiming) {
            float shake = Mth.sin(ageInTicks * 1.6F) * 0.03F;
            rightArmX = 1.15F + headPitchRad * 0.55F + shake;
            if (rightArm != null) {
                rightArm.setRotX(rightArmX);
                rightArm.setRotY(-0.14F);
            }
            if (leftArm != null) {
                leftArm.setRotX(1.02F + headPitchRad * 0.55F - shake);
                leftArm.setRotY(0.38F);
            }
        } else {
            float bob = Mth.cos(limbSwing * 0.6662F) * 0.14F * limbSwingAmount;
            rightArmX = 0.90F + bob;
            if (rightArm != null) {
                rightArm.setRotX(rightArmX);
                rightArm.setRotY(-0.14F);
            }
            if (leftArm != null) {
                leftArm.setRotX(0.80F - bob);
                leftArm.setRotY(0.38F);
            }
        }

        // 反向抵消右臂前举倾角，使低温喷射器枪管始终保持水平正对目标
        if (gun != null) {
            gun.setRotX(-rightArmX + (aiming ? headPitchRad * 0.45F : 0.0F));
        }

        int throwTicks = entity.getThrowTicks();
        if (throwTicks > 0 && leftArm != null) {
            float progress = 1.0F - (throwTicks / 12.0F);
            leftArm.setRotX(2.1F - progress * 1.6F);
            leftArm.setRotY(0.0F);
        }
    }
}
