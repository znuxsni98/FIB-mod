package com.fib.fib.compat.sporecold;

import com.fib.fib.FIBMod;
import com.fib.fib.fungified.SporeHierarchy;
import com.fib.fib.init.effect.ModEffects;
import net.minecraft.core.BlockPos;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.packs.resources.ResourceManager;
import net.minecraft.server.packs.resources.SimplePreparableReloadListener;
import net.minecraft.util.profiling.ProfilerFiller;
import net.minecraft.world.effect.MobEffect;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.event.AddReloadListenerEvent;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.event.entity.living.LivingEvent;
import net.minecraftforge.event.level.LevelEvent;
import net.minecraftforge.event.server.ServerStartingEvent;
import net.minecraftforge.event.server.ServerStoppingEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.ModList;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.registries.ForgeRegistries;

import javax.annotation.Nullable;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CopyOnWriteArrayList;

/**
 * Spore × Legendary Survival Overhaul × 寒冰火箭弹低温削弱核心调度器。
 * <p>特性：
 * <ul>
 *   <li>零编译期 Spore/LSO 依赖，未安装时自动回退 Spore 原版行为；</li>
 *   <li>支持负数温度阈值、按阶层默认阈值 + 单实体 ID 覆盖；</li>
 *   <li>模式 B：按低于阈值的温差递进提升 {@code spore:frostbite} 等级，且不覆盖外部更高等级冻伤；</li>
 *   <li>类器官（Organoid）支持 {@code CAPPED / IMMUNE / FULL} 模式与环境冻伤黑名单（默认含 {@code spore:proto}）；</li>
 *   <li>兼容核心模组寒冰火箭弹：命中叠加 {@code spore:frostbite} + 爆心临时低温场 + {@code fib_mod:freezing} 等效降温。</li>
 * </ul>
 */
@Mod.EventBusSubscriber(modid = FIBMod.MOD_ID, bus = Mod.EventBusSubscriber.Bus.FORGE)
public final class SporeColdManager {

    private static final String SPORE_MOD_ID = "spore";

    /** 单实体有效温度缓存（key = entity.getId()） */
    private static final Map<Integer, CachedTemp> TEMP_CACHE = new ConcurrentHashMap<>();

    /** 实体类型 -> 阶层键缓存（infected / experiment / evolved / organoid / hyper / calamity） */
    private static final Map<EntityType<?>, String> TIER_KEY_CACHE = new ConcurrentHashMap<>();

    /** 各维度的寒冰火箭弹局部低温场 */
    private static final Map<ResourceKey<Level>, List<CryoZone>> CRYO_ZONES = new ConcurrentHashMap<>();

    // Spore 类与配置反射缓存
    private static volatile boolean sporeReflectionInit = false;
    private static Class<?> clsInfected;
    private static Class<?> clsEvolved;
    private static Class<?> clsExperiment;
    private static Class<?> clsHyper;
    private static Class<?> clsOrganoid;
    private static Class<?> clsCalamity;
    private static Object weakToColdConfigValue;
    private static Method configValueGetMethod;

    private record CachedTemp(ResourceKey<Level> dimension, long gameTime, BlockPos pos, float effectiveTemp) {}

    private static final class CryoZone {
        final Vec3 center;
        final double radius;
        final double radiusSqr;
        final long startTick;
        final long expireTick;
        final double peakTempDrop;

        CryoZone(Vec3 center, double radius, long startTick, long expireTick, double peakTempDrop) {
            this.center = center;
            this.radius = radius;
            this.radiusSqr = radius * radius;
            this.startTick = startTick;
            this.expireTick = expireTick;
            this.peakTempDrop = peakTempDrop;
        }
    }

    private SporeColdManager() {
    }

    public static boolean isSporeLoaded() {
        return ModList.get().isLoaded(SPORE_MOD_ID);
    }

    private static void ensureSporeReflection() {
        if (sporeReflectionInit) return;
        synchronized (SporeColdManager.class) {
            if (sporeReflectionInit) return;
            clsInfected = tryLoad("com.Harbinger.Spore.Sentities.BaseEntities.Infected");
            clsEvolved = tryLoad("com.Harbinger.Spore.Sentities.BaseEntities.EvolvedInfected");
            clsExperiment = tryLoad("com.Harbinger.Spore.Sentities.BaseEntities.Experiment");
            clsHyper = tryLoad("com.Harbinger.Spore.Sentities.BaseEntities.Hyper");
            clsOrganoid = tryLoad("com.Harbinger.Spore.Sentities.BaseEntities.Organoid");
            clsCalamity = tryLoad("com.Harbinger.Spore.Sentities.BaseEntities.Calamity");

            try {
                Class<?> sConfig = Class.forName("com.Harbinger.Spore.Core.SConfig");
                Field serverField = sConfig.getField("SERVER");
                Object server = serverField.get(null);
                if (server != null) {
                    Field weakField = server.getClass().getField("weaktocold");
                    weakToColdConfigValue = weakField.get(server);
                    if (weakToColdConfigValue != null) {
                        configValueGetMethod = weakToColdConfigValue.getClass().getMethod("get");
                    }
                }
            } catch (Throwable ignored) {
            }
            sporeReflectionInit = true;
        }
    }

