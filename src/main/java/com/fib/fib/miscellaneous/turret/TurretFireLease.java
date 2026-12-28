package com.fib.fib.miscellaneous.turret;

import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.phys.Vec3;

import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * 火力分配与有电台网络的智能协同火控系统（NFCS v4）。
 *
 * <p>保留 v2/v3 全部静态方法签名零破坏兼容，同时在接入电台网络时提供 5 大协同能力：</p>
 * <ol>
 *   <li><b>全网共享视野与预瞄转塔</b>（{@link #reportDetection} / {@link #getSharedThreats}）；</li>
 *   <li><b>弹种与目标智能匹配</b>（防空拦截 / 5+ 集群面杀伤 / Boss 破甲+控场）；</li>
 *   <li><b>过热轮换与备弹均衡</b>（过热 ≥ 80% 或弹药告急时平滑移交邻塔）；</li>
 *   <li><b>在途伤害追踪与防鞭尸</b>（{@link #registerIncomingDamage} / {@link #isOverkillMet}）；</li>
 *   <li><b>紧急抢占与动态标记优先</b>（高危弹道、&lt;16m 破防、中键 2s 标记目标）。</li>
 * </ol>
 */
public final class TurretFireLease {

    public static final int RELEASE_AFTER_UNFIREABLE_TICKS = 40;
    /** 过热轮换阈值（80%）。 */
    public static final float THERMAL_HANDOFF_RATIO = 0.80f;

    private static final Map<UUID, List<Lease>> LEASES = new ConcurrentHashMap<>();
    private static final Map<UUID, ManualOrder> MANUAL_ORDERS = new ConcurrentHashMap<>();
    /** NFCS 1：全网共享侦测缓存 (networkId -> (targetUuid -> ThreatIntel)) */
    private static final Map<String, Map<UUID, ThreatIntel>> SHARED_INTEL = new ConcurrentHashMap<>();
    /** NFCS 4：在途伤害登记表 (targetUuid -> List<IncomingHit>) */
    private static final Map<UUID, List<IncomingHit>> INCOMING_DAMAGE = new ConcurrentHashMap<>();

    private static final class Lease {
        final UUID holder;
        final long expireAt;
        final int dimension;

        Lease(UUID holder, long expireAt, int dimension) {
            this.holder = holder;
            this.expireAt = expireAt;
            this.dimension = dimension;
        }
    }

    public record ManualOrder(UUID targetUuid, long expireAt, int dimension) {}

    public record ThreatIntel(
            UUID targetUuid,
            Vec3 pos,
            Vec3 velocity,
            float hp,
            boolean airborne,
            boolean boss,
            long expireTick
    ) {}

    private record IncomingHit(float damage, long expireTick) {}

    private TurretFireLease() {
    }

    // ==================================================================
    // NFCS v4：智能协同火控扩展 API
    // ==================================================================

    /** NFCS 1：炮塔/电台雷达上报探测到的威胁，供同网被遮挡或边缘友军预瞄转塔。 */
    public static void reportDetection(String networkId, LivingEntity target, long gameTime) {
        if (networkId == null || networkId.isBlank() || target == null || !target.isAlive()) return;
        Map<UUID, ThreatIntel> netIntel = SHARED_INTEL.computeIfAbsent(networkId, k -> new ConcurrentHashMap<>());
        Vec3 vel = target.position().subtract(target.xo, target.yo, target.zo);
        boolean airborne = !target.onGround();
        boolean boss = target.getMaxHealth() >= 150.0f;
        netIntel.put(target.getUUID(), new ThreatIntel(
                target.getUUID(),
                target.getEyePosition(),
                vel,
                target.getHealth(),
                airborne,
                boss,
                gameTime + 40L));
    }

    /** NFCS 1：读取同网共享威胁列表，用于无直视目标时的预瞄转塔（Pre-Slew）。 */
    public static List<ThreatIntel> getSharedThreats(String networkId, long gameTime) {
        if (networkId == null || networkId.isBlank()) return Collections.emptyList();
        Map<UUID, ThreatIntel> map = SHARED_INTEL.get(networkId);
        if (map == null || map.isEmpty()) return Collections.emptyList();
        map.entrySet().removeIf(e -> gameTime >= e.getValue().expireTick());
        return new ArrayList<>(map.values());
    }

    /** NFCS 2 & 5：结合弹种专长、集群密度、破防距离与中键动态标记计算目标优先级得分（越高越优先）。 */
    public static double computeNfcsPriority(
            ServerLevel level,
            String networkId,
            UUID turretId,
            Vec3 turretPos,
            TurretWeaponId weapon,
            TurretAmmoType ammo,
            LivingEntity candidate,
            int clusterCountInChunk) {
        double dist = turretPos.distanceTo(candidate.position());
        double score = 100.0 - dist;

        // 5. 紧急抢占：16m 内近身破防
        if (dist < 16.0) {
            score += 250.0;
        }
        // 5. 动态中键标记最高抢占
        if (networkId != null && !networkId.isBlank()) {
            var net = TurretNetworkSavedData.get(level).getNetwork(networkId);
            if (net != null && net.markedTarget != null
                    && candidate.getUUID().equals(net.markedTarget.targetUuid)
                    && level.getGameTime() <= net.markedTarget.expireTick) {
                score += 500.0;
            }
        }
        // 2. 弹种与目标类型智能匹配
        boolean airborne = !candidate.onGround();
        boolean isBoss = candidate.getMaxHealth() >= 150.0f;
        if (airborne && (weapon == TurretWeaponId.GATLING || weapon == TurretWeaponId.ROCKET)) {
            score += 65.0; // 防空拦截
        }
        if (clusterCountInChunk >= 5 && (weapon == TurretWeaponId.ROCKET || ammo.explosive || ammo.incendiary)) {
            score += 120.0; // 集群面杀伤
        }
        if (isBoss && (weapon == TurretWeaponId.HEAVY || ammo.armorIgnoreMultiplier > 1.1f)) {
            score += 90.0; // 高甲 Boss 破甲攻坚
        }
        return score;
    }

    /** NFCS 3：过热 ≥ 80% 或低弹药时是否应把目标平滑移交邻塔。 */
    public static boolean shouldYieldForThermalOrAmmo(float heatRatio, int ammoCount) {
        return heatRatio >= THERMAL_HANDOFF_RATIO || (ammoCount > 0 && ammoCount <= 8);
    }

    /** NFCS 4：发射时登记在途伤害（飞行时间 flightTicks + 2 tick 缓冲）。 */
    public static void registerIncomingDamage(UUID targetUuid, float damage, long gameTime, int flightTicks) {
        if (targetUuid == null || damage <= 0f) return;
        List<IncomingHit> hits = INCOMING_DAMAGE.computeIfAbsent(targetUuid, k -> new ArrayList<>());
        synchronized (hits) {
            hits.removeIf(h -> gameTime >= h.expireTick());
            hits.add(new IncomingHit(damage, gameTime + Math.max(2, flightTicks)));
        }
    }

    /** NFCS 4：在途伤害是否已足够击杀残血目标（防鞭尸浪费弹药）。 */
    public static boolean isOverkillMet(ServerLevel level, LivingEntity target) {
        if (target == null) return false;
        List<IncomingHit> hits = INCOMING_DAMAGE.get(target.getUUID());
        if (hits == null || hits.isEmpty()) return false;
        long now = level.getGameTime();
        float total = 0f;
        synchronized (hits) {
            hits.removeIf(h -> now >= h.expireTick());
            for (IncomingHit h : hits) {
                total += h.damage();
            }
        }
        return total >= target.getHealth();
    }

    // ==================================================================
    // v3：电台手动指派集火
    // ==================================================================

    /**
     * 手动指派的「无世界」重载。
     *
     * <p>v5 的 RadioCommandPacket 用 {@code assignManual(uuid, uuid, 1200L)} 调用，
     * 但没有传 ServerLevel —— 这里补一个重载，内部取当前服务端主世界。</p>
     *
     * <p>注意：跨维度手动指派会失效（用主世界时间戳），
     * 正常从电台下发的指令都会带 level，走上面的完整重载。</p>
     */
    public static void assignManual(UUID turretId, UUID targetUuid, long durationMillisLikeTicks) {
        net.minecraft.server.MinecraftServer server =
                net.minecraftforge.server.ServerLifecycleHooks.getCurrentServer();
        if (server == null || turretId == null || targetUuid == null) {
            return;
        }
        ServerLevel level = server.overworld();
        int ticks = (int) Math.min(Integer.MAX_VALUE, Math.max(0L, durationMillisLikeTicks));
        assignManual(level, turretId, targetUuid, ticks);
    }
    public static void assignManual(ServerLevel level, UUID turretId, UUID targetUuid, int durationTicks) {
        if (turretId == null || targetUuid == null) return;
        long expire = durationTicks <= 0 ? Long.MAX_VALUE : level.getGameTime() + durationTicks;
        int dim = level.dimension().location().hashCode();
        MANUAL_ORDERS.put(turretId, new ManualOrder(targetUuid, expire, dim));
    }

    public static void releaseManual(UUID turretId) {
        if (turretId != null) {
            MANUAL_ORDERS.remove(turretId);
        }
    }

    public static void releaseAllManualForTarget(UUID targetUuid) {
        if (targetUuid == null) return;
        MANUAL_ORDERS.entrySet().removeIf(e -> targetUuid.equals(e.getValue().targetUuid()));
    }

    @Nullable
    public static UUID getManualTarget(ServerLevel level, UUID turretId) {
        ManualOrder order = MANUAL_ORDERS.get(turretId);
        if (order == null) return null;
        int dim = level.dimension().location().hashCode();
        if (order.dimension() != dim || level.getGameTime() >= order.expireAt()) {
            MANUAL_ORDERS.remove(turretId);
            return null;
        }
        return order.targetUuid();
    }

    public static List<UUID> getShootersOf(ServerLevel level, UUID targetUuid) {
        if (targetUuid == null) return Collections.emptyList();
        List<Lease> list = LEASES.get(targetUuid);
        if (list == null) return Collections.emptyList();
        long now = level.getGameTime();
        List<UUID> result = new ArrayList<>();
        synchronized (list) {
            list.removeIf(l -> now >= l.expireAt);
            for (Lease l : list) {
                result.add(l.holder);
            }
        }
        return result;
    }

    // ==================================================================
    // v2 原有 API（100% 保留兼容）
    // ==================================================================

    public static int allowedShooters(LivingEntity target) {
        int threat = TurretSmartChip.threatLevel(target);
        int base;
        if (threat >= 4) {
            base = 4;
        } else if (threat >= 2) {
            base = 2;
        } else {
            base = 1;
        }
        int cap = TurretConfig.networkMaxShooters();
        return Math.max(1, Math.min(base, cap));
    }

    public static void claimFired(ServerLevel level, UUID turretId,
                                  LivingEntity target, int leaseTicks) {
        if (target == null) return;
        long now = level.getGameTime();
        int dim = level.dimension().location().hashCode();
        UUID key = target.getUUID();

        List<Lease> list = LEASES.computeIfAbsent(key, k -> new ArrayList<>());
        synchronized (list) {
            list.removeIf(l -> now >= l.expireAt || l.dimension != dim);
            for (int i = 0; i < list.size(); i++) {
                if (list.get(i).holder.equals(turretId)) {
                    list.set(i, new Lease(turretId, now + leaseTicks, dim));
                    return;
                }
            }
            list.add(new Lease(turretId, now + leaseTicks, dim));
        }
    }

    public static boolean shouldDeprioritize(ServerLevel level, UUID turretId,
                                             LivingEntity target) {
        if (target == null) return false;
        UUID manual = getManualTarget(level, turretId);
        if (target.getUUID().equals(manual)) {
            return false;
        }
        // NFCS 4：若在途伤害已足够击杀，提前让出目标避免鞭尸
        if (isOverkillMet(level, target)) {
            return true;
        }
        List<Lease> list = LEASES.get(target.getUUID());
        if (list == null) return false;
        long now = level.getGameTime();
        int others;
        synchronized (list) {
            list.removeIf(l -> now >= l.expireAt);
            others = (int) list.stream()
                    .filter(l -> !l.holder.equals(turretId))
                    .count();
        }
        if (others <= 0) return false;
        return others >= allowedShooters(target);
    }

    public static void release(UUID turretId, LivingEntity target) {
        if (target == null) return;
        releaseByTarget(turretId, target.getUUID());
    }

    public static void releaseByTarget(UUID turretId, UUID targetId) {
        List<Lease> list = LEASES.get(targetId);
        if (list == null) return;
        synchronized (list) {
            list.removeIf(l -> l.holder.equals(turretId));
            if (list.isEmpty()) {
                LEASES.remove(targetId);
            }
        }
    }

    public static int shooterCount(ServerLevel level, LivingEntity target) {
        List<Lease> list = LEASES.get(target.getUUID());
        if (list == null) return 0;
        long now = level.getGameTime();
        synchronized (list) {
            list.removeIf(l -> now >= l.expireAt);
            return list.size();
        }
    }

    @Deprecated
    public static boolean isLeasedByOther(ServerLevel level, UUID turretId,
                                          LivingEntity target) {
        return shouldDeprioritize(level, turretId, target);
    }

    public static void prune(ServerLevel level) {
        long now = level.getGameTime();
        LEASES.entrySet().removeIf(e -> {
            List<Lease> list = e.getValue();
            synchronized (list) {
                list.removeIf(l -> now >= l.expireAt);
                return list.isEmpty();
            }
        });
        MANUAL_ORDERS.entrySet().removeIf(e -> now >= e.getValue().expireAt());
        INCOMING_DAMAGE.entrySet().removeIf(e -> {
            List<IncomingHit> hits = e.getValue();
            synchronized (hits) {
                hits.removeIf(h -> now >= h.expireTick());
                return hits.isEmpty();
            }
        });
    }

    public static int leaseCount() {
        return LEASES.size();
    }

    public static void clearAll() {
        LEASES.clear();
        MANUAL_ORDERS.clear();
        SHARED_INTEL.clear();
        INCOMING_DAMAGE.clear();
    }
}
