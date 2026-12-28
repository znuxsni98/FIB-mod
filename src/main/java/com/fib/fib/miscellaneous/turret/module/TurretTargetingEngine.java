package com.fib.fib.miscellaneous.turret.module;

import com.fib.fib.init.entity.custom.AbstractTurretEntity;
import com.fib.fib.miscellaneous.turret.TurretFireLease;
import com.fib.fib.miscellaneous.turret.TurretItems;
import com.fib.fib.miscellaneous.turret.TurretRuleTree;
import com.fib.fib.miscellaneous.turret.TurretSmartChip;
import com.fib.fib.miscellaneous.turret.TurretSpatialCache;
import com.fib.fib.miscellaneous.turret.TurretTargetMark;
import com.fib.fib.miscellaneous.turret.TurretWeaponId;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.monster.Creeper;
import net.minecraft.world.entity.monster.Enemy;
import net.minecraft.world.entity.monster.Monster;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * 炮塔索敌评分、扇区探测、目标有效性校验、友方保护与弹道遮挡判定组件。
 */
public final class TurretTargetingEngine {

    private static final double DETECT_VERTICAL_RANGE = 128.0D;
    private static final double LEASED_TARGET_PENALTY = 32.0D;
    /** 「贴近放置者」的判定半径（格）。6 格 ≈ 近战距离的两倍。 */
    private static final double ATTACKING_OWNER_RANGE = 6.0D;

    private record ScoredTarget(LivingEntity entity, double score) {
    }

    private TurretTargetingEngine() {
    }

    /** 扇区 + 全向近感圈探测、智能评分、友伤避让与前 32 候选视线筛选。 */
    @Nullable
    public static LivingEntity findTargetInSector(AbstractTurretEntity turret,
                                                  ServerLevel level,
                                                  TurretWeaponId weapon,
                                                  Map<UUID, Long> abandonedTargets) {
        double sectorR = weapon.sectorRadius * turret.sectorRadiusMultiplier();
        double detectR = weapon.detectRadius * turret.detectRadiusMultiplier();
        double r = Math.max(sectorR, detectR);

        double vy = Math.min(r, DETECT_VERTICAL_RANGE);
        Vec3 selfPos = turret.position();
        double maxXZ2 = r * r;
        List<LivingEntity> rawNearby = TurretSpatialCache.queryLiving(
                level, selfPos.x, selfPos.y, selfPos.z, r, vy);
        List<LivingEntity> candidates = new ArrayList<>();
        for (LivingEntity e : rawNearby) {
            if (!e.isAlive() || e.isSpectator()) continue;
            double dx = e.getX() - selfPos.x;
            double dz = e.getZ() - selfPos.z;
            if (dx * dx + dz * dz > maxXZ2) continue;
            if (Math.abs(e.getY() - selfPos.y) > vy) continue;
            if (turret.isHostileToTurretPublic(e)) {
                candidates.add(e);
            }
        }

        boolean smart = turret.hasSmartModule();
        Player owner = turret.getOwner();
        double minR = turret.effectiveMinRangePublic(weapon);
        double maxR = turret.effectiveDamageRangePublic(weapon);

        List<ScoredTarget> scored = new ArrayList<>();
        long nowTickForAbandon = level.getGameTime();
        if (!abandonedTargets.isEmpty()) {
            abandonedTargets.entrySet().removeIf(en -> nowTickForAbandon >= en.getValue());
        }
        Vec3 muzzle = turret.muzzlePositionPublic();
        for (LivingEntity e : candidates) {
            double d2 = e.distanceToSqr(turret);
            boolean near = d2 <= detectR * detectR;
            boolean sector = d2 <= sectorR * sectorR && inSectorFromBase(turret, e, weapon);
            if (!near && !sector) {
                continue;
            }
            Long abandonUntil = abandonedTargets.get(e.getUUID());
            if (abandonUntil != null && nowTickForAbandon < abandonUntil) {
                continue;
            }
            double score = smart
                    ? TurretSmartChip.targetScore(e, selfPos, owner, turret.isAntiAirProfilePublic())
                    : d2;
            int blPrio = getBlacklistPriority(turret, e);
            if (blPrio > 0) {
                score -= blPrio * 10_000.0D;
            }
            if (isLineOfFireBlockedByProtectedFriendly(turret, level, muzzle, e.getEyePosition(), e, 2, 0.0D)) {
                score += 50_000.0D;
            }
            if (smart && turret.getSettings().isNetworkShare()
                    && TurretFireLease.shouldDeprioritize(level, turret.getUUID(), e)) {
                score += LEASED_TARGET_PENALTY;
            }
            scored.add(new ScoredTarget(e, score));
        }

        if (scored.isEmpty()) {
            return null;
        }
        scored.sort(Comparator.comparingDouble(t -> t.score));

        LivingEntity bestFireable = null;
        LivingEntity bestVisibleTrack = null;
        int losChecked = 0;
        double blastR = (weapon == TurretWeaponId.ROCKET || turret.getAmmoType().explosive) ? 3.0D : 0.0D;
        for (ScoredTarget t : scored) {
            LivingEntity e = t.entity;
            if (losChecked >= 32) {
                break;
            }
            losChecked++;
            Vec3 eye = e.getEyePosition();
            if (!turret.isReachablePitchPublic(weapon, eye)
                    && !turret.isReachablePitchPublic(weapon, e.getBoundingBox().getCenter())) {
                continue;
            }
            if (!turret.hasClearShotToEntityPublic(level, e, eye)) {
                continue;
            }
            if (isLineOfFireBlockedByProtectedFriendly(turret, level, muzzle, eye, e, 3, blastR)) {
                continue;
            }
            double dist = muzzle.distanceTo(eye);
            if (dist >= minR && dist <= maxR) {
                bestFireable = e;
                break;
            }
            if (bestVisibleTrack == null) {
                bestVisibleTrack = e;
            }
        }

        if (smart) {
            long now = level.getGameTime();
            List<TurretTargetMark.Mark> marks = new ArrayList<>(scored.size());
            for (ScoredTarget t : scored) {
                marks.add(new TurretTargetMark.Mark(t.entity.getUUID(), t.score, now));
            }
            TurretTargetMark.mark(turret.getUUID(), marks);
        }

        return bestFireable != null ? bestFireable : bestVisibleTrack;
    }

