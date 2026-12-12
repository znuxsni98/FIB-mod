package com.fib.fib.miscellaneous.turret;

import net.minecraftforge.common.ForgeConfigSpec;

import java.util.List;

/**
 * 炮塔系统的可配置项（生成 {@code config/fib_mod-turret.toml}）。
 *
 * <h2>为什么单独一个配置文件</h2>
 * <p>炮塔的参数（弹药 ID、默认名单、网络协同）属于<b>整合包作者/服主</b>
 * 需要按环境调整的东西，和模组的机器参数不是一类。分开放的好处：</p>
 * <ul>
 *   <li>改炮塔不用翻 {@code fib_mod-common.toml} 里一大串机器配置；</li>
 *   <li>换枪包（TACZ 的 {@code tacz:308} 改名）时只改这一处；</li>
 *   <li>服务器可以只下发炮塔配置。</li>
 * </ul>
 *
 * <h2>⚠ 配置变更需要重启游戏</h2>
 * <p>弹药 ID 在 {@link TurretWeaponId} 的枚举常量里被大量引用
 * （{@code isAmmoFor}、{@code TurretAmmoBox}、HUD 显示等），
 * 运行期热改会让「已装填的弹药突然不匹配」。
 * 所以这里只在<b>加载时</b>读取一次，改完请重启。</p>
 */
public final class TurretConfig {

    private TurretConfig() {
    }

    private static final ForgeConfigSpec.Builder BUILDER = new ForgeConfigSpec.Builder();

    // ==================================================================
    // 弹药 ID（可按枪包改名）
    // ==================================================================

    /**
     * 加特林使用的 TACZ 弹药 id。
     *
     * <p>原版 TACZ 里是 {@code tacz:308}。若你的枪包把它改名了，
     * 改这里即可，不用动代码。</p>
     */
    public static final ForgeConfigSpec.ConfigValue<String> AMMO_GATLING;

    /** 火箭筒使用的弹药 id（默认 {@code tacz:rpg_rocket}）。 */
    public static final ForgeConfigSpec.ConfigValue<String> AMMO_ROCKET;

    /** 大威力枪使用的弹药 id（默认 {@code tacz:50bmg}）。 */
    public static final ForgeConfigSpec.ConfigValue<String> AMMO_HEAVY;

    /** 普通枪使用的弹药 id（默认 {@code tacz:556x45}）。 */
    public static final ForgeConfigSpec.ConfigValue<String> AMMO_RIFLE;

    /** 火焰喷射器借用的弹药 id（默认 {@code tacz:12g}）。 */
    public static final ForgeConfigSpec.ConfigValue<String> AMMO_FLAME;

    /**
     * 煤球弹的 TACZ 弹药 id。
     *
     * <p>默认 {@code fib_mod:coal_ball} —— 这是本模组自己注册的
     * TACZ 弹药类型（见 {@code data/fib_mod/index/ammo/coal_ball.json}），
     * 弹药盒会按它显示「煤球弹」。</p>
     */
    public static final ForgeConfigSpec.ConfigValue<String> AMMO_COAL_BALL;

    // ==================================================================
    // 黑白名单默认值
    // ==================================================================

    /**
     * 默认黑名单里的玩家名（新放的炮塔自动带上）。
     *
     * <p>用途：服务器想让炮塔默认就敌视某些玩家（如破坏者小号），
     * 不用每座塔手动加。留空 = 不设默认。</p>
     *
     * <p><b>注意</b>：这里按<b>玩家名</b>配置，加载时会解析成 UUID；
     * 玩家从未上线过则无法解析，会被跳过（并打日志）。</p>
     */
    public static final ForgeConfigSpec.ConfigValue<List<? extends String>> DEFAULT_BLACKLIST_PLAYERS;

    /**
     * 默认不攻击的实体类型 id 列表（白名单语义）。
     *
     * <p>例：{@code ["minecraft:cow", "minecraft:pig"]} 让炮塔无视动物。</p>
     */
    public static final ForgeConfigSpec.ConfigValue<List<? extends String>> DEFAULT_ENTITY_WHITELIST;

    /**
     * 默认额外攻击的实体类型 id 列表（黑名单语义）。
     *
     * <p>用于让炮塔攻击本该被忽略的目标，例如模组自定义的「中立但危险」生物。</p>
     */
    public static final ForgeConfigSpec.ConfigValue<List<? extends String>> DEFAULT_ENTITY_BLACKLIST;

    /**
     * 是否让炮塔默认攻击所有非友方生物。
     *
     * <p>{@code false}（默认）= 只打原版 {@code Enemy}/{@code Monster} 与真菌生物；
     * {@code true} = 除了玩家、驯服生物、白名单外的都打。后者很容易误伤。</p>
     */
    public static final ForgeConfigSpec.BooleanValue AGGRESSIVE_TARGETING;

    // ==================================================================
    // 炮塔网络（多炮协同）
    // ==================================================================

