package com.fib.fib.client.model;

import com.fib.fib.FIBMod;
import com.fib.fib.init.item.custom.NukeCallerItem;
import net.minecraft.resources.ResourceLocation;
import software.bernie.geckolib.model.GeoModel;

/**
 * 打击呼叫器的 GeckoLib 模型。
 *
 * <ul>
 *   <li>模型：{@code assets/fib_mod/geo/item/strike_the_caller.json}</li>
 *   <li>贴图：{@code assets/fib_mod/textures/item/strike_the_caller.png}（64×64）</li>
 *   <li>动画：{@code assets/fib_mod/animations/placeholder.animation.json}
 *       （空动画表，模型本身没有导出动作）</li>
 * </ul>
 *
 * <p>模型实测包围盒：X 0.28 格、Y 1.27 格、Z 0.25 格——即一根竖直手持的长条。
 * 因此不需要额外旋转，直接按原姿态渲染即可。</p>
 */
public class NukeCallerItemModel extends GeoModel<NukeCallerItem> {

    private static final ResourceLocation MODEL =
            new ResourceLocation(FIBMod.MOD_ID, "geo/item/strike_the_caller.json");
    private static final ResourceLocation TEXTURE =
            new ResourceLocation(FIBMod.MOD_ID, "textures/item/strike_the_caller.png");
    private static final ResourceLocation ANIMATION =
            new ResourceLocation(FIBMod.MOD_ID, "animations/placeholder.animation.json");

    @Override
    public ResourceLocation getModelResource(NukeCallerItem animatable) {
        return MODEL;
    }

    @Override
    public ResourceLocation getTextureResource(NukeCallerItem animatable) {
        return TEXTURE;
    }

    @Override
    public ResourceLocation getAnimationResource(NukeCallerItem animatable) {
        return ANIMATION;
    }
}