    public static boolean inSectorFromBase(AbstractTurretEntity turret, LivingEntity e, TurretWeaponId weapon) {
        Vec3 toTarget = e.position().subtract(turret.position()).normalize();
        double yawRad = Math.toRadians(turret.getYRot());
        Vec3 forward = new Vec3(-Math.sin(yawRad), 0.0D, Math.cos(yawRad)).normalize();
        Vec3 toFlat = new Vec3(toTarget.x, 0.0D, toTarget.z);
        if (toFlat.lengthSqr() < 1e-6D) {
            return true;
        }
        return forward.dot(toFlat.normalize())
                >= Math.cos(Math.toRadians(weapon.sectorHalfAngleDeg));
    }

    public static boolean isTargetValid(AbstractTurretEntity turret, LivingEntity e, TurretWeaponId weapon) {
        if (!e.isAlive() || e.isSpectator()) {
            return false;
        }
        if (!turret.isHostileToTurretPublic(e)) {
            return false;
        }
        double d2 = e.distanceToSqr(turret);
        double far = Math.max(
                weapon.sectorRadius * turret.sectorRadiusMultiplier(),
                weapon.detectRadius * turret.detectRadiusMultiplier());
        return d2 <= far * far;
    }

    public static boolean shouldPreferCoalBallFor(AbstractTurretEntity turret, @Nullable LivingEntity target) {
        boolean hasCoal = TurretItems.hasCoalBall(turret.getInventory(), AbstractTurretEntity.SLOT_AMMO_START);
        if (!hasCoal) return false;
        if (target == null) return true;
        double dist = turret.position().distanceTo(target.position());
        double speed = target.getDeltaMovement().horizontalDistance();
        return dist <= 36.0D && speed < 0.35D && target.onGround();
    }

    public static boolean isFlameAutoTargetAllowed(AbstractTurretEntity turret, @Nullable LivingEntity e) {
        if (e == null || !e.isAlive()) return false;
        return turret.isHostileToTurretPublic(e) && canAutoDamageEntity(turret, e);
    }

    public static int getBlacklistPriority(AbstractTurretEntity turret, @Nullable Entity e) {
        if (e == null || !(turret.level() instanceof ServerLevel sl)) return 0;
        var radioMaster = TurretNetworkSyncModule.resolveRadioMasterTree(turret, sl);
        return TurretRuleTree.evaluateBlacklistPriorityWithPolicy(
                e, turret.getListPolicy(), radioMaster, turret.getRuleTree());
    }

    public static int getFriendlyProtectionLevel(AbstractTurretEntity turret, @Nullable Entity e) {
        if (e == null || e == turret) return 0;
        if (turret.level() instanceof ServerLevel sl) {
            var radioMaster = TurretNetworkSyncModule.resolveRadioMasterTree(turret, sl);
            var decision = TurretRuleTree.evaluateWithPolicy(
                    e, turret.getListPolicy(), radioMaster, turret.getRuleTree());
            if (decision == TurretRuleTree.PolicyDecision.FORCE_ATTACK) {
                return 0;
            }
            if (decision == TurretRuleTree.PolicyDecision.FORCE_IGNORE) {
                int wl = TurretRuleTree.evaluateWhitelistLevelWithPolicy(
                        e, turret.getListPolicy(), radioMaster, turret.getRuleTree());
                return wl > 0 ? wl : 2;
            }
        }
        if (e instanceof Player p && turret.isPlayerBlacklisted(p)) return 0;
        if (turret.isEntityBlacklisted(e)) return 0;
        if (turret.isEntityWhitelisted(e)) return 2;
        if (e instanceof Player || e instanceof AbstractTurretEntity) return 2;
        if (e instanceof LivingEntity le && TurretSmartChip.isFriendly(le)) return 2;
        return 0;
    }

