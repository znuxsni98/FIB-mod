package com.fib.fib.client.render.entity;

import com.fib.fib.init.block.ModBlocks;
import com.fib.fib.init.block.custom.CryoBombBlock;
import com.fib.fib.init.entity.custom.CryoBombEntity;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.block.BlockRenderDispatcher;
import net.minecraft.client.renderer.entity.EntityRenderer;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.client.renderer.texture.TextureAtlas;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.level.block.state.BlockState;

/**
 * 冰冻炸弹实体渲染器：严格按 1:1 原始模型比例渲染，不做任何缩放。
 */
public class CryoBombRenderer extends EntityRenderer<CryoBombEntity> {

    private final BlockRenderDispatcher blockRenderer;

    public CryoBombRenderer(EntityRendererProvider.Context ctx) {
        super(ctx);
        this.blockRenderer = ctx.getBlockRenderDispatcher();
    }

    @Override
    public void render(CryoBombEntity entity, float yaw, float partialTicks,
                       PoseStack poseStack, MultiBufferSource buffer, int packedLight) {
        poseStack.pushPose();
        poseStack.mulPose(Axis.YP.rotationDegrees(-entity.getYRot()));
        // 仅居中对齐方块原点，不做任何 poseStack.scale 缩放
        poseStack.translate(-0.5D, 0.0D, -0.5D);

        BlockState state = ModBlocks.CRYO_BOMB.get().defaultBlockState()
                .setValue(CryoBombBlock.ARMED, entity.isArmed());
        this.blockRenderer.renderSingleBlock(state, poseStack, buffer, packedLight, OverlayTexture.NO_OVERLAY);

        poseStack.popPose();
        super.render(entity, yaw, partialTicks, poseStack, buffer, packedLight);
    }

    @Override
    @SuppressWarnings("deprecation")
    public ResourceLocation getTextureLocation(CryoBombEntity entity) {
        return TextureAtlas.LOCATION_BLOCKS;
    }
}
