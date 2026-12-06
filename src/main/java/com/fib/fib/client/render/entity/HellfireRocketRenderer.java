package com.fib.fib.client.render.entity;

import com.fib.fib.client.model.HellfireRocketModel;
import com.fib.fib.init.entity.custom.TurretTracerEntity;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.math.Axis;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.util.Mth;
import net.minecraft.world.phys.Vec3;
import software.bernie.geckolib.cache.object.BakedGeoModel;
import software.bernie.geckolib.renderer.GeoEntityRenderer;

/**
 * 火箭弹渲染器（走 {@code hellfire_rocket.geo.json} 模型）。
 *
 * <h2>为什么需要它</h2>
 * <p>曳光弹渲染器（{@link TurretTracerRenderer}）画的是「发光条」，
 * 适合机炮子弹；但火箭弹有 29 KB 的完整模型和贴图，
 * 美术交付后一直<b>没有任何代码引用</b> —— 就是因为缺这个渲染器。</p>
 *
 * <h2>姿态</h2>
 * <p>模型弹头朝 −Z（MC 的前方约定），所以按速度向量直接算 yaw / pitch：</p>
 * <pre>
 *   yaw   = atan2(-vx, vz)
 *   pitch = -asin(vy / |v|)
 * </pre>
 * <p>然后 {@code Ry(-yaw)} 再 {@code Rx(-pitch)}，与实体/投射物的标准约定一致。
 * GeckoLib 的 {@code applyRotations} 会额外乘一个 {@code Ry(180 - rotationYaw)}
 * 且 rotationYaw 对非 LivingEntity 恒为 0 —— 所以这里<b>必须接管</b>，
 * 不调用 super。</p>
 */
public class HellfireRocketRenderer extends GeoEntityRenderer<TurretTracerEntity> {

    public HellfireRocketRenderer(EntityRendererProvider.Context context) {
        super(context, new HellfireRocketModel());
        this.shadowRadius = 0.15F;
    }

    /** 完全接管旋转：父类会乘 {@code Ry(180 - rotationYaw)}，那会让朝向不可控。 */
    @Override
    protected void applyRotations(TurretTracerEntity animatable, PoseStack poseStack,
                                  float ageInTicks, float rotationYaw, float partialTick) {
        Vec3 vel = animatable.getDeltaMovement();
        double speed = vel.length();
        if (speed < 1.0E-5D) {
            return;
        }
        float yaw = (float) Math.toDegrees(Math.atan2(-vel.x, vel.z));
        float pitch = (float) -Math.toDegrees(Math.asin(Mth.clamp(vel.y / speed, -1.0D, 1.0D)));
        poseStack.mulPose(Axis.YP.rotationDegrees(-yaw));
        poseStack.mulPose(Axis.XP.rotationDegrees(-pitch));
    }

    @Override
    public void preRender(PoseStack poseStack, TurretTracerEntity animatable, BakedGeoModel model,
                          MultiBufferSource bufferSource, VertexConsumer buffer, boolean isReRender,
                          float partialTick, int packedLight, int packedOverlay,
                          float red, float green, float blue, float alpha) {
        super.preRender(poseStack, animatable, model, bufferSource, buffer, isReRender,
                partialTick, packedLight, packedOverlay, red, green, blue, alpha);
        // 弹体轴线在模型 y = 2/16，抬到实体原点高度
        poseStack.translate(0.0F, HellfireRocketModel.AXIS_OFFSET_Y, 0.0F);
    }

    /** 始终渲染（飞行速度极快，不该因视锥剔除闪断）。 */
    @Override
    public boolean shouldRender(TurretTracerEntity entity,
                                net.minecraft.client.renderer.culling.Frustum frustum,
                                double x, double y, double z) {
        return true;
    }
}
