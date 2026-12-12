package com.fib.fib.fungified;

import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.tags.DamageTypeTags;
import net.minecraft.tags.TagKey;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.damagesource.DamageType;
import net.minecraft.world.effect.MobEffect;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.phys.AABB;
import net.minecraftforge.registries.ForgeRegistries;
import org.jetbrains.annotations.Nullable;

import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.util.Set;

/**
 * Spore 生物分级、寒冷伤害 Tag 与 CDU/冻伤兼容桥（零编译期 Spore 依赖，运行时反射缓存）：
 * - 生态位分级：感染体(1) < 进化体(2) < 超进化=未知/实验体=类器官(3) < 灾厄(4) < 心智(5)
 * - 统一寒冷伤害标签：fib_mod:cold_damage（涵盖原版/Goety/LSO/Apothic/TBS 全包寒冷伤害类型）
 * - CDU 与 FrostBite 机制完全遵从 Spore 2.2.0j 原模组实现
 */
public final class SporeHierarchy {

    public static final int TIER_NONE = 0;
    /** 感染体（BaseEntities.Infected） */
    public static final int TIER_INFECTED = 1;
    /** 进化体（BaseEntities.EvolvedInfected） */
    public static final int TIER_EVOLVED = 2;
    /** 超进化 / 未知(实验体) / 类器官（Hyper / Experiment / Organoid，不含 Proto） */
    public static final int TIER_HYPER_MID = 3;
    /** 灾厄（BaseEntities.Calamity） */
    public static final int TIER_CALAMITY = 4;
    /** 心智（Organoids.Proto） */
    public static final int TIER_HIVEMIND = 5;

    public static final TagKey<DamageType> COLD_DAMAGE_TAG =
            TagKey.create(Registries.DAMAGE_TYPE, new ResourceLocation("fib_mod", "cold_damage"));

    public static final ResourceLocation FROSTBITE_EFFECT_ID = new ResourceLocation("spore", "frostbite");
    public static final ResourceLocation CORROSION_EFFECT_ID = new ResourceLocation("spore", "corrosion");

    /** 兜底寒冷伤害 msgId/资源 ID 集合，防止数据包未重载时漏判 */
    private static final Set<String> COLD_DAMAGE_FALLBACK_IDS = Set.of(
            "minecraft:freeze",
            "goety:direct_freeze",
            "goety:indirect_freeze",
            "goety:frost_breath",
            "goety:frost_attacks",
            "goety:ice_bouquet",
            "goety:ice_spike",
            "aether:is_cold",
            "legendarysurvivaloverhaul:hypothermia",
            "attributeslib:cold_damage",
            "torchesbecomesunlight:frostnova_frost"
    );

    private static final Set<String> COLD_MSG_FALLBACK = Set.of(
            "freeze", "goety.frostBreath", "goety.indirectFreeze", "goety.directFreeze",
            "goety.frostAttacks", "goety.iceBouquet", "goety.iceSpike",
            "hypothermia", "cold_damage", "frostnova_frost"
    );

    // 反射缓存（仅初始化一次）
    private static volatile boolean reflectionInit = false;
    private static Class<?> clsInfected;
    private static Class<?> clsEvolved;
    private static Class<?> clsHyper;
    private static Class<?> clsExperiment;
    private static Class<?> clsOrganoid;
    private static Class<?> clsProto;
    private static Class<?> clsCalamity;
    private static Class<?> clsCDU;
    private static Method cduGetFuelMethod;
    private static Field cduFuelField;
    private static Object cryoRangeConfigValue;
    private static Method configValueGetMethod;

    /** 标记当前正在结算由 Spore 原版 FrostBite 百分比公式造成的冰冻伤害，避免与 5x 通用倍率重复叠乘 */
    private static final ThreadLocal<Boolean> IN_FROSTBITE_TICK_DAMAGE = ThreadLocal.withInitial(() -> Boolean.FALSE);

    private SporeHierarchy() {}

    private static void ensureInit() {
        if (reflectionInit) return;
        synchronized (SporeHierarchy.class) {
            if (reflectionInit) return;
            clsInfected = tryLoad("com.Harbinger.Spore.Sentities.BaseEntities.Infected");
            clsEvolved = tryLoad("com.Harbinger.Spore.Sentities.BaseEntities.EvolvedInfected");
            clsHyper = tryLoad("com.Harbinger.Spore.Sentities.BaseEntities.Hyper");
            clsExperiment = tryLoad("com.Harbinger.Spore.Sentities.BaseEntities.Experiment");
            clsOrganoid = tryLoad("com.Harbinger.Spore.Sentities.BaseEntities.Organoid");
            clsProto = tryLoad("com.Harbinger.Spore.Sentities.Organoids.Proto");
            clsCalamity = tryLoad("com.Harbinger.Spore.Sentities.BaseEntities.Calamity");
            clsCDU = tryLoad("com.Harbinger.Spore.SBlockEntities.CDUBlockEntity");

            if (clsCDU != null) {
                try {
                    cduGetFuelMethod = clsCDU.getMethod("getFuel");
                } catch (Throwable ignored) {}
                if (cduGetFuelMethod == null) {
                    try {
                        cduFuelField = clsCDU.getDeclaredField("fuel");
                        cduFuelField.setAccessible(true);
                    } catch (Throwable ignored) {}
                }
            }

            try {
                Class<?> sConfig = Class.forName("com.Harbinger.Spore.Core.SConfig");
                Field datagenField = sConfig.getField("DATAGEN");
                Object datagen = datagenField.get(null);
                if (datagen != null) {
                    Field cryoField = datagen.getClass().getField("cryo_range");
                    cryoRangeConfigValue = cryoField.get(datagen);
                    if (cryoRangeConfigValue != null) {
                        configValueGetMethod = cryoRangeConfigValue.getClass().getMethod("get");
                    }
                }
            } catch (Throwable ignored) {}

            reflectionInit = true;
        }
    }

