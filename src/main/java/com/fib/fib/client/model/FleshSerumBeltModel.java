package com.fib.fib.client.model;

import com.fib.fib.FIBMod;
import com.fib.fib.init.item.custom.curio.FleshSerumBeltItem;
import net.minecraft.resources.ResourceLocation;
import software.bernie.geckolib.model.GeoModel;

public class FleshSerumBeltModel extends GeoModel<FleshSerumBeltItem> {

    private static final ResourceLocation MODEL =
            new ResourceLocation(FIBMod.MOD_ID, "geo/item/flesh_serum_belt.geo.json");
    private static final ResourceLocation TEXTURE =
            new ResourceLocation(FIBMod.MOD_ID, "textures/item/flesh_serum_belt.png");
    private static final ResourceLocation ANIMATION =
            new ResourceLocation(FIBMod.MOD_ID, "animations/item/flesh_serum_belt.animation.json");

    @Override
    public ResourceLocation getModelResource(FleshSerumBeltItem animatable) {
        return MODEL;
    }

    @Override
    public ResourceLocation getTextureResource(FleshSerumBeltItem animatable) {
        return TEXTURE;
    }

    @Override
    public ResourceLocation getAnimationResource(FleshSerumBeltItem animatable) {
        return ANIMATION;
    }
}
