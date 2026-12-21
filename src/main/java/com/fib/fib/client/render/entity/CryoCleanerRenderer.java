package com.fib.fib.client.render.entity;

import com.fib.fib.client.model.CryoCleanerModel;
import com.fib.fib.init.entity.custom.CryoCleanerEntity;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import software.bernie.geckolib.renderer.GeoEntityRenderer;
import software.bernie.geckolib.renderer.layer.AutoGlowingGeoLayer;

public class CryoCleanerRenderer extends GeoEntityRenderer<CryoCleanerEntity> {

    public CryoCleanerRenderer(EntityRendererProvider.Context context) {
        super(context, new CryoCleanerModel());
        this.shadowRadius = 0.5F;
        this.addRenderLayer(new AutoGlowingGeoLayer<>(this));
    }
}
