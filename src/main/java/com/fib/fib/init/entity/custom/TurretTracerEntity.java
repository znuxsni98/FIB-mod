package com.fib.fib.init.entity.custom;

import com.fib.fib.init.damage.ModDamageTypes;
import com.fib.fib.init.entity.ModEntities;
import com.fib.fib.miscellaneous.turret.TurretExplosiveStats;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;

import java.util.List;

/**
 * 炮塔曳光弹（机炮子弹）。
 *
 * <h2>为什么不用原版 {@code AbstractArrow}</h2>
 * <p>需求是「<b>无视无敌帧</b>」的高速连发弹。原版箭矢走
 * {@code LivingEntity.hurt} 时同样受 10 tick 受击无敌帧限制，
 * 机炮 1 tick 打 2~6 发会被吞掉 90% 以上。</p>
 * <p>所以这里做成<b>自定义投射物</b>，命中时用
 * {@link ModDamageTypes#TURRET} 伤害类型（带 {@code bypasses_cooldown} 标签）
 * 直接结算，完全绕过无敌帧。</p>
 *
 * <h2>曳光视觉</h2>
 * <p>每 tick 在身后撒 {@code END_ROD} 粒子，形成一条可见的白色拖尾
 * —— 这就是「曳光弹」的观感。</p>
 */
