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
}