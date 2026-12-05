package com.fib.fib.miscellaneous.turret;

import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.Vec3;

/**
 * 智能芯片的火控计算（设计稿 §4）。
 *
 * <p>把「需要数学/判断」的逻辑集中到这里，实体本身只负责调用，
 * 避免 {@code ModularTurretEntity} 继续膨胀。</p>
 *
 * <h2>六个能力（设计稿 §4 四合一 + 火力协同）</h2>
 * <table border="1">
 *   <caption>能力对照</caption>
 *   <tr><th>能力</th><th>实现位置</th></tr>
 *   <tr><td>自动索敌（探测全额）</td><td>{@code TurretModule.SMART} → 实体倍率</td></tr>
 *   <tr><td>弹道提前量</td><td>{@link #predictAimPoint}</td></tr>
 *   <tr><td>弱点瞄准（打头/暴露部位）</td><td>{@link #weakPointOf}</td></tr>
 *   <tr><td>来袭弹道预警</td><td>{@link #incomingThreat}</td></tr>
 *   <tr><td>IFF 敌我识别</td><td>{@link #isFriendly}</td></tr>
 *   <tr><td>火力协同（目标共享）</td><td>{@link TurretFireLease}</td></tr>
 * </table>
 */
public final class TurretSmartChip {

    private TurretSmartChip() {
    }

    // ==================================================================
    // 弹道提前量
    // ==================================================================

    /**
     * 预测弹道提前量。
     *
     * <p>迭代两轮：先用当前距离估飞行时间，再用预测点重算距离。
     * 单轮在高移动目标上会明显偏，两轮足够（误差 < 0.3 格）。</p>
     *
     * @param target    目标
     * @param muzzle    炮口位置
     * @param bulletSpeed 弹速（格/tick），越大提前量越小
     * @return 应当瞄准的点
     */
    public static Vec3 predictAimPoint(LivingEntity target, Vec3 muzzle, double bulletSpeed) {
        Vec3 eye = target.getEyePosition();
        if (bulletSpeed <= 0.01D) {
            return eye;
        }
        Vec3 vel = target.getDeltaMovement();
        Vec3 aim = eye;
        for (int i = 0; i < 2; i++) {
            double dist = muzzle.distanceTo(aim);
            double flight = dist / bulletSpeed;
            aim = eye.add(vel.scale(flight));
        }
        return aim;
    }

    /**
     * 各武器的近似弹速（格/tick）。
     *
     * <p>取自 TACZ 对应枪的 {@code ammo_speed} 量级，简化为常量。
     * 数值越大提前量越小；火箭弹明显慢，所以提前量最明显。</p>
     */
    public static double bulletSpeedOf(TurretWeaponId weapon) {
        return switch (weapon) {
            case GATLING -> 6.0D;    // 340 m/s 量级
            case RIFLE -> 6.5D;
            case HEAVY -> 8.0D;      // 大口径高初速
            case ROCKET -> 1.6D;     // 火箭弹明显慢
            case FLAME -> 1.2D;      // 火焰喷射
        };
    }

    // ==================================================================
    // 弱点瞄准
    // ==================================================================

    /**
     * 目标身上的「弱点」位置（优先头部/上半身）。
     *
     * <p>打头伤害更高、也更容易打断施法。用身高比例 0.85 处近似头部，
     * 比 {@code getEyePosition()} 略低，避免高个子目标瞄到脑门上方打空。</p>
     */
    public static Vec3 weakPointOf(LivingEntity target) {
        double h = target.getBbHeight();
        return new Vec3(target.getX(), target.getY() + h * 0.85D, target.getZ());
    }

    // ==================================================================
    // 来袭弹道预警
    // ==================================================================

    /**
     * 是否有飞来的投射物正在接近。
     *
     * <p>炮塔本身不能闪避（固定建筑），所以「预警」的价值在于<b>提前转向</b>
     * ——把云台转向威胁来向，等敌人露面立刻开火，而不是从背后慢慢转过来。</p>
     *
     * @param turret 炮塔位置
     * @param range  预警半径
     * @return 威胁来源方向（单位向量，水平）；无威胁返回 {@code null}
     */
    public static Vec3 incomingThreat(net.minecraft.server.level.ServerLevel level,
                                      Vec3 turret, double range) {
        var box = new net.minecraft.world.phys.AABB(turret, turret).inflate(range);
        var projectiles = level.getEntitiesOfClass(
                net.minecraft.world.entity.projectile.Projectile.class, box,
                p -> p.isAlive());

        Vec3 nearest = null;
        double best = Double.MAX_VALUE;
        for (var p : projectiles) {
            Vec3 toTurret = turret.subtract(p.position());
            double d = toTurret.length();
            if (d > range || d < 0.5D) {
                continue;
            }
            // 必须朝炮塔飞（速度与"炮塔-投射物"方向夹角 < 60°）
            Vec3 vel = p.getDeltaMovement();
            if (vel.lengthSqr() < 1e-6D) {
                continue;
            }
            if (vel.normalize().dot(toTurret.normalize()) < 0.5D) {
                continue;
            }
            if (d < best) {
                best = d;
                nearest = p.position();
            }
        }
        if (nearest == null) {
            return null;
        }
        Vec3 dir = turret.subtract(nearest);
        return new Vec3(dir.x, 0.0D, dir.z).normalize();
    }

    // ==================================================================
    // IFF 敌我识别
    // ==================================================================

    /**
     * 是否是我方（不该打）。
     *
     * <p>设计稿 §1 的顺序里，<b>白名单优先于 Enemy 判定</b>：
     * 即使某个实体同时是敌对生物，只要在白名单里就不打。
     * 目前白名单只包含「驯服给玩家的生物」与玩家本人，
     * 队伍判断留给后续（需要 scoreboard 集成）。</p>
     */
    public static boolean isFriendly(LivingEntity e) {
        if (e instanceof Player) {
            return true;
        }
        // 被玩家驯服的生物
        if (e instanceof net.minecraft.world.entity.TamableAnimal tame
                && tame.getOwnerUUID() != null) {
            return true;
        }
        return false;
    }

    /**
     * 目标优先级评分（越小越优先）。
     *
     * <p>设计稿 §5.4：<b>正在攻击玩家 &gt; 距离近 &gt; 血量低</b>。</p>
     */
    public static double targetScore(LivingEntity e, Vec3 turret, Player owner) {
        double score = e.position().distanceTo(turret);

        // 正在打玩家 → 大幅优先
        if (owner != null) {
            LivingEntity attacking = e instanceof net.minecraft.world.entity.Mob mob
                    ? mob.getTarget() : null;
            if (attacking != null && attacking.getUUID().equals(owner.getUUID())) {
                score -= 1000.0D;
            }
        }
        // 血量低 → 略微优先（把"已残血的先解决"体现出来）
        score += e.getHealth() * 0.5D;
        return score;
    }
}