    public static boolean canAutoDamageEntity(AbstractTurretEntity turret, @Nullable Entity e) {
        return getFriendlyProtectionLevel(turret, e) < 2;
    }

    public static boolean isLineOfFireBlockedByProtectedFriendly(
            AbstractTurretEntity turret,
            ServerLevel level, Vec3 from, Vec3 to,
            @Nullable LivingEntity target,
            int minLevel, double explosionRadius) {
        AABB box = new AABB(from, to).inflate(explosionRadius + 1.5D);
        var list = level.getEntitiesOfClass(LivingEntity.class, box,
                e -> e.isAlive() && (Entity) e != turret && e != target && getFriendlyProtectionLevel(turret, e) >= minLevel);
        if (list.isEmpty()) return false;
        Vec3 ab = to.subtract(from);
        double len2 = ab.lengthSqr();
        for (LivingEntity e : list) {
            Vec3 center = e.getBoundingBox().getCenter();
            double segDist;
            if (len2 < 1.0E-9D) {
                segDist = center.distanceTo(from);
            } else {
                double t = Math.max(0.0D, Math.min(1.0D, center.subtract(from).dot(ab) / len2));
                segDist = center.distanceTo(from.add(ab.scale(t)));
            }
            if (segDist <= e.getBbWidth() * 0.5D + 0.45D) {
                return true;
            }
            if (explosionRadius > 0.0D && center.distanceTo(to) <= explosionRadius + e.getBbWidth() * 0.5D) {
                return true;
            }
        }
        return false;
    }

    /** 判定目标是否正在攻击、刚伤害过或贴近炮塔放置者。 */
    public static boolean isAttackingOwner(AbstractTurretEntity turret, LivingEntity e) {
        Player owner = turret.getOwner();
        if (owner == null || !owner.isAlive()) {
            return false;
        }
        if (!(e instanceof Mob mob)) {
            return false;
        }
        LivingEntity tgt = mob.getTarget();
        if (tgt != null && tgt.getUUID().equals(owner.getUUID())) {
            return true;
        }
        LivingEntity attacker = owner.getLastHurtByMob();
        if (attacker != null && attacker.getUUID().equals(mob.getUUID())) {
            return true;
        }
        if (mob.distanceToSqr(owner) <= ATTACKING_OWNER_RANGE * ATTACKING_OWNER_RANGE) {
            return mob instanceof Enemy || mob instanceof Monster;
        }
        return false;
    }

    /** 炮塔敌对判定（投掷物优先 → 可击杀检查 → 苦力怕豁免 → 电台/本地规则树仲裁 → 黑白名单 → IFF → 护主 → 敌对生物）。 */
    public static boolean isHostileToTurret(AbstractTurretEntity turret, Entity e) {
        // 敌方投掷物（核弹/肉瘤榴弹）最高优先级，绕过血量检查
        if (e instanceof LivingEntity le && TurretSmartChip.isHostileProjectile(le)) {
            return true;
        }
        // 排除不可击杀部位与技术实体
        if (e instanceof LivingEntity le0 && !TurretSmartChip.isKillableTarget(le0)) {
            return false;
        }
        // 苦力怕不攻击
        if (e instanceof Creeper) {
            return false;
        }
        // v4 电台总表 + 5 档名单策略仲裁
        if (turret.level() instanceof ServerLevel sl) {
            TurretRuleTree radioMaster = TurretNetworkSyncModule.resolveRadioMasterTree(turret, sl);
            var decision = TurretRuleTree.evaluateWithPolicy(
                    e, turret.getListPolicy(), radioMaster, turret.getRuleTree());
            if (decision == TurretRuleTree.PolicyDecision.FORCE_ATTACK) {
                return true;
            }
            if (decision == TurretRuleTree.PolicyDecision.FORCE_IGNORE) {
                return false;
            }
        }
        // 黑名单玩家
        if (e instanceof Player p) {
            return turret.isPlayerBlacklisted(p);
        }
        // 实体类型黑白名单（黑名单优先于白名单）
        if (turret.isEntityBlacklisted(e)) {
            return true;
        }
        if (turret.isEntityWhitelisted(e)) {
            return false;
        }
        // IFF 友方白名单（需智能芯片）
        if (turret.hasSmartModule() && e instanceof LivingEntity le && TurretSmartChip.isFriendly(le)) {
            return false;
        }
        // 正在攻击放置者
        if (e instanceof LivingEntity le2 && turret.isAttackingOwnerPublic(le2)) {
            return true;
        }
        // 敌对生物兜底
        return e instanceof Enemy || e instanceof Monster;
    }
}
