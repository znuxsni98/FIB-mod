package com.fib.fib.client.render.block.genetics;

import com.fib.fib.client.model.genetics.GeneMachineGeoModel;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.level.block.entity.BlockEntity;
import software.bernie.geckolib.animatable.GeoBlockEntity;
import software.bernie.geckolib.renderer.GeoBlockRenderer;

/**
 * 基因工作方块通用 GeckoLib 渲染器：
 * 支持透明玻璃培养缸/穹顶（entityTranslucent）；朝向旋转交由 GeoBlockRenderer 内置的 HorizontalDirectionalBlock.FACING 处理，避免重复旋转。
 */
public class GeneMachineGeoRenderer<T extends BlockEntity & GeoBlockEntity> extends GeoBlockRenderer<T> {

    public GeneMachineGeoRenderer(String machineName) {
        super(new GeneMachineGeoModel<>(machineName));
    }

    @Override
    public RenderType getRenderType(T animatable, ResourceLocation texture,
                                    MultiBufferSource bufferSource, float partialTick) {
        return RenderType.entityTranslucent(texture);
    }
}