    @Nullable
    private static Class<?> tryLoad(String name) {
        try {
            return Class.forName(name);
        } catch (Throwable ignored) {
            return null;
        }
    }

    private static final java.util.Map<net.minecraft.world.entity.EntityType<?>, Boolean> SPORE_TYPE_CACHE =
            new java.util.concurrent.ConcurrentHashMap<>();
    private static final java.util.Map<Class<?>, Integer> MOB_TIER_CACHE =
            new java.util.concurrent.ConcurrentHashMap<>();

    public static boolean isSporeMob(@Nullable LivingEntity entity) {
        if (entity == null) return false;
        net.minecraft.world.entity.EntityType<?> type = entity.getType();
        Boolean cached = SPORE_TYPE_CACHE.get(type);
        if (cached != null) return cached;
        ResourceLocation key = ForgeRegistries.ENTITY_TYPES.getKey(type);
        boolean res = key != null && "spore".equals(key.getNamespace());
        SPORE_TYPE_CACHE.put(type, res);
        return res;
    }

    /**
     * 获取 Spore 真菌生物的生态位等级：
     * 1=感染体 < 2=进化体 < 3=超进化/未知(实验体)/类器官 < 4=灾厄 < 5=心智(Proto)
     */
    public static int getMobTier(@Nullable LivingEntity entity) {
        if (!isSporeMob(entity)) return TIER_NONE;
        Class<?> clazz = entity.getClass();
        Integer cached = MOB_TIER_CACHE.get(clazz);
        if (cached != null) return cached;
        ensureInit();
        int tier = TIER_INFECTED;
        if (clsProto != null && clsProto.isAssignableFrom(clazz)) tier = TIER_HIVEMIND;
        else if (clsCalamity != null && clsCalamity.isAssignableFrom(clazz)) tier = TIER_CALAMITY;
        else if (clsHyper != null && clsHyper.isAssignableFrom(clazz)) tier = TIER_HYPER_MID;
        else if (clsExperiment != null && clsExperiment.isAssignableFrom(clazz)) tier = TIER_HYPER_MID;
        else if (clsOrganoid != null && clsOrganoid.isAssignableFrom(clazz)) tier = TIER_HYPER_MID;
        else if (clsEvolved != null && clsEvolved.isAssignableFrom(clazz)) tier = TIER_EVOLVED;
        MOB_TIER_CACHE.put(clazz, tier);
        return tier;
    }

    public static boolean isHivemind(@Nullable LivingEntity entity) {
        return getMobTier(entity) == TIER_HIVEMIND;
    }

    /** 玩家生态位高一级可免除仇恨（心智永不免除） */
    public static boolean canIgnoreMobAggro(int playerStage, int mobTier) {
        if (playerStage <= 0 || mobTier <= TIER_NONE) return false;
        if (mobTier >= TIER_HIVEMIND) return false;
        return playerStage >= mobTier + 1;
    }

    /** 玩家生态位高两级可吞噬（仅限 <= 超进化/未知/类器官，即 mobTier <= 3） */
    public static boolean canDevourMob(int playerStage, int mobTier) {
        if (playerStage <= 0 || mobTier <= TIER_NONE || mobTier >= TIER_CALAMITY) return false;
        return playerStage >= mobTier + 2;
    }

    /** 判断伤害来源是否属于整合包寒冷/冰霜伤害 */
    public static boolean isColdDamage(DamageSource source) {
        if (source == null) return false;
        if (source.is(COLD_DAMAGE_TAG) || source.is(DamageTypeTags.IS_FREEZING)) {
            return true;
        }
        ResourceLocation key = source.typeHolder().unwrapKey().map(k -> k.location()).orElse(null);
        if (key != null && COLD_DAMAGE_FALLBACK_IDS.contains(key.toString())) {
            return true;
        }
        String msgId = source.type().msgId();
        return msgId != null && COLD_MSG_FALLBACK.contains(msgId);
    }

    public static boolean isInFrostbiteTickDamage() {
        return Boolean.TRUE.equals(IN_FROSTBITE_TICK_DAMAGE.get());
    }

