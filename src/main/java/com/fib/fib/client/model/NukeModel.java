package com.fib.fib.client.model;

import com.fib.fib.FIBMod;
import com.fib.fib.init.entity.custom.NukeEntity;
import net.minecraft.resources.ResourceLocation;
import software.bernie.geckolib.model.GeoModel;

/**
 * 核弹实体的 GeckoLib 模型。
 *
 * <p>资源全部来自 Blockbench 导出：</p>
 * <ul>
 *   <li>模型：{@code assets/fib_mod/geo/entity/nuke.geo.json}</li>
 *   <li>贴图：{@code assets/fib_mod/textures/entity/nuke/experimental_nuclear_weapons.png}</li>
 *   <li>动画：{@code assets/fib_mod/animations/entity/nuke.animation.json}（fall）</li>
 * </ul>
 */
public class NukeModel extends GeoModel<NukeEntity> {

    private static final ResourceLocation MODEL =
            new ResourceLocation(FIBMod.MOD_ID, "geo/entity/nuke.geo.json");
    private static final ResourceLocation TEXTURE =
            new ResourceLocation(FIBMod.MOD_ID, "textures/entity/nuke/experimental_nuclear_weapons.png");
    private static final ResourceLocation ANIMATION =
            new ResourceLocation(FIBMod.MOD_ID, "animations/entity/nuke.animation.json");

    @Override
    public ResourceLocation getModelResource(NukeEntity animatable) {
        return MODEL;
    }

    @Override
    public ResourceLocation getTextureResource(NukeEntity animatable) {
        return TEXTURE;
    }

    @Override
    public ResourceLocation getAnimationResource(NukeEntity animatable) {
        return ANIMATION;
    }
}
