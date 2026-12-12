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
 * <h2>能力总览</h2>
 * <table border="1">
 *   <caption>能力对照</caption>
 *   <tr><th>能力</th><th>实现位置</th></tr>
 *   <tr><td>自动索敌（探测全额）</td><td>{@code TurretModule.SMART} → 实体倍率</td></tr>
 *   <tr><td>弹道提前量</td><td>{@link #predictAimPoint}</td></tr>
 *   <tr><td>弱点瞄准</td><td>{@link #weakPointOf}</td></tr>
 *   <tr><td>来袭弹道预警</td><td>{@link #incomingThreat}</td></tr>
 *   <tr><td>IFF 敌我识别</td><td>{@link #isFriendly}</td></tr>
 *   <tr><td>威胁评分</td><td>{@link #targetScore}</td></tr>
 *   <tr><td>火力协同</td><td>{@link TurretFireLease}</td></tr>
 * </table>
 */
public final class TurretSmartChip {

    private TurretSmartChip() {
    }

    // ==================================================================
    // 弹道提前量
    // ==================================================================

    /**
     * 估算目标当前真实的每 tick 位移速度（格/tick）。
     *
     * <h3>为什么不能直接用 {@code target.getDeltaMovement()}</h3>
     * <p>MC 1.20.1 的 {@code LivingEntity#travel()} 在移动完地面生物后，会立刻把
     * {@code deltaMovement.xz} 乘以地面摩擦系数 {@code 0.6 × 0.91 = 0.546}，
     * 并把 {@code deltaMovement.y} 写成 {@code -0.0784}（即使站在地上 {@code onGround == true}）。
     * 直接拿 {@code getDeltaMovement()} 算提前量会导致两个严重偏差：</p>
     * <ol>
     *   <li>水平提前量少了约 <b>45%</b>（移动目标稳定落在后方）；</li>
     *   <li>垂直方向按 {@code -0.0784 × t} 往下拽，导致瞄准点钻进地下、子弹打脚底甚至被地面误判遮挡。</li>
     * </ol>
     * <p>用 {@code (pos - prevPos)}（{@code xo/yo/zo}）即可拿到上一 tick 的真实位移；
     * 若检测到瞬移（单 tick 位移平方 &gt; 9），回落到去除了地面伪重力的 {@code deltaMovement}。</p>
     */
    public static Vec3 estimateTargetVelocity(LivingEntity target) {
        if (target == null) {
            return Vec3.ZERO;
        }
        double dx = target.getX() - target.xo;
        double dy = target.onGround() ? 0.0D : (target.getY() - target.yo);
        double dz = target.getZ() - target.zo;
        Vec3 disp = new Vec3(dx, dy, dz);
        if (disp.lengthSqr() > 9.0D) {
            Vec3 dm = target.getDeltaMovement();
            return target.onGround() ? new Vec3(dm.x, 0.0D, dm.z) : dm;
        }
        if (disp.lengthSqr() > 1.0E-8D) {
            return disp;
        }
        Vec3 dm = target.getDeltaMovement();
        return target.onGround() ? new Vec3(dm.x, 0.0D, dm.z) : dm;
    }

    /**
     * 目标躯干中心（约 55% 身高处）。
     *
     * <p>煤球弹等慢速范围抛体瞄躯干中心比瞄眼睛容错大得多：
     * 既不会擦着头顶飞过去，命中后也能立刻触发 3 格溅射。</p>
     */
    public static Vec3 aimCenterOf(LivingEntity target) {
        return new Vec3(target.getX(), target.getY() + target.getBbHeight() * 0.55D, target.getZ());
    }

    /**
     * 目标上半身/胸颈部（约 72% 身高处）。
     *
     * <p>高速机炮打移动目标时瞄胸颈部，上下都有充足碰撞箱余量，
     * 不易因微小散布或上下坡晃动擦过头顶。</p>
     */
    public static Vec3 aimUpperBodyOf(LivingEntity target) {
        return new Vec3(target.getX(), target.getY() + target.getBbHeight() * 0.72D, target.getZ());
    }

    /**
     * 预测弹道提前量（自动使用真实位移估算目标速度）。
     */
    public static Vec3 predictAimPoint(LivingEntity target, Vec3 muzzle, double bulletSpeed) {
        return predictAimPoint(target, estimateTargetVelocity(target), muzzle, bulletSpeed);
    }

    /**
     * 预测直线匀速弹道的提前量（允许调用方传入滤波后的目标速度）。
     *
     * <p>迭代 4 轮，收敛残差 &lt; 0.01 格。</p>
     */
    public static Vec3 predictAimPoint(LivingEntity target, Vec3 targetVel,
                                       Vec3 muzzle, double bulletSpeed) {
        Vec3 base = aimUpperBodyOf(target);
        if (bulletSpeed <= 0.01D) {
            return base;
        }
        Vec3 vel = targetVel != null ? targetVel : Vec3.ZERO;
        Vec3 aim = base;
        for (int i = 0; i < 4; i++) {
            double dist = muzzle.distanceTo(aim);
            double flight = dist / bulletSpeed;
            aim = base.add(vel.scale(flight));
        }
        return aim;
    }

    /**
     * 预测带恒定重力下坠（无空气阻力）弹丸的瞄准点 —— 专用于 308 曳光弹。
     *
     * <p>{@code TurretTracerEntity} 每 tick <b>先扣重力再移动</b>：
     * 经过 {@code t} tick 后的累计下坠为 {@code 0.5 · g · t · (t + 1)}。
     * 以 {@code TRACER_SPEED = 6.0}、{@code TRACER_GRAVITY = 0.004} 计算：
     * 60 格下坠 0.22 格、100 格下坠 0.59 格、140 格下坠 1.13 格。
     * 同步迭代提前量与下坠抬高后，20~120 格命中残差可压到 0.001 格以内。</p>
     */
    public static Vec3 predictAimPointWithGravity(LivingEntity target, Vec3 targetVel,
                                                  Vec3 muzzle, double bulletSpeed,
                                                  double gravityPerTick) {
        Vec3 base = aimUpperBodyOf(target);
        if (bulletSpeed <= 0.01D) {
            return base;
        }
        Vec3 vel = targetVel != null ? targetVel : Vec3.ZERO;
        Vec3 predicted = base;
        double t = 0.0D;
        for (int i = 0; i < 5; i++) {
            double drop = 0.5D * gravityPerTick * t * (t + 1.0D);
            Vec3 compensated = predicted.add(0.0D, drop, 0.0D);
            t = muzzle.distanceTo(compensated) / bulletSpeed;
            predicted = base.add(vel.scale(t));
        }
        double drop = 0.5D * gravityPerTick * t * (t + 1.0D);
        return predicted.add(0.0D, drop, 0.0D);
    }

    /**
     * 慢速抛体专用的耦合拦截预测（自动使用真实位移速度，含 MC 0.99 空气阻力与重力）。
     */
    public static Vec3 predictAimPointBallistic(LivingEntity target, Vec3 muzzle,
                                                double speed, double gravity) {
        return predictAimPointBallistic(target, estimateTargetVelocity(target), muzzle, speed, gravity);
    }

    /**
     * 慢速抛体专用的耦合拦截预测（允许调用方传入滤波后的目标速度）。
     *
     * <p>直接复用 {@link com.fib.fib.init.entity.custom.CoalBallEntity#solveBallisticIntercept}，
     * 将 MC {@code ThrowableProjectile} 的每 tick 0.99 空气阻力、重力与目标匀速运动
     * 联合求解，避免旧真空公式在移动目标上系统性落后的问题。</p>
     */
    public static Vec3 predictAimPointBallistic(LivingEntity target, Vec3 targetVel, Vec3 muzzle,
                                                double speed, double gravity) {
        Vec3 base = aimCenterOf(target);
        if (speed <= 0.01D) {
            return base;
        }
        Vec3 vel = targetVel != null ? targetVel : Vec3.ZERO;
        com.fib.fib.init.entity.custom.CoalBallEntity.BallisticSolution sol =
                com.fib.fib.init.entity.custom.CoalBallEntity.solveBallisticIntercept(
                        muzzle, base, vel, speed, gravity);
        return sol != null ? sol.predictedImpact() : base;
    }

    /**
     * 各武器的近似弹速（格/tick）。
     *
     * <p>取自 TACZ 对应枪的 {@code bullet.speed}（格/秒）÷ 20。
     * <b>GATLING 必须与 {@link TurretExplosiveStats#TRACER_SPEED} 同步</b> ——
     * 提前量是按这个值算的，两处不一致会稳定打偏一个身位。</p>
     */
    public static double bulletSpeedOf(TurretWeaponId weapon) {
        return switch (weapon) {
            case GATLING -> TurretExplosiveStats.TRACER_SPEED;
            case RIFLE -> 16.0D;
            case HEAVY -> 20.0D;
            case ROCKET -> TurretExplosiveStats.TRACER_SPEED * 2.0D;
            case FLAME -> 1.2D;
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
     * <p>炮塔本身不能闪避（固定建筑），所以「预警」的价值在于<b>提前转向</b>。</p>
     *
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

    /** 是否是我方（不该打）。 */
    public static boolean isFriendly(LivingEntity e) {
        if (e instanceof Player) {
            return true;
        }
        if (e instanceof net.minecraft.world.entity.TamableAnimal tame
                && tame.getOwnerUUID() != null) {
            return true;
        }
        return false;
    }

    // ==================================================================
    // 威胁识别
    // ==================================================================

    /** 真菌模组的命名空间。 */
    public static final String SPORE_NAMESPACE = "spore";

    /**
     * 是否是真菌生物（{@code spore:*}）。
     *
     * <p>本整合包的主要敌人。用实体类型的命名空间判断，
     * 这样无论真菌模组新增多少种怪都能自动识别。</p>
     */
    private static final java.util.Map<net.minecraft.world.entity.EntityType<?>, String> ENTITY_ID_CACHE =
            new java.util.concurrent.ConcurrentHashMap<>();
    private static final java.util.Map<net.minecraft.world.entity.EntityType<?>, Boolean> IS_FUNGAL_CACHE =
            new java.util.concurrent.ConcurrentHashMap<>();

    public static boolean isFungal(LivingEntity e) {
        return IS_FUNGAL_CACHE.computeIfAbsent(e.getType(), type -> {
            var id = net.minecraftforge.registries.ForgeRegistries.ENTITY_TYPES.getKey(type);
            return id != null && SPORE_NAMESPACE.equals(id.getNamespace());
        });
    }

    /**
     * 是否是「扮猪吃老虎」的目标。
     *
     * <h3>判定依据</h3>
     * <p>有些目标看着像杂兵、实际威胁极高，若按普通怪对待会被严重低估：</p>
     * <ul>
     *   <li><b>有自定义名字</b> —— 通常是精英 / Boss 标志</li>
     *   <li><b>装备了武器或盔甲</b> —— 拿剑的僵尸、穿甲的骷髅</li>
     *   <li><b>血量上限很高且接近满血</b> —— 血厚单位伪装成普通怪</li>
     * </ul>
     */
    public static boolean isDisguisedThreat(LivingEntity e) {
        // 1) 有自定义名字（精英标志）
        if (e.hasCustomName()) {
            return true;
        }
        // 2) 穿了装备（手持物品或护甲）
        if (e instanceof net.minecraft.world.entity.Mob mob) {
            for (var slot : net.minecraft.world.entity.EquipmentSlot.values()) {
                if (!mob.getItemBySlot(slot).isEmpty()) {
                    return true;
                }
            }
        }
        // 3) 血量上限很高但当前接近满血
        float max = e.getMaxHealth();
        float cur = e.getHealth();
        if (max >= 40.0F && cur / max > 0.9F) {
            return true;
        }
        return false;
    }

    /**
     * 威胁等级 0~5。
     *
     * <p>综合血量上限与攻击力。「扮猪吃老虎」的目标额外 +2 级。</p>
     */
    public static int threatLevel(LivingEntity e) {
        int level = 0;
        float maxHp = e.getMaxHealth();
        if (maxHp >= 20.0F) {
            level++;
        }
        if (maxHp >= 40.0F) {
            level++;
        }
        if (maxHp >= 80.0F) {
            level++;
        }
        try {
            double atk = e.getAttributeValue(
                    net.minecraft.world.entity.ai.attributes.Attributes.ATTACK_DAMAGE);
            if (atk >= 6.0D) {
                level++;
            }
            if (atk >= 12.0D) {
                level++;
            }
        } catch (Throwable ignored) {
            // 没有攻击属性（如蝙蝠）：不加分
        }
        // 伪装型威胁额外加权 —— 防止「看着像杂兵其实很猛」的目标被低估
        if (isDisguisedThreat(e)) {
            level += 2;
        }
        return Math.min(5, level);
    }

    /** 是否是飞行目标。 */
    private static boolean isFlying(LivingEntity e) {
        var t = e.getType();
        return t == net.minecraft.world.entity.EntityType.GHAST
                || t == net.minecraft.world.entity.EntityType.PHANTOM
                || t == net.minecraft.world.entity.EntityType.BAT
                || t == net.minecraft.world.entity.EntityType.BEE
                || t == net.minecraft.world.entity.EntityType.VEX
                || t == net.minecraft.world.entity.EntityType.ALLAY
                || e instanceof net.minecraft.world.entity.FlyingMob
                || e instanceof net.minecraft.world.entity.animal.FlyingAnimal;
    }

    // ==================================================================
    // 目标评分
    // ==================================================================

    /**
     * 目标优先级评分（越小越优先）。
     *
     * <h3>评分因子（按权重）</h3>
     * <table border="1">
     *   <tr><th>因子</th><th>权重</th><th>说明</th></tr>
     *   <tr><td>正在攻击我方玩家</td><td>-1000</td><td>最高优先，救人为先</td></tr>
     *   <tr><td>真菌生物（spore:*）</td><td><b>-600</b></td><td>本整合包主要敌人</td></tr>
     *   <tr><td>飞行目标（防空炮）</td><td>-400</td><td>防空本职</td></tr>
     *   <tr><td>高威胁 / 扮猪吃老虎</td><td>-60×等级</td><td>强敌先打</td></tr>
     *   <tr><td>距离</td><td>+1/格</td><td>近的优先</td></tr>
     *   <tr><td>残血</td><td>+HP×0.3</td><td>能补刀就补刀</td></tr>
     * </table>
     *
     * <p><b>苦力怕不作为优先目标。</b>
     * 它只炸玩家、不炸炮塔，对塔本身无威胁；
     * 优先打它反而会抢走本该用于真菌的火力。</p>
     */
    public static double targetScore(LivingEntity e, Vec3 turret, Player owner) {
        return targetScore(e, turret, owner, false);
    }

    /** 带「是否防空炮」的评分。 */
    public static double targetScore(LivingEntity e, Vec3 turret, Player owner,
                                     boolean antiAir) {
        double dist = e.position().distanceTo(turret);
        double score = dist;

        // ---------- 0. 敌方投掷物：最高优先级 ----------
        //
        // 作者指定：「这些炮弹都是敌人的，优先级高，核弹最高」。
        // 肿瘤核弹一旦落地会连锁三连爆（见 TumoroidNuke.explodeNuke），
        // 属于"必须在空中处理掉"的目标；肉炸弹次之。
        //
        // 权重取得比「正在攻击我方玩家」还高 —— 因为核弹落地是全灭级别的
        // 后果，而玩家被怪追还有反应时间。
        double threat = projectileThreat(e);
        if (threat > 0.0D) {
            score -= threat;
        }

        // ---------- 0.5 高危火力源（菌械重炮）----------
        //
        // 作者指定：它是炮弹的发射者，要先打掉它才能止住炮弹来源。
        // 权重 1800，介于核弹（2000）与普通「正在打玩家」（1000）之间。
        score -= highThreatBonus(e);

        // ---------- 1. 正在攻击我方玩家：最高优先 ----------
        if (owner != null && e instanceof net.minecraft.world.entity.Mob mob) {
            LivingEntity attacking = mob.getTarget();
            if (attacking != null && attacking.getUUID().equals(owner.getUUID())) {
                score -= 1000.0D;
            }
        }

        // ---------- 2. 真菌生物与灾厄 Boss 优先（spore:*）----------
        // 本整合包的主要敌人是真菌，其中灾厄/蜂巢心智拥有最高地面威胁，必须压过普通感染体
        if (isFungal(e)) {
            score -= 600.0D;
            int sporeTier = com.fib.fib.fungified.SporeHierarchy.getMobTier(e);
            if (sporeTier >= com.fib.fib.fungified.SporeHierarchy.TIER_CALAMITY) {
                score -= 1200.0D;
            } else if (sporeTier >= com.fib.fib.fungified.SporeHierarchy.TIER_HYPER_MID) {
                score -= 300.0D;
            }
        }

        // ---------- 3. 飞行目标（防空炮本职）----------
        if (antiAir && isFlying(e)) {
            score -= 400.0D;
        }

        // ---------- 4. 高威胁 / 扮猪吃老虎 ----------
        score -= threatLevel(e) * 60.0D;

        // ---------- 5. 残血补刀（轻微，设置上限防止高血量灾厄 Boss 被扣成最低优先级）----------
        // 注：苦力怕不在这里处理 —— 它在 isHostileToTurret 阶段
        // 就被完全排除，根本不会进入评分。
        score += Math.min(e.getHealth(), 100.0F) * 0.15D;

        return score;
    }

    // ==================================================================
    // 敌方投掷物识别（作者指定：优先级高，核弹最高）
    // ==================================================================

    /** 肿瘤核弹的注册名 —— 孢子模组的核弹实体。 */
    public static final String SPORE_TUMOROID_NUKE = "spore:tumoroid_nuke";
    /** 肉炸弹（两种）。 */
    public static final String SPORE_FLESH_BOMB = "spore:flesh_bomb";
    public static final String SPORE_DROWNED_FLESH_BOMB = "spore:drowned_flesh_bomb";

    /**
     * 敌方投掷物造成的「优先级加成」（越大越优先，0 = 不是投掷物）。
     *
     * <table border="1">
     *   <tr><th>实体</th><th>加成</th><th>理由</th></tr>
     *   <tr><td>{@code spore:tumoroid_nuke}</td><td><b>2000</b></td>
     *       <td>核弹落地 = 连锁三连爆，必须最优先拦截</td></tr>
     *   <tr><td>{@code spore:flesh_bomb}</td><td><b>1200</b></td><td>爆炸 + 可能召唤感染体</td></tr>
     *   <tr><td>{@code spore:drowned_flesh_bomb}</td><td><b>1200</b></td><td>同上</td></tr>
     * </table>
     *
     * <p>2000 比「正在攻击我方玩家」的 1000 还高 —— 这是有意为之：
     * 核弹是范围毁灭，优先级必须压过一切单体威胁。</p>
     */
    public static double projectileThreat(LivingEntity e) {
        String id = entityId(e);
        if (id == null) {
            return 0.0D;
        }
        return switch (id) {
            case SPORE_TUMOROID_NUKE -> 2000.0D;
            case SPORE_FLESH_BOMB, SPORE_DROWNED_FLESH_BOMB -> 1200.0D;
            default -> 0.0D;
        };
    }

    /** 是否是敌方投掷物（用注册名判断，不硬编码类引用）。 */
    public static boolean isHostileProjectile(LivingEntity e) {
        return projectileThreat(e) > 0.0D;
    }

    /** 实体注册名（按 EntityType 缓存，热路径零分配；失败返回 null）。 */
    private static String entityId(LivingEntity e) {
        String cached = ENTITY_ID_CACHE.computeIfAbsent(e.getType(), type -> {
            try {
                var key = net.minecraftforge.registries.ForgeRegistries.ENTITY_TYPES.getKey(type);
                return key == null ? "" : key.toString();
            } catch (Throwable ignored) {
                return "";
            }
        });
        return cached.isEmpty() ? null : cached;
    }

    // ==================================================================
    // 可击杀性判定（作者指定：没有血量的生物排除，2 个炮弹除外）
    // ==================================================================

    /**
     * 这些是<b>Boss 的附属部位 / 技术类实体</b>，没有独立血量或打不出有效伤害。
     *
     * <p>来源：孢子模组图鉴的「灾厄生物脱落部位」与「技术类实体」两栏。
     * 炮塔对它们开火是纯浪费弹药 —— 它们要么是无血量的装饰性部位，
     * 要么属于 Boss 的碰撞体，打掉也不会削弱本体。</p>
     *
     * <table border="1">
     *   <tr><th>中文名</th><th>注册名</th><th>类别</th></tr>
     *   <tr><td>强袭魔之尾</td><td>{@code spore:sieger_tail}</td><td>脱落部位</td></tr>
     *   <tr><td>凝袭魔之舌</td><td>{@code spore:licker}</td><td>脱落部位</td></tr>
     *   <tr><td>菌械重炮肢体</td><td>{@code spore:howit_arm}</td><td>脱落部位</td></tr>
     *   <tr><td>蚀刃魔刀臂</td><td>{@code spore:stahl_arm}</td><td>脱落部位</td></tr>
     *   <tr><td>朽翼魔断头</td><td>{@code spore:verfall_head}</td><td>脱落部位</td></tr>
     *   <tr><td>支离破碎的灾厄之躯</td><td>{@code spore:corpse_piece}</td><td>技术类</td></tr>
     *   <tr><td>真菌卷须 / Tentacle</td><td>{@code spore:tentacle}</td><td>技术类</td></tr>
     * </table>
     *
     * <p><b>注意：两个炮弹不在排除名单里</b> ——
     * {@code spore:tumoroid_nuke}（肿瘤核弹）与
     * {@code spore:flesh_bomb}（肉瘤榴弹）必须保留，它们的优先级反而要提高，
     * 见 {@link #projectileThreat}。</p>
     */
    public static final java.util.Set<String> UNKILLABLE_PART_IDS =
            java.util.Set.copyOf(java.util.List.of(
                    "spore:sieger_tail",     // 强袭魔之尾
                    "spore:licker",          // 凝袭魔之舌
                    "spore:howit_arm",       // 菌械重炮肢体
                    "spore:stahl_arm",       // 蚀刃魔刀臂
                    "spore:verfall_head",    // 朽翼魔断头
                    "spore:corpse_piece",    // 支离破碎的灾厄之躯
                    "spore:tentacle"         // 真菌卷须 / Tentacle
            ));

    /**
     * 该目标是否「打不出有效伤害」（应排除）。
     *
     * <p>判定顺序：</p>
     * <ol>
     *   <li>在 {@link #UNKILLABLE_PART_IDS} 名单里 → 排除；</li>
     *   <li>血量上限 ≤ 0 → 排除（泛化兜底，任何模组的无血量实体都适用）；</li>
     *   <li>否则保留。</li>
     * </ol>
     *
     * <p><b>为什么还要第 2 条</b>：不同模组对"无血量"的实现五花八门
     * （有的用 0 血、有的用极低血、有的 override hurt 返回 false）。
     * 用一个通用下限兜住，比维护一张无限增长的名单更可靠。</p>
     */
    public static boolean isKillableTarget(LivingEntity e) {
        String id = entityId(e);
        if (id != null && UNKILLABLE_PART_IDS.contains(id)) {
            return false;
        }
        // 血量上限 ≤ 0 视为"无有效血量"
        return e.getMaxHealth() > 0.0F;
    }

    // ==================================================================
    // 高危火力源（作者指定：菌械重炮优先级高）
    // ==================================================================

    /** 菌械重炮 —— 灾厄生物里负责远程倾泻炮弹的那个。 */
    public static final String SPORE_HOWITZER = "spore:howitzer";

    /**
     * 高危火力源加成（越大越优先）。
     *
     * <p>作者原话：「菌械重炮是这些炮弹的发射者，提高优先级防止它一直发射炮弹，
     * 控住防空炮」。</p>
     *
     * <p>它本身是血厚的灾厄生物，但真正的威胁在于<b>持续产出核弹 / 肉炸弹</b>，
     * 所以优先级要压过普通 Boss —— 只有先打死它，炮塔才不用一直拦炮弹。</p>
     *
     * <table border="1">
     *   <tr><th>目标</th><th>加成</th></tr>
     *   <tr><td>{@code spore:tumoroid_nuke}</td><td>2000（最高）</td></tr>
     *   <tr><td>{@code spore:howitzer} 菌械重炮</td><td><b>1800</b></td></tr>
     *   <tr><td>{@code spore:flesh_bomb} / {@code drowned_flesh_bomb}</td><td>1200</td></tr>
     * </table>
     *
     * <p>为什么核弹仍排第一：核弹是"已经在飞、马上要落地"的即时威胁；
     * 菌械重炮是"持续来源"，虽然要优先处理，但仍排在"眼前就要炸的"之后。</p>
     */
    public static double highThreatBonus(LivingEntity e) {
        String id = entityId(e);
        if (id == null) {
            return 0.0D;
        }
        return SPORE_HOWITZER.equals(id) ? 1800.0D : 0.0D;
    }
}
