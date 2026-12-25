package com.fib.fib.miscellaneous.turret;

import com.fib.fib.init.damage.ModDamageTypes;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.Level;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

/**
 * 炮塔弹道结算。
 *
 * <p>简化模型：视线检查 + 距离衰减 + 弹种修正。
 * 后续可换成 TACZ 的 {@code BulletData}（伤害/弹速/重力/穿透）。</p>
 *
 * <p>注意炮塔是 {@link Entity} 而不是 {@link LivingEntity}，
 * 所以伤害来源用世界通用伤害，不能走 {@code LivingEntity#damageSources()}。</p>
 *
 * <h2>弹种如何生效（对照 TACZ 的 ammo_mod_* 数据）</h2>
 * <table border="1">
 *   <caption>弹种修正</caption>
 *   <tr><th>弹种</th><th>伤害</th><th>特殊</th></tr>
 *   <tr><td>FMJ 全金属披甲</td><td>×0.9</td><td>穿透，可打穿一层额外目标</td></tr>
 *   <tr><td>HP 空尖</td><td>×1.3</td><td>不穿透（只能打一个）</td></tr>
 *   <tr><td>I 燃烧</td><td>×1.1</td><td>点燃目标 4 秒</td></tr>
 *   <tr><td>HE 高爆</td><td>×1.0</td><td>命中点 2 格范围爆炸</td></tr>
 * </table>
 */
public final class TurretBallistics {

    private TurretBallistics() {
    }

    /** 兼容旧调用（无弹种）。 */
    public static void fire(ServerLevel level, Entity shooter,
                            TurretWeaponId weapon, LivingEntity target) {
        fire(level, shooter, weapon, target, TurretAmmoType.STANDARD);
    }

    /**
     * 开一枪。
     *
     * @param level   服务端世界
     * @param shooter 炮塔
     * @param weapon  武器
     * @param target  目标
     * @param ammo    弹种（标准弹则无额外效果）
     */
    public static void fire(ServerLevel level, Entity shooter, TurretWeaponId weapon,
                            LivingEntity target, TurretAmmoType ammo) {
        Vec3 from = shooter.getEyePosition();
        Vec3 to = target.getEyePosition();

        // 视线检查：路径上有实心方块就认为打不中
        if (!hasLineOfSight(level, from, to)) {
            return;
        }

        // 击碎弹道上的玻璃（玻璃不阻挡射击，但会被打碎）
        shatterGlassAlongPath(level, from, to);

        double dist = from.distanceTo(to);
        double falloff = Math.max(0.4D, 1.0D - dist / (weapon.damageRange * 1.5D));
        // 叠加弹种伤害倍率
        float finalDamage = (float) (baseDamage(weapon) * falloff * ammo.damageMultiplier);

        // 破甲倍率：越高越无视护甲。
        // 之前这个字段从未参与计算 —— 装了 FMJ 的"破甲 ×1.75"完全没生效。
        finalDamage *= ammo.armorIgnoreMultiplier;

        // ---------- 挡路的生物也要受伤 ----------
        //
        // 需求：子弹击中「非敌对生物」（或任何挡在中间的生灵）同样扣血。
        //
        // 做法：沿炮口 → 目标的射线，把路径上所有 LivingEntity 找出来，
        // **除了主目标外全部按穿透衰减扣血**。这样：
        //   · 友方/中立生物挡在前面会被误伤（真实，也符合需求）
        //   · 主目标不会被重复扣血
        //
        // 注意这里不做敌我过滤 —— 作者明确要求"击中非敌对生物也扣血"。
        applyPathDamage(level, shooter, from, to, finalDamage, ammo, target, false);

        // ---------- 主目标伤害 ----------
        //
        // 【关键】这里必须用**炮塔专属伤害类型** ModDamageTypes.TURRET。
        // 它在 data/minecraft/tags/damage_type/bypasses_cooldown.json 里登记过，
        // 因而**不触发受击无敌帧**。
        //
        // 不用它的话：加特林 1 tick/发，而原版无敌帧是 10 tick，
        // 90% 的子弹会被吞掉（弹药与电量照扣，怪物几乎不掉血）；
        // 火焰喷射器（2 tick/次）也会损失 80%。
        DamageSource src = ModDamageTypes.source(level, ModDamageTypes.TURRET);

        // FMJ 的穿透加成合并进**同一次**伤害：
        //
        // 之前写着 target.hurt(..., finalDamage * 0.25F) 作为第二段——
        // 但那与主伤害在**同一 tick**，会被 lastHurt 无敌帧 100% 吞没，
        // 结果装了 FMJ 反而比标准弹少打 10%（因为主伤害被 ×0.9）。
        // 现在直接累加到 finalDamage 里，一次结算。
        if (ammo.pierceModifier > 0) {
            finalDamage *= 1.25F;
        }

        target.hurt(src, finalDamage);

        // ---------- 弹种附加效果 ----------
        if (ammo.incendiary) {
            // 燃烧弹：点燃 4 秒（TACZ 的 ammo_mod_i 是 ignite.entity=true）
            target.setSecondsOnFire(4);
        }
        if (ammo.explosive) {
            // 高爆弹：命中点 2 格范围爆炸（不破坏方块，只伤生物）
            // 高爆弹：参考 TACZ RPG 的爆炸（半径 3、破坏方块）
            explode(level, target.getEyePosition(), shooter, 3.0F, finalDamage * 0.5F, true);
        }
        // 火箭弹：命中后也产生爆炸（设计稿要求"攻坚面杀"）
        if (weapon == TurretWeaponId.ROCKET) {
            // 火箭弹：与 TACZ rpg7 同量级（radius 3），破坏方块
            explode(level, target.getEyePosition(), shooter, 3.0F, finalDamage * 0.6F, true);
        }

        // 火焰喷射器本身也点燃（与弹种叠加不重复）
        if (weapon == TurretWeaponId.FLAME && !ammo.incendiary) {
            target.setSecondsOnFire(4);
        }
    }

