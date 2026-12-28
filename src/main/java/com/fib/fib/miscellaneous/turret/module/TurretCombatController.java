package com.fib.fib.miscellaneous.turret.module;

import com.fib.fib.init.entity.custom.AbstractTurretEntity;
import com.fib.fib.miscellaneous.turret.TurretFireLease;
import com.fib.fib.miscellaneous.turret.TurretState;
import com.fib.fib.miscellaneous.turret.TurretWeaponId;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.phys.Vec3;

import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

/**
 * 炮塔战斗状态机与目标切换控制器。
 *
 * <p>封装待机扫视（{@link #tickIdleSweep}）、交战跟踪瞄准与开火门控（{@link #tickCombat}）、
 * 不可射击目标放弃与快速切换（{@link #noteUnfireable} / {@link #trySwitchToDirectTarget}）
 * 及放弃冷却表，仅持有运行时状态，不参与 NBT 持久化。</p>
 */
public final class TurretCombatController {

    /** 待机扫视时定期做扇区索敌的周期（tick）。 */
    private static final int SECTOR_POLL_TICKS = 5;

    /** 放弃不可达目标后的冷却时长（tick，60 tick = 3 秒）。 */
    private static final int ABANDONED_COOLDOWN_TICKS = 60;

    /** 待机扫视计时器与目标偏航角。 */
    private int sweepTimer;
    private float sweepTargetYaw;

    /** 连续无法开火的 tick 计数。 */
    private int unfireableTicks;

    /** 被放弃的目标 UUID -> 冷却到期游戏刻，避免多不可达目标来回乒乓锁死。 */
    private final Map<UUID, Long> abandonedTargets = new HashMap<>();

    public Map<UUID, Long> getAbandonedTargets() {
        return this.abandonedTargets;
    }

    public void resetUnfireableTicks() {
        this.unfireableTicks = 0;
    }

    /** 该目标是否仍在「刚被放弃」的冷却期内。 */
    public boolean isAbandonedRecently(LivingEntity e, long now) {
        if (this.abandonedTargets.isEmpty()) {
            return false;
        }
        Long until = this.abandonedTargets.get(e.getUUID());
        if (until == null) {
            return false;
        }
        if (now >= until) {
            this.abandonedTargets.remove(e.getUUID());
            return false;
        }
        return true;
    }

    /** 待机扫视并按 {@link #SECTOR_POLL_TICKS} 周期做扇区目标探测。 */
    public void tickIdleSweep(AbstractTurretEntity turret, ServerLevel level, TurretWeaponId weapon) {
        turret.setStatePublic(TurretState.IDLE);

        float curYaw = turret.getServerAimYawPublic();
        float curPitch = turret.getServerAimPitchPublic();

        if (this.sweepTimer <= 0) {
            float delta = (turret.getRandom().nextFloat() * 2.0F - 1.0F) * 90.0F;
            this.sweepTargetYaw = curYaw + delta;
            this.sweepTimer = 40 + turret.getRandom().nextInt(60);
        }
        this.sweepTimer--;

        float speed = turret.effectiveYawSpeedPublic();
        float newYaw = TurretBallisticsModule.snapOrApproachAngle(curYaw, this.sweepTargetYaw, speed);
        float newPitch = TurretBallisticsModule.snapOrApproach(curPitch, 0.0F, speed);
        turret.setServerAimAndPushPublic(newYaw, newPitch);

        if (turret.tickCount % SECTOR_POLL_TICKS == 0) {
            LivingEntity found = turret.findTargetInSectorPublic(level, weapon);
            if (found != null) {
                turret.setTargetEntityPublic(found);
                this.sweepTimer = 0;
            }
        }
    }

