package com.fib.fib.client.render.entity;

import com.fib.fib.FIBMod;
import com.fib.fib.client.model.CryoCleanerModel;
import com.fib.fib.init.entity.custom.CryoCleanerEntity;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.client.renderer.entity.MobRenderer;
import net.minecraft.resources.ResourceLocation;
import org.jetbrains.annotations.NotNull;

public class CryoCleanerRenderer extends MobRenderer<CryoCleanerEntity, CryoCleanerModel> {

    private static final ResourceLocation TEXTURE =
            new ResourceLocation(FIBMod.MOD_ID, "textures/entity/custom/cryo_cleaner.png");

    public CryoCleanerRenderer(EntityRendererProvider.Context context) {
        super(context, new CryoCleanerModel(context.bakeLayer(CryoCleanerModel.LAYER_LOCATION)), 0.5F);
    }

    @Override
    public @NotNull ResourceLocation getTextureLocation(@NotNull CryoCleanerEntity entity) {
        return TEXTURE;
    }
}
