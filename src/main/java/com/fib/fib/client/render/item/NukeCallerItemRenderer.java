package com.fib.fib.client.render.item;

import com.fib.fib.client.model.NukeCallerItemModel;
import com.fib.fib.client.render.ItemDisplayTransform;
import com.fib.fib.init.item.custom.NukeCallerItem;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import net.minecraft.client.renderer.BlockEntityWithoutLevelRenderer;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.world.item.ItemDisplayContext;
import net.minecraftforge.client.extensions.common.IClientItemExtensions;
import software.bernie.geckolib.cache.object.BakedGeoModel;
import software.bernie.geckolib.renderer.GeoItemRenderer;

/**
 * 打击呼叫器的 3D 物品渲染器。
 *
 * <h2>为什么要手动应用 display transforms</h2>
 * <p>Blockbench 的「Display」面板调出来的姿势保存在 geometry 的
 * {@code item_display_transforms} 里，但 <b>GeckoLib 不读这个字段</b>，
 * 所以之前不管怎么调，游戏里永远是默认姿态。</p>
 *
 * <p>这里在 {@link #preRender} 里按当前显示上下文手工应用对应数值，
 * 使游戏内的手持/物品栏姿态与 Blockbench 里看到的完全一致。</p>
 */
public class NukeCallerItemRenderer extends GeoItemRenderer<NukeCallerItem> {

    public NukeCallerItemRenderer() {
        super(new NukeCallerItemModel());
    }

    /**
     * 创建客户端物品渲染扩展（供 {@link NukeCallerItem#initializeClient} 延迟调用，
     * 避免公共 Item 类直接 import {@code net.minecraft.client.*}）。
     */
    public static IClientItemExtensions createClientExtensions() {
        return new IClientItemExtensions() {
            private BlockEntityWithoutLevelRenderer renderer;

            @Override
            public BlockEntityWithoutLevelRenderer getCustomRenderer() {
                if (this.renderer == null) {
                    this.renderer = new NukeCallerItemRenderer();
                }
                return this.renderer;
            }
        };
    }

    @Override
    public void preRender(PoseStack poseStack, NukeCallerItem animatable, BakedGeoModel model,
                          MultiBufferSource bufferSource, VertexConsumer buffer, boolean isReRender,
                          float partialTick, int packedLight, int packedOverlay,
                          float red, float green, float blue, float alpha) {
        super.preRender(poseStack, animatable, model, bufferSource, buffer, isReRender,
                partialTick, packedLight, packedOverlay, red, green, blue, alpha);

        // renderPerspective 由 GeoItemRenderer#renderByItem 设置
        ItemDisplayContext ctx = this.renderPerspective;
        if (ctx != null) {
            ItemDisplayTransform.applyCaller(poseStack, ctx);
        }
    }
}