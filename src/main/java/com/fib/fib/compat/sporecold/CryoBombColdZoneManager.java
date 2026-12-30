package com.fib.fib.compat.sporecold;

import com.fib.fib.FIBMod;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.RandomSource;
import com.fib.fib.init.effect.ModEffects;
import com.fib.fib.init.entity.custom.CryoShrapnelEntity;
import net.minecraft.core.particles.BlockParticleOption;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.saveddata.SavedData;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.event.level.LevelEvent;
import net.minecraftforge.event.server.ServerStartingEvent;
import net.minecraftforge.event.server.ServerStoppingEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.ModList;
import net.minecraftforge.fml.common.Mod;

import java.lang.reflect.Field;
import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Proxy;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CopyOnWriteArrayList;

/**
 * 冰冻炸弹环境低温场管理器与 Legendary Survival Overhaul 动态温度代理桥。
 * <p>零编译期依赖：当检测到 {@code legendarysurvivaloverhaul} 加载时，
 * 通过 {@link Proxy} 包装 {@code TemperatureUtil.internal}，将冰冻炸弹爆后产生的
 * 梯度降温直接注入 LSO 的世界温度与玩家目标温度计算中。</p>
 *
 * <p>默认 20°C 室温基准下的梯度降温：</p>
 * <ul>
 *   <li>0–8 格（核心）：-80°C（室温 20°C → -60°C）</li>
 *   <li>8–16 格（靠中心）：-60°C（室温 20°C → -40°C）</li>
 *   <li>16–24 格（靠里）：-40°C（室温 20°C → -20°C）</li>
 *   <li>24–32 格（边缘）：-15°C（室温 20°C → +5°C）</li>
 * </ul>
 */
@Mod.EventBusSubscriber(modid = FIBMod.MOD_ID, bus = Mod.EventBusSubscriber.Bus.FORGE)
public final class CryoBombColdZoneManager {

    private static final String LSO_MOD_ID = "legendarysurvivaloverhaul";
    private static final String SAVED_DATA_NAME = "fib_mod_cryo_bomb_cold_zones";

    /** 冰冻低温场最大影响半径（2 个区块 = 32 格）。 */
    public static final double MAX_RADIUS = 32.0D;
    /** 默认低温场持续时间（5 分钟 = 6000 tick）。 */
    public static final int DEFAULT_DURATION_TICKS = 6000;
    /** 末尾平滑消散窗口（最后 60 秒 = 1200 tick）。 */
    private static final int FADE_OUT_TICKS = 1200;

    /** 运行时内存镜像（按维度索引），供客户端/服务端快速查询而无需反复查 SavedData。 */
    private static final Map<ResourceKey<Level>, List<ColdZone>> ACTIVE_ZONES = new ConcurrentHashMap<>();
    /** 爆后 0~3 秒内的极寒冲击波与二次破片脉冲（确保瞬间冰冻与破片杀伤体感明显）。 */
    private static final Map<ResourceKey<Level>, List<ShockwaveBurst>> ACTIVE_SHOCKWAVES = new ConcurrentHashMap<>();

    private static final class ShockwaveBurst {
        final Vec3 center;
        final long startTick;
        int pulsesFired = 0;

        ShockwaveBurst(Vec3 center, long startTick) {
            this.center = center;
            this.startTick = startTick;
        }
    }

    private static volatile boolean lsoProxyAttempted = false;
    private static volatile boolean lsoProxyInstalled = false;

    private CryoBombColdZoneManager() {
    }

    public static final class ColdZone {
        public final int x;
        public final int y;
        public final int z;
        public final long startTick;
        public final long expireTick;

        public ColdZone(int x, int y, int z, long startTick, long expireTick) {
            this.x = x;
            this.y = y;
            this.z = z;
            this.startTick = startTick;
            this.expireTick = expireTick;
        }

        public float getDeltaAt(BlockPos pos, long now) {
            if (now >= expireTick) return 0.0F;
            double dx = (pos.getX() + 0.5D) - (x + 0.5D);
            double dy = (pos.getY() + 0.5D) - (y + 0.5D);
            double dz = (pos.getZ() + 0.5D) - (z + 0.5D);
            // 水平距离为主，垂直方向适度衰减，避免深层地底或高空误受影响
            double horizDist = Math.sqrt(dx * dx + dz * dz);
            double absDy = Math.abs(dy);
            if (horizDist > MAX_RADIUS || absDy > 24.0D) {
                return 0.0F;
            }
            double effectiveDist = Math.sqrt(dx * dx + dz * dz + (dy * 0.6D) * (dy * 0.6D));
            if (effectiveDist > MAX_RADIUS) {
                return 0.0F;
            }

            float baseDelta;
            if (effectiveDist <= 8.0D) {
                baseDelta = -80.0F; // 20°C -> -60°C
            } else if (effectiveDist <= 16.0D) {
                baseDelta = -60.0F; // 20°C -> -40°C
            } else if (effectiveDist <= 24.0D) {
                baseDelta = -40.0F; // 20°C -> -20°C
            } else {
                baseDelta = -15.0F; // 20°C -> +5°C
            }

            long remaining = expireTick - now;
            if (remaining < FADE_OUT_TICKS) {
                float fade = Math.max(0.0F, (float) remaining / (float) FADE_OUT_TICKS);
                baseDelta *= fade;
            }
            return baseDelta;
        }

