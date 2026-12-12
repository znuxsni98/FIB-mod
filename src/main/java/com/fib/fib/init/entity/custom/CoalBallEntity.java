package com.fib.fib.init.entity.custom;

import com.fib.fib.init.entity.ModEntities;
import com.fib.fib.init.item.ModItems;
import net.minecraft.core.particles.ItemParticleOption;
import net.minecraft.core.particles.ParticleOptions;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.projectile.ThrowableItemProjectile;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.EntityHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;

/**
 * 煤球弹投射物。
 *
 * <h2>关键修复说明</h2>
 * <ol>
 *   <li><b>客户端与服务端重力统一</b>：覆写 {@link #getGravity()} 返回 {@link #GRAVITY_PER_TICK}，
 *       移除旧版仅在服务端执行的 {@code tick()} 补偿，彻底消除客户端视觉狂掉、服务端实弹飘飞的脱节。</li>
 *   <li><b>精确离散阻力 + 重力联立弹道解算</b>：{@code ThrowableProjectile#tick()} 每 tick 先按当前速度位移，
 *       再执行 {@code v = v * 0.99F} 空气阻力与 {@code v.y -= getGravity()}。
 *       新增 {@link #solveBallisticIntercept} 一次联立求解飞行时间与出膛方向，误差压到 &lt; 0.001 格。</li>
 *   <li><b>范围伤害判定修正</b>：直接命中目标不再在同一 tick 重复吃范围伤害；
 *       其余目标改按爆点到碰撞箱最近距离判定，避免打中高大 Boss 上半身时因脚底超距而漏伤。</li>
 * </ol>
 */
public class CoalBallEntity extends ThrowableItemProjectile {

    /** 撞击伤害（作者指定 6 × 1.5 = 9）。 */
    public static final float IMPACT_DAMAGE = 9.0F;
    /** 范围伤害（作者指定 6 × 1.5 = 9）。 */
    public static final float SPLASH_DAMAGE = 9.0F;
    /** 范围半径（格）。作者指定 3。 */
    public static final float SPLASH_RADIUS = 4.5F;

    /** 手掷飞行速度（格/tick）。 */
    public static final double SHOOT_SPEED = 1.2D;

    /** 重力倍率（相对原版抛射物 0.03）。 */
    public static final double GRAVITY_SCALE = 0.12D;

    /** 每 tick 的重力量（格/tick²）。 */
    public static final double GRAVITY_PER_TICK = 0.03D * GRAVITY_SCALE;

    /** 炮塔发射煤球弹时的初速度（格/tick）。 */
    public static final double TURRET_SPEED = 2.2D;

    /** MC 原版 {@code ThrowableProjectile} 在空气中的每 tick 阻力系数。 */
    public static final double AIR_DRAG = 0.99D;

    /** 联立求解搜索的最大飞行 tick（约 7 秒，覆盖有效最大射程）。 */
    private static final int MAX_SOLVE_TICKS = 140;

    /** 记录本次直接命中的实体，避免同一 tick 的 {@link #splashDamage()} 重复判定。 */
    private Entity directHitEntity;

    /**
     * 联立弹道解：包含归一化发射方向、预测命中点与飞行时间（tick）。
     */
    public record BallisticSolution(Vec3 direction, Vec3 predictedImpact, double flightTicks) {
    }