    @Nullable
    private static Class<?> tryLoad(String className) {
        try {
            return Class.forName(className);
        } catch (Throwable ignored) {
            return null;
        }
    }

    public static boolean isSporeWeakToColdEnabled() {
        SporeColdConfig cfg = SporeColdConfig.get();
        if (!cfg.respectSporeWeakToCold) {
            return true;
        }
        ensureSporeReflection();
        if (weakToColdConfigValue != null && configValueGetMethod != null) {
            try {
                Object val = configValueGetMethod.invoke(weakToColdConfigValue);
                if (val instanceof Boolean b) {
                    return b;
                }
            } catch (Throwable ignored) {
            }
        }
        return true;
    }

    // ==================== 生命周期与热重载事件 ====================

    @SubscribeEvent
    public static void onServerStarting(ServerStartingEvent event) {
        SporeColdConfig.loadOrCreate();
    }

    @SubscribeEvent
    public static void onAddReloadListener(AddReloadListenerEvent event) {
        event.addListener(new SimplePreparableReloadListener<Void>() {
            @Override
            protected Void prepare(ResourceManager manager, ProfilerFiller profiler) {
                return null;
            }

            @Override
            protected void apply(Void unused, ResourceManager manager, ProfilerFiller profiler) {
                SporeColdConfig.loadOrCreate();
                TEMP_CACHE.clear();
            }
        });
    }

    @SubscribeEvent
    public static void onLevelTick(TickEvent.LevelTickEvent event) {
        if (event.phase != TickEvent.Phase.END || !(event.level instanceof ServerLevel sl)) return;
        long now = sl.getGameTime();
        if (now % 10L != 0L) return;

        List<CryoZone> zones = CRYO_ZONES.get(sl.dimension());
        if (zones != null && !zones.isEmpty()) {
            zones.removeIf(z -> now >= z.expireTick);
        }

        if (now % 200L == 0L && TEMP_CACHE.size() > 1024) {
            TEMP_CACHE.clear();
        }
    }

    @SubscribeEvent
    public static void onLevelUnload(LevelEvent.Unload event) {
        if (event.getLevel() instanceof ServerLevel sl) {
            CRYO_ZONES.remove(sl.dimension());
            TEMP_CACHE.values().removeIf(c -> c.dimension().equals(sl.dimension()));
        }
    }

    @SubscribeEvent
    public static void onServerStopping(ServerStoppingEvent event) {
        CRYO_ZONES.clear();
        TEMP_CACHE.clear();
    }

    /**
     * 为直接继承自 UtilityEntity 的 Spore 生物（Calamity 与 Organoid）补齐 20-tick 环境低温检测。
     * Infected 及其子类已通过 SporeInfectedColdMixin 接管原版 applyColdWeaknessEffects，不在此重复执行。
     */
    @SubscribeEvent
    public static void onLivingTick(LivingEvent.LivingTickEvent event) {
        LivingEntity entity = event.getEntity();
        if (entity.level().isClientSide || !entity.isAlive()) return;
        if (entity.tickCount % 20 != 0) return;
        if (!isSporeLoaded()) return;

        SporeColdConfig cfg = SporeColdConfig.get();
        if (!cfg.enabled) return;
        if (!SporeHierarchy.isSporeMob(entity)) return;

        ensureSporeReflection();
        if (clsInfected != null && clsInfected.isInstance(entity)) {
            return;
        }
        boolean isCalamity = clsCalamity != null && clsCalamity.isInstance(entity);
        boolean isOrganoid = clsOrganoid != null && clsOrganoid.isInstance(entity);
        if (!isCalamity && !isOrganoid) {
            return;
        }

        applyEnvironmentColdWeakness(entity);
    }

    // ==================== 寒冰火箭弹联动接口 ====================

    private static final int MAX_CRYO_ZONES_PER_DIM = 48;

