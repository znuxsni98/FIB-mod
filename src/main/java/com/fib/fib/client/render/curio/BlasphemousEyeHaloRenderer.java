package com.fib.fib.client.render.curio;

import com.fib.fib.FIBMod;
import com.fib.fib.compat.enigmaticeye.BlasphemousEyeEvents;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.math.Axis;
import net.minecraft.client.model.EntityModel;
import net.minecraft.client.model.HumanoidModel;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.entity.RenderLayerParent;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.ItemStack;
import org.joml.Matrix3f;
import org.joml.Matrix4f;
import top.theillusivec4.curios.api.SlotContext;
import top.theillusivec4.curios.api.client.ICurioRenderer;

/**
 * 亵渎之眼 Curios 渲染器：在佩戴者脑后渲染克系古神风格悬浮双层光晕。
 * <ul>
 *   <li>外环：黑曜猩红裂冠 + 掠夺的亚波伦暗金裂纹 + 四方竖瞳，缓慢顺时针旋转；</li>
 *   <li>内环：古神符印与三颗脉动猩红邪眼，反向旋转并带轻微呼吸缩放；</li>
 *   <li>若玩家同时佩戴终末之环（{@code goety_revelation:halo_of_the_end}），自动收缩并降低不透明度以退居背景。</li>
 * </ul>
 */
public class BlasphemousEyeHaloRenderer implements ICurioRenderer {

    private static final ResourceLocation OUTER_HALO_TEX =
            new ResourceLocation(FIBMod.MOD_ID, "textures/entity/curio/blasphemous_eye_halo.png");
    private static final ResourceLocation INNER_HALO_TEX =
            new ResourceLocation(FIBMod.MOD_ID, "textures/entity/curio/blasphemous_eye_halo_inner.png");

    @Override
    public <T extends LivingEntity, M extends EntityModel<T>> void render(
            ItemStack stack,
            SlotContext slotContext,
            PoseStack poseStack,
            RenderLayerParent<T, M> renderLayerParent,
            MultiBufferSource buffer,
            int light,
            float limbSwing,
            float limbSwingAmount,
            float partialTicks,
            float ageInTicks,
            float netHeadYaw,
            float headPitch
    ) {
        LivingEntity entity = slotContext.entity();
        if (entity == null || entity.isInvisible()) {
            return;
        }

        boolean suppressedByEndHalo = BlasphemousEyeEvents.isWearingHaloOfTheEnd(entity);
        float baseScale = suppressedByEndHalo ? 0.72F : 1.0F;
        float alphaScale = suppressedByEndHalo ? 0.42F : 0.94F;

        float bob = Mth.sin(ageInTicks * 0.06F) * 0.028F;
        float pulse = 1.0F + Mth.sin(ageInTicks * 0.09F) * 0.035F;

        poseStack.pushPose();

        // 跟随躯干骨骼（保持光晕端正悬浮于脑后，不会随低头/抬头插进地面）
        if (renderLayerParent.getModel() instanceof HumanoidModel<?> humanoidModel) {
            humanoidModel.body.translateAndRotate(poseStack);
        } else {
            ICurioRenderer.translateIfSneaking(poseStack, entity);
            ICurioRenderer.rotateIfSneaking(poseStack, entity);
        }

        // 定位到玩家脑后略上方（body 原点在颈部，负 Y 向上，正 Z 向背后）
        poseStack.translate(0.0D, -0.34D + bob, 0.28D);
        // 轻微后仰以增强古神圣环纵深感
        poseStack.mulPose(Axis.XP.rotationDegrees(-7.0F));
        poseStack.scale(baseScale, baseScale, baseScale);

        // 外环：慢速顺时针旋转
        poseStack.pushPose();
        poseStack.mulPose(Axis.ZP.rotationDegrees(ageInTicks * 0.55F));
        float outerHalf = 0.62F * pulse;
        renderDoubleSidedQuad(
                poseStack,
                buffer.getBuffer(RenderType.entityTranslucentEmissive(OUTER_HALO_TEX)),
                outerHalf,
                alphaScale
        );
        poseStack.popPose();

        // 内环：略微靠前，反向旋转 + 独立呼吸节奏
        poseStack.pushPose();
        poseStack.translate(0.0D, 0.0D, -0.035D);
        poseStack.mulPose(Axis.ZP.rotationDegrees(-ageInTicks * 1.15F));
        float innerPulse = 1.0F + Mth.sin(ageInTicks * 0.14F + 1.2F) * 0.05F;
        float innerHalf = 0.40F * innerPulse;
        renderDoubleSidedQuad(
                poseStack,
                buffer.getBuffer(RenderType.entityTranslucentEmissive(INNER_HALO_TEX)),
                innerHalf,
                alphaScale * 0.92F
        );
        poseStack.popPose();

        poseStack.popPose();
    }