    /**
     * 精确联立求解移动目标拦截弹道（含 MC 0.99 空气阻力 + 离散重力）。
     *
     * <h3>数学模型（与 MC 1.20.1 {@code ThrowableProjectile#tick()} 逐刻一致）</h3>
     * <pre>
     *   A(t) = (1 - k^t) / (1 - k)                // 初速累计位移系数 (k = 0.99)
     *   B(t) = g * (t - A(t)) / (1 - k)           // 重力累计下坠量
     *   v0(t) = ((P0 + Vt * t) - M + (0, B(t), 0)) / A(t)
     * </pre>
     * <p>寻找最小正飞行时间 {@code t} 使 {@code ||v0(t)|| == speed}（低伸平射解）。
     * 一次求解同时确定提前量、仰角与空气阻力补偿，不再出现「提前量与仰角各自为政」的偏差。</p>
     *
     * @param from      炮口位置
     * @param targetPos 目标当前瞄准点
     * @param targetVel 目标真实速度（格/tick）
     * @param speed     出膛初速（格/tick）
     * @param gravity   每 tick 重力（格/tick²）
     * @return 弹道解；若目标超出最大射程或初速非法则返回 {@code null}
     */
    public static BallisticSolution solveBallisticIntercept(Vec3 from, Vec3 targetPos, Vec3 targetVel,
                                                            double speed, double gravity) {
        if (speed <= 1.0E-4D) {
            return null;
        }
        Vec3 vel = targetVel == null ? Vec3.ZERO : targetVel;

        // 极近距离快速路径
        double initDist = from.distanceTo(targetPos);
        if (initDist < 0.25D) {
            Vec3 fallback = targetPos.subtract(from);
            Vec3 dir = fallback.lengthSqr() < 1.0E-8D ? new Vec3(0.0D, 0.0D, 1.0D) : fallback.normalize();
            return new BallisticSolution(dir, targetPos, 0.0D);
        }

        double lo = 0.25D;
        double fLo = requiredSpeed(from, targetPos, vel, lo, gravity) - speed;
        if (fLo <= 0.0D) {
            Vec3 req = requiredVelocity(from, targetPos, vel, lo, gravity);
            if (req.lengthSqr() < 1.0E-10D) {
                return null;
            }
            return new BallisticSolution(req.normalize(), targetPos.add(vel.scale(lo)), lo);
        }

        // 逐 tick 扫描找到首个可到达的时间区间 [lo, hi]（对应低伸弹道解）
        double hi = -1.0D;
        for (int step = 1; step <= MAX_SOLVE_TICKS; step++) {
            double t = step;
            double f = requiredSpeed(from, targetPos, vel, t, gravity) - speed;
            if (f <= 0.0D) {
                hi = t;
                break;
            }
            lo = t;
        }

        if (hi < 0.0D) {
            // 超出物理最大射程
            return null;
        }

        // 20 次二分把时间精度压到 ~1e-6 tick
        for (int i = 0; i < 20; i++) {
            double mid = 0.5D * (lo + hi);
            if (requiredSpeed(from, targetPos, vel, mid, gravity) - speed <= 0.0D) {
                hi = mid;
            } else {
                lo = mid;
            }
        }

        double tSol = 0.5D * (lo + hi);
        Vec3 v0 = requiredVelocity(from, targetPos, vel, tSol, gravity);
        if (v0.lengthSqr() < 1.0E-10D) {
            return null;
        }
        Vec3 impact = targetPos.add(vel.scale(tSol));
        return new BallisticSolution(v0.normalize(), impact, tSol);
    }

    private static double dragDisplacementFactor(double t) {
        return (1.0D - Math.pow(AIR_DRAG, t)) / (1.0D - AIR_DRAG);
    }

    private static double dragGravityDrop(double t, double gravity) {
        if (gravity <= 1.0E-9D) {
            return 0.0D;
        }
        double a = dragDisplacementFactor(t);
        return gravity * (t - a) / (1.0D - AIR_DRAG);
    }

    private static Vec3 requiredVelocity(Vec3 from, Vec3 targetPos, Vec3 targetVel,
                                         double t, double gravity) {
        double a = dragDisplacementFactor(t);
        double drop = dragGravityDrop(t, gravity);
        double dx = (targetPos.x + targetVel.x * t) - from.x;
        double dy = (targetPos.y + targetVel.y * t) - from.y + drop;
        double dz = (targetPos.z + targetVel.z * t) - from.z;
        return new Vec3(dx / a, dy / a, dz / a);
    }

    private static double requiredSpeed(Vec3 from, Vec3 targetPos, Vec3 targetVel,
                                        double t, double gravity) {
        return requiredVelocity(from, targetPos, targetVel, t, gravity).length();
    }

    /**
     * 解算「打中静止目标点所需的发射方向」（含空气阻力与重力）。
     *
     * @param from    炮口位置
     * @param to      瞄准点
     * @param speed   初速度（格/tick）
     * @param gravity 每 tick 重力（格/tick²）
     * @return 归一化的发射方向；射程不足时返回 {@code null}
     */
    public static Vec3 solveBallisticDirection(Vec3 from, Vec3 to,
                                               double speed, double gravity) {
        BallisticSolution sol = solveBallisticIntercept(from, to, Vec3.ZERO, speed, gravity);
        return sol == null ? null : sol.direction();
    }

    /**
     * 计算打中静止点所需的飞行 tick 数（保留旧签名兼容外部调用）。
     *
     * @return {@code [0]} 为飞行 tick 数；射程不足返回 {@code null}
     */
    public static double[] solveBallistic(Vec3 from, Vec3 to, double speed, double gravity) {
        BallisticSolution sol = solveBallisticIntercept(from, to, Vec3.ZERO, speed, gravity);
        return sol == null ? null : new double[]{sol.flightTicks()};
    }

    /** 设置发射者（保留显式公开包装）。 */
    @Override
    public void setOwner(Entity owner) {
        super.setOwner(owner);
    }

    public CoalBallEntity(EntityType<? extends CoalBallEntity> type, Level level) {
        super(type, level);
    }

