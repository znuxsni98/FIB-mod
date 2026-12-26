package com.fib.fib.mixin.client;

import com.fib.fib.init.effect.ModEffects;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;
import software.bernie.geckolib.core.animatable.GeoAnimatable;
import software.bernie.geckolib.renderer.GeoEntityRenderer;

/**
 * 兼容 GeckoLib 生物：处于 {@link ModEffects#FROZEN_SOLID} 寒冰封冻状态时，将其模型纹理替换为冰块纹理。
 */
@Mixin(GeoEntityRenderer.class)
public abstract class GeoEntityRendererFrozenMixin<T extends Entity & GeoAnimatable> {

    @Unique
    private static final ResourceLocation FIB$FROZEN_ICE_TEXTURE =
            new ResourceLocation("minecraft", "textures/block/packed_ice.png");

    @Inject(
            method = "getTextureLocation(Lsoftware/bernie/geckolib/core/animatable/GeoAnimatable;)Lnet/minecraft/resources/ResourceLocation;",
            at = @At("HEAD"),
            cancellable = true,
            remap = false,
            require = 0
    )
    private void fib$replaceGeoTextureWithIce(GeoAnimatable animatable, CallbackInfoReturnable<ResourceLocation> cir) {
        if (animatable instanceof LivingEntity living && living.hasEffect(ModEffects.FROZEN_SOLID.get())) {
            cir.setReturnValue(FIB$FROZEN_ICE_TEXTURE);
        }
    }
}
