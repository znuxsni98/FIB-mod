package com.fib.fib.client.render.block;

import com.fib.fib.init.blockentity.BioReactorBlockEntity;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.blockentity.BlockEntityRenderer;
import net.minecraft.client.renderer.blockentity.BlockEntityRendererProvider;
import net.minecraft.client.renderer.entity.EntityRenderDispatcher;
import net.minecraft.world.entity.Entity;
import org.jetbrains.annotations.NotNull;

/**
 * 生化反应炉内舱实体渲染器：将存入的生物/女仆/村民真实悬浮渲染在 2 格高玻璃培养舱中央。
 */
public class BioReactorBlockEntityRenderer implements BlockEntityRenderer<BioReactorBlockEntity> {

    public BioReactorBlockEntityRenderer(BlockEntityRendererProvider.Context context) {
    }

    @Override
    public void render(@NotNull BioReactorBlockEntity be, float partialTick, @NotNull PoseStack poseStack,
                       @NotNull MultiBufferSource bufferSource, int packedLight, int packedOverlay) {
        if (!be.hasStoredEntity()) return;
        Entity entity = be.getOrCreateClientRenderEntity();
        if (entity == null || be.getLevel() == null) return;

        float time = be.getLevel().getGameTime() + partialTick;
        float bob = (float) Math.sin(time * 0.08F) * 0.08F;
        float spin = (time * 0.7F) % 360.0F;

        // 2 格高玻璃舱（y = 1.0 ~ 3.0），完整舒展悬浮而不穿模
        float height = Math.max(0.5F, entity.getBbHeight());
        float width = Math.max(0.4F, entity.getBbWidth());
        float scale = Math.min(0.88F, Math.min(1.70F / height, 0.68F / width));

        poseStack.pushPose();
        poseStack.translate(0.5D, 1.18D + bob, 0.5D);
        poseStack.mulPose(Axis.YP.rotationDegrees(spin));
        poseStack.scale(scale, scale, scale);

        EntityRenderDispatcher dispatcher = Minecraft.getInstance().getEntityRenderDispatcher();
        dispatcher.setRenderShadow(false);
        try {
            dispatcher.render(entity, 0.0D, 0.0D, 0.0D, 0.0F, 0.0F, poseStack, bufferSource, packedLight);
        } finally {
            dispatcher.setRenderShadow(true);
        }
        poseStack.popPose();
    }
}
