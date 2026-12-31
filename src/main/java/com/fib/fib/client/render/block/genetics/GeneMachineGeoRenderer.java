package com.fib.fib.client.render.block.genetics;

import com.fib.fib.client.model.genetics.GeneMachineGeoModel;
import com.fib.fib.init.block.custom.genetics.AbstractGeneMachineBlock;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.math.Axis;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.core.Direction;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import software.bernie.geckolib.animatable.GeoBlockEntity;
import software.bernie.geckolib.cache.object.BakedGeoModel;
import software.bernie.geckolib.renderer.GeoBlockRenderer;

/**
 * 基因工作方块通用 GeckoLib 渲染器：支持透明玻璃培养缸/穹顶（entityTranslucent）与四向朝向旋转。
 */
public class GeneMachineGeoRenderer<T extends BlockEntity & GeoBlockEntity> extends GeoBlockRenderer<T> {

    public GeneMachineGeoRenderer(String machineName) {
        super(new GeneMachineGeoModel<>(machineName));
    }

    @Override
    public RenderType getRenderType(T animatable, ResourceLocation texture,
                                    MultiBufferSource bufferSource, float partialTick) {
        return RenderType.entityTranslucent(texture);
    }

    @Override
    public void actuallyRender(PoseStack poseStack, T animatable, BakedGeoModel model,
                               RenderType renderType, MultiBufferSource bufferSource,
                               VertexConsumer buffer, boolean isReRender, float partialTick,
                               int packedLight, int packedOverlay,
                               float red, float green, float blue, float alpha) {
        poseStack.pushPose();
        BlockState state = animatable.getBlockState();
        if (state.hasProperty(AbstractGeneMachineBlock.FACING)) {
            Direction facing = state.getValue(AbstractGeneMachineBlock.FACING);
            poseStack.translate(0.5D, 0.0D, 0.5D);
            switch (facing) {
                case EAST -> poseStack.mulPose(Axis.YP.rotationDegrees(270));
                case SOUTH -> poseStack.mulPose(Axis.YP.rotationDegrees(180));
                case WEST -> poseStack.mulPose(Axis.YP.rotationDegrees(90));
                default -> {}
            }
            poseStack.translate(-0.5D, 0.0D, -0.5D);
        }
        super.actuallyRender(poseStack, animatable, model, renderType, bufferSource, buffer,
                isReRender, partialTick, packedLight, packedOverlay, red, green, blue, alpha);
        poseStack.popPose();
    }
}
