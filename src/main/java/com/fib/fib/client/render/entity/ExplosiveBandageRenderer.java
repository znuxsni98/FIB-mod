package com.fib.fib.client.render.entity;

import com.fib.fib.init.entity.custom.ExplosiveBandageEntity;
import com.fib.fib.init.item.ModItems;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.entity.EntityRenderer;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.client.renderer.entity.ItemRenderer;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.client.renderer.texture.TextureAtlas;
import net.minecraft.core.Direction;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.ItemDisplayContext;
import net.minecraft.world.item.ItemStack;

/**
 * 贴附在方块上的炸绷渲染器：将绷带物品平贴在目标方块表面，并按叠加层数渲染厚度感。
 */
public class ExplosiveBandageRenderer extends EntityRenderer<ExplosiveBandageEntity> {

    private final ItemRenderer itemRenderer;
    private ItemStack renderStack;

    public ExplosiveBandageRenderer(EntityRendererProvider.Context context) {
        super(context);
        this.itemRenderer = context.getItemRenderer();
    }

    @Override
    public void render(ExplosiveBandageEntity entity, float entityYaw, float partialTick,
                       PoseStack poseStack, MultiBufferSource buffer, int packedLight) {
        if (renderStack == null) {
            renderStack = new ItemStack(ModItems.EXPLOSIVE_BANDAGE.get());
        }
        Direction face = entity.getAttachedFace();
        int visualLayers = Math.min(5, Math.max(1, entity.getBandageCount()));

        poseStack.pushPose();
        poseStack.translate(0.0D, ExplosiveBandageEntity.HALF_HEIGHT, 0.0D);

        switch (face) {
            case UP -> poseStack.mulPose(Axis.XP.rotationDegrees(90.0F));
            case DOWN -> poseStack.mulPose(Axis.XP.rotationDegrees(-90.0F));
            case NORTH -> poseStack.mulPose(Axis.YP.rotationDegrees(180.0F));
            case SOUTH -> { /* 默认朝向 */ }
            case WEST -> poseStack.mulPose(Axis.YP.rotationDegrees(-90.0F));
            case EAST -> poseStack.mulPose(Axis.YP.rotationDegrees(90.0F));
        }

        float scale = 0.65F;
        poseStack.scale(scale, scale, scale);

        for (int i = 0; i < visualLayers; i++) {
            poseStack.pushPose();
            poseStack.translate(0.0D, 0.0D, i * 0.045D);
            poseStack.mulPose(Axis.ZP.rotationDegrees(i * 17.0F));
            itemRenderer.renderStatic(renderStack, ItemDisplayContext.FIXED, packedLight,
                    OverlayTexture.NO_OVERLAY, poseStack, buffer, entity.level(), entity.getId() + i);
            poseStack.popPose();
        }

        poseStack.popPose();
        super.render(entity, entityYaw, partialTick, poseStack, buffer, packedLight);
    }

    @Override
    public ResourceLocation getTextureLocation(ExplosiveBandageEntity entity) {
        return TextureAtlas.LOCATION_BLOCKS;
    }
}
