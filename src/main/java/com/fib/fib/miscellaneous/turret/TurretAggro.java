package com.fib.fib.miscellaneous.turret;

import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.ai.attributes.Attributes;

import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * 炮塔仇恨系统：让敌人「还手」。
 *
 * <h2>为什么需要这套东西</h2>
 * <p>炮塔继承 {@code Entity} 而不是 {@code LivingEntity}，而原版生物 AI 的目标类型是</p>
 * <pre>
 *   public void Mob#setTarget(net.minecraft.world.entity.LivingEntity target)
 * </pre>
 * <p><b>只接受 LivingEntity</b>。所以 {@code NearestAttackableTargetGoal} /
 * {@code MeleeAttackGoal} 全部无法把炮塔当作目标 ——
 * 敌人被打了只会继续找玩家，表现为「完全不还手」。</p>
 *
 * <h2>做法：导航逼近 + 贴近伤害</h2>
 * <p>既然不能改 AI 目标类型，就绕开 AI 目标那一层，直接操控两件事：</p>
 * <ol>
 *   <li><b>移动</b>：{@code mob.getNavigation().moveTo(x,y,z)} —— 这个方法只吃坐标，
 *       不要求目标是 LivingEntity，所以能让怪主动走过来；</li>
 *   <li><b>伤害</b>：贴近后由炮塔这边主动调用 {@code turret.hurt(...)}，
 *       伤害值取怪物的 {@code ATTACK_DAMAGE} 属性，观感上就是"它咬了一口"。</li>
 * </ol>
 *
 * <h2>仇恨规则（作者指定：谁打我我就打谁）</h2>
 * <ul>
 *   <li>炮塔<b>打中谁</b>，谁就记恨这座炮塔；</li>
 *   <li>仇恨持续 {@link #AGGRO_TICKS}，到期自动消失（避免永久追着打）；</li>
 *   <li>怪物**有玩家目标时优先打玩家**，只在没有目标时才转向炮塔 ——
 *       否则玩家会失去"拉怪"这一战术手段。</li>
 * </ul>
 */
public final class TurretAggro {

    /** 仇恨持续时间（tick）。10 秒。 */
    public static final int AGGRO_TICKS = 200;

    /** 每条仇恨记录。 */
    private static final class Aggro {
        final UUID turretId;
        final ServerLevel level;
        long expireAt;

        Aggro(UUID turretId, ServerLevel level, long expireAt) {
            this.turretId = turretId;
            this.level = level;
            this.expireAt = expireAt;
        }
    }

    /** 上次攻击炮塔的 gameTime（按怪物 UUID）。 */
    private static final Map<UUID, Long> LAST_HIT = new ConcurrentHashMap<>();

    /** 两次攻击的最小间隔（tick）。10 tick = 0.5 秒。 */
    public static final int HIT_INTERVAL_TICKS = 10;

    /** 怪物 UUID → 仇恨记录。 */
    private static final Map<UUID, Aggro> AGGROS = new ConcurrentHashMap<>();

    private TurretAggro() {
    }

    /**
     * 记录仇恨：炮塔打中了某只怪。
     *
     * <p>在 {@code tryFire} 命中后调用。</p>
     */
    public static void provoke(ServerLevel level, LivingEntity target, UUID turretId) {
        if (!(target instanceof Mob)) {
            return;
        }
        AGGROS.put(target.getUUID(),
                new Aggro(turretId, level, level.getGameTime() + AGGRO_TICKS));
    }

    /**
     * 驱动所有仇恨中的怪物朝炮塔移动并在贴近时造成伤害。
     *
     * <p>由炮塔自己每 {@code 10} tick 调一次（低开销）。</p>
     *
     * @param turret     炮塔实体
     * @param level      服务端世界
     * @param reachRange 攻击距离（格）
     */
    public static void tick(net.minecraft.world.entity.Entity turret,
                            ServerLevel level, double reachRange) {
        if (AGGROS.isEmpty()) {
            return;
        }
        long now = level.getGameTime();
        UUID turretId = turret.getUUID();

        for (Map.Entry<UUID, Aggro> e : AGGROS.entrySet()) {
            Aggro a = e.getValue();
            // 过期或不是记恨本塔 → 跳过
            if (now >= a.expireAt || !a.turretId.equals(turretId) || a.level != level) {
                continue;
            }
            var entity = level.getEntity(e.getKey());
            if (!(entity instanceof Mob mob) || !mob.isAlive()) {
                AGGROS.remove(e.getKey());
                continue;
            }
            // 有玩家目标时优先打玩家（保留"拉怪"战术）
            LivingEntity cur = mob.getTarget();
            if (cur != null && cur.isAlive()) {
                continue;
            }

            double dist = mob.distanceTo(turret);
            if (dist > reachRange) {
                // 走位：直接朝坐标移动，不要求目标是 LivingEntity
                mob.getNavigation().moveTo(turret.getX(), turret.getY(), turret.getZ(), 1.0D);
                // 太远就放弃（避免怪物跨半个地图跑来）
                if (dist > reachRange * 4.0D) {
                    AGGROS.remove(e.getKey());
                }
            } else {
                // 贴近：按怪物攻击力咬炮塔一口。
                //
                // 【关键修复】原来用 mob.tickCount % 10 == 0 做节流，
                // 但本方法本身只在炮塔的 tickCount % 10 == 0 时才被调用 ——
                // 两者的 tickCount 相位**互不相关**，同余的概率只有 1/10，
                // 于是 90% 的怪物永远走不进伤害分支，
                // 表现就是「敌人走到炮塔旁边却站着不打」。
                //
                // 现在改用「炮塔侧计时」：记录上次攻击时刻，间隔够久就打，
                // 与怪物自身的 tickCount 完全解耦。
                Long last = LAST_HIT.get(e.getKey());
                if (last == null || now - last >= HIT_INTERVAL_TICKS) {
                    LAST_HIT.put(e.getKey(), now);
                    float dmg = (float) mob.getAttributeValue(Attributes.ATTACK_DAMAGE);
                    if (dmg <= 0.0F) {
                        dmg = 2.0F;   // 没有攻击属性的怪物给个保底
                    }
                    // 让怪物做出挥手动作（观感上是"它咬了一口"）
                    if (mob instanceof net.minecraft.world.entity.monster.Monster) {
                        mob.swing(net.minecraft.world.InteractionHand.MAIN_HAND);
                    }
                    turret.hurt(level.damageSources().mobAttack(mob), dmg);
                }
            }
        }
    }

    /** 清理过期/失效记录（低频调用）。 */
    public static void prune(ServerLevel level) {
        long now = level.getGameTime();
        AGGROS.entrySet().removeIf(e ->
                now >= e.getValue().expireAt || e.getValue().level != level);
    }

    /** 当前仇恨记录数（调试用）。 */
    public static int count() {
        return AGGROS.size();
    }

    public static void clearAll() {
        LAST_HIT.clear();
        AGGROS.clear();
    }
}
