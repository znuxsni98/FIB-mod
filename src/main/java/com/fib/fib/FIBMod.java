package com.fib.fib;

import com.fib.fib.init.ModBlockEntities;
import com.fib.fib.init.ModMenuTypes;
import com.fib.fib.init.Villager.ModVillager;
import com.fib.fib.init.block.ModBlocks;
import com.fib.fib.init.effect.ModEffects;
import com.fib.fib.init.entity.ModEntities;
import com.fib.fib.init.item.ModCreativeModeTabs;
import com.fib.fib.init.item.ModItems;
import com.fib.fib.init.potion.ModPotions;
import com.fib.fib.init.recipe.ModRecipes;
import com.fib.fib.init.sound.ModSounds;
import com.mojang.logging.LogUtils;
import net.minecraftforge.common.MinecraftForge;
import net.minecraftforge.event.server.ServerStartingEvent;
import net.minecraftforge.eventbus.api.IEventBus;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.fml.config.ModConfig;
import net.minecraftforge.fml.event.lifecycle.FMLCommonSetupEvent;
import net.minecraftforge.fml.javafmlmod.FMLJavaModLoadingContext;
import org.slf4j.Logger;

/**
 * FIB 模组主类 (Forge Mod Main Entry)。
 * 负责在模组生命周期初期挂载 DeferredRegister 注册表、事件总线与通用配置文件。
 */
@Mod(FIBMod.MOD_ID)
public class FIBMod {

    /**
     * 模组的唯一标识符 (Mod ID)。
     * 游戏中所有属于本模组的内容命名空间都是它，比如 "fib_mod:ice_maker"。
     * 必须与 resources/META-INF/mods.toml 中的 modId 保持严格一致！
     */
    public static final String MOD_ID = "fib_mod";

    /** 全局统一日志输出工具，方便在后台排查 Bug */
    public static final Logger LOGGER = LogUtils.getLogger();

    /** 调试模式开关（可由 /fibnuke debug 运行时切换）。 */
    public static boolean DEBUG = true;

    /**
     * 模组主构造函数。
     * Minecraft 加载模组时自动实例化此方法。
     */
    public FIBMod(FMLJavaModLoadingContext context) {
        // 1. 获取 MOD 事件总线（只在游戏启动初期生效的专用注册总线）
        IEventBus modEventBus = context.getModEventBus();

        // 2. 注册通用初始化事件监听
        modEventBus.addListener(this::commonSetup);

        ModItems.register(modEventBus);              // 物品
        ModBlocks.register(modEventBus);             // 方块
        ModCreativeModeTabs.register(modEventBus);   // 创造模式物品栏标签页
        ModSounds.register(modEventBus);             // 自定义音效

        ModBlockEntities.register(modEventBus);      // 方块实体
        ModVillager.register(modEventBus);           // 村民职业与工作站
        ModMenuTypes.register(modEventBus);          // 容器菜单网络同步
        ModEntities.register(modEventBus);           // 生物与投射物实体
        com.fib.fib.init.ModParticles.register(modEventBus);  // 核爆粒子
        ModEffects.register(modEventBus);            // 状态药水效果
        ModPotions.register(modEventBus);            // 药水
        ModRecipes.register(modEventBus);            // 自定义合成与配方类型
        com.fib.fib.miscellaneous.turret.TurretItems.register(modEventBus);  // 炮塔与五种武器物品

        // 4. 将本类注册到全局 FORGE 广播总线（用来接收诸如服务器开启等日常游戏事件）
        MinecraftForge.EVENT_BUS.register(this);

        // 5. 注册配置文件
        context.registerConfig(ModConfig.Type.COMMON, Config.SPEC);

        // 炮塔系统独立配置（弹药 id / 默认黑白名单 / 网络协同参数）
        //
        // 【必须显式指定文件名】registerConfig 的三参数重载。
        //
        // Forge 在同类型下不指定名字时，所有 COMMON 配置都回落到
        // `fib_mod-common.toml` —— 两个 SPEC 抢同一个文件，
        // 启动时抛 `Config conflict detected!` 直接崩服。
        //
        // 这里显式给 "fib_mod-turret" → 生成 config/fib_mod-turret.toml，
        // 与主配置分文件，互不干扰。
        context.registerConfig(ModConfig.Type.COMMON,
                com.fib.fib.miscellaneous.turret.TurretConfig.SPEC,
                "fib_mod-turret.toml");
    }

    /**
     * 通用初始化阶段 (FMLCommonSetupEvent)。
     * 在物品和方块都注册完毕后触发，客户端与服务端都会执行。
     */
    private void commonSetup(final FMLCommonSetupEvent event) {
        event.enqueueWork(com.fib.fib.network.ModMessages::register);
        event.enqueueWork(com.fib.fib.compat.lsobodymod.LsoBodyModFungalCompat::init);
        event.enqueueWork(com.fib.fib.compat.sporecold.CryoBombColdZoneManager::installLsoProxy);
        LOGGER.info("[FIBMod] 通用生命周期初始化完成 (Common Setup Finished).");
    }

    /**
     * 服务器启动事件。
     * 当进入单人世界或物理服务器启动时触发。
     */
    @SubscribeEvent
    public void onServerStarting(ServerStartingEvent event) {
        LOGGER.info("[FIBMod] 服务器环境已就绪 (Server Starting).");
    }
}