    /**
     * 遵从 Spore FrostBite#applyEffectTick 原模组公式对真菌化玩家结算冻伤：
     * - 每 80 ticks 触发一次
     * - 按阶段映射 ColdEndurance（level / healthModifier）
     * - amplifier >= level 时造成 maxHealth * healthModifier + amplifier 的冰冻伤害（无视类心智限伤），并叠加 +100 ticksFrozen
     */
    public static void tickFrostbiteForPlayer(ServerPlayer player, int stage) {
        if (stage <= 0 || player.isCreative() || player.isSpectator()) return;
        MobEffect frostbite = ForgeRegistries.MOB_EFFECTS.getValue(FROSTBITE_EFFECT_ID);
        if (frostbite == null) return;
        MobEffectInstance inst = player.getEffect(frostbite);
        if (inst == null) return;

        int amp = inst.getAmplifier();
        int requiredLevel;
        float healthModifier;
        switch (stage) {
            case 1 -> { requiredLevel = 0; healthModifier = 0.10F; }   // ColdEndurance.INFECTED
            case 2 -> { requiredLevel = 1; healthModifier = 0.075F; }  // ColdEndurance.EVOLVED
            case 3 -> { requiredLevel = 2; healthModifier = 0.05F; }   // ColdEndurance.HYPER
            case 4 -> { requiredLevel = 4; healthModifier = 0.025F; }  // ColdEndurance.CALAMITY
            default -> { requiredLevel = 5; healthModifier = 0.025F; } // ColdEndurance.ADAPTED_CALAMITY (类心智)
        }

        if (amp >= requiredLevel) {
            float dmg = player.getMaxHealth() * healthModifier + amp;
            IN_FROSTBITE_TICK_DAMAGE.set(Boolean.TRUE);
            try {
                player.hurt(player.damageSources().freeze(), dmg);
            } finally {
                IN_FROSTBITE_TICK_DAMAGE.set(Boolean.FALSE);
            }
            player.setTicksFrozen(player.getTicksFrozen() + 100);
        }
    }

    /** 读取 Spore 配置的 CDU 实际作用半径（2 * SConfig.DATAGEN.cryo_range，默认 40） */
    public static int getCduEffectiveRadius() {
        ensureInit();
        try {
            if (cryoRangeConfigValue != null && configValueGetMethod != null) {
                Object val = configValueGetMethod.invoke(cryoRangeConfigValue);
                if (val instanceof Number num) {
                    return Math.max(8, Math.min(256, num.intValue() * 2));
                }
            }
        } catch (Throwable ignored) {}
        return 40;
    }

    /**
     * 遵从 Spore CDUBlockEntity#cleanInfection（每 200 tick）：
     * 检测玩家是否处于任意运行中的 CDU 作用域（2 * cryo_range）内，若是则叠加 spore:frostbite（1200 ticks, amp+1）
     */
    public static void tickCduExposureForPlayer(ServerPlayer player, int stage) {
        if (stage <= 0 || player.isCreative() || player.isSpectator()) return;
        ensureInit();
        if (clsCDU == null) return;
        MobEffect frostbite = ForgeRegistries.MOB_EFFECTS.getValue(FROSTBITE_EFFECT_ID);
        if (frostbite == null) return;

        ServerLevel level = player.serverLevel();
        int radius = getCduEffectiveRadius();
        int chunkRadius = Math.min(10, (radius >> 4) + 1);
        int centerCx = player.chunkPosition().x;
        int centerCz = player.chunkPosition().z;

        boolean exposed = false;
        outer:
        for (int dx = -chunkRadius; dx <= chunkRadius; dx++) {
            for (int dz = -chunkRadius; dz <= chunkRadius; dz++) {
                LevelChunk chunk = level.getChunkSource().getChunkNow(centerCx + dx, centerCz + dz);
                if (chunk == null) continue;
                for (BlockEntity be : chunk.getBlockEntities().values()) {
                    if (!clsCDU.isInstance(be)) continue;
                    if (!isCduActive(be)) continue;
                    BlockPos pos = be.getBlockPos();
                    AABB box = new AABB(pos).inflate(radius);
                    if (box.contains(player.position())) {
                        exposed = true;
                        break outer;
                    }
                }
            }
        }

        if (exposed) {
            MobEffectInstance current = player.getEffect(frostbite);
            int nextAmp = current == null ? 0 : Math.min(9, current.getAmplifier() + 1);
            player.addEffect(new MobEffectInstance(frostbite, 1200, nextAmp));
        }
    }

    private static boolean isCduActive(BlockEntity be) {
        try {
            if (cduGetFuelMethod != null) {
                Object val = cduGetFuelMethod.invoke(be);
                if (val instanceof Number num) return num.intValue() > 0;
            } else if (cduFuelField != null) {
                Object val = cduFuelField.get(be);
                if (val instanceof Number num) return num.intValue() > 0;
            }
        } catch (Throwable ignored) {}
        return true;
    }
}