    /**
     * 在寒冰火箭弹爆心登记一个临时局部低温场，叠加进 Spore 有效环境温度计算。
     */
    public static void registerCryoRocketZone(ServerLevel level, Vec3 center, float explosionRadius) {
        SporeColdConfig cfg = SporeColdConfig.get();
        if (!cfg.enabled || !cfg.cryoRocket.enabled || !cfg.cryoRocket.cryoZoneEnabled) {
            return;
        }
        double radius = Math.max(2.0D, explosionRadius * cfg.cryoRocket.cryoZoneRadiusMultiplier);
        long now = level.getGameTime();
        long expire = now + cfg.cryoRocket.cryoZoneDurationTicks;
        List<CryoZone> zones = CRYO_ZONES.computeIfAbsent(level.dimension(), k -> new CopyOnWriteArrayList<>());
        double mergeDist = Math.max(4.0D, radius * 0.8D);
        double mergeDistSqr = mergeDist * mergeDist;
        for (CryoZone existing : zones) {
            if (now < existing.expireTick && existing.center.distanceToSqr(center) <= mergeDistSqr) {
                return;
            }
        }
        if (zones.size() >= MAX_CRYO_ZONES_PER_DIM) {
            zones.removeIf(z -> now >= z.expireTick);
            if (zones.size() >= MAX_CRYO_ZONES_PER_DIM) {
                zones.remove(0);
            }
        }
        zones.add(new CryoZone(center, radius, now, expire, cfg.cryoRocket.cryoZoneTempDrop));
    }

    /**
     * 寒冰火箭弹直接命中 Spore 实体时施加/叠层 {@code spore:frostbite}（主动武器类 CDU 效果）。
     */
    public static void applyCryoRocketFrostbite(LivingEntity entity) {
        if (entity == null || entity.level().isClientSide || !entity.isAlive()) return;
        if (!isSporeLoaded() || !SporeHierarchy.isSporeMob(entity)) return;

        SporeColdConfig cfg = SporeColdConfig.get();
        if (!cfg.enabled || !cfg.cryoRocket.enabled || !cfg.cryoRocket.applySporeFrostbite) {
            return;
        }

        MobEffect frostbite = ForgeRegistries.MOB_EFFECTS.getValue(SporeHierarchy.FROSTBITE_EFFECT_ID);
        if (frostbite == null) return;

        MobEffectInstance existing = entity.getEffect(frostbite);
        int targetAmp;
        if (existing != null) {
            targetAmp = Math.min(cfg.cryoRocket.frostbiteMaxAmplifier,
                    Math.max(cfg.cryoRocket.frostbiteBaseAmplifier,
                            existing.getAmplifier() + cfg.cryoRocket.frostbiteStackBonus));
        } else {
            targetAmp = Math.min(cfg.cryoRocket.frostbiteMaxAmplifier, cfg.cryoRocket.frostbiteBaseAmplifier);
        }

        int duration = cfg.cryoRocket.frostbiteDurationTicks;
        if (existing != null && existing.getAmplifier() > targetAmp) {
            return;
        }
        int finalDuration = existing != null && existing.getAmplifier() == targetAmp
                ? Math.max(existing.getDuration(), duration)
                : duration;
        entity.addEffect(new MobEffectInstance(frostbite, finalDuration, targetAmp, false, true));
    }

    // ==================== Mixin 回调入口 ====================

    /**
     * 供 {@code SporeInfectedColdMixin#isFreazing} 与 {@code SporeUtilityColdMixin#Cold} 调用。
     * <ul>
     *   <li>返回 {@code Boolean.TRUE / Boolean.FALSE}：由本模块接管判定；</li>
     *   <li>返回 {@code null}：模块关闭或未安装 LSO 且未受低温场/冰冻效果影响，回退到 Spore 原版逻辑。</li>
     * </ul>
     */
    private static boolean isInLsoColdBlacklist(LivingEntity entity) {
        ResourceLocation id = ForgeRegistries.ENTITY_TYPES.getKey(entity.getType());
        return id != null && SporeColdConfig.get().lsoColdBlacklist.contains(id.toString());
    }

    @Nullable
    public static Boolean evaluateIsCold(LivingEntity entity) {
        SporeColdConfig cfg = SporeColdConfig.get();
        if (!cfg.enabled) {
            return null;
        }
        if (isInLsoColdBlacklist(entity)) {
            return Boolean.FALSE;
        }
        if (!isSporeWeakToColdEnabled()) {
            return Boolean.FALSE;
        }

        Float effectiveTemp = getEffectiveTemperature(entity);
        if (effectiveTemp == null) {
            // 未安装 LSO 时：若处于寒冰火箭弹低温场或带有 fib_mod:freezing，仍强制判定为寒冷
            if (hasCryoOrFreezingInfluence(entity)) {
                return Boolean.TRUE;
            }
            return null;
        }
        double threshold = getThresholdForEntity(entity);
        return effectiveTemp < threshold;
    }