        public CompoundTag save() {
            CompoundTag tag = new CompoundTag();
            tag.putInt("x", x);
            tag.putInt("y", y);
            tag.putInt("z", z);
            tag.putLong("start", startTick);
            tag.putLong("expire", expireTick);
            return tag;
        }

        public static ColdZone load(CompoundTag tag) {
            return new ColdZone(
                    tag.getInt("x"),
                    tag.getInt("y"),
                    tag.getInt("z"),
                    tag.getLong("start"),
                    tag.getLong("expire")
            );
        }
    }

    /** 持久化 SavedData，重启存档后未过期的冰冻低温场继续生效。 */
    public static final class ColdZoneSavedData extends SavedData {
        private final List<ColdZone> zones = new ArrayList<>();

        public static ColdZoneSavedData load(CompoundTag tag) {
            ColdZoneSavedData data = new ColdZoneSavedData();
            ListTag list = tag.getList("zones", Tag.TAG_COMPOUND);
            for (int i = 0; i < list.size(); i++) {
                data.zones.add(ColdZone.load(list.getCompound(i)));
            }
            return data;
        }

        @Override
        public CompoundTag save(CompoundTag tag) {
            ListTag list = new ListTag();
            for (ColdZone z : zones) {
                list.add(z.save());
            }
            tag.put("zones", list);
            return tag;
        }

        public List<ColdZone> getZones() {
            return zones;
        }

        public void addZone(ColdZone zone) {
            zones.add(zone);
            setDirty();
        }

        public boolean pruneExpired(long now) {
            boolean removed = zones.removeIf(z -> now >= z.expireTick);
            if (removed) setDirty();
            return removed;
        }
    }

    // ==================== 公共 API ====================

    /**
     * 在指定位置登记一个冰冻炸弹环境低温场。
     */
    /**
     * 登记 0~3 秒爆后极寒冲击波序列（分别在 +0.7s / +1.6s / +2.6s 触发碎冰冲击伤害与二次破片）。
     */
    public static void registerShockwave(ServerLevel level, Vec3 center) {
        ACTIVE_SHOCKWAVES.computeIfAbsent(level.dimension(), k -> new CopyOnWriteArrayList<>())
                .add(new ShockwaveBurst(center, level.getGameTime()));
    }

    private static void tickShockwaves(ServerLevel sl, long now) {
        List<ShockwaveBurst> bursts = ACTIVE_SHOCKWAVES.get(sl.dimension());
        if (bursts == null || bursts.isEmpty()) return;

        int[] pulseDelays = new int[]{14, 32, 52};
        for (ShockwaveBurst burst : bursts) {
            long elapsed = now - burst.startTick;
            while (burst.pulsesFired < pulseDelays.length && elapsed >= pulseDelays[burst.pulsesFired]) {
                int idx = burst.pulsesFired;
                burst.pulsesFired++;
                fireShockwavePulse(sl, burst.center, idx);
            }
        }
        bursts.removeIf(b -> b.pulsesFired >= pulseDelays.length);
    }