    /**
     * 同一个目标最多被几座炮塔「同时集中火力」。
     *
     * <p>超过这个数后，后来的炮塔会把这个目标<b>降级</b>（不是禁止攻击），
     * 优先去打别的目标 —— 避免所有塔围着一个残血杂兵打。</p>
     */
    public static final ForgeConfigSpec.IntValue NETWORK_MAX_SHOOTERS;

    /**
     * 目标被围殴时，其它炮塔的<b>降级权重</b>（格）。
     *
     * <p>越大 = 越倾向于「让开」这个目标。</p>
     */
    public static final ForgeConfigSpec.DoubleValue NETWORK_DEPRIORITIZE_PENALTY;

    /** 炮塔网络是否默认启用（单个炮塔仍可在 GUI 里关掉）。 */
    public static final ForgeConfigSpec.BooleanValue NETWORK_ENABLED_BY_DEFAULT;

    // ==================================================================
    // 战术电台雷达外置地图联动
    // ==================================================================

    /**
     * 当同时安装 Xaero's World Map 与 JourneyMap 时优先使用的雷达底图来源。
     * 可选值：{@code "xaero"} 或 {@code "journeymap"}。
     */
    public static final ForgeConfigSpec.ConfigValue<String> RADAR_MAP_PROVIDER_PRIORITY;

    static {
        // ---------- 弹药 ----------
        BUILDER.comment(
                "炮塔各武器使用的 TACZ 弹药 id。",
                "换枪包导致弹药改名时改这里，无需改代码。",
                "修改后需要重启游戏（运行期热改会让已装填的弹药失配）。"
        ).push("ammo");
        AMMO_GATLING = BUILDER
                .comment("加特林（对应 TACZ minigun）的弹药 id")
                .define("gatling", "tacz:308");
        AMMO_ROCKET = BUILDER
                .comment("火箭筒（对应 TACZ rpg7）的弹药 id")
                .define("rocket", "tacz:rpg_rocket");
        AMMO_HEAVY = BUILDER
                .comment("大威力枪（对应 TACZ m107）的弹药 id")
                .define("heavy", "tacz:50bmg");
        AMMO_RIFLE = BUILDER
                .comment("普通枪（对应 TACZ m4a1）的弹药 id")
                .define("rifle", "tacz:556x45");
        AMMO_FLAME = BUILDER
                .comment("火焰喷射器借用的弹药 id（TACZ 无喷火枪，默认借 AA-12 的霰弹）")
                .define("flame", "tacz:12g");
        AMMO_COAL_BALL = BUILDER
                .comment(
                        "煤球弹的 TACZ 弹药 id。",
                        "默认 fib_mod:coal_ball 是本模组注册的弹药类型",
                        "（data/fib_mod/index/ammo/coal_ball.json），弹药盒会显示「煤球弹」。"
                )
                .define("coal_ball", "fib_mod:coal_ball");
        BUILDER.pop();

        // ---------- 默认黑白名单 ----------
        BUILDER.comment(
                "新放置的炮塔自动携带的名单。",
                "注意：玩家按名字配置，加载时解析为 UUID；从未上线的玩家会被跳过。"
        ).push("default_lists");
        DEFAULT_BLACKLIST_PLAYERS = BUILDER
                .comment("默认黑名单玩家名（炮塔会主动攻击这些人）")
                .defineListAllowEmpty("blacklist_players",
                        List.of(),
                        o -> o instanceof String);
        DEFAULT_ENTITY_WHITELIST = BUILDER
                .comment("默认不攻击的实体类型 id（白名单语义），如 [\"minecraft:cow\"]")
                .defineListAllowEmpty("entity_whitelist",
                        List.of(),
                        o -> o instanceof String);
        DEFAULT_ENTITY_BLACKLIST = BUILDER
                .comment("默认额外攻击的实体类型 id（黑名单语义）")
                .defineListAllowEmpty("entity_blacklist",
                        List.of(),
                        o -> o instanceof String);
        AGGRESSIVE_TARGETING = BUILDER
                .comment(
                        "是否让炮塔默认攻击所有非友方生物。",
                        "false（推荐）= 只打原版敌对生物与真菌；",
                        "true = 除玩家/驯服生物/白名单外全打，容易误伤。"
                )
                .define("aggressive_targeting", false);
        BUILDER.pop();

        // ---------- 炮塔网络 ----------
        BUILDER.comment(
                "多座炮塔协同分配目标（火力租约）。",
                "作用是避免「所有塔围着一个残血杂兵打，真正的 Boss 却没人管」。"
        ).push("network");
        NETWORK_MAX_SHOOTERS = BUILDER
                .comment("同一目标最多被几座塔集中火力，超过则后来者降级去打别的目标")
                .defineInRange("max_shooters_per_target", 2, 1, 16);
        NETWORK_DEPRIORITIZE_PENALTY = BUILDER
                .comment("被围殴目标的降级权重（格），越大越倾向让开")
                .defineInRange("deprioritize_penalty", 120.0D, 0.0D, 1000.0D);
        NETWORK_ENABLED_BY_DEFAULT = BUILDER
                .comment("炮塔网络是否默认启用（单塔仍可在 GUI 里关闭）")
                .define("enabled_by_default", true);
        BUILDER.pop();

        // ---------- 战术电台雷达底图 ----------
        BUILDER.comment(
                "战术电台雷达底图外置地图模组联动（Xaero's World Map / JourneyMap）。",
                "仅安装其中一个时自动启用；两个同时安装时按此配置决定优先使用哪一个。"
        ).push("radar");
        RADAR_MAP_PROVIDER_PRIORITY = BUILDER
                .comment("两个地图模组同时存在时的优先来源：\"xaero\"（Xaero世界地图）或 \"journeymap\"（旅行地图）")
                .define("map_provider_priority", "xaero");
        BUILDER.pop();
    }

