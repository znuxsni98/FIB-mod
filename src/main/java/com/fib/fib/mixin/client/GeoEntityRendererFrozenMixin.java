package com.fib.fib.mixin.client;

import com.fib.fib.init.effect.ModEffects;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.LivingEntity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;
import software.bernie.geckolib.core.animatable.GeoAnimatable;
import software.bernie.geckolib.model.GeoModel;
import software.bernie.geckolib.renderer.GeoRenderer;

/**
 * 兼容 GeckoLib 生物：处于 {@link ModEffects#FROZEN_SOLID} 寒冰封冻状态时，将其模型纹理替换为冰块纹理。
 * <p>注入非混淆的 {@link GeoModel#getTextureResource(GeoAnimatable, GeoRenderer)}，避免
 * {@code GeoEntityRenderer} 交叉泛型 {@code T extends Entity & GeoAnimatable} 与 SRG 重映射导致的 Mixin AP 找不到目标方法警告。</p>
 */
@Mixin(value = GeoModel.class, remap = false)
public abstract class GeoEntityRendererFrozenMixin {

    @Unique
    private static final ResourceLocation FIB$FROZEN_ICE_TEXTURE =
            new ResourceLocation("minecraft", "textures/block/packed_ice.png");

    @Inject(
            method = "getTextureResource(Lsoftware/bernie/geckolib/core/animatable/GeoAnimatable;Lsoftware/bernie/geckolib/renderer/GeoRenderer;)Lnet/minecraft/resources/ResourceLocation;",
            at = @At("HEAD"),
            cancellable = true,
            require = 0
    )
    private void fib$replaceGeoTextureWithIce(GeoAnimatable animatable, GeoRenderer<?> renderer,
                                              CallbackInfoReturnable<ResourceLocation> cir) {
        if (animatable instanceof LivingEntity living && living.hasEffect(ModEffects.FROZEN_SOLID.get())) {
            cir.setReturnValue(FIB$FROZEN_ICE_TEXTURE);
        }
    }
}
