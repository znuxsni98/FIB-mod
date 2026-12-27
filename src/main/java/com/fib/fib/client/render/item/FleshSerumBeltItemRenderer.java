package com.fib.fib.client.render.item;

import com.fib.fib.client.model.FleshSerumBeltModel;
import com.fib.fib.init.item.custom.curio.FleshSerumBeltItem;
import net.minecraft.client.renderer.BlockEntityWithoutLevelRenderer;
import net.minecraftforge.client.extensions.common.IClientItemExtensions;
import software.bernie.geckolib.renderer.GeoItemRenderer;

public class FleshSerumBeltItemRenderer extends GeoItemRenderer<FleshSerumBeltItem> {
    public FleshSerumBeltItemRenderer() {
        super(new FleshSerumBeltModel());
    }

    /**
     * 创建客户端物品渲染扩展（供 {@link FleshSerumBeltItem#initializeClient} 延迟调用，
     * 避免公共 Item 类直接 import {@code net.minecraft.client.*}）。
     */
    public static IClientItemExtensions createClientExtensions() {
        return new IClientItemExtensions() {
            private BlockEntityWithoutLevelRenderer renderer;

            @Override
            public BlockEntityWithoutLevelRenderer getCustomRenderer() {
                if (this.renderer == null) {
                    this.renderer = new FleshSerumBeltItemRenderer();
                }
                return this.renderer;
            }
        };
    }
}
