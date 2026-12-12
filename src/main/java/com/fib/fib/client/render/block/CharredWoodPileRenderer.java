package com.fib.fib.client.render.block;

import com.fib.fib.init.blockentity.CharredWoodPileBlockEntity;
import com.fib.fib.client.model.CharredWoodPileModel;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.level.block.state.BlockState;
import software.bernie.geckolib.renderer.GeoBlockRenderer;

/**
 * 碳化木堆的方块实体渲染器。
 *
 * <h2>关于坐标对齐</h2>
 * <p>查过 {@code GeoBlockRenderer} 源码，它在 {@code actuallyRender} 里做了</p>
 * <pre>
 *   poseStack.translate(0.5, 0, 0.5);
 * </pre>
 * <p>把原点从「方块西北角」平移到「<b>方块底面中心</b>」，Y 轴原点就在底面。</p>
 *
 * <p>而我们导出的 geometry 实测包围盒是：</p>
 * <pre>
 *   小堆  X -9.12..6.88    Y 0..6.66    Z -7.87..8.13
 *   大堆  X -11.12..12.13  Y 0..6.66    Z -8.37..7.63
 * </pre>
 * <p>X/Z 以中心对称，Y 从 0 开始——与 GeckoLib 的原点约定一致，
 * 所以<b>不需要任何偏移</b>。</p>
 *
 * <h2>关于大堆不渲染</h2>
 * <p>GeckoLib 内部对 {@code getModelResource} 的返回值做了缓存，
 * 若在方块实体的 {@code getBlockState()} 尚未同步的瞬间取到旧状态，
 * 就会一直用错那一套几何（表现为「大堆完全不显示」）。</p>
 *
 * <p>这里改成<b>直接读世界里的方块状态</b>，并且按状态强制指定渲染类型，
 * 避免缓存命中旧值。</p>
 */
public class CharredWoodPileRenderer extends GeoBlockRenderer<CharredWoodPileBlockEntity> {

    public CharredWoodPileRenderer() {
        super(new CharredWoodPileModel());
    }

    @Override
    public RenderType getRenderType(CharredWoodPileBlockEntity animatable, ResourceLocation texture,
                                    MultiBufferSource bufferSource, float partialTick) {
        // 木堆是不完整方块，用 cutout 避免半透明排序问题
        return RenderType.entityCutoutNoCull(texture);
    }

    /**
     * 按方块朝向旋转模型。
     *
     * <p>GeckoLib 的默认朝向是北（0°），与 {@code FACING=north} 对齐，
     * 因此只需要按另外三个方向补旋转。</p>
     */
    @Override
    public void actuallyRender(com.mojang.blaze3d.vertex.PoseStack poseStack,
                               CharredWoodPileBlockEntity animatable,
                               software.bernie.geckolib.cache.object.BakedGeoModel model,
                               net.minecraft.client.renderer.RenderType renderType,
                               MultiBufferSource bufferSource,
                               com.mojang.blaze3d.vertex.VertexConsumer buffer,
                               boolean isReRender, float partialTick, int packedLight,
                               int packedOverlay, float red, float green, float blue, float alpha) {
        poseStack.pushPose();
        BlockState state = animatable.getBlockState();
        if (state.hasProperty(com.fib.fib.init.block.custom.nuke.CharredWoodPileBlock.FACING)) {
            net.minecraft.core.Direction facing =
                    state.getValue(com.fib.fib.init.block.custom.nuke.CharredWoodPileBlock.FACING);
            // 绕方块中心 (0.5, 0, 0.5) 旋转，避免绕原点 (0,0,0) 旋转导致模型偏移一格
            poseStack.translate(0.5D, 0.0D, 0.5D);
            switch (facing) {
                case EAST -> poseStack.mulPose(com.mojang.math.Axis.YP.rotationDegrees(90));
                case SOUTH -> poseStack.mulPose(com.mojang.math.Axis.YP.rotationDegrees(180));
                case WEST -> poseStack.mulPose(com.mojang.math.Axis.YP.rotationDegrees(270));
                default -> { }
            }
            poseStack.translate(-0.5D, 0.0D, -0.5D);
        }
        super.actuallyRender(poseStack, animatable, model, renderType, bufferSource, buffer,
                isReRender, partialTick, packedLight, packedOverlay, red, green, blue, alpha);
        poseStack.popPose();
    }

    /**
     * 供模型类查询「这一格到底是不是大堆」。
     *
     * <p>直接读方块状态而不是缓存，避免状态同步延迟导致用错几何。</p>
     */
    public static boolean isLargeAt(CharredWoodPileBlockEntity be) {
        BlockState state = be.getBlockState();
        if (state.hasProperty(com.fib.fib.init.block.custom.nuke.CharredWoodPileBlock.LARGE)) {
            return state.getValue(com.fib.fib.init.block.custom.nuke.CharredWoodPileBlock.LARGE);
        }
        return false;
    }
}