package com.fib.fib.client.model;

import com.fib.fib.FIBMod;
import com.fib.fib.init.entity.custom.AbstractTurretEntity;
import com.fib.fib.miscellaneous.turret.TurretWeaponId;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;
import software.bernie.geckolib.core.animation.AnimationState;
import software.bernie.geckolib.model.GeoModel;

/**
 * 炮塔模型（方案 A：单 geo + 骨骼显隐）。
 *
 * <h2>三个可动骨骼</h2>
 * <table border="1">
 *   <caption>骨骼驱动</caption>
 *   <tr><th>骨骼</th><th>轴</th><th>驱动量</th></tr>
 *   <tr><td>{@code 旋转平台}</td><td>Y</td><td>瞄准偏航</td></tr>
 *   <tr><td>{@code 炮塔}</td><td>X</td><td>俯仰</td></tr>
 *   <tr><td>{@code 旋转}</td><td>Z</td><td>加特林自旋</td></tr>
 * </table>
 *
 * <h2>为什么偏航要减去实体 yaw</h2>
 * <p>GeckoLib 的 {@code GeoEntityRenderer.applyRotations} 默认会乘
 * {@code Ry(180 − entityYaw)}（本模型朝 −Z，与 MC 原版 mob 约定一致，
 * 所以<b>不要重写 applyRotations</b>）。</p>
 * <p>外层 {@code Ry(180 − yawBase)} × 骨骼局部 {@code Ry(θ)}
 * = {@code Ry(180 − yawBase + θ)}，要求它等于 {@code Ry(180 − yawAim)}，
 * 解得 <b>{@code θ = yawBase − yawAim}</b>。</p>
 *
 * <h2>为什么俯仰取负</h2>
 * <p>MC 的 pitch 正值表示向下，而 {@code Axis.XP.rotation(θ)} 的正角度把 −Z 前端抬起，
 * 所以 <b>{@code θ = −pitch}</b>。</p>
 *
 * <h2>为什么显隐必须在 setCustomAnimations 里做</h2>
 * <p>{@code BakedGeoModel} 是<b>全局缓存、所有实体共用</b>。若在 {@code tick()} 里改骨骼，
 * 所有同型号炮塔会一起抽风。{@code setCustomAnimations} 是每帧在动画之后调用的官方钩子。</p>
 */
public class TurretModel extends GeoModel<AbstractTurretEntity> {

    private static final ResourceLocation MODEL =
            new ResourceLocation(FIBMod.MOD_ID, "geo/entity/turret/turret.geo.json");
    private static final ResourceLocation TEXTURE =
            new ResourceLocation(FIBMod.MOD_ID, "textures/entity/turret/turret.png");
    private static final ResourceLocation ANIMATION =
            new ResourceLocation(FIBMod.MOD_ID, "animations/entity/turret.animation.json");

    /** 所有武器分支的根骨骼名（由 {@link TurretWeaponId} 统一提供，改名只动一处）。 */
    private static final String BONE_SHELL = "通用";
    private static final String BONE_YAW = "旋转平台";
    private static final String BONE_PITCH = "炮塔";
    private static final String BONE_SPIN = "旋转";

    @Override
    public ResourceLocation getModelResource(AbstractTurretEntity animatable) {
        return MODEL;
    }

    @Override
    public ResourceLocation getTextureResource(AbstractTurretEntity animatable) {
        return TEXTURE;
    }

    @Override
    public ResourceLocation getAnimationResource(AbstractTurretEntity animatable) {
        return ANIMATION;
    }

