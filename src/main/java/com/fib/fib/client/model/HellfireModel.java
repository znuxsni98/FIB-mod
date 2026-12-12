package com.fib.fib.client.model;

import com.fib.fib.FIBMod;
import com.fib.fib.init.entity.custom.HellfireTurretEntity;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;
import software.bernie.geckolib.model.GeoModel;

/**
 * 盖特地狱火防空机炮的模型。
 *
 * <h2>骨骼分工（来自 {@code getter_hellfire_anti_aircraft_gun.geo.json} 实测）</h2>
 * <table border="1">
 *   <tr><th>骨骼</th><th>作用</th><th>驱动方式</th></tr>
 *   <tr><td>{@code 炮塔}</td><td>水平旋转（偏航）</td><td>代码：{@code -aimYaw}</td></tr>
 *   <tr><td>{@code 俯仰}</td><td>俯仰（−45~+90）</td><td>代码：{@code -aimPitch}</td></tr>
 *   <tr><td>{@code 搜索雷达}</td><td>雷达自转，有电 3 秒一圈</td><td>代码：{@code radarAngle}</td></tr>
 *   <tr><td>{@code 旋转} / {@code 旋转2}</td><td>双管自转</td><td><b>代码</b>（{@code barrelRoll} 角速度）</td></tr>
 * </table>
 *
 * <h2>为什么雷达用代码、自转也用代码</h2>
 * <p>雷达需要「断电停转 + 角度持久化」，动画做不到（只要播就一直转、且无法记住角度）。</p>
 * <p>自转原本用的是「机炮旋转1/2/3」三段动画，但切档必须
 * {@code forceAnimationReset()}，转管会<b>瞬间归零再重来</b>；
 * 停火时动画一停又是秒刹车。所以 2026-12-06 改成代码驱动的角速度模型：
 * 0.35 秒预热起转 → 1/2/3 档无级变速 → 停火阻尼滑行，永不跳回 0°。</p>
 * <p>两者<b>驱动不同骨骼、不同轴</b>，因此不会冲突。</p>
 */
public class HellfireModel extends GeoModel<HellfireTurretEntity> {

    private static final ResourceLocation MODEL =
            new ResourceLocation(FIBMod.MOD_ID, "geo/entity/hellfire/hellfire.geo.json");
    private static final ResourceLocation TEXTURE =
            new ResourceLocation(FIBMod.MOD_ID, "textures/entity/hellfire/hellfire.png");
    private static final ResourceLocation ANIMATION =
            new ResourceLocation(FIBMod.MOD_ID, "animations/entity/getter_hellfire.animation.json");

    /** 水平旋转骨骼。 */
    private static final String BONE_YAW = "炮塔";
    /** 俯仰骨骼。 */
    private static final String BONE_PITCH = "俯仰";
    /**
     * 雷达骨骼 —— <b>必须是「雷达天线」而不是「搜索雷达」</b>。
     *
     * <p>{@code 搜索雷达} 是整块雷达组件的父骨骼，它的子节点里包含
     * {@code 雷达基座环}（固定不动的底座环）与 {@code 雷达旋转轴鼓}。
     * 绑在父骨骼上会让<b>底座环连同固定桅杆一起转</b>，非常穿帮。</p>
     *
     * <p>真正该转的阵面枢纽是子骨骼 {@code 雷达天线}
     * （geo 实测 pivot = [-0.125, 28.6, 10.8]）。</p>
     */
    private static final String BONE_RADAR = "雷达天线";

    @Override
    public ResourceLocation getModelResource(HellfireTurretEntity animatable) {
        return MODEL;
    }

    @Override
    public ResourceLocation getTextureResource(HellfireTurretEntity animatable) {
        return TEXTURE;
    }

    @Override
    public ResourceLocation getAnimationResource(HellfireTurretEntity animatable) {
        return ANIMATION;
    }

