package com.fib.fib.client.render.entity;

import com.fib.fib.client.model.TurretModel;
import com.fib.fib.init.entity.custom.AbstractTurretEntity;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import software.bernie.geckolib.renderer.GeoEntityRenderer;

/**
 * 炮塔渲染器。
 *
 * <p><b>不要重写 {@code applyRotations}</b> —— 模型朝 −Z，与 MC 原版 mob 约定一致，
 * 默认的 {@code Ry(180 − yaw)} 正好正确（规格 §3.1 / §9.1）。
 * 瞄准转向由骨骼 {@code 旋转平台} / {@code 炮塔} 承担，见 {@link TurretModel}。</p>
 */
public class TurretRenderer extends GeoEntityRenderer<AbstractTurretEntity> {

    public TurretRenderer(EntityRendererProvider.Context context) {
        super(context, new TurretModel());
        this.shadowRadius = 0.9F;
    }
}