    private static void fireShockwavePulse(ServerLevel level, Vec3 center, int pulseIndex) {
        AABB box = new AABB(center, center).inflate(24.0D);
        List<LivingEntity> entities = level.getEntitiesOfClass(LivingEntity.class, box, LivingEntity::isAlive);
        for (LivingEntity entity : entities) {
            double dist = entity.position().distanceTo(center);
            if (dist > 24.0D) continue;
            float dmg = dist <= 8.0D ? 10.0F : (dist <= 16.0D ? 6.0F : 3.0F);
            entity.invulnerableTime = 0;
            boolean hurt = entity.hurt(level.damageSources().freeze(), dmg);
            if (!hurt && entity.isAlive()) {
                entity.invulnerableTime = 0;
                entity.hurt(level.damageSources().magic(), dmg);
            }
            entity.setTicksFrozen(Math.min(entity.getTicksRequiredToFreeze() + 450, entity.getTicksFrozen() + 120));
            entity.addEffect(new MobEffectInstance(ModEffects.FREEZING.get(), 180, dist <= 8.0D ? 2 : 1));
            entity.addEffect(new MobEffectInstance(MobEffects.MOVEMENT_SLOWDOWN, 120, dist <= 8.0D ? 2 : 1));
            SporeColdManager.applyCryoRocketFrostbite(entity);
        }

        // 第 1 次脉冲（+0.7s）追加一轮 12 枚二次极寒破片
        if (pulseIndex == 0) {
            RandomSource rand = level.getRandom();
            for (int i = 0; i < 12; i++) {
                double yaw = (Math.PI * 2.0D * i) / 12.0D + (rand.nextDouble() - 0.5D) * 0.22D;
                double pitch = 0.06D + rand.nextDouble() * 0.26D;
                double speed = 1.35D + rand.nextDouble() * 0.35D;
                double vx = Math.cos(yaw) * Math.cos(pitch);
                double vy = Math.sin(pitch);
                double vz = Math.sin(yaw) * Math.cos(pitch);
                CryoShrapnelEntity shard = new CryoShrapnelEntity(
                        level, center.x + vx * 0.8D, center.y + 0.6D + vy * 0.35D, center.z + vz * 0.8D);
                shard.setDeltaMovement(vx * speed, vy * speed, vz * speed);
                level.addFreshEntity(shard);
            }
        }

        level.playSound(null, center.x, center.y, center.z,
                SoundEvents.PLAYER_HURT_FREEZE, SoundSource.BLOCKS, 2.4F, 0.75F + pulseIndex * 0.12F);
        level.playSound(null, center.x, center.y, center.z,
                SoundEvents.GLASS_BREAK, SoundSource.BLOCKS, 2.0F, 0.85F + pulseIndex * 0.1F);
        level.sendParticles(ParticleTypes.SNOWFLAKE,
                center.x, center.y + 0.8D, center.z, 90, 5.0D + pulseIndex * 2.5D, 2.5D, 5.0D + pulseIndex * 2.5D, 0.18D);
        level.sendParticles(new BlockParticleOption(ParticleTypes.BLOCK, Blocks.PACKED_ICE.defaultBlockState()),
                center.x, center.y + 0.8D, center.z, 45, 4.0D + pulseIndex * 2.0D, 2.0D, 4.0D + pulseIndex * 2.0D, 0.15D);
    }

    public static void registerZone(ServerLevel level, BlockPos center, int durationTicks) {
        installLsoProxy();
        long now = level.getGameTime();
        ColdZone zone = new ColdZone(
                center.getX(), center.getY(), center.getZ(),
                now, now + Math.max(200, durationTicks)
        );
        ColdZoneSavedData data = getSavedData(level);
        data.addZone(zone);
        ACTIVE_ZONES.computeIfAbsent(level.dimension(), k -> new CopyOnWriteArrayList<>()).add(zone);
    }

    /**
     * 获取指定位置由冰冻炸弹低温场带来的环境温度变化量（°C，负数表示降温）。
     * 多枚冰冻炸弹重叠时取最冷值（并允许轻微叠加下探，上限 -90°C）。
     */
    public static float getTemperatureDelta(Level level, BlockPos pos) {
        if (level == null || pos == null) return 0.0F;
        List<ColdZone> zones = ACTIVE_ZONES.get(level.dimension());
        if (zones == null || zones.isEmpty()) return 0.0F;

        long now = level.getGameTime();
        float coldest = 0.0F;
        float extraStack = 0.0F;
        for (ColdZone zone : zones) {
            float d = zone.getDeltaAt(pos, now);
            if (d < 0.0F) {
                if (d < coldest) {
                    if (coldest < 0.0F) {
                        extraStack += coldest * 0.15F;
                    }
                    coldest = d;
                } else {
                    extraStack += d * 0.15F;
                }
            }
        }
        return Math.max(-90.0F, coldest + extraStack);
    }

    public static boolean isLsoProxyInstalled() {
        return lsoProxyInstalled;
    }

    // ==================== LSO 动态代理注入 ====================

