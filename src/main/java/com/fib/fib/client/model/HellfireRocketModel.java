package com.fib.fib.client.model;

import com.fib.fib.FIBMod;
import com.fib.fib.init.entity.custom.TurretTracerEntity;
import net.minecraft.resources.ResourceLocation;
import software.bernie.geckolib.model.GeoModel;

/**
 * 防空火箭弹模型（{@code hellfire_rocket.geo.json}）。
 *
 * <h2>为什么单独一个模型类</h2>
 * <p>曳光弹（机炮子弹）是一条发光条，用不着 geo；
 * 但火箭弹应该有实体模型 —— 美术交付的 {@code hellfire_rocket.png}
 * 一直没被引用，就是因为在渲染器里没有对应的 GeoModel。</p>
 *
 * <h2>模型朝向</h2>
 * <p>geo 里弹头在 <b>−Z</b>（z ≈ −6.1）、尾喷口在 <b>+Z</b>（z ≈ +6.22），
 * 与 MC 「前方 = −Z」的约定一致，所以姿态只需要按速度向量做
 * {@code Ry(yaw) · Rx(-pitch)} 对齐，不需要额外翻转。</p>
 *
 * <h2>模型原点</h2>
 * <p>各骨骼 pivot 的 y 都是 2（模型单位），即弹体轴线位于 y = 2/16 处。
 * 渲染时需要把整体下移 {@code 2/16} 格，才能让弹体轴线与实体坐标重合。</p>
 */
public class HellfireRocketModel extends GeoModel<TurretTracerEntity> {

    private static final ResourceLocation MODEL = new ResourceLocation(FIBMod.MOD_ID,
            "geo/entity/hellfire/hellfire_rocket.geo.json");
    private static final ResourceLocation TEXTURE = new ResourceLocation(FIBMod.MOD_ID,
            "textures/entity/hellfire/hellfire_rocket.png");
    /** 空动画表（GeckoLib 要求资源存在，否则重载时会报错）。 */
    private static final ResourceLocation ANIMATION = new ResourceLocation(FIBMod.MOD_ID,
            "animations/placeholder.animation.json");

    /** 弹体轴线相对模型原点的偏移（格）：pivot y = 2 / 16。 */
    public static final float AXIS_OFFSET_Y = 2.0F / 16.0F;

    @Override
    public ResourceLocation getModelResource(TurretTracerEntity animatable) {
        return MODEL;
    }

    @Override
    public ResourceLocation getTextureResource(TurretTracerEntity animatable) {
        return TEXTURE;
    }

    @Override
    public ResourceLocation getAnimationResource(TurretTracerEntity animatable) {
        return ANIMATION;
    }
}
