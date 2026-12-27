package com.fib.fib.compat.sporecold;

import com.fib.fib.FIBMod;
import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import net.minecraftforge.fml.loading.FMLPaths;

import java.io.Reader;
import java.io.Writer;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * Spore × Legendary Survival Overhaul 低温削弱联动配置（{@code config/fib_spore_cold.json}）。
 * <p>支持负数温度阈值、按真菌阶层预设阈值、按单实体注册名精确覆盖、类器官限级/免疫以及寒冰火箭弹联动参数。</p>
 */
public final class SporeColdConfig {

    private static final Gson GSON = new GsonBuilder()
            .setPrettyPrinting()
            .disableHtmlEscaping()
            .create();

    public static final String FILE_NAME = "fib_spore_cold.json";

    private static volatile SporeColdConfig instance = new SporeColdConfig();

    /** 总开关：关闭时完全回退到 Spore 原版寒冷逻辑 */
    public boolean enabled = true;

    /** 是否联动 Spore 配置项 SConfig.SERVER.weaktocold */
    public boolean respectSporeWeakToCold = true;

    /** 单实体有效温度缓存时长（tick） */
    public int cacheTicks = 20;

    /** 模式 B：刚低于阈值时的基础环境冻伤等级（0 = 冻伤 I） */
    public int baseEnvAmplifier = 0;

    /** 模式 B：低于阈值后，每再降低多少度提升 1 级环境冻伤 */
    public double degreesPerLevel = 3.5D;

    /** 模式 B：自然/环境低温可施加的最高冻伤等级（5 可覆盖 ADAPTED_CALAMITY） */
    public int maxEnvAmplifier = 5;

    /** 单次环境冻伤刷新持续时间（tick，默认 100 = 5 秒） */
    public int envFrostbiteDurationTicks = 100;

    /**
     * 类器官（Organoid）环境冻伤模式：
     * <ul>
     *   <li>{@code IMMUNE}：免疫环境自动冻伤，仅保留 Cold() 信号阻断等逻辑</li>
     *   <li>{@code CAPPED}：允许环境冻伤，但限制环境最高等级并遵守黑名单</li>
     *   <li>{@code FULL}：与其他真菌一致，按温差完全递进</li>
     * </ul>
     */
    public String organoidMode = "CAPPED";

    /** CAPPED 模式下类器官环境冻伤等级上限（默认 1，可破基础类器官抗性而不触及 Proto/焦化 Umarmer 的 HYPER=2） */
    public int organoidMaxEnvAmplifier = 1;

    /** 免疫环境自动施加冻伤的实体 ID 列表（默认屏蔽 spore:proto，防止低温持续触发其 20% 冰冻反向扩散） */
    public List<String> envFrostbiteBlacklist = new ArrayList<>(List.of("spore:proto"));

    /** 完全豁免 LSO 低温联动判定与低温附加效果的实体 ID 列表（如末地寄影者与掠影者） */
    public List<String> lsoColdBlacklist = new ArrayList<>(List.of(
            "fib_heresy:shadow_host",
            "fib_heresy:shadow_stalker"
    ));

    /** 寒冰火箭弹（CRYO）与低温削弱联动参数 */
    public CryoRocketSection cryoRocket = new CryoRocketSection();

    /** 按真菌阶层的默认低温触发阈值（LSO 温度刻度，支持负数；低于该值开始受影响） */
    public Map<String, Double> tierThresholds = defaultTierThresholds();

    /** 按具体实体 ID 单独覆盖阈值（优先级高于 tierThresholds，例如 "spore:mound": -4.0） */
    public Map<String, Double> entityThresholds = new LinkedHashMap<>();

    public static final class CryoRocketSection {
        public boolean enabled = true;
        /** 寒冰火箭弹命中 Spore 生物时是否直接施加/叠层 spore:frostbite */
        public boolean applySporeFrostbite = true;
        /** 命中时施加的基础 spore:frostbite 等级 */
        public int frostbiteBaseAmplifier = 0;
        /** 若目标已有 spore:frostbite，每次命中额外叠加的等级 */
        public int frostbiteStackBonus = 1;
        /** 寒冰火箭弹可叠加的最高 spore:frostbite 等级 */
        public int frostbiteMaxAmplifier = 2;
        /** 寒冰火箭弹施加的 spore:frostbite 持续时间（tick，默认 160 = 8 秒） */
        public int frostbiteDurationTicks = 160;
        /** 爆炸点是否生成临时局部低温场（叠加进有效温度计算） */
        public boolean cryoZoneEnabled = true;
        /** 局部低温场半径倍率（相对爆炸半径 3.5，默认 2.0 -> 7.0 格） */
        public double cryoZoneRadiusMultiplier = 2.0D;
        /** 局部低温场持续时间（tick，默认 160 = 8 秒） */
        public int cryoZoneDurationTicks = 160;
        /** 局部低温场爆心峰值降温量（负数） */
        public double cryoZoneTempDrop = -8.0D;
        /** 实体携带 fib_mod:freezing 效果时的等效额外降温量（负数） */
        public double freezingEffectTempDrop = -3.0D;
    }