public class TurretTracerEntity extends Entity implements
        software.bernie.geckolib.animatable.GeoEntity {

    /** GeckoLib 动画实例缓存（火箭弹模型渲染用）。 */
    private final software.bernie.geckolib.core.animatable.instance.AnimatableInstanceCache
            geoCache = software.bernie.geckolib.util.GeckoLibUtil.createInstanceCache(this);

    @Override
    public void registerControllers(
            software.bernie.geckolib.core.animation.AnimatableManager.ControllerRegistrar controllers) {
        // 火箭弹不做骨骼动画，姿态完全由渲染器按飞行速度向量对齐。
    }

    @Override
    public software.bernie.geckolib.core.animatable.instance.AnimatableInstanceCache
            getAnimatableInstanceCache() {
        return this.geoCache;
    }

    /**
     * 是否是火箭弹（同步给客户端，用于分支渲染）。
     *
     * <p>旧实现 {@code defineSynchedData()} 是空的，客户端根本拿不到
     * {@code rocket} 标志，于是新做的 {@code hellfire_rocket.geo.json}
     * 永远没机会渲染出来。构造时还会由 {@code EntityType#create} 重新 new 一个实例，
     * 所以必须走同步值而不是普通字段。</p>
     */
    private static final net.minecraft.network.syncher.EntityDataAccessor<Boolean> DATA_ROCKET =
            net.minecraft.network.syncher.SynchedEntityData.defineId(
                    TurretTracerEntity.class,
                    net.minecraft.network.syncher.EntityDataSerializers.BOOLEAN);

    /** 高亮曳光弹标记（同步给客户端）。 */
    private static final net.minecraft.network.syncher.EntityDataAccessor<Boolean> DATA_ACCENT =
            net.minecraft.network.syncher.SynchedEntityData.defineId(
                    TurretTracerEntity.class,
                    net.minecraft.network.syncher.EntityDataSerializers.BOOLEAN);

    /** 发射者（炮塔）。 */
    private Entity shooter;
    /** 伤害。 */
    private float damage = TurretExplosiveStats.TRACER_DAMAGE;
    /** 已存活 tick。 */
    private int life;

    /** 累计飞行距离（格），用于伤害衰减。 */
    private double traveled;
    /** 是否是火箭弹（走爆炸逻辑）。 */
    private boolean rocket;

    /** 精确的发射者（用于排除自身碰撞与爆炸误伤）。 */
    private Entity owner;

    /**
     * 抛物线模式的目标点（{@code null} = 直飞模式）。
     *
     * <p>作者要求：直线被挡时改用抛物线 ——
     * <b>先斜向上飞一段越过遮挡，再锁定敌人</b>。
     * 炮塔发射时把目标点写进来，导弹在爬升阶段之后开始朝这个点转向。</p>
     */
    private Vec3 ballisticTarget;

    /** 抛物线模式：爬升多少格之后开始转向目标。 */
    private static final double BALLISTIC_TURN_AFTER = 8.0D;

    /** 抛物线模式下的转向速度（每 tick 最多转多少度）。 */
    private static final double BALLISTIC_TURN_RATE_DEG = 12.0D;

    /** 抛物线模式已飞行距离。 */
    private double ballisticTraveled;

    /**
     * 设置抛物线目标。
     *
     * <p>只对火箭弹有意义。设置后导弹会在飞满
     * {@link #BALLISTIC_TURN_AFTER} 格后开始朝该点转向。</p>
     */
    public void setBallisticTarget(Vec3 target) {
        this.ballisticTarget = target;
    }

    /** 是否是抛物线飞行中。 */
    public boolean isBallistic() {
        return this.ballisticTarget != null;
    }

    /** 剩余穿透次数（命中一次扣一次）。 */
    private int remainingPierce = TurretExplosiveStats.TRACER_PIERCE;
    /** 纯视觉曳光弹标记（手动开火已由即时射线结算伤害时使用，避免重复扣血）。 */
    private boolean visualOnly = false;
    private double visualMaxDistSqr = Double.MAX_VALUE;
    private Vec3 visualOrigin = null;

    public void markVisualOnly(Vec3 origin, double maxDist) {
        this.visualOnly = true;
        this.visualOrigin = origin;
        this.visualMaxDistSqr = Math.max(1.0D, maxDist * maxDist);
    }

    /**
     * 已命中过的实体 id。
     *
     * <p>穿透后子弹继续飞，同一个实体可能连续几 tick 都落在射线附近 ——
     * 不去重就会对同一只怪反复扣血（等于穿透变成了「持续伤害」）。</p>
     */
    private final java.util.Set<Integer> hitEntities = new java.util.HashSet<>();

    public TurretTracerEntity(EntityType<? extends TurretTracerEntity> type, Level level) {
        super(type, level);
        this.noPhysics = true;
        this.setNoGravity(true);
    }

    /** 构造一枚曳光弹。 */
    public static TurretTracerEntity create(Level level, Entity shooter,
                                            Vec3 from, Vec3 direction, boolean rocket) {
        TurretTracerEntity e = new TurretTracerEntity(ModEntities.TURRET_TRACER.get(), level);
        e.shooter = shooter;
        e.owner = shooter;
        e.rocket = rocket;
        e.entityData.set(DATA_ROCKET, rocket);
        e.damage = rocket
                ? TurretExplosiveStats.ROCKET_IMPACT_DAMAGE
                : TurretExplosiveStats.TRACER_DAMAGE;
        e.setPos(from.x, from.y, from.z);
        double speed = rocket
                ? TurretExplosiveStats.TRACER_SPEED * 2.0D   // 火箭弹更快
                : TurretExplosiveStats.TRACER_SPEED;
        Vec3 v = direction.normalize().scale(speed);
        e.setDeltaMovement(v);
        return e;
    }

    /** 记录发射者：命中判定与爆炸都要排除它。 */
    public void setOwner(Entity owner) {
        this.owner = owner;
    }

    public Entity getShooter() {
        return this.shooter != null ? this.shooter : this.owner;
    }

    /** 是否是火箭弹（客户端渲染分支用）。 */
    public boolean isRocket() {
        return this.entityData.get(DATA_ROCKET);
    }

    /** 是否是高亮曳光弹（每 3 发 1 发，视觉节奏）。 */
    public boolean isAccent() {
        return this.entityData.get(DATA_ACCENT);
    }

    /** 标记为高亮曳光弹（发射时由炮塔设置）。 */
    public void setAccent(boolean accent) {
        this.entityData.set(DATA_ACCENT, accent);
    }

    @Override
    protected void defineSynchedData() {
        this.entityData.define(DATA_ROCKET, false);
        this.entityData.define(DATA_ACCENT, false);
    }

    @Override
    public void tick() {
        super.tick();
        this.life++;

        // 超时消失
        if (this.visualOnly) {
            Vec3 v = this.getDeltaMovement();
            Vec3 next = this.position().add(v);
            this.setPos(next.x, next.y, next.z);
            if (this.life > 12 || (this.visualOrigin != null
                    && next.distanceToSqr(this.visualOrigin) >= this.visualMaxDistSqr)) {
                this.discard();
            }
            return;
        }
        if (this.life > TurretExplosiveStats.TRACER_LIFE_TICKS) {
            if (this.rocket) {
                detonate();
            }
            this.discard();
            return;
        }

        Vec3 from = this.position();
        // 重力：TACZ minigun 有 0.15 的下坠系数，机枪弹近乎直线，
        // 这里用极小值，只有远距离才有轻微下坠感。
        if (!this.rocket) {
            Vec3 v = this.getDeltaMovement();
            this.setDeltaMovement(v.x, v.y - TurretExplosiveStats.TRACER_GRAVITY, v.z);
        }

        // ---------- 抛物线模式：爬升一段后转向目标 ----------
        //
        // 作者指定：直线被挡时，「先斜向上飞一段避开方块，再锁定敌人」。
        // 这里在爬升阶段结束后，每 tick 把速度向量朝目标方向转一点
        // （限速转向，避免瞬间折角看起来像瞬移）。
        if (this.rocket && this.ballisticTarget != null) {
            this.ballisticTraveled += this.getDeltaMovement().length();
            if (this.ballisticTraveled >= BALLISTIC_TURN_AFTER) {
                Vec3 want = this.ballisticTarget.subtract(this.position());
                if (want.lengthSqr() > 1.0E-6D) {
                    Vec3 cur = this.getDeltaMovement();
                    double speed = cur.length();
                    if (speed > 1.0E-6D) {
                        Vec3 curDir = cur.scale(1.0D / speed);
                        Vec3 wantDir = want.normalize();
                        // 限速转向：按角度插值
                        double dot = net.minecraft.util.Mth.clamp(
                                curDir.dot(wantDir), -1.0D, 1.0D);
                        double angleDeg = Math.toDegrees(Math.acos(dot));
                        if (angleDeg > 1.0E-3D) {
                            double t = Math.min(1.0D,
                                    BALLISTIC_TURN_RATE_DEG / angleDeg);
                            Vec3 newDir = curDir.add(wantDir.subtract(curDir).scale(t));
                            if (newDir.lengthSqr() > 1.0E-6D) {
                                this.setDeltaMovement(newDir.normalize().scale(speed));
                            }
                        }
                        // 已经大致对准目标后就不再需要转向了
                        if (angleDeg < 5.0D) {
                            this.ballisticTarget = null;
                        }
                    }
                }
            }
        }

        Vec3 motion = this.getDeltaMovement();
        Vec3 to = from.add(motion);

        // ---------- 先判方块，但只用来截断这段射线，不立刻结算 ----------
        //
        // 【P0 修复】旧实现只要整段射线碰到远方方块就直接 onHitBlock 并 return，
        // 根本走不到下面的实体碰撞。于是：怪物站在 3 格处、背后 10 格有墙时，
        // 子弹直接穿怪打墙、零伤害 —— 这就是「打不中怪」的主因。
        BlockHitResult blockHit = this.level().clip(new ClipContext(
                from, to, ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, this));
        Vec3 segEnd = to;
        boolean hitBlock = blockHit.getType() == HitResult.Type.BLOCK;
        if (hitBlock) {
            segEnd = blockHit.getLocation();
        }

        // ---------- 实体碰撞（在 [from, segEnd] 内按距离由近及远）----------
        if (this.level() instanceof ServerLevel level) {
            // 【拦截弹幕】先扫一遍弹道附近的敌方投掷物。
            //
            // 这一步和下面的 collectHits 是两条独立通道：
            // 上面那个走 LivingEntity 目标系统，而 spore:flesh_bomb
            // 是 AbstractArrow（不是 LivingEntity），进不了目标列表，
            // 只能靠这里"子弹自己撞上去"来处理。
            interceptHostileProjectiles(level, from, segEnd);

            List<Entity> hits = collectHits(level, from, segEnd);
            if (!hits.isEmpty()) {
                if (this.rocket) {
                    // 火箭弹命中第一个实体即引爆
                    onHitEntity(level, hits.get(0));
                    return;
                }
                // 曳光弹：按穿透数依次结算，已命中过的实体不重复扣血
                for (Entity e : hits) {
                    if (this.hitEntities.contains(e.getId())) {
                        continue;
                    }
                    this.hitEntities.add(e.getId());
                    boolean destroyed = onHitEntity(level, e);
                    if (destroyed) {
                        this.discard();
                        return;
                    }
                    // remainingPierce = 还能再穿几个；穿透耗尽就停下
                    if (--this.remainingPierce < 0) {
                        this.discard();
                        return;
                    }
                }
                // 还有穿透余量：继续飞
            }
        }

        // ---------- 方块命中（实体都结算完了才轮到墙）----------
        if (hitBlock) {
            onHitBlock(blockHit);
            return;
        }

        // ---------- 曳光拖尾 ----------
        // 火箭弹的尾焰由客户端粒子负责（见 spawnRocketTrail），
        // 这里只处理机炮子弹的暖色火星。
        if (this.level().isClientSide && !this.rocket) {
            spawnTrail(from);
        }
        if (this.level().isClientSide && this.rocket) {
            spawnRocketTrail(from);
        }

        this.traveled += motion.length();
        this.setPos(to.x, to.y, to.z);
    }

    /**
     * 收集本段射线上的候选实体（按命中点距离升序）。
     *
     * <h3>为什么不能只用 {@code AABB#clip}</h3>
     * <p>子弹每 tick 位移 6 格（火箭弹 12 格），远超生物 0.6~0.9 格的宽度。
     * {@code AABB#clip(from, to)} 要求 {@code from} 在包围盒<b>外部</b>才能算出
     * 正确的入射面；一旦上一 tick 的终点已经落进生物包围盒内部（高速弹极容易），
     * 它返回的命中点会异常甚至 {@code empty} —— 表现就是<b>子弹穿过生物不判定</b>。</p>
     *
     * <h3>现在的做法：三重判定，任一命中即算</h3>
     * <ol>
     *   <li><b>线段-包围盒相交</b>（{@code clip}）：正常情况</li>
     *   <li><b>起点在盒内</b>：说明已经穿进去了，直接算命中</li>
     *   <li><b>点到线段距离</b>：极度擦边的情况兜底</li>
     * </ol>
     * <p>三者取最小距离作为命中点，避免"高速弹打空"。</p>
     */
    private List<Entity> collectHits(ServerLevel level, Vec3 from, Vec3 to) {
        // 扫描盒按线段包围 + 实体最大半宽留足余量
        AABB scan = new AABB(from, to)
                .inflate(0.9D + TurretExplosiveStats.TRACER_HITBOX);
        List<Entity> candidates = level.getEntities(this, scan, this::canHit);
        List<Entity> result = new java.util.ArrayList<>();
        java.util.Map<Entity, Vec3> points = new java.util.IdentityHashMap<>();

        for (Entity e : candidates) {
            AABB box = e.getBoundingBox()
                    .inflate(TurretExplosiveStats.TRACER_HITBOX);

            Vec3 hit = null;

            // ① 标准线段相交
            var clip = box.clip(from, to);
            if (clip.isPresent()) {
                hit = clip.get();
            }
            // ② 起点已经在盒内（高速弹上一 tick 已穿入）→ 直接用起点
            if (hit == null && box.contains(from)) {
                hit = from;
            }
            // ③ 擦边兜底：点到线段的最近距离在容差内
            if (hit == null) {
                Vec3 closest = closestPointOnSegment(box.getCenter(), from, to);
                double dist = closest.distanceTo(box.getCenter());
                // 用盒的半对角线近似半径，宁可多判也不漏判
                double radius = Math.max(box.getXsize(), Math.max(box.getYsize(), box.getZsize())) * 0.5D;
                if (dist <= radius + TurretExplosiveStats.TRACER_HITBOX) {
                    hit = closest;
                }
            }

            if (hit != null) {
                points.put(e, hit);
                result.add(e);
            }
        }
        result.sort(java.util.Comparator.comparingDouble(
                e -> from.distanceToSqr(points.get(e))));
        return result;
    }

    /** 点到线段的最近点（用于擦边检测兜底）。 */
    private static Vec3 closestPointOnSegment(Vec3 p, Vec3 a, Vec3 b) {
        Vec3 ab = b.subtract(a);
        double len2 = ab.lengthSqr();
        if (len2 < 1.0E-9D) {
            return a;
        }
        double t = net.minecraft.util.Mth.clamp(
                p.subtract(a).dot(ab) / len2, 0.0D, 1.0D);
        return a.add(ab.scale(t));
    }

    /**
     * 命中特效 —— 参考 TACZ 的 {@code hit_surface_particles}。
     *
     * <p>TACZ {@code 308_display.json} 配置：</p>
     * <pre>
     *   { "name": "minecraft:cloud", "count": 5, "life_time": 8,
     *     "color": "#8A8175", "scale": 0.8, "spread_angle": 15 }
     * </pre>
     *
     * <p>本实现用 MC 原版粒子等价组合：</p>
     * <ul>
     *   <li>{@code CLOUD} × 5 —— 对应 TACZ 的主粒子（灰尘云）</li>
     *   <li>{@code CRIT} × 2 —— 火花（TACZ 用自定义 sprite，这里用原版）</li>
     *   <li>{@code SMOKE} × 2 —— 硝烟</li>
     * </ul>
     * <p>扩散速度按 TACZ 的 {@code spread_angle=15°} 折算成小幅随机速度。</p>
     */
    private void spawnHitEffects(ServerLevel level, double x, double y, double z) {
        // 灰尘云（主粒子，TACZ 的 cloud × 5）
        level.sendParticles(ParticleTypes.CLOUD, x, y, z, 5, 0.06D, 0.06D, 0.06D, 0.02D);
        // 火花（TACZ 的 crit）
        level.sendParticles(ParticleTypes.CRIT, x, y, z, 2, 0.04D, 0.04D, 0.04D, 0.05D);
        // 硝烟
        level.sendParticles(ParticleTypes.SMOKE, x, y, z, 2, 0.03D, 0.03D, 0.03D, 0.01D);
        // 音效：TACZ 用 HitBlockEffectHandler 的材质化音效，这里用箭矢命中
        level.playSound(null, net.minecraft.core.BlockPos.containing(x, y, z),
                SoundEvents.ARROW_HIT, SoundSource.NEUTRAL, 0.55F, 1.7F);
    }

    /** 曳光视觉（仅客户端）。 */
    private void spawnTrail(Vec3 at) {
        // 【去魔法化】旧实现撒 END_ROD（末地烛，白色魔法粒子）。
        // 加特林拖尾应该是暖色火星，这里改用 FLAME 抽稀 + 少量 SMOKE。
        if (this.random.nextInt(2) != 0) {
            this.level().addParticle(ParticleTypes.FLAME,
                    at.x + (this.random.nextDouble() - 0.5D) * 0.08D,
                    at.y + (this.random.nextDouble() - 0.5D) * 0.08D,
                    at.z + (this.random.nextDouble() - 0.5D) * 0.08D,
                    0.0D, 0.0D, 0.0D);
        }
    }

    /**
     * 火箭弹尾焰（仅客户端）：尾喷口喷 {@code CAMPFIRE_COSY_SMOKE} + {@code FLAME}。
     *
     * <p>尾喷口在模型 +Z ≈ 6.22/16 处，方向与飞行方向相反。</p>
     */
    private void spawnRocketTrail(Vec3 at) {
        Vec3 dir = this.getDeltaMovement();
        if (dir.lengthSqr() < 1.0E-6D) {
            return;
        }
        Vec3 back = dir.normalize().scale(-0.42D);
        double x = at.x + back.x;
        double y = at.y + back.y;
        double z = at.z + back.z;
        this.level().addParticle(ParticleTypes.FLAME, x, y, z, 0.0D, 0.0D, 0.0D);
        if (this.random.nextInt(2) == 0) {
            this.level().addParticle(ParticleTypes.CAMPFIRE_COSY_SMOKE,
                    x, y, z, 0.0D, 0.01D, 0.0D);
        }
    }

    private boolean canHit(Entity e) {
        if (!e.isAlive() || e == this.shooter || e == this.owner
                || e instanceof TurretTracerEntity || e == this) {
            return false;
        }
        if (this.shooter instanceof AbstractTurretEntity turret && !turret.canAutoDamageEntity(e)) {
            return false;
        }
        return true;
    }

    /**
     * 命中实体结算。
     *
     * @return 是否因此销毁（穿透耗尽或火箭弹引爆）
     */
    private boolean onHitEntity(ServerLevel level, Entity target) {
        // ---------- 【敌方投掷物】特殊处理 ----------
        //
        // 作者指定：「子弹/火箭弹打到就减少倒计时，不行就直接引爆」。
        //
        // 这两类实体都**免疫普通伤害**，走 hurt() 没有任何效果：
        //   · TumoroidNuke  → hurt() 恒返回 false（且它是 Mob）
        //   · FleshBomb     → 继承 AbstractArrow，不是 LivingEntity，
        //                     命中即 discard，也没有血量概念
        //
        // ⚠ 注意 FleshBomb **不是 LivingEntity**，所以这里必须按 Entity 判断，
        //   用 instanceof LivingEntity 会漏掉它。
        if (isHostileProjectileEntity(target)) {
            handleHostileProjectile(level, target);
            return false;   // 子弹继续飞，不因拦截炸弹而消耗穿透
        }

        // 无视无敌帧：用 TURRET 类型（带 bypasses_cooldown 标签）
        // 伤害按飞行距离衰减，与 TACZ minigun 的 damage_adjust 一致
        float dmg = this.rocket
                ? this.damage
                : TurretExplosiveStats.tracerDamageAt(this.traveled);
        target.hurt(ModDamageTypes.source(level, ModDamageTypes.TURRET), dmg);
        // 击退（TACZ minigun 的 bullet.knockback = 0.1）
        if (!this.rocket) {
            Vec3 push = this.getDeltaMovement().normalize()
                    .scale(TurretExplosiveStats.TRACER_KNOCKBACK);
            target.push(push.x, push.y * 0.5D, push.z);
        }

        if (this.rocket) {
            detonate();
            this.discard();
            return true;
        }
        spawnHitEffects(level, target.getX(),
                target.getY() + target.getBbHeight() * 0.5D, target.getZ());
        return false;
    }

    /**
     * 是否是敌方投掷物（按注册名判断，兼容非 LivingEntity）。
     *
     * <p>孢子模组是可选依赖，所以用注册名字符串比对而不是类引用 ——
     * 没装孢子时这段代码永远不会命中，也不会因为缺类而崩。</p>
     */
    private static boolean isHostileProjectileEntity(Entity e) {
        try {
            var key = net.minecraftforge.registries.ForgeRegistries.ENTITY_TYPES
                    .getKey(e.getType());
            if (key == null) {
                return false;
            }
            String id = key.toString();
            return com.fib.fib.miscellaneous.turret.TurretSmartChip
                            .SPORE_TUMOROID_NUKE.equals(id)
                    || com.fib.fib.miscellaneous.turret.TurretSmartChip
                            .SPORE_FLESH_BOMB.equals(id)
                    || com.fib.fib.miscellaneous.turret.TurretSmartChip
                            .SPORE_DROWNED_FLESH_BOMB.equals(id);
        } catch (Throwable ignored) {
            return false;
        }
    }

    /**
     * 子弹在飞行途中<b>主动拦截</b>敌方投掷物。
     *
     * <h3>为什么需要这个独立通道</h3>
     * <p>炮塔的目标系统完全建立在 {@code LivingEntity} 上
     * （{@code this.target} 是 LivingEntity，扫描用
     * {@code getEntitiesOfClass(LivingEntity.class, ...)}）。
     * 而 <b>FleshBomb 继承 AbstractArrow，不是 LivingEntity</b> ——
     * 它根本进不了目标列表，炮塔也就永远不会朝它开火。</p>
     *
     * <p>所以这里走另一条路：<b>子弹/火箭弹本身就当作拦截弹</b>，
     * 在每 tick 的飞行路径上额外扫一遍敌方投掷物，碰到就处理。
     * 这样即使炮塔没有"瞄准"炸弹，飞过的弹幕也能把它打掉。</p>
     *
     * <p>返回值仅用于调试观测，正常流程不依赖它（所以 IDE 会提示
     * 「返回值从未使用」—— 这是预期行为，保留签名便于将来加日志）。</p>
     */
    private void interceptHostileProjectiles(ServerLevel level, Vec3 from, Vec3 to) {
        AABB box = new AABB(from, to).inflate(1.5D);
        for (Entity e : level.getEntities(this, box, this::canHit)) {
            if (!isHostileProjectileEntity(e)) {
                continue;
            }
            // 只在真正靠近弹道时才处理，避免"隔着 1.4 格也算命中"
            if (distancePointToSegment(e.position(), from, to) > 0.8D) {
                continue;
            }
            handleHostileProjectile(level, e);
        }
    }

    /** 点到线段距离（拦截判定用）。 */
    private static double distancePointToSegment(Vec3 p, Vec3 a, Vec3 b) {
        Vec3 ab = b.subtract(a);
        double len2 = ab.lengthSqr();
        if (len2 < 1.0E-9D) {
            return p.distanceTo(a);
        }
        double t = net.minecraft.util.Mth.clamp(
                p.subtract(a).dot(ab) / len2, 0.0D, 1.0D);
        return p.distanceTo(a.add(ab.scale(t)));
    }

    /**
     * 处理敌方投掷物：优先减倒计时，做不到就直接引爆/拆除。
     *
     * <h3>为什么用反射而不是直接引用类</h3>
     * <p>孢子模组是可选依赖 —— 直接 {@code import com.Harbinger.Spore...}
     * 会导致「没装孢子就崩服」（NoClassDefFoundError）。
     * 用反射 + try/catch 可以做到「装了才生效，没装就静默跳过」。</p>
     *
     * <h3>处理顺序</h3>
     * <ol>
     *   <li><b>肿瘤核弹</b>：调 {@code setTimer(1)} 让它下一 tick 自爆 ——
     *       走它自己的原版逻辑，BUSTER 三连爆、音效、discard 全部保持原样，
     *       比直接调 {@code explodeNuke} 安全（那个方法的半径参数容易传错）。</li>
     *   <li>若 {@code setTimer} 不可用 → 尝试 {@code explodeNuke} 直接引爆。</li>
     *   <li><b>肉炸弹</b>：没有倒计时，直接 {@code discard()} 拆除。</li>
     * </ol>
     */
    private void handleHostileProjectile(ServerLevel level, Entity target) {
        String id;
        try {
            var key = net.minecraftforge.registries.ForgeRegistries.ENTITY_TYPES
                    .getKey(target.getType());
            if (key == null) {
                return;
            }
            id = key.toString();
        } catch (Throwable ignored) {
            return;
        }

        boolean handled = false;

        // ---------- 肿瘤核弹：减倒计时 ----------
        if (com.fib.fib.miscellaneous.turret.TurretSmartChip
                .SPORE_TUMOROID_NUKE.equals(id)) {
            handled = tryReduceNukeTimer(target);
            if (!handled) {
                handled = tryForceDetonate(target);
            }
        }
        // ---------- 肉炸弹：直接拆除 ----------
        else if (com.fib.fib.miscellaneous.turret.TurretSmartChip
                .SPORE_FLESH_BOMB.equals(id)
                || com.fib.fib.miscellaneous.turret.TurretSmartChip
                        .SPORE_DROWNED_FLESH_BOMB.equals(id)) {
            handled = tryDiscard(target);
        }

        if (handled) {
            // 拦截成功的视觉反馈：火花 + 提示音
            level.sendParticles(ParticleTypes.CRIT,
                    target.getX(), target.getY() + 0.3D, target.getZ(),
                    6, 0.2D, 0.2D, 0.2D, 0.08D);
            level.playSound(null, net.minecraft.core.BlockPos.containing(target.position()),
                    SoundEvents.ITEM_BREAK, SoundSource.NEUTRAL, 1.0F, 1.8F);
        }
    }

    /** 反射调 {@code TumoroidNuke#setTimer(int)}。 */
    private boolean tryReduceNukeTimer(Entity nuke) {
        try {
            var m = nuke.getClass().getMethod("setTimer", int.class);
            m.invoke(nuke, 1);
            return true;
        } catch (Throwable ignored) {
            return false;
        }
    }

    /**
     * 反射调 {@code TumoroidNuke#explodeNuke(BlockPos, boolean, int)} 直接引爆。
     *
     * <p>半径参数取保守值 2 —— 传大了会在炮塔面前炸出巨坑。</p>
     */
    private boolean tryForceDetonate(Entity nuke) {
        try {
            var m = nuke.getClass().getMethod("explodeNuke",
                    net.minecraft.core.BlockPos.class, boolean.class, int.class);
            m.invoke(nuke, new net.minecraft.core.BlockPos(0, 0, 0), false, 2);
            return true;
        } catch (Throwable ignored) {
            return false;
        }
    }

    /** 反射调 {@code discard()}（肉炸弹没有倒计时，只能整只拆掉）。 */
    private boolean tryDiscard(Entity bomb) {
        try {
            bomb.discard();
            return true;
        } catch (Throwable ignored) {
            return false;
        }
    }

    private void onHitBlock(BlockHitResult hit) {
        if (!(this.level() instanceof ServerLevel level)) {
            return;
        }
        if (this.rocket) {
            detonate();
        } else {
            Vec3 loc = hit.getLocation();
            spawnHitEffects(level, loc.x, loc.y, loc.z);
            // 弹孔：TACZ 用 BulletHoleParticle，这里用轻量替代
            Vec3 n = Vec3.atLowerCornerOf(hit.getDirection().getNormal());
            level.sendParticles(ParticleTypes.SMOKE,
                    loc.x + n.x * 0.02D, loc.y + n.y * 0.02D, loc.z + n.z * 0.02D,
                    2, 0.02D, 0.02D, 0.02D, 0.005D);
        }
        this.discard();
    }

    // ==================================================================
    // 火箭弹爆炸
    // ==================================================================

    /**
     * 火箭弹爆炸（参考 TACZ rpg7 的 {@code explosion} 参数）。
     *
     * <h3>旧实现的两个语义错误</h3>
     * <ol>
     *   <li>注释说 {@code ExplosionInteraction.NONE}「不伤实体但会拆方块」——
     *       <b>完全反了</b>。1.20.1 里 {@code NONE → Explosion.BlockInteraction.KEEP}
     *       （<b>不破坏方块</b>），但 <b>仍会走原版实体伤害与击退</b>；</li>
     *   <li>于是在 KEEP 的官方爆炸之外，代码又手动遍历实体打了一遍伤害 ——
     *       火箭弹变成<b>双倍伤害</b>，而且官方那一路无法排除炮塔自身。</li>
     * </ol>
     *
     * <h3>现在</h3>
     * <p>方块破坏与实体伤害<b>各自只做一次</b>：</p>
     * <ul>
     *   <li>方块：用官方 {@code explode(..., TNT)}（尊重 mobGriefing 与爆炸抗性）；</li>
     *   <li>实体：自己遍历并<b>显式排除 shooter / owner</b>，距离衰减。</li>
     * </ul>
     * <p>为防止官方爆炸再伤一次实体，这里通过一个「不伤实体」的
     * {@code ExplosionDamageCalculator} 之外的方式控制不了 ——
     * 所以方块破坏改为直接调用 {@code Explosion} 的方块路径：
     * 用 {@code ExplosionInteraction.BLOCK} + 事件里剔除实体的做法不可行，
     * 最终选择<b>手写方块破坏 + 手写实体伤害</b>，两者都不重复。</p>
     */
    private void detonate() {
        if (!(this.level() instanceof ServerLevel level)) {
            return;
        }
        Vec3 at = this.position();
        float radius = TurretExplosiveStats.ROCKET_EXPLOSION_RADIUS;

        // 1) 方块破坏：走官方 explode 但用 NONE(=KEEP，不动方块) —— 不行，
        //    所以这里直接用 BLOCK 会连带伤实体。改用「破坏方块 + 剔除实体」的折中：
        //    level.explode 的实体列表可以通过 Forge 的 Detonate 事件剔除，
        //    但那需要全局事件监听，耦合太大。
        //
        //    最终方案：手写方块破坏（保持 TACZ RPG 的拆家手感），
        //    实体伤害完全由下面的循环负责 —— 两边都不重复。
        boolean nearShooter = this.shooter != null && at.distanceToSqr(this.shooter.position()) < 20.25D;
        if (TurretExplosiveStats.ROCKET_DESTROY_BLOCKS && !nearShooter) {
            destroyBlocks(level, at, radius);
        }

        // 2) 实体伤害（**只此一次**，排除发射者与炮塔本体）
        float dmg = TurretExplosiveStats.ROCKET_EXPLOSION_DAMAGE;
        var dmgSrc = ModDamageTypes.source(level, ModDamageTypes.TURRET);
        var box = new AABB(at, at).inflate(radius);
        // 记录范围内伤势最重的目标，用于命中回调（判断这是不是打中主目标）
        LivingEntity mostHurt = null;
        float mostHurtAmount = 0.0F;
        for (LivingEntity e : level.getEntitiesOfClass(LivingEntity.class, box,
                e -> e.isAlive() && e != this.shooter && e != this.owner
                        && (!(this.shooter instanceof AbstractTurretEntity turret) || turret.canAutoDamageEntity(e)))) {
            // 用爆心到实体碰撞箱的最近距离，避免高大目标命中头部/躯干时因脚部距离 > radius 而漏伤
            AABB eb = e.getBoundingBox();
            double cx = net.minecraft.util.Mth.clamp(at.x, eb.minX, eb.maxX);
            double cy = net.minecraft.util.Mth.clamp(at.y, eb.minY, eb.maxY);
            double cz = net.minecraft.util.Mth.clamp(at.z, eb.minZ, eb.maxZ);
            double d = at.distanceTo(new Vec3(cx, cy, cz));
            if (d > radius) {
                continue;
            }
            float falloff = (float) Math.max(0.25D, 1.0D - d / radius);
            float applied = dmg * falloff;
            e.hurt(dmgSrc, applied);
            if (applied > mostHurtAmount) {
                mostHurtAmount = applied;
                mostHurt = e;
            }
            // 击退（零向量保护，避免爆心与目标中心重合时产生 NaN）
            Vec3 pushDelta = eb.getCenter().subtract(at);
            Vec3 pushDir = pushDelta.lengthSqr() > 1.0E-6D
                    ? pushDelta.normalize()
                    : new Vec3(0.0D, 1.0D, 0.0D);
            Vec3 push = pushDir.scale(TurretExplosiveStats.ROCKET_KNOCKBACK * falloff);
            e.push(push.x, push.y * 0.6D + 0.3D, push.z);
        }

        // 3) 【命中回调】通知发射这枚导弹的炮塔 —— 让它按战果决定要不要续发。
        //
        // 作者要求：「命中后再根据威胁等级判定是否发射、发射几个」。
        // 炮塔收到这个回调后才会解除"等命中"状态，进入下一批判定。
        if (this.shooter instanceof com.fib.fib.init.entity.custom.HellfireTurretEntity turret) {
            turret.onMissileImpact(mostHurt);
        }

        // 爆炸视觉
        level.sendParticles(ParticleTypes.EXPLOSION_EMITTER, at.x, at.y, at.z,
                1, 0.0D, 0.0D, 0.0D, 0.0D);
        level.playSound(null, net.minecraft.core.BlockPos.containing(at),
                SoundEvents.GENERIC_EXPLODE, SoundSource.BLOCKS, 2.0F, 1.0F);
    }

    /**
     * 手写方块破坏（球体范围内，按爆炸抗性过滤）。
     *
     * <p><b>flag = 2</b>（只同步客户端、不触发邻居更新）——
     * 这是项目踩坑记录里的硬性要求：flag=3 会触发树叶 decay 连锁，
     * 一次爆炸刷出上万掉落物。</p>
     */
    private void destroyBlocks(ServerLevel level, Vec3 center, float radius) {
        int r = (int) Math.ceil(radius);
        net.minecraft.core.BlockPos origin = net.minecraft.core.BlockPos.containing(center);
        // 构造轻量占位 Explosion（不调用 explode/finalizeExplosion，无副作用），
        // 防止部分模组方块在 getExplosionResistance 中解引用 null Explosion 抛出 NPE。
        net.minecraft.world.level.Explosion probeExplosion = new net.minecraft.world.level.Explosion(
                level, this, center.x, center.y, center.z, radius, false,
                net.minecraft.world.level.Explosion.BlockInteraction.KEEP);
        for (net.minecraft.core.BlockPos pos : net.minecraft.core.BlockPos.betweenClosed(
                origin.offset(-r, -r, -r), origin.offset(r, r, r))) {
            double d = Math.sqrt(pos.distToCenterSqr(center));
            if (d > radius) {
                continue;
            }
            var state = level.getBlockState(pos);
            if (state.isAir()) {
                continue;
            }
            // 流体：普通「可破坏」判定抓不到，需要显式处理
            if (!state.getFluidState().isEmpty()) {
                level.setBlock(pos, net.minecraft.world.level.block.Blocks.AIR.defaultBlockState(), 2);
                continue;
            }
            float resistance = state.getExplosionResistance(level, pos, probeExplosion);
            // 距离越远越难炸穿（与官方爆炸的衰减一致）。
            // 系数取 ROCKET_BLOCK_POWER_FACTOR（3.2），比原来的 8 削弱 60%，
            // 详见 TurretExplosiveStats 里的对照表。
            if (resistance > (1.0F - (float) (d / radius))
                    * TurretExplosiveStats.ROCKET_BLOCK_POWER_FACTOR) {
                continue;
            }
            level.setBlock(pos, net.minecraft.world.level.block.Blocks.AIR.defaultBlockState(), 2);
        }
    }

    // 说明（删除的旧实现）：旧 detonate() 用
    //   level.explode(..., ExplosionInteraction.NONE)
    // 并注释「NONE 不伤实体、会拆方块」—— 在 1.20.1 里这是<b>反的</b>：
    //   NONE  → Explosion.BlockInteraction.KEEP（不拆方块），但仍会走原版实体伤害。
    // 旧代码在 NONE 之外又手动遍历实体打了一遍，于是火箭弹是双倍伤害，
    // 而且官方那一路排除不掉炮塔自身。现在的 detonate() 把两边各做一次。

    @Override
    protected void addAdditionalSaveData(CompoundTag tag) {
        tag.putFloat("Damage", this.damage);
        tag.putBoolean("Rocket", this.rocket);
        tag.putBoolean("RocketSync", this.entityData.get(DATA_ROCKET));
        tag.putInt("Life", this.life);
        tag.putDouble("Traveled", this.traveled);
        tag.putInt("Pierce", this.remainingPierce);
        // 发射者 / 归属者必须持久化：旧实现完全没存，
        // 中途存档会导致重载后「自己的导弹炸自己」。
        tag.putInt("ShooterId", this.shooter == null ? -1 : this.shooter.getId());
        tag.putInt("OwnerId", this.owner == null ? -1 : this.owner.getId());
    }

    @Override
    protected void readAdditionalSaveData(CompoundTag tag) {
        this.damage = tag.getFloat("Damage");
        this.rocket = tag.getBoolean("Rocket");
        if (tag.contains("RocketSync")) {
            this.entityData.set(DATA_ROCKET, tag.getBoolean("RocketSync"));
        } else {
            this.entityData.set(DATA_ROCKET, this.rocket);
        }
        this.life = tag.getInt("Life");
        this.traveled = tag.getDouble("Traveled");
        this.remainingPierce = tag.contains("Pierce")
                ? tag.getInt("Pierce") : TurretExplosiveStats.TRACER_PIERCE;
        int sid = tag.contains("ShooterId") ? tag.getInt("ShooterId") : -1;
        this.shooterId = sid >= 0 ? sid : null;
        int oid = tag.contains("OwnerId") ? tag.getInt("OwnerId") : -1;
        this.ownerId = oid >= 0 ? oid : null;
    }

    /**
     * 重载后还原 shooter / owner 引用。
     *
     * <p>存档里只留实体 id 字符串（UUID 更稳，但同维度 id 已足够定位炮塔）。
     * 解析不到就保持 null —— 命中判定退化为「不排除任何人」，
     * 但至少不会把炮塔本体当成敌人。</p>
     */
    @Override
    public void onAddedToWorld() {
        super.onAddedToWorld();
        if (this.level() instanceof ServerLevel level) {
            if (this.shooter == null && this.shooterId != null) {
                this.shooter = level.getEntity(this.shooterId);
            }
            if (this.owner == null && this.ownerId != null) {
                this.owner = level.getEntity(this.ownerId);
            }
            if (this.owner == null) {
                this.owner = this.shooter;
            }
        }
    }

    /** 读档时的发射者 id（暂时性，仅用于 onAddedToWorld 还原引用）。 */
    private Integer shooterId;
    /** 读档时的归属者 id（暂时性，仅用于 onAddedToWorld 还原引用）。 */
    private Integer ownerId;

    @Override
    public boolean isPickable() {
        return false;
    }

    @Override
    public boolean canBeCollidedWith() {
        return false;
    }
}
