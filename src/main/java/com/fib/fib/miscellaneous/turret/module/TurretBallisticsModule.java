package com.fib.fib.miscellaneous.turret.module;

import com.fib.fib.init.entity.custom.AbstractTurretEntity;
import com.fib.fib.miscellaneous.nuke.NukeBlockRules;
import com.fib.fib.miscellaneous.turret.TurretSmartChip;
import com.fib.fib.miscellaneous.turret.TurretWeaponId;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;

import javax.annotation.Nullable;
import java.util.UUID;

/**
 * 炮塔弹道提前量、视线穿透（LOS）与瞄准几何模块。
 *
 * <p>封装每个炮塔实例的目标速度 EMA 滤波器，并提供无状态的射线穿透、
 * 俯仰可达性、线性误差对准判定及角度逼近工具，保持 100% 行为等价。</p>
 */
public final class TurretBallisticsModule {

    /** 视线最多穿透几层玻璃。 */
    private static final int MAX_GLASS_LAYERS = 8;

    /** 吸附阈值（度）：误差小于它直接对准，避免高速转向在容差窗口两侧来回震荡。 */
    private static final float SNAP_DEG = 2.5F;

    /** 目标真实速度 EMA 追踪器状态（仅运行时，不参与 NBT 持久化）。 */
    private UUID trackedVelTargetId;
    private Vec3 trackedVelLastPos;
    private Vec3 trackedVelEma = Vec3.ZERO;
    private int trackedVelSamples;
    private int trackedVelLastTick = -1;

    /** 清空目标速度追踪器（失去目标或离线时调用）。 */
    public void resetTargetVelocityTracker() {
        this.trackedVelTargetId = null;
        this.trackedVelLastPos = null;
        this.trackedVelEma = Vec3.ZERO;
        this.trackedVelSamples = 0;
        this.trackedVelLastTick = -1;
    }

    /**
     * 每 tick 更新当前目标的真实位移速度（EMA 滤波）。
     *
     * <p>相比 {@code target.getDeltaMovement()}（受地面摩擦与伪重力畸变），
     * 用相邻 tick 位置差平滑得到的速度更能准确反映目标真实移动方向与速率。</p>
     */
    public void updateTargetVelocityTracker(int turretTickCount, @Nullable LivingEntity target) {
        if (target == null) {
            resetTargetVelocityTracker();
            return;
        }
        Vec3 curPos = target.position();
        UUID id = target.getUUID();
        if (!id.equals(this.trackedVelTargetId) || this.trackedVelLastPos == null
                || turretTickCount - this.trackedVelLastTick > 2) {
            this.trackedVelTargetId = id;
            this.trackedVelLastPos = curPos;
            this.trackedVelEma = TurretSmartChip.estimateTargetVelocity(target);
            this.trackedVelSamples = 1;
            this.trackedVelLastTick = turretTickCount;
            return;
        }
        int dt = turretTickCount - this.trackedVelLastTick;
        if (dt <= 0) {
            return;
        }
        Vec3 disp = curPos.subtract(this.trackedVelLastPos).scale(1.0D / dt);
        if (target.onGround()) {
            disp = new Vec3(disp.x, 0.0D, disp.z);
        }
        this.trackedVelLastPos = curPos;
        this.trackedVelLastTick = turretTickCount;
        // 瞬移或拉回导致的超大跳变不污染滤波器
        if (disp.lengthSqr() > 9.0D) {
            return;
        }
        double alpha = this.trackedVelSamples < 3 ? 0.6D : 0.35D;
        this.trackedVelEma = this.trackedVelEma.scale(1.0D - alpha).add(disp.scale(alpha));
        if (this.trackedVelEma.lengthSqr() < 1.0E-6D) {
            this.trackedVelEma = Vec3.ZERO;
        }
        this.trackedVelSamples++;
    }

    /** 获取当前目标滤波后的真实速度（格/tick）；未命中追踪缓存时回落到实时位移估算。 */
    public Vec3 getTrackedTargetVelocity(int turretTickCount, @Nullable LivingEntity target) {
        if (target == null) {
            return Vec3.ZERO;
        }
        if (target.getUUID().equals(this.trackedVelTargetId)
                && turretTickCount - this.trackedVelLastTick <= 2) {
            return this.trackedVelEma;
        }
        return TurretSmartChip.estimateTargetVelocity(target);
    }

    /** 计算默认交战瞄准点（安装智能模块时启用弱点与提前量解算）。 */
    public Vec3 computeCombatAimPoint(AbstractTurretEntity turret, LivingEntity target,
                                      Vec3 muzzle, TurretWeaponId weapon) {
        if (!turret.hasSmartModule()) {
            return target.getEyePosition();
        }
        Vec3 targetVel = turret.getTrackedTargetVelocityPublic(target);
        // 静止死区：0.015 格/tick（平方 0.000225）
        if (targetVel.lengthSqr() < 0.000225D) {
            return TurretSmartChip.weakPointOf(target);
        }
        double bulletSpeed = TurretSmartChip.bulletSpeedOf(weapon);
        return TurretSmartChip.predictAimPoint(target, targetVel, muzzle, bulletSpeed);
    }

    /** 目标点是否处于本炮塔机械俯仰角可达范围内（误差 <= 8°）。 */
    public static boolean isReachablePitch(AbstractTurretEntity turret, TurretWeaponId weapon, Vec3 aimPoint) {
        float rawPitch = pitchTo(turret.getPitchAxisPositionPublic(), aimPoint);
        float clamped = turret.clampAimPitchPublic(weapon, rawPitch);
        return Math.abs(rawPitch - clamped) <= 8.0F;
    }