    @Override
    public void setCustomAnimations(AbstractTurretEntity animatable, long instanceId,
                                    AnimationState<AbstractTurretEntity> state) {
        super.setCustomAnimations(animatable, instanceId, state);

        // ---------- 1. 武器分支显隐 ----------
        TurretWeaponId equipped = animatable.getWeaponId();
        for (TurretWeaponId id : TurretWeaponId.values()) {
            boolean show = animatable.hasWeaponInSlot() && id == equipped;
            getBone(id.getMountBone()).ifPresent(b -> b.setHidden(!show));
        }
        // 通用外壳始终显示
        getBone(BONE_SHELL).ifPresent(b -> b.setHidden(false));

        // ---------- 2. 偏航（旋转平台） ----------
        //
        // ⚠ 这里必须直接用「-瞄准朝向」，**不能**再减 GeckoLib 那 180°，也不能减底座 yaw。
        //
        // 反汇编 GeoEntityRenderer.actuallyRender 确认：
        //   rotationYaw 这个局部量只在 `instanceof LivingEntity` 分支里被赋值，
        //   炮塔是 Entity 不是 LivingEntity，于是它保持初值 0
        //   （字节码：fconst_0; fstore 17）。
        //
        // 因此 applyRotations 里 `180f - rotationYaw` 对本实体**恒等于 180°**，
        // 与 getYRot() 完全无关。
        //
        // 世界空间要求：180 + θ == (180 - aimYaw)
        //   ⟹ θ = -aimYaw
        // 已数值验证：yawAim 取 0/45/90/135/180/-90 全部对上 viewVector。
        //
        // 用**插值后**的角度，否则 20Hz 同步 + 60fps 渲染会让骨骼一格一格跳。
        float partialTick = state.getPartialTick();
        float aimYaw = animatable.getAimYawInterpolated(partialTick);
        getBone(BONE_YAW).ifPresent(b ->
                b.setRotY((float) Math.toRadians(Mth.wrapDegrees(-aimYaw))));

        // ---------- 3. 俯仰（炮塔） ----------
        float aimPitch = animatable.getAimPitchInterpolated(partialTick);
        getBone(BONE_PITCH).ifPresent(b ->
                b.setRotX((float) -Math.toRadians(aimPitch)));

        // ---------- 4. 加特林自旋 ----------
        // 注意：加特林开火时由「加特林-旋转」动画驱动同一个骨骼的 Z 轴。
        // 动画优先级高于 setCustomAnimations，所以这里只在非加特林时兜底归零，
        // 避免上一次开火停在中间角度。
        if (equipped != TurretWeaponId.GATLING) {
            getBone(BONE_SPIN).ifPresent(b -> b.setRotZ(0.0F));
        }
    }

    /**
     * 供渲染器 {@code preRender} 每帧无条件调用：
     * 在模组包环境（Oculus/Iris 多 Pass 或 GeckoLib 跳过 {@code handleAnimations}）下，
     * 直接向当前 {@code BakedGeoModel} 写入偏航/俯仰与武器显隐，彻底避免炮塔卡死不转。
     */
    public void applyBoneTransformsDirect(AbstractTurretEntity animatable,
                                          software.bernie.geckolib.cache.object.BakedGeoModel model,
                                          float partialTick) {
        if (model == null) return;
        TurretWeaponId equipped = animatable.getWeaponId();
        for (TurretWeaponId id : TurretWeaponId.values()) {
            boolean show = animatable.hasWeaponInSlot() && id == equipped;
            model.getBone(id.getMountBone()).ifPresent(b -> b.setHidden(!show));
        }
        model.getBone(BONE_SHELL).ifPresent(b -> b.setHidden(false));
        float aimYaw = animatable.getAimYawInterpolated(partialTick);
        model.getBone(BONE_YAW).ifPresent(b ->
                b.setRotY((float) Math.toRadians(Mth.wrapDegrees(-aimYaw))));
        float aimPitch = animatable.getAimPitchInterpolated(partialTick);
        model.getBone(BONE_PITCH).ifPresent(b ->
                b.setRotX((float) -Math.toRadians(aimPitch)));
        if (equipped != TurretWeaponId.GATLING) {
            model.getBone(BONE_SPIN).ifPresent(b -> b.setRotZ(0.0F));
        }
    }
}
