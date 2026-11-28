package com.fib.fib.init.item.custom;

import net.minecraft.client.renderer.BlockEntityWithoutLevelRenderer;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.level.block.Block;
import net.minecraftforge.client.extensions.common.IClientItemExtensions;
import software.bernie.geckolib.animatable.GeoItem;
import software.bernie.geckolib.core.animatable.instance.AnimatableInstanceCache;
import software.bernie.geckolib.core.animation.AnimatableManager;
import software.bernie.geckolib.util.GeckoLibUtil;

import java.util.function.Consumer;

/**
 * 碳化木堆的方块物品。
 *
 * <p>普通 {@code BlockItem} 在物品栏里会画成「方块的 2D 图标」，
 * 而木堆的方块模型是空的（真正的几何由 GeckoLib 方块实体渲染），
 * 所以图标会退化成一个平面贴图。</p>
 *
 * <p>这里实现 {@link GeoItem} 并挂上 {@code GeoItemRenderer}，
 * 让物品栏 / 手持 / 掉落物都显示同一个 3D 模型。</p>
 *
 * <p>前提：{@code models/item/*.json} 必须是 {@code builtin/entity}，
 * 否则 Forge 不会走自定义渲染这条路。</p>
 */
public class CharredWoodPileItem extends BlockItem implements GeoItem {

    private final AnimatableInstanceCache cache = GeckoLibUtil.createInstanceCache(this);

    /** 是否渲染为大型木堆。 */
    private final boolean large;

    public CharredWoodPileItem(Block block, Properties properties, boolean large) {
        super(block, properties);
        this.large = large;
    }

    public boolean isLarge() {
        return this.large;
    }

    @Override
    public void registerControllers(AnimatableManager.ControllerRegistrar controllers) {
        // 静止物品，无动画
    }

    @Override
    public AnimatableInstanceCache getAnimatableInstanceCache() {
        return this.cache;
    }

    @Override
    public void initializeClient(Consumer<IClientItemExtensions> consumer) {
        consumer.accept(new IClientItemExtensions() {
            private BlockEntityWithoutLevelRenderer renderer;

            @Override
            public BlockEntityWithoutLevelRenderer getCustomRenderer() {
                if (this.renderer == null) {
                    this.renderer = new com.fib.fib.client.render.item.CharredWoodPileItemRenderer();
                }
                return this.renderer;
            }
        });
    }
}