    /**
     * 通过动态代理包装 LSO 的 {@code TemperatureUtil.internal}，
     * 拦截 {@code getWorldTemperature(Level, BlockPos)} 与 {@code getPlayerTargetTemperature(Player)}。
     */
    public static void installLsoProxy() {
        if (lsoProxyAttempted) return;
        synchronized (CryoBombColdZoneManager.class) {
            if (lsoProxyAttempted) return;
            lsoProxyAttempted = true;
            if (!ModList.get().isLoaded(LSO_MOD_ID)) {
                return;
            }
            try {
                Class<?> tempUtilCls = Class.forName(
                        "sfiomn.legendarysurvivaloverhaul.api.temperature.TemperatureUtil");
                Class<?> iTempUtilCls = Class.forName(
                        "sfiomn.legendarysurvivaloverhaul.api.temperature.ITemperatureUtil");
                Field internalField = tempUtilCls.getField("internal");
                Object original = internalField.get(null);
                if (original == null) {
                    // LSO 尚未完成初始化，允许后续重试
                    lsoProxyAttempted = false;
                    return;
                }

                Object proxy = Proxy.newProxyInstance(
                        iTempUtilCls.getClassLoader(),
                        new Class<?>[]{iTempUtilCls},
                        (p, method, args) -> {
                            Object result;
                            try {
                                result = method.invoke(original, args);
                            } catch (InvocationTargetException ite) {
                                throw ite.getTargetException();
                            }

                            String name = method.getName();
                            if (result instanceof Float baseVal) {
                                if ("getWorldTemperature".equals(name)
                                        && args != null && args.length == 2
                                        && args[0] instanceof Level lvl
                                        && args[1] instanceof BlockPos bp) {
                                    float delta = getTemperatureDelta(lvl, bp);
                                    return delta != 0.0F ? baseVal + delta : baseVal;
                                }
                                if ("getPlayerTargetTemperature".equals(name)
                                        && args != null && args.length == 1
                                        && args[0] instanceof Player player) {
                                    float delta = getTemperatureDelta(player.level(), player.blockPosition());
                                    return delta != 0.0F ? baseVal + delta : baseVal;
                                }
                            }
                            return result;
                        }
                );

                internalField.set(null, proxy);
                lsoProxyInstalled = true;
                FIBMod.LOGGER.info("[FIBMod] 已安装 Legendary Survival Overhaul 冰冻炸弹环境低温代理。");
            } catch (Throwable t) {
                FIBMod.LOGGER.warn("[FIBMod] 安装 LSO 冰冻炸弹低温代理失败（将仅保留 Spore 低温联动）: {}", t.getMessage());
            }
        }
    }

    // ==================== 生命周期事件 ====================

    private static ColdZoneSavedData getSavedData(ServerLevel level) {
        return level.getDataStorage().computeIfAbsent(
                ColdZoneSavedData::load,
                ColdZoneSavedData::new,
                SAVED_DATA_NAME
        );
    }

    @SubscribeEvent
    public static void onServerStarting(ServerStartingEvent event) {
        installLsoProxy();
    }

    @SubscribeEvent
    public static void onLevelLoad(LevelEvent.Load event) {
        if (event.getLevel() instanceof ServerLevel sl) {
            installLsoProxy();
            ColdZoneSavedData data = getSavedData(sl);
            data.pruneExpired(sl.getGameTime());
            if (!data.getZones().isEmpty()) {
                ACTIVE_ZONES.put(sl.dimension(), new CopyOnWriteArrayList<>(data.getZones()));
            }
        }
    }

    @SubscribeEvent
    public static void onLevelTick(TickEvent.LevelTickEvent event) {
        if (event.phase != TickEvent.Phase.END || !(event.level instanceof ServerLevel sl)) return;
        long now = sl.getGameTime();
        tickShockwaves(sl, now);
        List<ColdZone> zones = ACTIVE_ZONES.get(sl.dimension());
        if (zones == null || zones.isEmpty()) return;

        // 每 20 tick 清理过期低温场
        if (now % 20L == 0L) {
            boolean removed = zones.removeIf(z -> now >= z.expireTick);
            if (removed) {
                getSavedData(sl).pruneExpired(now);
            }
        }

        // 每 8 tick 在低温场核心区域飘落寒雾与雪花粒子
        if (now % 8L == 0L) {
            RandomSource rand = sl.getRandom();
            for (ColdZone z : zones) {
                if (now >= z.expireTick) continue;
                BlockPos center = new BlockPos(z.x, z.y, z.z);
                if (!sl.isLoaded(center)) continue;
                for (int i = 0; i < 6; i++) {
                    double angle = rand.nextDouble() * Math.PI * 2.0D;
                    double r = rand.nextDouble() * 18.0D;
                    double px = z.x + 0.5D + Math.cos(angle) * r;
                    double pz = z.z + 0.5D + Math.sin(angle) * r;
                    double py = z.y + 0.5D + rand.nextDouble() * 6.0D;
                    sl.sendParticles(ParticleTypes.SNOWFLAKE, px, py, pz, 1, 0.15, -0.05, 0.15, 0.02);
                }
            }
        }
    }

    @SubscribeEvent
    public static void onLevelUnload(LevelEvent.Unload event) {
        if (event.getLevel() instanceof ServerLevel sl) {
            ACTIVE_ZONES.remove(sl.dimension());
            ACTIVE_SHOCKWAVES.remove(sl.dimension());
        }
    }

    @SubscribeEvent
    public static void onServerStopping(ServerStoppingEvent event) {
        ACTIVE_ZONES.clear();
        ACTIVE_SHOCKWAVES.clear();
    }
}