    /** 交战主循环：更新速度追踪、预判转身、俯仰限位、射程/视线/弹药/过热门控及开火登记。 */
    public void tickCombat(AbstractTurretEntity turret, ServerLevel level,
                           TurretWeaponId weapon, LivingEntity target) {
        turret.updateTargetVelocityTrackerPublic(target);

        Vec3 muzzle = turret.muzzlePositionPublic();
        double dist = muzzle.distanceTo(target.getEyePosition());

        Vec3 aimPoint = turret.computeCombatAimPointPublic(target, muzzle, weapon);
        Vec3 axis = turret.getPitchAxisPositionPublic();

        float wantYaw = TurretBallisticsModule.yawTo(axis, aimPoint);
        float curYaw = turret.getServerAimYawPublic();
        float curPitch = turret.getServerAimPitchPublic();
        float speed = turret.effectiveYawSpeedPublic();

        // 预判转身：智能模块开启时按预计转向耗时外推目标位置
        if (turret.hasSmartModule() && turret.getTargetEntity() != null) {
            double leadDist = turret.position().distanceTo(aimPoint);
            float diff = Mth.wrapDegrees(wantYaw - curYaw);
            float turnTicks = Math.abs(diff) / Math.max(0.5F, speed);
            turnTicks = Mth.clamp(turnTicks, 0.0F, 10.0F);
            Vec3 vel = turret.getTrackedTargetVelocityPublic(turret.getTargetEntity());
            if (vel.lengthSqr() > 0.000225D) {
                Vec3 predicted = aimPoint.add(vel.scale(turnTicks));
                if (turret.position().distanceTo(predicted) <= leadDist + 8.0D) {
                    wantYaw = TurretBallisticsModule.yawTo(axis, predicted);
                }
            }
        }

        float wantPitch = turret.clampAimPitchPublic(weapon, TurretBallisticsModule.pitchTo(axis, aimPoint));

        float newYaw = TurretBallisticsModule.snapOrApproachAngle(curYaw, wantYaw, speed);
        float newPitch = TurretBallisticsModule.snapOrApproach(curPitch, wantPitch, speed);
        turret.setServerAimAndPushPublic(newYaw, newPitch);

        boolean aligned = TurretBallisticsModule.isAlignedTo(turret, aimPoint);

        // 距离判定
        if (dist > turret.effectiveDamageRangePublic(weapon) || dist < turret.effectiveMinRangePublic(weapon)) {
            turret.setStatePublic(TurretState.TRACK);
            if (!trySwitchToDirectTarget(turret, level, weapon, target)) {
                noteUnfireable(turret, level, true);
            }
            return;
        }
        // 机械俯仰死区判定
        if (!turret.isReachablePitchPublic(weapon, aimPoint)) {
            turret.setStatePublic(TurretState.TRACK);
            if (!trySwitchToDirectTarget(turret, level, weapon, target)) {
                noteUnfireable(turret, level, true);
            }
            return;
        }
        // 炮口对准判定
        if (!aligned) {
            turret.setStatePublic(TurretState.AIM);
            noteUnfireable(turret, level, false);
            return;
        }
        // 视线判定
        if (!turret.hasClearShotToEntityPublic(level, target, aimPoint)) {
            turret.setStatePublic(TurretState.TRACK);
            if (!trySwitchToDirectTarget(turret, level, weapon, target)) {
                noteUnfireable(turret, level, true);
            }
            return;
        }
        // 过热门控
        if (turret.shouldHoldFireForHeatPublic()) {
            turret.setStatePublic(TurretState.COOLDOWN);
            noteUnfireable(turret, level, false);
            return;
        }
        // 弹药门控（机炮弹药与火箭弹均为空才停火）
        boolean hasCannonAmmo = turret.hasAmmo();
        boolean hasRocketAmmo = turret.hasRocketAmmoForFirePublic();
        if (!hasCannonAmmo && !hasRocketAmmo) {
            turret.setStatePublic(TurretState.COOLDOWN);
            noteUnfireable(turret, level, false);
            return;
        }
        // 自动供弹硬直门控
        if (turret.isAutoFeedBusy()) {
            turret.setStatePublic(TurretState.COOLDOWN);
            return;
        }

        turret.setStatePublic(TurretState.ENGAGE);
        if (!turret.getSettings().isAutoFire()) {
            return;
        }
        boolean fired = turret.tryFirePublic(level, weapon, target);
        if (fired) {
            this.unfireableTicks = 0;
            if (turret.getSettings().isNetworkShare()) {
                int leaseTicks = Math.max(20, turret.shotsIntervalOfPublic(weapon) * 3);
                TurretFireLease.claimFired(level, turret.getUUID(), target, leaseTicks);
            }
        } else {
            noteUnfireable(turret, level, false);
        }
    }

    /**
     * 累计无法开火的 tick，达到上限后主动释放租约并把目标记入放弃冷却表。
     */
    public void noteUnfireable(AbstractTurretEntity turret, ServerLevel level, boolean fastAbandon) {
        this.unfireableTicks++;
        int limit = fastAbandon
                ? Math.min(20, TurretFireLease.RELEASE_AFTER_UNFIREABLE_TICKS)
                : TurretFireLease.RELEASE_AFTER_UNFIREABLE_TICKS;
        if (this.unfireableTicks >= limit) {
            LivingEntity tgt = turret.getTargetEntity();
            if (tgt != null) {
                TurretFireLease.release(turret.getUUID(), tgt);
                this.abandonedTargets.put(tgt.getUUID(), level.getGameTime() + ABANDONED_COOLDOWN_TICKS);
            }
            this.unfireableTicks = 0;
            turret.setTargetEntityPublic(null);
        }
    }

    /** 当当前目标被遮挡、超距或进入俯仰死区时，每 5 tick 尝试立刻切换至可直接射击的新目标。 */
    public boolean trySwitchToDirectTarget(AbstractTurretEntity turret, ServerLevel level,
                                           TurretWeaponId weapon, LivingEntity currentTarget) {
        if (this.unfireableTicks % 5 != 0) {
            return false;
        }
        LivingEntity alt = turret.findTargetInSectorPublic(level, weapon);
        if (alt != null && alt != currentTarget && canDirectlyEngage(turret, level, weapon, alt)) {
            TurretFireLease.release(turret.getUUID(), currentTarget);
            this.abandonedTargets.put(currentTarget.getUUID(), level.getGameTime() + ABANDONED_COOLDOWN_TICKS);
            turret.setTargetEntityPublic(alt);
            this.unfireableTicks = 0;
            turret.resetTargetVelocityTrackerPublic();
            return true;
        }
        return false;
    }

    /** 判断目标此刻是否在有效射程内、俯仰可达且视线通畅（可直接开火命中）。 */
    public boolean canDirectlyEngage(AbstractTurretEntity turret, ServerLevel level,
                                     TurretWeaponId weapon, LivingEntity e) {
        if (e == null || !e.isAlive()) {
            return false;
        }
        Vec3 muzzle = turret.muzzlePositionPublic();
        Vec3 eye = e.getEyePosition();
        double dist = muzzle.distanceTo(eye);
        if (dist > turret.effectiveDamageRangePublic(weapon) || dist < turret.effectiveMinRangePublic(weapon)) {
            return false;
        }
        if (!turret.isReachablePitchPublic(weapon, eye)
                && !turret.isReachablePitchPublic(weapon, e.getBoundingBox().getCenter())) {
            return false;
        }
        return turret.hasClearShotToEntityPublic(level, e, eye);
    }
}
