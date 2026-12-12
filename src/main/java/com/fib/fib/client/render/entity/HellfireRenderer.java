package com.fib.fib.client.render.entity;

import com.fib.fib.client.model.HellfireModel;
import com.fib.fib.init.entity.custom.HellfireTurretEntity;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import software.bernie.geckolib.renderer.GeoEntityRenderer;

/**
 * 盖特地狱火防空机炮渲染器。
 *
 * <p>与 {@code TurretRenderer} 同理：<b>不覆写 {@code applyRotations}</b>。
 * 炮塔朝向完全由骨骼（{@code 炮塔} / {@code 俯仰}）承担。</p>
 *
 * <p>动画控制器不在这里注册 —— GeckoLib 的控制器属于
 * <b>实体</b>（{@code Animatable#registerControllers}），见
 * {@link HellfireTurretEntity#registerControllers}。</p>
 */
public class HellfireRenderer extends GeoEntityRenderer<HellfireTurretEntity> {

    public HellfireRenderer(EntityRendererProvider.Context context) {
        super(context, new HellfireModel());
        this.shadowRadius = 1.2F;
    }

    @Override
    public void preRender(com.mojang.blaze3d.vertex.PoseStack poseStack,
                          HellfireTurretEntity animatable,
                          software.bernie.geckolib.cache.object.BakedGeoModel model,
                          net.minecraft.client.renderer.MultiBufferSource bufferSource,
                          com.mojang.blaze3d.vertex.VertexConsumer buffer,
                          boolean isReRender, float partialTick, int packedLight, int packedOverlay,
                          float red, float green, float blue, float alpha) {
        super.preRender(poseStack, animatable, model, bufferSource, buffer, isReRender,
                partialTick, packedLight, packedOverlay, red, green, blue, alpha);
        if (this.model instanceof HellfireModel hm) {
            hm.applyBoneTransformsDirect(animatable, model, partialTick);
        }
    }
}