package com.fib.fib.miscellaneous.turret.module;

import com.fib.fib.init.entity.custom.AbstractTurretEntity;
import com.fib.fib.miscellaneous.turret.TurretItems;
import com.fib.fib.miscellaneous.turret.TurretRuleTree;
import com.fib.fib.miscellaneous.turret.TurretSmartChip;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

import javax.annotation.Nullable;

/**
 * 炮塔索敌策略、友方保护与弹道遮挡判定组件。
 */
public final class TurretTargetingEngine {

    private TurretTargetingEngine() {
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
}
