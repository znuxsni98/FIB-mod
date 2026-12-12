package com.fib.fib.client.render.curio;

import com.fib.fib.client.render.item.FleshSerumBeltItemRenderer;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import net.minecraft.client.model.EntityModel;
import net.minecraft.client.model.HumanoidModel;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.entity.RenderLayerParent;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.ItemDisplayContext;
import net.minecraft.world.item.ItemStack;
import top.theillusivec4.curios.api.SlotContext;
import top.theillusivec4.curios.api.client.ICurioRenderer;

/**
 * Curios 腰部 3D 渲染器：将 GeckoLib 活体血清束带精准贴合到玩家躯干腰线并跟随潜行/旋转
 */
public class FleshSerumBeltCurioRenderer implements ICurioRenderer {

    private final FleshSerumBeltItemRenderer geoRenderer = new FleshSerumBeltItemRenderer();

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
        poseStack.pushPose();

        // 跟随玩家躯干骨骼旋转与潜行姿态
        if (renderLayerParent.getModel() instanceof HumanoidModel<?> humanoidModel) {
            humanoidModel.body.translateAndRotate(poseStack);
        } else {
            ICurioRenderer.translateIfSneaking(poseStack, entity);
            ICurioRenderer.rotateIfSneaking(poseStack, entity);
        }

        // 将 GeoItem 坐标系对齐到玩家腰部（body 顶部为 y=0，腰线约在 y=0.625 处）
        poseStack.translate(-0.5D, 0.14D, -0.5D);
        // GeckoLib 物品渲染器默认朝向反转 180°，翻转 Y 轴使其正向朝前
        poseStack.translate(0.5D, 0.5D, 0.5D);
        poseStack.mulPose(Axis.XP.rotationDegrees(180.0F));
        poseStack.translate(-0.5D, -0.5D, -0.5D);

        this.geoRenderer.renderByItem(
                stack,
                ItemDisplayContext.NONE,
                poseStack,
                buffer,
                light,
                OverlayTexture.NO_OVERLAY
        );

        poseStack.popPose();
    }
}