    /**
     * 供 {@code SporeInfectedColdMixin#applyColdWeaknessEffects} 调用。
     * 返回 {@code true} 表示已由本模块接管并应取消原版方法；返回 {@code false} 表示放行原版方法。
     */
    public static boolean handleInfectedColdWeakness(LivingEntity entity) {
        SporeColdConfig cfg = SporeColdConfig.get();
        if (!cfg.enabled) {
            return false;
        }
        if (isInLsoColdBlacklist(entity)) {
            return true;
        }
        boolean lsoAvailable = LsoTemperatureBridge.isAvailable();
        boolean hasCryo = hasCryoOrFreezingInfluence(entity);
        if (!lsoAvailable && !hasCryo) {
            return false;
        }
        applyEnvironmentColdWeakness(entity);
        return true;
    }

    // ==================== 核心温度与模式 B 冻伤计算 ====================

    private static void applyEnvironmentColdWeakness(LivingEntity entity) {
        if (entity.level().isClientSide || !entity.isAlive()) return;
        if (!isSporeWeakToColdEnabled()) return;

        SporeColdConfig cfg = SporeColdConfig.get();
        if (isInLsoColdBlacklist(entity)) {
            return;
        }
        ResourceLocation entityId = ForgeRegistries.ENTITY_TYPES.getKey(entity.getType());
        if (entityId != null && cfg.envFrostbiteBlacklist.contains(entityId.toString())) {
            return;
        }

        ensureSporeReflection();
        boolean isOrganoid = clsOrganoid != null && clsOrganoid.isInstance(entity);
        if (isOrganoid && "IMMUNE".equals(cfg.organoidMode)) {
            return;
        }

        Float effectiveTemp = getEffectiveTemperature(entity);
        double threshold = getThresholdForEntity(entity);
        boolean inPowderSnow = entity.isInPowderSnow;

        double deficit = 0.0D;
        boolean triggered = false;

        if (effectiveTemp != null && effectiveTemp < threshold) {
            deficit = threshold - effectiveTemp;
            triggered = true;
        } else if (effectiveTemp == null && hasCryoOrFreezingInfluence(entity)) {
            // 未装 LSO 但受寒冰火箭弹低温场 / freezing 效果影响时，按附加降温量换算温差
            deficit = Math.max(0.0D, -getArtificialColdDelta(entity));
            triggered = true;
        }

        if (!triggered && !inPowderSnow) {
            return;
        }

        int targetAmp;
        if (triggered) {
            int extraLevels = (int) Math.floor(deficit / cfg.degreesPerLevel);
            targetAmp = Math.min(cfg.maxEnvAmplifier, cfg.baseEnvAmplifier + Math.max(0, extraLevels));
        } else {
            // 仅踩在细雪中且环境温度未低于阈值：保持原版 0 级冻伤
            targetAmp = cfg.baseEnvAmplifier;
        }

        if (isOrganoid && "CAPPED".equals(cfg.organoidMode)) {
            targetAmp = Math.min(targetAmp, cfg.organoidMaxEnvAmplifier);
        }

        MobEffect frostbite = ForgeRegistries.MOB_EFFECTS.getValue(SporeHierarchy.FROSTBITE_EFFECT_ID);
        if (frostbite == null) return;

        MobEffectInstance existing = entity.getEffect(frostbite);
        if (existing != null) {
            if (existing.getAmplifier() > targetAmp) {
                // 不降级覆盖外部（CDU/寒冰火箭弹/武器）施加的更高等级冻伤
                return;
            }
            if (existing.getAmplifier() == targetAmp && existing.getDuration() > 25) {
                return;
            }
        }

        entity.addEffect(new MobEffectInstance(frostbite, cfg.envFrostbiteDurationTicks, targetAmp, true, true));
    }

    /**
     * 获取实体的有效环境温度（LSO 世界温度 + 寒冰火箭弹低温场 + fib_mod:freezing 等效降温），带 tick 缓存。
     * 若 LSO 不可用则返回 {@code null}。
     */
    @Nullable
    public static Float getEffectiveTemperature(LivingEntity entity) {
        if (!LsoTemperatureBridge.isAvailable()) {
            return null;
        }
        Level level = entity.level();
        BlockPos pos = entity.blockPosition();
        long now = level.getGameTime();
        SporeColdConfig cfg = SporeColdConfig.get();

        CachedTemp cached = TEMP_CACHE.get(entity.getId());
        if (cached != null
                && cached.dimension().equals(level.dimension())
                && Math.abs(now - cached.gameTime()) < cfg.cacheTicks
                && cached.pos().distManhattan(pos) <= 2) {
            return cached.effectiveTemp();
        }

        Float lsoTemp = LsoTemperatureBridge.getWorldTemperature(level, pos);
        if (lsoTemp == null) {
            return null;
        }

        float effective = (float) (lsoTemp + getArtificialColdDelta(entity));
        TEMP_CACHE.put(entity.getId(), new CachedTemp(level.dimension(), now, pos, effective));
        return effective;
    }