    /** 任意实体作为发射者（含非 LivingEntity 的炮塔）。 */
    public CoalBallEntity(Level level, Entity shooter) {
        this(level, shooter.getX(), shooter.getEyeY() - 0.1D, shooter.getZ());
        this.setOwner(shooter);
    }

    public CoalBallEntity(Level level, double x, double y, double z) {
        super(ModEntities.COAL_BALL.get(), x, y, z, level);
    }

    /** 飞行与碎裂时用的贴图（煤球弹自己的图标）。 */
    @Override
    protected Item getDefaultItem() {
        return ModItems.COAL_BALL.get();
    }

    /**
     * 覆写原版抛射物重力（客户端与服务端完全一致）。
     *
     * <p>旧实现未覆写此方法，而是在 {@code tick()} 里仅对服务端补回重力，
     * 导致客户端按 0.03（8.3 倍）下落、服务端按 0.0036 下落，出现明显视觉落差。</p>
     */
    @Override
    protected float getGravity() {
        return (float) GRAVITY_PER_TICK;
    }

    private ParticleOptions breakParticle() {
        ItemStack stack = getItemRaw();
        return stack.isEmpty()
                ? ParticleTypes.SMOKE
                : new ItemParticleOption(ParticleTypes.ITEM, stack);
    }

    /** 客户端碎裂特效（事件 id 3 = 撞击）。 */
    @Override
    public void handleEntityEvent(byte id) {
        if (id == 3) {
            ParticleOptions particle = breakParticle();
            int count = (int) Math.max(8, 8 * SPLASH_RADIUS);
            double spread = Math.max(0.4D, SPLASH_RADIUS * 0.5D);
            for (int i = 0; i < count; i++) {
                double dx = (this.random.nextDouble() - 0.5D) * spread;
                double dy = (this.random.nextDouble() - 0.5D) * spread * 0.6D;
                double dz = (this.random.nextDouble() - 0.5D) * spread;
                level().addParticle(particle, getX() + dx, getY() + dy, getZ() + dz,
                        0.0D, 0.0D, 0.0D);
                level().addParticle(ParticleTypes.LARGE_SMOKE,
                        getX() + dx * 1.4D, getY() + dy * 1.4D, getZ() + dz * 1.4D,
                        0.0D, 0.02D, 0.0D);
            }
        }
    }

    @Override
    protected void onHitEntity(EntityHitResult result) {
        super.onHitEntity(result);
        Entity target = result.getEntity();
        if (target == getOwner()) {
            return;
        }
        this.directHitEntity = target;
        target.hurt(damageSources().thrown(this, getOwner()), IMPACT_DAMAGE);
    }

    /** 命中任何东西后的结算（方块或实体）。 */
    @Override
    protected void onHit(HitResult result) {
        super.onHit(result);
        if (!level().isClientSide) {
            level().broadcastEntityEvent(this, (byte) 3);
            level().playSound(null, getX(), getY(), getZ(),
                    SoundEvents.GENERIC_EXPLODE, SoundSource.NEUTRAL,
                    0.35F, 1.8F);
            splashDamage();
            discard();
        }
    }

    /**
     * 范围伤害：半径 {@link #SPLASH_RADIUS} 内的所有生物，排除投掷者与已直击目标。
     *
     * <p>使用爆点到实体碰撞箱的最近距离判定，防止高大目标被击中胸口/头部时
     * 因脚底坐标超距而漏算范围伤害。</p>
     */
    private void splashDamage() {
        Vec3 center = this.position();
        AABB box = new AABB(center, center).inflate(SPLASH_RADIUS);
        Entity owner = getOwner();
        for (LivingEntity e : level().getEntitiesOfClass(LivingEntity.class, box,
                e -> e.isAlive() && e != owner && e != this.directHitEntity)) {
            double d = distanceToBoundingBox(center, e.getBoundingBox());
            if (d > SPLASH_RADIUS) {
                continue;
            }
            float falloff = (float) Math.max(0.5D, 1.0D - d / SPLASH_RADIUS * 0.5D);
            e.hurt(damageSources().thrown(this, owner), SPLASH_DAMAGE * falloff);
        }
    }

    private static double distanceToBoundingBox(Vec3 p, AABB bb) {
        double cx = Mth.clamp(p.x, bb.minX, bb.maxX);
        double cy = Mth.clamp(p.y, bb.minY, bb.maxY);
        double cz = Mth.clamp(p.z, bb.minZ, bb.maxZ);
        double dx = p.x - cx;
        double dy = p.y - cy;
        double dz = p.z - cz;
        return Math.sqrt(dx * dx + dy * dy + dz * dz);
    }
}
