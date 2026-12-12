package com.fib.fib.client.model;

import com.fib.fib.FIBMod;
import com.fib.fib.init.blockentity.CharredWoodPileBlockEntity;
import com.fib.fib.init.block.custom.nuke.CharredWoodPileBlock;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.level.block.state.BlockState;
import software.bernie.geckolib.model.GeoModel;

/**
 * 碳化木堆的 GeckoLib 模型。
 *
 * <p>按方块状态的 {@code large} 属性切换两套几何：</p>
 * <ul>
 *   <li>小堆：{@code geo/block/charred_wood_pile.geo.json}（2 根交叉木板）</li>
 *   <li>大堆：{@code geo/block/charred_wood_pile_large.geo.json}（3 根交叉木板）</li>
 * </ul>
 *
 * <p>两者共用同一张贴图 {@code textures/block/carbonized_planks.png}。</p>
 */
public class CharredWoodPileModel extends GeoModel<CharredWoodPileBlockEntity> {

    private static final ResourceLocation MODEL_SMALL =
            new ResourceLocation(FIBMod.MOD_ID, "geo/block/charred_wood_pile.geo.json");
    private static final ResourceLocation MODEL_LARGE =
            new ResourceLocation(FIBMod.MOD_ID, "geo/block/charred_wood_pile_large.geo.json");
    private static final ResourceLocation TEXTURE =
            new ResourceLocation(FIBMod.MOD_ID, "textures/block/carbonized_planks.png");
    private static final ResourceLocation ANIMATION =
            new ResourceLocation(FIBMod.MOD_ID, "animations/block/charred_wood_pile.animation.json");

    @Override
    public ResourceLocation getModelResource(CharredWoodPileBlockEntity animatable) {
        BlockState state = animatable.getBlockState();
        boolean large = state.hasProperty(CharredWoodPileBlock.LARGE)
                && state.getValue(CharredWoodPileBlock.LARGE);
        return large ? MODEL_LARGE : MODEL_SMALL;
    }

    @Override
    public ResourceLocation getTextureResource(CharredWoodPileBlockEntity animatable) {
        return TEXTURE;
    }

    @Override
    public ResourceLocation getAnimationResource(CharredWoodPileBlockEntity animatable) {
        return ANIMATION;
    }
}
