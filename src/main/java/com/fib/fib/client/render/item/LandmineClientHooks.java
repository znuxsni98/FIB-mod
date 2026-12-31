package com.fib.fib.client.render.item;

import net.minecraft.client.renderer.BlockEntityWithoutLevelRenderer;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.api.distmarker.OnlyIn;
import net.minecraftforge.client.extensions.common.IClientItemExtensions;

import java.util.function.Consumer;

/**
 * 地雷物品客户端渲染挂钩（隔离在客户端包内，避免专用服务端加载客户端渲染类）。
 */
@OnlyIn(Dist.CLIENT)
public final class LandmineClientHooks {

    private LandmineClientHooks() {}

    public static void initClient(Consumer<IClientItemExtensions> consumer) {
        consumer.accept(new IClientItemExtensions() {
            @Override
            public BlockEntityWithoutLevelRenderer getCustomRenderer() {
                return LandmineItemRenderer.getInstance();
            }
        });
    }
}