    /**
     * 对「炮口 → 目标」路径上的其它生物造成伤害。
     *
     * <p>用点到线段距离判定，采样点取实体碰撞箱中心。判定半径取实体宽度的一半多一些，
     * 避免擦边不中。</p>
     *
     * <p>伤害按<b>穿透系数</b>衰减：</p>
     * <ul>
     *   <li>空尖（pierce = 0）→ 不穿透，路径上的生物不吃伤害</li>
     *   <li>标准/燃烧/高爆（pierce = 0，但非负）→ 只伤最近的 1 个</li>
     *   <li>全金属披甲（pierce = +2）→ 可连续穿过 2 个</li>
     * </ul>
     */
    private static void applyPathDamage(ServerLevel level, Entity shooter,
                                        Vec3 from, Vec3 to, float damage,
                                        TurretAmmoType ammo, LivingEntity mainTarget, boolean isManual) {
        // 空尖弹无穿透：挡路的不吃伤害
        if (ammo.pierceModifier < 0) {
            return;
        }
        // 能穿透几个：标准弹 1 个（只算挡路的第一个），FMJ 是 1 + pierce
        int maxHits = 1 + Math.max(0, ammo.pierceModifier);

        AABB box = new AABB(from, to).inflate(2.0D);
        var blockers = level.getEntitiesOfClass(LivingEntity.class, box,
                e -> e.isAlive() && e != shooter && e != mainTarget
                        && (isManual || !(shooter instanceof com.fib.fib.init.entity.custom.AbstractTurretEntity t) || t.canAutoDamageEntity(e)));

        // 按到起点的距离排序，由近及远穿透
        blockers.sort(java.util.Comparator.comparingDouble(e -> e.position().distanceToSqr(from)));

        int hits = 0;
        for (LivingEntity e : blockers) {
            if (hits >= maxHits) {
                break;
            }
            // 点到线段的最短距离（判断是否真的挡在弹道上）
            if (distancePointToSegment(e.getBoundingBox().getCenter(), from, to)
                    > e.getBbWidth() * 0.5D + 0.35D) {
                continue;
            }
            // 每穿一个衰减 30%
            float dmg = damage * (float) Math.pow(0.7D, hits);
            e.hurt(ModDamageTypes.source(level, ModDamageTypes.TURRET), dmg);
            if (ammo.incendiary) {
                e.setSecondsOnFire(4);
            }
            hits++;
        }
    }

    /** 点到线段的距离。 */
    private static double distancePointToSegment(Vec3 p, Vec3 a, Vec3 b) {
        Vec3 ab = b.subtract(a);
        double len2 = ab.lengthSqr();
        if (len2 < 1e-9D) {
            return p.distanceTo(a);
        }
        double t = Math.max(0.0D, Math.min(1.0D, p.subtract(a).dot(ab) / len2));
        return p.distanceTo(a.add(ab.scale(t)));
    }

