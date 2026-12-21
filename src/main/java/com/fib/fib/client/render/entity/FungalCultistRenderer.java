package com.fib.fib.client.render.entity;

import com.fib.fib.client.model.FungalCultistModel;
import com.fib.fib.init.entity.custom.FungalCultistEntity;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import software.bernie.geckolib.renderer.GeoEntityRenderer;
import software.bernie.geckolib.renderer.layer.AutoGlowingGeoLayer;

public class FungalCultistRenderer extends GeoEntityRenderer<FungalCultistEntity> {

    public FungalCultistRenderer(EntityRendererProvider.Context context) {
        super(context, new FungalCultistModel());
        this.shadowRadius = 0.5F;
        this.addRenderLayer(new AutoGlowingGeoLayer<>(this));
    }
}