    @Override
    public void setCustomAnimations(HellfireTurretEntity animatable,
                                    long instanceId,
                                    software.bernie.geckolib.core.animation.AnimationState<HellfireTurretEntity> state) {
        super.setCustomAnimations(animatable, instanceId, state);
        var model = getBakedModel(getModelResource(animatable));
        if (model == null) {
            return;
        }
        float partialTick = state.getPartialTick();

        // ---------- 偏航 ----------
        // 与模块化炮塔同理：GeckoLib 对非 LivingEntity 的 rotationYaw 恒为 0，
        // 所以这里直接用 -aimYaw，不要再减 getYRot()。
        float aimYaw = animatable.getAimYawInterpolated(partialTick);
        model.getBone(BONE_YAW).ifPresent(b ->
                b.setRotY((float) Math.toRadians(Mth.wrapDegrees(-aimYaw))));

        // ---------- 俯仰 ----------
        float aimPitch = animatable.getAimPitchInterpolated(partialTick);
        model.getBone(BONE_PITCH).ifPresent(b ->
                b.setRotX((float) -Math.toRadians(aimPitch)));

        // ---------- 雷达 ----------
        // 绕 Y 轴自转；没电时静止（角度由实体保存）。
        // 平滑推进已在实体客户端 tick() 里完成，这里只读插值结果。
        float radar = animatable.getRadarAngle(partialTick);
        model.getBone(BONE_RADAR).ifPresent(b ->
                b.setRotY((float) Math.toRadians(radar)));

        // ---------- 枪管自转（代码驱动，替代三段切档动画）----------
        //
        // 旧实现用「机炮旋转1/2/3」三段动画，切档时 forceAnimationReset()
        // 会让转管<b>瞬间归零再重来</b>（明显跳帧），停火时也秒刹车。
        // 现在改为角速度模型：0.35 秒预热 → 无级加速 → 停火阻尼滑行。
        float roll = animatable.getBarrelRoll(partialTick);
        model.getBone("旋转").ifPresent(b ->
                b.setRotZ((float) Math.toRadians(roll)));
        model.getBone("旋转2").ifPresent(b ->
                b.setRotZ((float) Math.toRadians(roll)));

        // ---------- 双管交替微后坐 ----------
        // bone2 / bone3 是左右枪管组的父骨骼，沿 −Z（枪管轴向）微退一点。
        //
        // 【两个必须注意的点】
        // 1) {@code GeoBone.setPosZ} 写的是<b>相对 pivot 的偏移量</b>，
        //    不是 pivot 的绝对值 —— 初始值就是 0。所以这里只能传「位移」，
        //    绝不能写成 geo 里的 pivot z（7.625），否则枪管会飞出去 0.48 格。
        // 2) 必须写绝对量，不能写 {@code setPosZ(getPosZ() + x)} ——
        //    一帧渲染多次时会累加，后坐会越叠越远（无限后退）。
        applyBoneTransformsDirect(animatable, model, partialTick);
    }

    /** 供渲染器 {@code preRender} 每帧无条件同步骨骼，避免模组包多 Pass 跳过动画导致炮塔不转。 */
    public void applyBoneTransformsDirect(HellfireTurretEntity animatable,
                                          software.bernie.geckolib.cache.object.BakedGeoModel model,
                                          float partialTick) {
        if (model == null) return;
        float aimYaw = animatable.getAimYawInterpolated(partialTick);
        model.getBone(BONE_YAW).ifPresent(b ->
                b.setRotY((float) Math.toRadians(Mth.wrapDegrees(-aimYaw))));
        float aimPitch = animatable.getAimPitchInterpolated(partialTick);
        model.getBone(BONE_PITCH).ifPresent(b ->
                b.setRotX((float) -Math.toRadians(aimPitch)));
        float radar = animatable.getRadarAngle(partialTick);
        model.getBone(BONE_RADAR).ifPresent(b ->
                b.setRotY((float) Math.toRadians(radar)));
        float roll = animatable.getBarrelRoll(partialTick);
        model.getBone("旋转").ifPresent(b ->
                b.setRotZ((float) Math.toRadians(roll)));
        model.getBone("旋转2").ifPresent(b ->
                b.setRotZ((float) Math.toRadians(roll)));
        float recoilL = animatable.getRecoilLeft(partialTick) * RECOIL_PIXELS;
        float recoilR = animatable.getRecoilRight(partialTick) * RECOIL_PIXELS;
        model.getBone("bone2").ifPresent(b -> b.setPosZ(recoilL));
        model.getBone("bone3").ifPresent(b -> b.setPosZ(recoilR));
    }

    /** 后坐位移幅度（模型单位，16 = 1 格，0.6 ≈ 1 厘米）。 */
    private static final float RECOIL_PIXELS = 0.6F;

    /** 当前阶段对应的动画名。 */
    public static String stageAnimation(int stage) {
        return switch (stage) {
            case 2 -> "机炮旋转2";
            case 3 -> "机炮旋转3";
            default -> "机炮旋转1";
        };
    }
}