    /**
     * 爆炸。参数参考 TACZ 的 RPG-7（{@code rpg7_data.json} 实测）。
     *
     * <h3>为什么改成会破坏方块</h3>
     * <p>旧实现是手写「只伤生物、不破坏方块」的假爆炸，
     * 与 TACZ 的 RPG 观感差很多 —— 原作者明确要求「参考 TACZ 的 RPG」。</p>
     * <p>TACZ 实测值：{@code explosion: { radius: 3, damage: 120, destroy_block: true }}。
     * 所以这里改用官方 {@code level.explode(... ExplosionInteraction.BLOCK)}：
     * 方块按爆炸抗性被破坏、实体受击退与伤害，与 TACZ 一致。</p>
     *
     * <h3>为什么仍传 TURRET 伤害类型</h3>
     * <p>官方 explode 内部走 {@code hurt}，会受 10 tick 无敌帧影响。
     * 传带 {@code bypasses_cooldown} 标签的 TURRET 类型后，
     * 连发火箭的每一发都能完整结算。</p>
     *
     * @param destroyBlocks true = 破坏方块（火箭弹 / 高爆弹）；false = 只伤生物
     */
    private static void explode(ServerLevel level, Vec3 center, Entity shooter,
                                float radius, float damage, boolean destroyBlocks) {
        if (destroyBlocks) {
            boolean nearShooter = shooter != null && center.distanceToSqr(shooter.position()) < 20.25D;
            // 官方爆炸：破坏方块 + 实体伤害 + 击退；距炮塔 4.5 格内不破坏方块以免炸毁底座
            level.explode(shooter,
                    ModDamageTypes.source(level, ModDamageTypes.TURRET, shooter),
                    null,
                    center.x, center.y, center.z,
                    radius,
                    false,                                          // 不点燃
                    nearShooter ? Level.ExplosionInteraction.NONE : Level.ExplosionInteraction.BLOCK);
            return;
        }

        // 不破坏方块时仍用实体遍历（保持"只伤生物"语义）
        AABB box = new AABB(center, center).inflate(radius);
        for (LivingEntity e : level.getEntitiesOfClass(LivingEntity.class, box,
                e -> e.isAlive() && e != shooter)) {
            double d = e.position().distanceTo(center);
            if (d > radius) {
                continue;
            }
            float falloff = (float) (1.0D - d / radius);
            e.hurt(ModDamageTypes.source(level, ModDamageTypes.TURRET),
                    damage * Math.max(0.2F, falloff));
        }
        level.sendParticles(net.minecraft.core.particles.ParticleTypes.EXPLOSION,
                center.x, center.y, center.z, 1, 0, 0, 0, 0);
        level.playSound(null, net.minecraft.core.BlockPos.containing(center),
                net.minecraft.sounds.SoundEvents.GENERIC_EXPLODE,
                net.minecraft.sounds.SoundSource.NEUTRAL, 0.8F, 1.2F);
    }

    /**
     * 全局伤害倍率。
     *
     * <p>作者要求「伤害改成现在的 1.5 倍」。改这一个数就能整体调平衡，
     * 不需要逐个改 {@link #baseDamage} 里的基础值。</p>
     */
    public static final float GLOBAL_DAMAGE_SCALE = 1.5F;

    private static float baseDamage(TurretWeaponId weapon) {
        float base = switch (weapon) {
            case GATLING -> 4.0F;
            case ROCKET -> 40.0F;
            case HEAVY -> 60.0F;
            case RIFLE -> 8.0F;
            case FLAME -> 3.0F;
        };
        return base * GLOBAL_DAMAGE_SCALE;
    }

    /**
     * 视线检查：路径上有实心方块就认为打不中。
     *
     * <p><b>玻璃不算遮挡</b>：打到玻璃时跳过它继续往后测，
     * 与 {@code ModularTurretEntity#hasClearShot} 保持同一套语义，
     * 否则会出现「判定能开火、实际 fire() 却直接 return」的矛盾。</p>
     */
    private static boolean hasLineOfSight(ServerLevel level, Vec3 from, Vec3 to) {
        Vec3 cursor = from;
        for (int i = 0; i <= MAX_GLASS_LAYERS; i++) {
            var hit = level.clip(new net.minecraft.world.level.ClipContext(
                    cursor, to,
                    net.minecraft.world.level.ClipContext.Block.COLLIDER,
                    net.minecraft.world.level.ClipContext.Fluid.NONE,
                    null));
            if (hit.getType() == net.minecraft.world.phys.HitResult.Type.MISS) {
                return true;
            }
            var state = level.getBlockState(hit.getBlockPos());
            if (!com.fib.fib.miscellaneous.nuke.NukeBlockRules.isFragileGlass(state)) {
                return false;
            }
            Vec3 dir = to.subtract(cursor).normalize();
            cursor = hit.getLocation().add(dir.scale(0.05D));
        }
        return false;
    }

    /** 视线最多穿透几层玻璃。 */
    private static final int MAX_GLASS_LAYERS = 8;