    private static boolean hasCryoOrFreezingInfluence(LivingEntity entity) {
        return getArtificialColdDelta(entity) < -0.01D;
    }

    private static double getArtificialColdDelta(LivingEntity entity) {
        SporeColdConfig cfg = SporeColdConfig.get();
        if (!cfg.cryoRocket.enabled) {
            return 0.0D;
        }
        double delta = 0.0D;

        if (cfg.cryoRocket.cryoZoneEnabled) {
            delta += getCryoZoneTempDelta(entity.level(), entity.position());
        }
        if (cfg.cryoRocket.freezingEffectTempDrop < 0.0D && entity.hasEffect(ModEffects.FREEZING.get())) {
            MobEffectInstance inst = entity.getEffect(ModEffects.FREEZING.get());
            int amp = inst != null ? inst.getAmplifier() : 0;
            // 基础降温 + 每级额外 25%
            delta += cfg.cryoRocket.freezingEffectTempDrop * (1.0D + amp * 0.25D);
        }
        return delta;
    }

    private static double getCryoZoneTempDelta(Level level, Vec3 pos) {
        List<CryoZone> zones = CRYO_ZONES.get(level.dimension());
        long now = level.getGameTime();
        double totalDelta = 0.0D;
        if (zones != null && !zones.isEmpty())
        for (CryoZone zone : zones) {
            if (now >= zone.expireTick) continue;
            double distSqr = pos.distanceToSqr(zone.center);
            if (distSqr > zone.radiusSqr) continue;

            double distFactor = 1.0D - Math.sqrt(distSqr) / zone.radius;
            double totalLife = Math.max(1.0D, zone.expireTick - zone.startTick);
            double timeFactor = Math.max(0.0D, (zone.expireTick - now) / totalLife);
            // 前半段保持较强低温，后半段平滑衰减
            double smoothTime = Math.min(1.0D, timeFactor * 1.5D);
            totalDelta += zone.peakTempDrop * distFactor * smoothTime;
        }
        // 若未启用 LSO 动态温度代理，则将冰冻炸弹低温场同步折算给 Spore 真菌低温判定
        if (!CryoBombColdZoneManager.isLsoProxyInstalled()) {
            totalDelta += CryoBombColdZoneManager.getTemperatureDelta(level, BlockPos.containing(pos));
        }
        // 多发叠加设合理下限，防止极端溢出
        return Math.max(-90.0D, totalDelta);
    }

    /**
     * 解析实体对应的低温阈值：优先单实体 ID 覆盖，其次按真菌阶层基类回退。
     */
    public static double getThresholdForEntity(LivingEntity entity) {
        SporeColdConfig cfg = SporeColdConfig.get();
        ResourceLocation key = ForgeRegistries.ENTITY_TYPES.getKey(entity.getType());
        if (key != null) {
            Double override = cfg.entityThresholds.get(key.toString());
            if (override != null) {
                return override;
            }
        }
        String tierKey = resolveTierKey(entity);
        Double tierVal = cfg.tierThresholds.get(tierKey);
        return tierVal != null ? tierVal : 5.0D;
    }

    private static String resolveTierKey(LivingEntity entity) {
        EntityType<?> type = entity.getType();
        String cached = TIER_KEY_CACHE.get(type);
        if (cached != null) {
            return cached;
        }
        ensureSporeReflection();
        Class<?> clazz = entity.getClass();
        String tier = "infected";
        if (clsCalamity != null && clsCalamity.isAssignableFrom(clazz)) {
            tier = "calamity";
        } else if (clsOrganoid != null && clsOrganoid.isAssignableFrom(clazz)) {
            tier = "organoid";
        } else if (clsHyper != null && clsHyper.isAssignableFrom(clazz)) {
            tier = "hyper";
        } else if (clsExperiment != null && clsExperiment.isAssignableFrom(clazz)) {
            tier = "experiment";
        } else if (clsEvolved != null && clsEvolved.isAssignableFrom(clazz)) {
            tier = "evolved";
        }
        TIER_KEY_CACHE.put(type, tier);
        return tier;
    }
}