    private static void renderDoubleSidedQuad(
            PoseStack poseStack, VertexConsumer consumer, float halfSize, float alpha) {
        PoseStack.Pose entry = poseStack.last();
        Matrix4f pose = entry.pose();
        Matrix3f normal = entry.normal();
        int a = Mth.clamp((int) (alpha * 255.0F), 0, 255);

        // 正面（朝向背后观察者）
        consumer.vertex(pose, -halfSize, -halfSize, 0.0F).color(255, 255, 255, a)
                .uv(0.0F, 0.0F).overlayCoords(OverlayTexture.NO_OVERLAY)
                .uv2(LightTexture.FULL_BRIGHT).normal(normal, 0.0F, 0.0F, 1.0F).endVertex();
        consumer.vertex(pose, -halfSize, halfSize, 0.0F).color(255, 255, 255, a)
                .uv(0.0F, 1.0F).overlayCoords(OverlayTexture.NO_OVERLAY)
                .uv2(LightTexture.FULL_BRIGHT).normal(normal, 0.0F, 0.0F, 1.0F).endVertex();
        consumer.vertex(pose, halfSize, halfSize, 0.0F).color(255, 255, 255, a)
                .uv(1.0F, 1.0F).overlayCoords(OverlayTexture.NO_OVERLAY)
                .uv2(LightTexture.FULL_BRIGHT).normal(normal, 0.0F, 0.0F, 1.0F).endVertex();
        consumer.vertex(pose, halfSize, -halfSize, 0.0F).color(255, 255, 255, a)
                .uv(1.0F, 0.0F).overlayCoords(OverlayTexture.NO_OVERLAY)
                .uv2(LightTexture.FULL_BRIGHT).normal(normal, 0.0F, 0.0F, 1.0F).endVertex();

        // 背面（朝向前方观察者）
        consumer.vertex(pose, halfSize, -halfSize, 0.0F).color(255, 255, 255, a)
                .uv(1.0F, 0.0F).overlayCoords(OverlayTexture.NO_OVERLAY)
                .uv2(LightTexture.FULL_BRIGHT).normal(normal, 0.0F, 0.0F, -1.0F).endVertex();
        consumer.vertex(pose, halfSize, halfSize, 0.0F).color(255, 255, 255, a)
                .uv(1.0F, 1.0F).overlayCoords(OverlayTexture.NO_OVERLAY)
                .uv2(LightTexture.FULL_BRIGHT).normal(normal, 0.0F, 0.0F, -1.0F).endVertex();
        consumer.vertex(pose, -halfSize, halfSize, 0.0F).color(255, 255, 255, a)
                .uv(0.0F, 1.0F).overlayCoords(OverlayTexture.NO_OVERLAY)
                .uv2(LightTexture.FULL_BRIGHT).normal(normal, 0.0F, 0.0F, -1.0F).endVertex();
        consumer.vertex(pose, -halfSize, -halfSize, 0.0F).color(255, 255, 255, a)
                .uv(0.0F, 0.0F).overlayCoords(OverlayTexture.NO_OVERLAY)
                .uv2(LightTexture.FULL_BRIGHT).normal(normal, 0.0F, 0.0F, -1.0F).endVertex();
    }
}