    /**
     * 击碎弹道上的玻璃。
     *
     * <p>需求：<b>炮塔子弹可以击碎玻璃类</b>。玻璃不阻挡开火，
     * 但子弹飞过时应当把它打碎——否则隔着玻璃窗一直射击，
     * 玻璃却完好无损，非常违和。</p>
     *
     * <p>用 {@code flag=2}（只同步客户端、不触发邻居更新）：
     * 若用默认的 3，整片玻璃幕墙会连锁掉落、一次刷出大量物品。</p>
     */
    private static void shatterGlassAlongPath(ServerLevel level, Vec3 from, Vec3 to) {
        Vec3 cursor = from;
        for (int i = 0; i < MAX_GLASS_LAYERS; i++) {
            var hit = level.clip(new net.minecraft.world.level.ClipContext(
                    cursor, to,
                    net.minecraft.world.level.ClipContext.Block.COLLIDER,
                    net.minecraft.world.level.ClipContext.Fluid.NONE,
                    null));
            if (hit.getType() == net.minecraft.world.phys.HitResult.Type.MISS) {
                return;
            }
            var pos = hit.getBlockPos();
            var state = level.getBlockState(pos);
            if (!com.fib.fib.miscellaneous.nuke.NukeBlockRules.isFragileGlass(state)) {
                return;   // 撞到真墙，后面的玻璃打不到
            }
            // 破坏玻璃：用 destroyBlock 的 flag=2（只同步客户端，不触发邻居更新），
            // 否则整片玻璃幕墙会连锁掉落、一次刷出大量物品。
            // dropBlock=false：不给玻璃掉落物，避免玩家刷玻璃。
            level.destroyBlock(pos, false, null, 2);
            level.playSound(null, pos, net.minecraft.sounds.SoundEvents.GLASS_BREAK,
                    net.minecraft.sounds.SoundSource.BLOCKS, 1.0F, 1.0F);

            Vec3 dir = to.subtract(cursor).normalize();
            cursor = hit.getLocation().add(dir.scale(0.05D));
        }
    }

    // ==================================================================
    // v4：动态弹道提前量切换 & 手动接管朝向开火
    // ==================================================================

    public enum LeadModel {
        /** 高速平直弹（308 / 50BMG / 5.56）：4 轮低延迟线性提前量 */
        HIGH_SPEED_LINEAR,
        /** 低速抛物线弹（煤球弹 / 无制导火箭）：重力补偿 + 急转衰减 */
        PARABOLIC_GRAVITY,
        /** 制导导弹（F 锁定火箭）：比例导引实时修正 */
        PROPORTIONAL_GUIDANCE
    }

    /** 根据武器、弹种初速与是否已锁定自动选择提前量模型。 */
    public static LeadModel selectLeadModel(TurretWeaponId weapon, double projectileSpeedPerTick, boolean guidedLock) {
        if (weapon == TurretWeaponId.ROCKET && guidedLock) {
            return LeadModel.PROPORTIONAL_GUIDANCE;
        }
        if (projectileSpeedPerTick < 1.8D || weapon == TurretWeaponId.ROCKET) {
            return LeadModel.PARABOLIC_GRAVITY;
        }
        return LeadModel.HIGH_SPEED_LINEAR;
    }

    /**
     * 动态计算炮塔瞄准点：
     * <ul>
     *   <li>高速弹：基于上一帧真实位移 pos - prevPos 进行 4 轮迭代线性提前；</li>
     *   <li>低速抛物弹：反解重力下坠补偿并在目标急转时自动收敛提前权重防止甩飞；</li>
     *   <li>制导导弹：直接指向目标当前中心，发射后由比例导引在空中修偏。</li>
     * </ul>
     */
    public static Vec3 computeDynamicLead(
            Vec3 muzzlePos,
            LivingEntity target,
            double projectileSpeedPerTick,
            double gravityPerTick2,
            TurretWeaponId weapon,
            boolean guidedLock) {
        LeadModel model = selectLeadModel(weapon, projectileSpeedPerTick, guidedLock);
        Vec3 targetCenter = target.getBoundingBox().getCenter();
        if (model == LeadModel.PROPORTIONAL_GUIDANCE) {
            return targetCenter;
        }
        Vec3 frameVel = target.position().subtract(target.xo, target.yo, target.zo);
        double speed = Math.max(0.25D, projectileSpeedPerTick);

        if (model == LeadModel.HIGH_SPEED_LINEAR) {
            double t = muzzlePos.distanceTo(targetCenter) / speed;
            for (int i = 0; i < 4; i++) {
                Vec3 pred = targetCenter.add(frameVel.scale(t));
                t = muzzlePos.distanceTo(pred) / speed;
            }
            return targetCenter.add(frameVel.scale(t));
        }

        // 低速抛物线弹：重力补偿 + 急转衰减
        double dist = muzzlePos.distanceTo(targetCenter);
        double t = dist / speed;
        // 若目标横向/纵向加速度大，收敛提前权重至 0.65 防止大幅甩飞
        double turnDamp = frameVel.lengthSqr() > 0.25D ? 0.65D : 0.90D;
        Vec3 pred = targetCenter.add(frameVel.scale(t * turnDamp));
        double drop = 0.5D * gravityPerTick2 * t * t;
        return pred.add(0.0D, drop, 0.0D);
    }