    /**
     * 对生物目标做宽容视线检查：先测瞄准点，若被树叶/屋檐等遮挡再测包围盒中心，
     * 避免大体型目标头部被轻微遮挡时误判为完全不可达。
     */
    public static boolean hasClearShotToEntity(AbstractTurretEntity turret, ServerLevel level,
                                               LivingEntity target, Vec3 aimPoint) {
        if (hasClearShot(turret, level, aimPoint, 0)) {
            return true;
        }
        Vec3 center = target.getBoundingBox().getCenter();
        if (center.distanceToSqr(aimPoint) > 0.04D && hasClearShot(turret, level, center, 0)) {
            return true;
        }
        return false;
    }

    /** 带穿透层数的视线检测（从固定俯仰轴心出发，避免随枪管摆动抖动）。 */
    public static boolean hasClearShot(AbstractTurretEntity turret, ServerLevel level,
                                       Vec3 aimPoint, int piercedSoFar) {
        Vec3 from = turret.getPitchAxisPositionPublic();
        return raycastLos(turret, level, from, aimPoint, 0, piercedSoFar);
    }

    private static boolean raycastLos(AbstractTurretEntity turret, ServerLevel level,
                                      Vec3 cursor, Vec3 aimPoint,
                                      int glassLayers, int piercedSoFar) {
        if (glassLayers > MAX_GLASS_LAYERS) {
            return false;
        }
        BlockHitResult hit = level.clip(new ClipContext(
                cursor, aimPoint,
                ClipContext.Block.COLLIDER,
                ClipContext.Fluid.NONE,
                turret));

        if (hit.getType() == HitResult.Type.MISS) {
            return true;
        }
        var state = level.getBlockState(hit.getBlockPos());
        Vec3 dir = aimPoint.subtract(cursor).normalize();

        // 玻璃：不算阻挡，直接穿过去（不计入热成像的「一层」）
        if (NukeBlockRules.isFragileGlass(state)) {
            return raycastLos(turret, level, hit.getLocation().add(dir.scale(0.05D)),
                    aimPoint, glassLayers + 1, piercedSoFar);
        }

        // 实心墙：具备「炸墙」权限时允许穿透一层
        if (turret.canFireThroughWallPublic() && piercedSoFar < 1) {
            return raycastLos(turret, level, hit.getLocation().add(dir.scale(0.05D)),
                    aimPoint, glassLayers + 1, piercedSoFar + 1);
        }
        return false;
    }

    /**
     * 实际炮口是否已经指向该点（按线性偏差 <= 1.5 格换算角度容差）。
     */
    public static boolean isAlignedTo(AbstractTurretEntity turret, Vec3 point) {
        Vec3 muzzle = turret.muzzlePositionPublic();
        Vec3 toTarget = point.subtract(muzzle);
        double dist = toTarget.length();
        if (dist < 1e-4D) {
            return true;
        }
        Vec3 forward = viewVector(turret.getServerAimPitchPublic(), turret.getServerAimYawPublic()).normalize();
        double dot = forward.dot(toTarget.scale(1.0D / dist));
        final double linearTolerance = 1.5D;
        double ratio = Math.min(1.0D, linearTolerance / Math.max(dist, 0.5D));
        double cosTolerance = Math.sqrt(Math.max(0.0D, 1.0D - ratio * ratio));
        return dot >= cosTolerance;
    }

    /** 与 {@code Entity.calculateViewVector} 同式。 */
    public static Vec3 viewVector(float pitch, float yaw) {
        float p = pitch * Mth.DEG_TO_RAD;
        float y = yaw * Mth.DEG_TO_RAD;
        return new Vec3(-Mth.sin(y) * Mth.cos(p), -Mth.sin(p), Mth.cos(y) * Mth.cos(p));
    }

    /** 以俯仰轴心为原点计算偏航角（MC 语义：0 = +Z，顺时针为正）。 */
    public static float yawTo(Vec3 axis, Vec3 point) {
        double dx = point.x - axis.x;
        double dz = point.z - axis.z;
        return (float) Math.toDegrees(Math.atan2(-dx, dz));
    }

    /** 以俯仰轴心为原点计算俯仰角（MC 语义：正 = 向下）。 */
    public static float pitchTo(Vec3 axis, Vec3 point) {
        double dx = point.x - axis.x;
        double dy = point.y - axis.y;
        double dz = point.z - axis.z;
        double horiz = Math.sqrt(dx * dx + dz * dz);
        return (float) -Math.toDegrees(Math.atan2(dy, horiz));
    }

    /** 偏航：误差小于 {@link #SNAP_DEG} 直接吸附，否则限速逼近。 */
    public static float snapOrApproachAngle(float current, float target, float speed) {
        float diff = Mth.wrapDegrees(target - current);
        if (Math.abs(diff) <= SNAP_DEG) {
            return Mth.wrapDegrees(target);
        }
        return Mth.wrapDegrees(current + Math.signum(diff) * speed);
    }

    /** 俯仰：误差小于 {@link #SNAP_DEG} 直接吸附，否则限速逼近。 */
    public static float snapOrApproach(float current, float target, float speed) {
        float diff = target - current;
        if (Math.abs(diff) <= SNAP_DEG) {
            return target;
        }
        return current + Math.signum(diff) * speed;
    }
}