    private static Map<String, Double> defaultTierThresholds() {
        Map<String, Double> map = new LinkedHashMap<>();
        map.put("infected", 5.0D);
        map.put("experiment", 2.0D);
        map.put("evolved", 0.0D);
        map.put("organoid", -2.0D);
        map.put("hyper", -5.0D);
        map.put("calamity", -10.0D);
        return map;
    }

    public static SporeColdConfig get() {
        return instance;
    }

    public static Path getConfigPath() {
        return FMLPaths.CONFIGDIR.get().resolve(FILE_NAME);
    }

    public static synchronized void loadOrCreate() {
        Path path = getConfigPath();
        if (Files.exists(path)) {
            try (Reader reader = Files.newBufferedReader(path, StandardCharsets.UTF_8)) {
                SporeColdConfig loaded = GSON.fromJson(reader, SporeColdConfig.class);
                if (loaded != null) {
                    loaded.sanitize();
                    instance = loaded;
                    FIBMod.LOGGER.info("[FIBMod] 已加载 Spore 低温联动配置: {}", path.getFileName());
                    return;
                }
            } catch (Exception e) {
                FIBMod.LOGGER.error("[FIBMod] 读取 {} 失败，将使用默认配置: {}", FILE_NAME, e.getMessage());
            }
        }

        SporeColdConfig defaults = new SporeColdConfig();
        defaults.sanitize();
        instance = defaults;
        save(defaults, path);
    }

    private static void save(SporeColdConfig cfg, Path path) {
        try {
            Files.createDirectories(path.getParent());
            try (Writer writer = Files.newBufferedWriter(path, StandardCharsets.UTF_8)) {
                GSON.toJson(cfg, writer);
            }
            FIBMod.LOGGER.info("[FIBMod] 已生成默认 Spore 低温联动配置: {}", path.getFileName());
        } catch (Exception e) {
            FIBMod.LOGGER.error("[FIBMod] 写入默认 {} 失败: {}", FILE_NAME, e.getMessage());
        }
    }

    private void sanitize() {
        if (cacheTicks < 1) cacheTicks = 1;
        if (cacheTicks > 200) cacheTicks = 200;
        if (baseEnvAmplifier < 0) baseEnvAmplifier = 0;
        if (maxEnvAmplifier < baseEnvAmplifier) maxEnvAmplifier = baseEnvAmplifier;
        if (maxEnvAmplifier > 10) maxEnvAmplifier = 10;
        if (degreesPerLevel <= 0.1D) degreesPerLevel = 0.1D;
        if (envFrostbiteDurationTicks < 20) envFrostbiteDurationTicks = 20;

        if (organoidMode == null) {
            organoidMode = "CAPPED";
        } else {
            String upper = organoidMode.trim().toUpperCase(Locale.ROOT);
            if (!upper.equals("IMMUNE") && !upper.equals("CAPPED") && !upper.equals("FULL")) {
                upper = "CAPPED";
            }
            organoidMode = upper;
        }
        if (organoidMaxEnvAmplifier < 0) organoidMaxEnvAmplifier = 0;
        if (organoidMaxEnvAmplifier > maxEnvAmplifier) organoidMaxEnvAmplifier = maxEnvAmplifier;

        if (envFrostbiteBlacklist == null) {
            envFrostbiteBlacklist = new ArrayList<>(List.of("spore:proto"));
        }
        if (lsoColdBlacklist == null) {
            lsoColdBlacklist = new ArrayList<>(List.of(
                    "fib_heresy:shadow_host",
                    "fib_heresy:shadow_stalker"
            ));
        }
        if (cryoRocket == null) {
            cryoRocket = new CryoRocketSection();
        }
        if (cryoRocket.frostbiteBaseAmplifier < 0) cryoRocket.frostbiteBaseAmplifier = 0;
        if (cryoRocket.frostbiteStackBonus < 0) cryoRocket.frostbiteStackBonus = 0;
        if (cryoRocket.frostbiteMaxAmplifier < cryoRocket.frostbiteBaseAmplifier) {
            cryoRocket.frostbiteMaxAmplifier = cryoRocket.frostbiteBaseAmplifier;
        }
        if (cryoRocket.frostbiteDurationTicks < 20) cryoRocket.frostbiteDurationTicks = 20;
        if (cryoRocket.cryoZoneRadiusMultiplier < 0.5D) cryoRocket.cryoZoneRadiusMultiplier = 0.5D;
        if (cryoRocket.cryoZoneDurationTicks < 20) cryoRocket.cryoZoneDurationTicks = 20;
        if (cryoRocket.cryoZoneTempDrop > 0.0D) cryoRocket.cryoZoneTempDrop = -cryoRocket.cryoZoneTempDrop;
        if (cryoRocket.freezingEffectTempDrop > 0.0D) cryoRocket.freezingEffectTempDrop = -cryoRocket.freezingEffectTempDrop;

        Map<String, Double> defaults = defaultTierThresholds();
        if (tierThresholds == null) {
            tierThresholds = defaults;
        } else {
            for (Map.Entry<String, Double> entry : defaults.entrySet()) {
                tierThresholds.putIfAbsent(entry.getKey(), entry.getValue());
            }
        }
        if (entityThresholds == null) {
            entityThresholds = new LinkedHashMap<>();
        }
    }
}