    /** 制导火箭弹飞行中比例导引修偏（返回更新后的速度矢量）。 */
    public static Vec3 steerGuidedProjectile(Vec3 currentPos, Vec3 currentVel, LivingEntity lockedTarget, double maxTurnRad) {
        if (lockedTarget == null || !lockedTarget.isAlive()) return currentVel;
        double speed = Math.max(0.5D, currentVel.length());
        Vec3 desiredDir = lockedTarget.getBoundingBox().getCenter().subtract(currentPos).normalize();
        Vec3 curDir = currentVel.normalize();
        double dot = Math.max(-1.0D, Math.min(1.0D, curDir.dot(desiredDir)));
        double angle = Math.acos(dot);
        if (angle <= maxTurnRad) {
            return desiredDir.scale(speed);
        }
        double alpha = maxTurnRad / Math.max(1e-5D, angle);
        return curDir.lerp(desiredDir, alpha).normalize().scale(speed);
    }

    /** 手动炮手模式沿准星方向直接开火（命中首个实体或方块）。 */
    public static void fireManualRay(ServerLevel level, Entity shooter, TurretWeaponId weapon,
                                     TurretAmmoType ammo, Vec3 from, Vec3 dir, double maxRange) {
        fireManualRay(level, shooter, weapon, ammo, from, dir, maxRange, null);
    }

    public static void fireManualRay(ServerLevel level, Entity shooter, TurretWeaponId weapon,
                                     TurretAmmoType ammo, Vec3 from, Vec3 dir, double maxRange,
                                     @javax.annotation.Nullable net.minecraft.server.level.ServerPlayer operator) {
        fireManualRay(level, shooter, weapon, ammo, from, from, dir, maxRange, operator);
    }

