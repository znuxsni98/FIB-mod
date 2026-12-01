package com.fib.fib;

import net.minecraftforge.common.ForgeConfigSpec;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.fml.event.config.ModConfigEvent;

import java.util.List;

/**
 * 模组通用配置类 (Common Config)。
 * 对应生成配置文件：config/fib_mod-common.toml，用于控制机器基础能耗与视觉特效开关。
 */
@Mod.EventBusSubscriber(modid = FIBMod.MOD_ID, bus = Mod.EventBusSubscriber.Bus.MOD)
public class Config {

    private static final ForgeConfigSpec.Builder BUILDER = new ForgeConfigSpec.Builder();

    // ==================== 机器参数配置 ====================
    public static final ForgeConfigSpec.IntValue ICE_MAKER_BASE_ENERGY_USAGE;
    public static final ForgeConfigSpec.BooleanValue ENABLE_DIMENSIONAL_CRACK_PARTICLES;

    // ==================== 世界与开局结构配置 ====================
    public static final ForgeConfigSpec.BooleanValue ENABLE_BEGINNING_ROOM;
    public static final ForgeConfigSpec.BooleanValue ENABLE_BEGINNING_ROOM_IN_FLAT;

    // ==================== 出生点安全区拦截配置 ====================
    public static final ForgeConfigSpec.IntValue SPAWN_SAFE_RADIUS_CHUNKS;
    public static final ForgeConfigSpec.ConfigValue<List<? extends String>> SPAWN_BLOCKED_STRUCTURE_NAMESPACES;
    public static final ForgeConfigSpec.BooleanValue SPAWN_BLOCK_SPORE_MOB_SPAWN;
    public static final ForgeConfigSpec.IntValue SPAWN_SAFE_MOB_RADIUS_BLOCKS;

    static {
        BUILDER.push("IceMaker");
        ICE_MAKER_BASE_ENERGY_USAGE = BUILDER
                .comment("制冰机每 tick 基础消耗的能量 (FE/tick)，默认为 20")
                .defineInRange("baseEnergyUsage", 20, 1, 10000);
        BUILDER.pop();

        BUILDER.push("Visuals");
        ENABLE_DIMENSIONAL_CRACK_PARTICLES = BUILDER
                .comment("是否启用维度裂缝的粒子与光效")
                .define("enableCrackVisuals", true);
        BUILDER.pop();

        BUILDER.push("WorldGen");
        ENABLE_BEGINNING_ROOM = BUILDER
                .comment("是否在新建存档首次开服时生成开局初始结构 (fibstructure:beginning_room)，默认为 true")
                .define("enableBeginningRoom", true);
        ENABLE_BEGINNING_ROOM_IN_FLAT = BUILDER
                .comment("是否在超平坦世界类型中生成开局初始结构，默认为 false")
                .define("enableBeginningRoomInFlat", false);
        BUILDER.pop();

        BUILDER.push("SpawnProtection");
        SPAWN_SAFE_RADIUS_CHUNKS = BUILDER
                .comment("主世界以 (0,0) 区块为中心拦截敌对/感染结构生成的半径（区块，16 = 256 格），0 表示关闭")
                .defineInRange("spawnSafeRadiusChunks", 16, 0, 64);
        SPAWN_BLOCKED_STRUCTURE_NAMESPACES = BUILDER
                .comment("主世界出生点安全区内禁止生成的结构命名空间列表")
                .defineList("blockedStructureNamespaces",
                        List.of("spore", "biomancy", "dungeons_arise"),
                        obj -> obj instanceof String s && !s.isBlank());
        SPAWN_BLOCK_SPORE_MOB_SPAWN = BUILDER
                .comment("是否拦截主世界出生点安全区内的 spore:* 自然刷怪（不影响指令召唤与刷怪蛋）")
                .define("blockSporeNaturalSpawn", true);
        SPAWN_SAFE_MOB_RADIUS_BLOCKS = BUILDER
                .comment("主世界出生点安全区拦截 spore:* 自然刷怪的水平半径（格）")
                .defineInRange("spawnSafeMobRadiusBlocks", 200, 0, 1024);
        BUILDER.pop();
    }

    public static final ForgeConfigSpec SPEC = BUILDER.build();

    @SubscribeEvent
    static void onLoad(final ModConfigEvent event) {
        // 当配置文件首次加载或重新加载时触发
        FIBMod.LOGGER.debug("[FIBMod] 配置文件加载完成。");
    }
}
