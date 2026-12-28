package com.fib.fib.init.item.custom;

import net.minecraft.world.item.BlockItem;
import net.minecraft.world.level.block.Block;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.extensions.common.IClientItemExtensions;
import net.minecraftforge.fml.DistExecutor;
import software.bernie.geckolib.animatable.GeoItem;
import software.bernie.geckolib.core.animatable.instance.AnimatableInstanceCache;
import software.bernie.geckolib.core.animation.AnimatableManager;
import software.bernie.geckolib.util.GeckoLibUtil;

import java.util.function.Consumer;

/**
 * 碳化木堆的方块物品（客户端渲染器通过 DistExecutor 严格隔离，确保专用服安全）。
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
        DistExecutor.unsafeRunWhenOn(Dist.CLIENT, () -> () -> consumer.accept(
                com.fib.fib.client.render.item.CharredWoodPileItemRenderer.createClientExtensions()));
    }
}