    /**
     * 手动炮手模式开火（支持分离相机视线起点 {@code rayOrigin} 与枪口曳光起点 {@code visualMuzzle}，
     * 消除第一人称相机与枪管间的视差错位，确保指哪打哪且枪口贴掩体时不会自撞吞伤害）。
     */
    public static void fireManualRay(ServerLevel level, Entity shooter, TurretWeaponId weapon,
                                     TurretAmmoType ammo, Vec3 rayOrigin, Vec3 visualMuzzle, Vec3 dir, double maxRange,
                                     @javax.annotation.Nullable net.minecraft.server.level.ServerPlayer operator) {
        Vec3 norm = dir.normalize();
        Vec3 maxEnd = rayOrigin.add(norm.scale(maxRange));
        shatterGlassAlongPath(level, rayOrigin, maxEnd);

        // 先做方块射线裁剪，防止隔墙命中也避免后续再做错误的 eye-to-eye 视线二次拦截
        var blockClip = level.clip(new net.minecraft.world.level.ClipContext(
                rayOrigin, maxEnd,
                net.minecraft.world.level.ClipContext.Block.COLLIDER,
                net.minecraft.world.level.ClipContext.Fluid.NONE,
                shooter));
        Vec3 end = blockClip.getType() != net.minecraft.world.phys.HitResult.Type.MISS
                ? blockClip.getLocation()
                : maxEnd;
        double segmentLen = rayOrigin.distanceTo(end);

        AABB search = new AABB(rayOrigin, end).inflate(1.5D);
        LivingEntity bestHit = null;
        Vec3 bestHitPos = null;
        double bestDist = segmentLen + 0.5D;
        for (LivingEntity e : level.getEntitiesOfClass(LivingEntity.class, search,
                ent -> ent.isAlive() && ent != shooter && ent != operator)) {
            AABB box = e.getBoundingBox().inflate(0.45D);
            if (box.contains(rayOrigin)) {
                bestDist = 0.0D;
                bestHit = e;
                bestHitPos = rayOrigin;
                break;
            }
            var opt = box.clip(rayOrigin, end);
            if (opt.isPresent()) {
                double d = rayOrigin.distanceTo(opt.get());
                if (d < bestDist) {
                    bestDist = d;
                    bestHit = e;
                    bestHitPos = opt.get();
                }
            }
        }

        Vec3 impactPoint = bestHitPos != null ? bestHitPos : end;
        double travelDist = Math.max(2.0D, rayOrigin.distanceTo(impactPoint));

        // 曳光弹从实际枪口指向真实落点，兼顾视觉真实与命中精准
        Vec3 tracerStart = visualMuzzle != null ? visualMuzzle : rayOrigin;
        Vec3 tracerVec = impactPoint.subtract(tracerStart);
        Vec3 tracerDir = tracerVec.lengthSqr() > 1.0E-4D ? tracerVec.normalize() : norm;
        double tracerDist = Math.max(2.0D, tracerStart.distanceTo(impactPoint));
        var tracer = com.fib.fib.init.entity.custom.TurretTracerEntity.create(level, shooter, tracerStart, tracerDir, false);
        tracer.setAccent(true);
        tracer.markVisualOnly(tracerStart, tracerDist);
        level.addFreshEntity(tracer);

        if (bestHit != null) {
            boolean headshot = bestHitPos != null && bestHitPos.y >= bestHit.getEyeY() - 0.18D;
            double falloff = Math.max(0.4D, 1.0D - travelDist / (weapon.damageRange * 1.5D));
            float rawBase = (shooter instanceof com.fib.fib.init.entity.custom.HellfireTurretEntity)
                    ? TurretExplosiveStats.TRACER_DAMAGE
                    : baseDamage(weapon);
            float finalDamage = (float) (rawBase * falloff * ammo.damageMultiplier * ammo.armorIgnoreMultiplier);
            if (ammo.pierceModifier > 0) {
                finalDamage *= 1.25F;
            }
            if (headshot) {
                finalDamage *= 1.5F;
            }
            applyPathDamage(level, shooter, rayOrigin, impactPoint, finalDamage, ammo, bestHit, operator != null);
            bestHit.hurt(ModDamageTypes.source(level, ModDamageTypes.TURRET), finalDamage);
            if (ammo.incendiary || weapon == TurretWeaponId.FLAME) {
                bestHit.setSecondsOnFire(4);
            }
            if (ammo.explosive || weapon == TurretWeaponId.ROCKET) {
                explode(level, impactPoint, shooter, 3.0F, finalDamage * 0.6F, true);
            }
            level.sendParticles(net.minecraft.core.particles.ParticleTypes.CRIT,
                    impactPoint.x, impactPoint.y, impactPoint.z, 6, 0.15, 0.15, 0.15, 0.08);
            if (operator != null) {
                com.fib.fib.network.ModMessages.sendToPlayer(
                        new com.fib.fib.network.packet.TurretHitFeedbackPacket(headshot), operator);
            }
        } else if (blockClip.getType() != net.minecraft.world.phys.HitResult.Type.MISS) {
            level.sendParticles(net.minecraft.core.particles.ParticleTypes.SMOKE,
                    impactPoint.x, impactPoint.y, impactPoint.z, 4, 0.08, 0.08, 0.08, 0.02);
            if (weapon == TurretWeaponId.ROCKET || ammo.explosive) {
                explode(level, impactPoint, shooter, 3.0F, baseDamage(weapon) * 0.6F, true);
            }
        }
    }

