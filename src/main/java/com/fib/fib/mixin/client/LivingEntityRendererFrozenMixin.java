package com.fib.fib.mixin.client;

import com.fib.fib.init.effect.ModEffects;
import net.minecraft.client.model.EntityModel;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.entity.LivingEntityRenderer;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.LivingEntity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * 当生物处于 {@link ModEffects#FROZEN_SOLID} 寒冰封冻状态时，将其渲染纹理替换为冰块纹理。
 */
@Mixin(LivingEntityRenderer.class)
public abstract class LivingEntityRendererFrozenMixin<T extends LivingEntity, M extends EntityModel<T>> {

    @Unique
    private static final ResourceLocation FIB$FROZEN_ICE_TEXTURE =
            new ResourceLocation("minecraft", "textures/block/packed_ice.png");

    @Inject(method = "getRenderType", at = @At("HEAD"), cancellable = true)
    private void fib$replaceTextureWithIce(T entity, boolean bodyVisible, boolean translucent, boolean glowing,
                                           CallbackInfoReturnable<RenderType> cir) {
        if (bodyVisible && entity != null && entity.hasEffect(ModEffects.FROZEN_SOLID.get())) {
            cir.setReturnValue(RenderType.entityCutoutNoCull(FIB$FROZEN_ICE_TEXTURE));
        }
    }
}