    /** 供 {@code FIBMod} 注册用。 */
    public static final ForgeConfigSpec SPEC = BUILDER.build();

    // ==================================================================
    // 读取辅助（带兜底）
    // ==================================================================

    /**
     * 安全读取一个字符串配置。
     *
     * <p>Forge 的 {@code ConfigValue#get()} 在配置未加载时会抛
     * {@code IllegalStateException}，而炮塔的弹药判定可能在
     * 配置加载之前被调用（如创造模式物品栏预览）。所以统一包一层。</p>
     */
    private static String safeGet(ForgeConfigSpec.ConfigValue<String> value, String fallback) {
        try {
            String v = value.get();
            return v == null || v.isBlank() ? fallback : v;
        } catch (Throwable ignored) {
            return fallback;
        }
    }

    private static int safeGetInt(ForgeConfigSpec.IntValue value, int fallback) {
        try {
            return value.get();
        } catch (Throwable ignored) {
            return fallback;
        }
    }

    private static double safeGetDouble(ForgeConfigSpec.DoubleValue value, double fallback) {
        try {
            return value.get();
        } catch (Throwable ignored) {
            return fallback;
        }
    }

    private static boolean safeGetBool(ForgeConfigSpec.BooleanValue value, boolean fallback) {
        try {
            return value.get();
        } catch (Throwable ignored) {
            return fallback;
        }
    }

    @SuppressWarnings("unchecked")
    private static List<String> safeGetList(
            ForgeConfigSpec.ConfigValue<List<? extends String>> value, List<String> fallback) {
        try {
            return (List<String>) value.get();
        } catch (Throwable ignored) {
            return fallback;
        }
    }

    /** 某武器应吃的弹药 id（字符串形式，未解析）。 */
    public static String ammoIdString(TurretWeaponId weapon) {
        return switch (weapon) {
            case GATLING -> safeGet(AMMO_GATLING, "tacz:308");
            case ROCKET -> safeGet(AMMO_ROCKET, "tacz:rpg_rocket");
            case HEAVY -> safeGet(AMMO_HEAVY, "tacz:50bmg");
            case RIFLE -> safeGet(AMMO_RIFLE, "tacz:556x45");
            case FLAME -> safeGet(AMMO_FLAME, "tacz:12g");
        };
    }

    /** 煤球弹的弹药 id（字符串形式）。 */
    public static String coalBallAmmoIdString() {
        return safeGet(AMMO_COAL_BALL, "fib_mod:coal_ball");
    }

    public static List<String> defaultBlacklistPlayers() {
        return safeGetList(DEFAULT_BLACKLIST_PLAYERS, List.of());
    }

    public static List<String> defaultEntityWhitelist() {
        return safeGetList(DEFAULT_ENTITY_WHITELIST, List.of());
    }

    public static List<String> defaultEntityBlacklist() {
        return safeGetList(DEFAULT_ENTITY_BLACKLIST, List.of());
    }

    public static boolean aggressiveTargeting() {
        return safeGetBool(AGGRESSIVE_TARGETING, false);
    }

    public static int networkMaxShooters() {
        return safeGetInt(NETWORK_MAX_SHOOTERS, 2);
    }

    public static double networkDeprioritizePenalty() {
        return safeGetDouble(NETWORK_DEPRIORITIZE_PENALTY, 120.0D);
    }

    public static boolean networkEnabledByDefault() {
        return safeGetBool(NETWORK_ENABLED_BY_DEFAULT, true);
    }

    /** 同时安装 Xaero 与 JourneyMap 时的雷达底图优先级（xaero / journeymap）。 */
    public static String radarMapProviderPriority() {
        String v = safeGet(RADAR_MAP_PROVIDER_PRIORITY, "xaero").trim().toLowerCase(java.util.Locale.ROOT);
        return "journeymap".equals(v) ? "journeymap" : "xaero";
    }
}