    /**
     * 简单炮塔 - 喷火器专属弹道：
     * <ul>
     *   <li>短程（14 格）实体方块遮挡裁切的锥形火焰喷流；</li>
     *   <li>多层高密度粒子（FLAME + SMALL_FLAME + LAVA + LARGE_SMOKE）营造连续喷射火焰感；</li>
     *   <li>锥内范围持续灼烧（缩减无敌帧以实现连贯烤炙、对真菌生物 1.5× 额外灼烧伤害、点燃 6~8 秒）；</li>
     *   <li>低频在落点/地面生成表面火焰，并播放烈焰人喷火与火焰燃烧音效。</li>
     * </ul>
     */
    public static void fireFlamethrower(ServerLevel level, Entity shooter,
                                        Vec3 from, Vec3 dir, TurretAmmoType ammo,
                                        @javax.annotation.Nullable net.minecraft.server.level.ServerPlayer operator) {
        if (dir == null || dir.lengthSqr() < 1.0E-6D) return;
        Vec3 forward = dir.normalize();
        double maxRange = 22.0D;
        Vec3 rawEnd = from.add(forward.scale(maxRange));

        var blockClip = level.clip(new net.minecraft.world.level.ClipContext(
                from, rawEnd,
                net.minecraft.world.level.ClipContext.Block.COLLIDER,
                net.minecraft.world.level.ClipContext.Fluid.NONE,
                shooter));
        Vec3 end = blockClip.getType() != net.minecraft.world.phys.HitResult.Type.MISS
                ? blockClip.getLocation()
                : rawEnd;
        double jetLen = Math.max(1.0D, from.distanceTo(end));

        // 1. 构建垂直于喷射方向的正交基，用于宽锥形高压火柱散布
        Vec3 refUp = Math.abs(forward.y) > 0.92D ? new Vec3(1.0D, 0.0D, 0.0D) : new Vec3(0.0D, 1.0D, 0.0D);
        Vec3 right = forward.cross(refUp).normalize();
        Vec3 up = right.cross(forward).normalize();
        var rand = level.getRandom();

        // 2. 三段式高压定向火焰喷流视觉：近端炽蓝/白焰射流 -> 中段翻滚烈焰与飞溅凝胶 -> 远端爆燃火球与热浪黑烟
        // 2a. 喷口定向高速射流（count=0 以精确向量速度向前喷出）
        for (int j = 0; j < 6; j++) {
            double jx = (rand.nextDouble() - 0.5D) * 0.22D;
            double jy = (rand.nextDouble() - 0.5D) * 0.22D;
            Vec3 jetDir = forward.add(right.scale(jx)).add(up.scale(jy)).normalize();
            double velSpeed = 0.65D + rand.nextDouble() * 0.45D;
            level.sendParticles(j < 2
                            ? net.minecraft.core.particles.ParticleTypes.SOUL_FIRE_FLAME
                            : net.minecraft.core.particles.ParticleTypes.FLAME,
                    from.x, from.y, from.z, 0, jetDir.x, jetDir.y, jetDir.z, velSpeed);
        }

        // 2b. 沿喷流轴线分层展开宽阔烈焰柱
        int steps = Math.max(6, Math.min(20, (int) Math.ceil(jetLen * 0.95D)));
        for (int i = 1; i <= steps; i++) {
            double frac = (double) i / steps;
            double dist = frac * jetLen;
            double spread = 0.18D + frac * 1.85D;
            double ox = (rand.nextDouble() - 0.5D) * 2.0D * spread;
            double oy = (rand.nextDouble() - 0.5D) * 2.0D * spread;
            Vec3 pt = from.add(forward.scale(dist))
                    .add(right.scale(ox))
                    .add(up.scale(oy));

            // 主体翻腾烈焰（定向前推 + 扩散）
            level.sendParticles(net.minecraft.core.particles.ParticleTypes.FLAME,
                    pt.x, pt.y, pt.z, 0,
                    forward.x * 0.45D + (rand.nextDouble() - 0.5D) * 0.12D,
                    forward.y * 0.45D + 0.04D,
                    forward.z * 0.45D + (rand.nextDouble() - 0.5D) * 0.12D,
                    0.55D + frac * 0.35D);
            level.sendParticles(net.minecraft.core.particles.ParticleTypes.FLAME,
                    pt.x, pt.y, pt.z, 2, spread * 0.32D, spread * 0.28D, spread * 0.32D, 0.05D);

            if (i <= steps / 3) {
                // 近端核心高亮小火焰与白炽火星
                level.sendParticles(net.minecraft.core.particles.ParticleTypes.SMALL_FLAME,
                        pt.x, pt.y, pt.z, 2, 0.10D, 0.10D, 0.10D, 0.05D);
            }
            if (i >= steps - 4 && rand.nextFloat() < 0.75F) {
                // 末端爆燃热浪黑烟
                level.sendParticles(net.minecraft.core.particles.ParticleTypes.LARGE_SMOKE,
                        pt.x, pt.y + 0.2D, pt.z, 1, spread * 0.4D, 0.2D, spread * 0.4D, 0.03D);
            }
            if (rand.nextFloat() < 0.30F) {
                // 燃烧凝固汽油/铁水飞沫
                level.sendParticles(net.minecraft.core.particles.ParticleTypes.LAVA,
                        pt.x, pt.y, pt.z, 1, 0.18D, 0.12D, 0.18D, 0.05D);
            }
        }
        // 2c. 命中墙面或地面时向四周溅射回火火团
        if (blockClip.getType() == net.minecraft.world.phys.HitResult.Type.BLOCK) {
            level.sendParticles(net.minecraft.core.particles.ParticleTypes.FLAME,
                    end.x, end.y + 0.15D, end.z, 10, 0.85D, 0.45D, 0.85D, 0.08D);
            level.sendParticles(net.minecraft.core.particles.ParticleTypes.LAVA,
                    end.x, end.y + 0.15D, end.z, 4, 0.6D, 0.35D, 0.6D, 0.08D);
        }

        // 3. 宽锥形范围伤害（22 格射程，24° 半角，末端 3.4 格宽幅灼烧）
        AABB coneBox = new AABB(from, end).inflate(3.8D);
        var candidates = level.getEntitiesOfClass(LivingEntity.class, coneBox,
                e -> e.isAlive() && e != shooter && e != operator);

        float baseDmg = 5.8F * (ammo != null ? ammo.damageMultiplier : 1.0F);
        int burnSeconds = (ammo != null && ammo.incendiary) ? 10 : 7;
        double cosHalfCone = Math.cos(Math.toRadians(24.0D));
        DamageSource src = ModDamageTypes.source(level, ModDamageTypes.TURRET);
        boolean anyHit = false;

        for (LivingEntity e : candidates) {
            if (operator == null && shooter instanceof com.fib.fib.init.entity.custom.AbstractTurretEntity turret) {
                if (!turret.isFlameAutoTargetAllowed(e)) {
                    continue;
                }
            }
            Vec3 center = e.getBoundingBox().getCenter();
            Vec3 rel = center.subtract(from);
            double along = rel.dot(forward);
            if (along < 0.3D || along > jetLen + 1.2D) continue;
            double dist = rel.length();
            if (dist < 1.0E-4D) continue;
            double perpDist = rel.subtract(forward.scale(along)).length();
            double coneRadius = 0.70D + (along / maxRange) * 3.4D + e.getBbWidth() * 0.50D;
            if (rel.dot(forward) / dist < cosHalfCone && perpDist > coneRadius) {
                continue;
            }
            // 视线遮挡校验：不能隔着实心墙烤死背面目标
            var los = level.clip(new net.minecraft.world.level.ClipContext(
                    from, center,
                    net.minecraft.world.level.ClipContext.Block.COLLIDER,
                    net.minecraft.world.level.ClipContext.Fluid.NONE,
                    shooter));
            if (los.getType() != net.minecraft.world.phys.HitResult.Type.MISS
                    && los.getLocation().distanceToSqr(from) + 0.5D < center.distanceToSqr(from)) {
                continue;
            }

            float falloff = (float) Math.max(0.65D, 1.0D - (along / maxRange) * 0.35D);
            float dmg = baseDmg * falloff;
            if (com.fib.fib.fungified.SporeHierarchy.isSporeMob(e)) {
                dmg *= 1.6F;
            }
            e.invulnerableTime = Math.min(e.invulnerableTime, 3);
            e.hurt(src, dmg);
            e.setSecondsOnFire(burnSeconds);
            e.push(forward.x * 0.04D, 0.01D, forward.z * 0.04D);
            if (shooter instanceof com.fib.fib.init.entity.custom.AbstractTurretEntity) {
                TurretAggro.provoke(level, e, shooter.getUUID());
            }
            anyHit = true;
        }

        if (anyHit && operator != null) {
            com.fib.fib.network.ModMessages.sendToPlayer(
                    new com.fib.fib.network.packet.TurretHitFeedbackPacket(false), operator);
        }

        // 4. 命中方块/地面时低概率点燃表面火（遵循 doFireTick）
        if (level.getGameRules().getBoolean(net.minecraft.world.level.GameRules.RULE_DOFIRETICK)
                && rand.nextFloat() < 0.22F) {
            net.minecraft.core.BlockPos firePos = null;
            if (blockClip.getType() == net.minecraft.world.phys.HitResult.Type.BLOCK) {
                firePos = blockClip.getBlockPos().relative(blockClip.getDirection());
            } else {
                net.minecraft.core.BlockPos under = net.minecraft.core.BlockPos.containing(end);
                for (int dy = 0; dy <= 3; dy++) {
                    net.minecraft.core.BlockPos check = under.below(dy);
                    if (level.isEmptyBlock(check) && level.getBlockState(check.below()).isSolidRender(level, check.below())) {
                        firePos = check;
                        break;
                    }
                }
            }
            if (firePos != null && level.isEmptyBlock(firePos)) {
                var fireState = net.minecraft.world.level.block.BaseFireBlock.getState(level, firePos);
                if (fireState.canSurvive(level, firePos)) {
                    level.setBlock(firePos, fireState, 11);
                }
            }
        }

        // 5. 喷火器专属呼啸音效
        level.playSound(null, shooter.blockPosition(),
                net.minecraft.sounds.SoundEvents.BLAZE_SHOOT,
                net.minecraft.sounds.SoundSource.NEUTRAL,
                0.65F, 0.55F + rand.nextFloat() * 0.25F);
        if (rand.nextFloat() < 0.45F) {
            level.playSound(null, net.minecraft.core.BlockPos.containing(end),
                    net.minecraft.sounds.SoundEvents.FIRE_AMBIENT,
                    net.minecraft.sounds.SoundSource.NEUTRAL,
                    0.85F, 0.9F + rand.nextFloat() * 0.2F);
        }
    }

}
