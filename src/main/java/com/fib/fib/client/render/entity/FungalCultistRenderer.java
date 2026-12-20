package com.fib.fib.client.render.entity;

import com.fib.fib.FIBMod;
import com.fib.fib.client.model.FungalCultistModel;
import com.fib.fib.init.entity.custom.FungalCultistEntity;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.client.renderer.entity.MobRenderer;
import net.minecraft.client.renderer.entity.layers.EyesLayer;
import net.minecraft.resources.ResourceLocation;
import org.jetbrains.annotations.NotNull;

public class FungalCultistRenderer extends MobRenderer<FungalCultistEntity, FungalCultistModel> {

    private static final ResourceLocation TEXTURE =
            new ResourceLocation(FIBMod.MOD_ID, "textures/entity/custom/fungal_cultist.png");
    private static final RenderType GLOW_LAYER =
            RenderType.eyes(new ResourceLocation(FIBMod.MOD_ID, "textures/entity/custom/fungal_cultist_glow.png"));

    public FungalCultistRenderer(EntityRendererProvider.Context context) {
        super(context, new FungalCultistModel(context.bakeLayer(FungalCultistModel.LAYER_LOCATION)), 0.5F);
        this.addLayer(new EyesLayer<>(this) {
            @Override
            public @NotNull RenderType renderType() {
                return GLOW_LAYER;
            }
        });
    }

    @Override
    public @NotNull ResourceLocation getTextureLocation(@NotNull FungalCultistEntity entity) {
        return TEXTURE;
    }
}
