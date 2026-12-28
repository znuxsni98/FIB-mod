package com.fib.fib.client.render.item;

import com.fib.fib.client.model.CharredWoodPileItemModel;
import com.fib.fib.client.render.ItemDisplayTransform;
import com.fib.fib.init.item.custom.CharredWoodPileItem;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.world.item.ItemDisplayContext;
import software.bernie.geckolib.cache.object.BakedGeoModel;
import software.bernie.geckolib.renderer.GeoItemRenderer;

/**
 * 碳化木堆的 3D 物品渲染器。
 *
 * <p>方块实体渲染器只能画世界里的方块；物品栏用的是另一套 API，
 * 所以这里单独做一个，复用同一套 geo 资源。</p>
 *
 * <p>Blockbench 里调的手持/物品栏姿态保存在 {@code item_display_transforms}，
 * GeckoLib 不读它，这里手工应用（见 {@link ItemDisplayTransform#applyWoodPile}）。</p>
 */
public class CharredWoodPileItemRenderer extends GeoItemRenderer<CharredWoodPileItem> {

    public CharredWoodPileItemRenderer() {
        super(new CharredWoodPileItemModel());
    }

    @Override
    public void preRender(PoseStack poseStack, CharredWoodPileItem animatable, BakedGeoModel model,
                          MultiBufferSource bufferSource, VertexConsumer buffer, boolean isReRender,
                          float partialTick, int packedLight, int packedOverlay,
                          float red, float green, float blue, float alpha) {
        super.preRender(poseStack, animatable, model, bufferSource, buffer, isReRender,
                partialTick, packedLight, packedOverlay, red, green, blue, alpha);

        ItemDisplayContext ctx = this.renderPerspective;
        boolean large = animatable != null && animatable.isLarge();
        if (ctx != null) {
            ItemDisplayTransform.applyWoodPile(poseStack, ctx, large);
        }
    }

    public static net.minecraftforge.client.extensions.common.IClientItemExtensions createClientExtensions() {
        return new net.minecraftforge.client.extensions.common.IClientItemExtensions() {
            private net.minecraft.client.renderer.BlockEntityWithoutLevelRenderer renderer;

            @Override
            public net.minecraft.client.renderer.BlockEntityWithoutLevelRenderer getCustomRenderer() {
                if (this.renderer == null) {
                    this.renderer = new CharredWoodPileItemRenderer();
                }
                return this.renderer;
            }
        };
    }
}
