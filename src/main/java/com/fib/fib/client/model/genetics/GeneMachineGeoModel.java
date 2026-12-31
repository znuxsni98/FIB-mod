package com.fib.fib.client.model.genetics;

import com.fib.fib.FIBMod;
import com.fib.fib.init.block.custom.genetics.AbstractGeneMachineBlock;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import software.bernie.geckolib.animatable.GeoBlockEntity;
import software.bernie.geckolib.model.GeoModel;

/**
 * 基因工作方块通用 GeckoLib 动态模型加载器：
 * 根据方块 LIT 工作状态自动在普通纹理与发光工作纹理之间切换。
 */
public class GeneMachineGeoModel<T extends BlockEntity & GeoBlockEntity> extends GeoModel<T> {

    private final ResourceLocation modelRes;
    private final ResourceLocation animRes;
    private final ResourceLocation texOff;
    private final ResourceLocation texOn;

    public GeneMachineGeoModel(String machineName) {
        this.modelRes = new ResourceLocation(FIBMod.MOD_ID, "geo/block/" + machineName + ".geo.json");
        this.animRes = new ResourceLocation(FIBMod.MOD_ID, "animations/block/" + machineName + ".animation.json");
        this.texOff = new ResourceLocation(FIBMod.MOD_ID, "textures/block/genetics/" + machineName + ".png");
        this.texOn = new ResourceLocation(FIBMod.MOD_ID, "textures/block/genetics/" + machineName + "_on.png");
    }

    @Override
    public ResourceLocation getModelResource(T animatable) {
        return modelRes;
    }

    @Override
    public ResourceLocation getTextureResource(T animatable) {
        BlockState state = animatable.getBlockState();
        if (state.hasProperty(AbstractGeneMachineBlock.LIT) && state.getValue(AbstractGeneMachineBlock.LIT)) {
            return texOn;
        }
        return texOff;
    }

    @Override
    public ResourceLocation getAnimationResource(T animatable) {
        return animRes;
    }
}
