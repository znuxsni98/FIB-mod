package com.fib.fib.client.model;

import com.fib.fib.FIBMod;
import com.fib.fib.init.item.custom.CharredWoodPileItem;
import net.minecraft.resources.ResourceLocation;
import software.bernie.geckolib.model.GeoModel;

/**
 * 碳化木堆的物品模型：按物品自身的 large 标记切换两套几何。
 */
public class CharredWoodPileItemModel extends GeoModel<CharredWoodPileItem> {

    private static final ResourceLocation MODEL_SMALL =
            new ResourceLocation(FIBMod.MOD_ID, "geo/block/charred_wood_pile.geo.json");
    private static final ResourceLocation MODEL_LARGE =
            new ResourceLocation(FIBMod.MOD_ID, "geo/block/charred_wood_pile_large.geo.json");
    private static final ResourceLocation TEXTURE =
            new ResourceLocation(FIBMod.MOD_ID, "textures/block/carbonized_planks.png");
    private static final ResourceLocation ANIMATION =
            new ResourceLocation(FIBMod.MOD_ID, "animations/block/charred_wood_pile.animation.json");

    @Override
    public ResourceLocation getModelResource(CharredWoodPileItem animatable) {
        return animatable.isLarge() ? MODEL_LARGE : MODEL_SMALL;
    }

    @Override
    public ResourceLocation getTextureResource(CharredWoodPileItem animatable) {
        return TEXTURE;
    }

    @Override
    public ResourceLocation getAnimationResource(CharredWoodPileItem animatable) {
        return ANIMATION;
    }
}