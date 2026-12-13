package com.fib.fib.client;

import com.fib.fib.FIBMod;
import com.fib.fib.client.render.block.RuMengDollBlockEntityRenderer;
import com.fib.fib.client.render.curio.FleshSerumBeltCurioRenderer;
import com.fib.fib.client.render.custom.nuke.NukeCallerOverlay;
import com.fib.fib.client.render.entity.DimensionalCrackRenderer;
import com.fib.fib.client.render.entity.HajjiAuthorRenderer;
import com.fib.fib.client.render.entity.IceBallRenderer;
import com.fib.fib.client.render.item.GrapplingHook.GrapplingHookEnergyBarDecorator;
import com.fib.fib.client.render.item.GrapplingHook.GrapplingHookOverlay;
import com.fib.fib.gui.container.screen.CrateScreen;
import com.fib.fib.gui.container.screen.IceMakerScreen;
import com.fib.fib.gui.container.screen.TrashCanScreen;
import com.fib.fib.gui.container.screen.corpse.Corpse1Screen;
import com.fib.fib.gui.container.screen.corpse.Corpse2Screen;
import com.fib.fib.init.ModBlockEntities;
import com.fib.fib.init.ModMenuTypes;
import com.fib.fib.init.entity.ModEntities;
import net.minecraft.client.gui.screens.MenuScreens;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.EntityRenderersEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.fml.event.lifecycle.FMLClientSetupEvent;

/**
 * 客户端专属注册中心 (Client Setup)。
 * 仅在物理客户端 (Dist.CLIENT) 加载，集中负责 MenuScreens、EntityRenderers 与 BlockEntityRenderers 的注册绑定。
 */
@Mod.EventBusSubscriber(
        modid = FIBMod.MOD_ID,
        bus = Mod.EventBusSubscriber.Bus.MOD,
        value = Dist.CLIENT
)
public class ClientSetup {

    /**
     * 客户端初始化阶段 (FMLClientSetupEvent)。
     * 当游戏客户端启动到对应阶段时，Forge 会喊醒这个方法。
     */
    @SubscribeEvent
    public static void onClientSetup(FMLClientSetupEvent event) {
        // enqueueWork 表示把任务排进主线程队列执行，防止多线程并发冲突导致界面注册崩溃
        event.enqueueWork(() -> {
            registerScreens();
            com.fib.fib.interaction.client.PlayerAnimatorBridge.init();
            top.theillusivec4.curios.api.client.CuriosRendererRegistry.register(
                    com.fib.fib.init.item.ModItems.FLESH_SERUM_BELT.get(),
                    FleshSerumBeltCurioRenderer::new
            );
        });
    }

    /**
     * 注册所有实体与方块实体的渲染器 (RegisterRenderers)。
     * 告诉游戏：“如果世界上刷新了这个实体/方块，请用哪一个类去把它画出来”。
     */
    @SubscribeEvent
    public static void onRegisterRenderers(EntityRenderersEvent.RegisterRenderers event) {
        // 1. 注册方块实体渲染器（比如：如梦玩偶带动画/特殊外形）
        event.registerBlockEntityRenderer(
                ModBlockEntities.RU_MENG_DOLL_BE.get(),
                RuMengDollBlockEntityRenderer::new
        );

        // 碳化木堆：GeckoLib 3D 造型（小堆 2 根 / 大堆 3 根交叉木板）
        event.registerBlockEntityRenderer(
                ModBlockEntities.CHARRED_WOOD_PILE_BE.get(),
                ctx -> new com.fib.fib.client.render.block.CharredWoodPileRenderer()
        );


        // 2. 注册普通实体渲染器
        // 冰球投射物（ThrownItemRenderer 自动渲染物品贴图）
        event.registerEntityRenderer(
                ModEntities.ICE_BALL.get(),
                IceBallRenderer::new
        );

        // 煤球弹投射物。
        //
        // 【必须注册】漏了这一步会直接崩客户端：
        //   "Cannot invoke EntityRenderer.shouldRender(...) because entityrenderer is null"
        // 这次的崩溃报告正是这一条（crash-2026-12-06_22.58.55-client.txt）。
        //
        // 用 ThrownItemRenderer：它自动拿实体绑定的物品贴图来画，
        // 与冰球同一套机制，不需要额外的模型资源。
        event.registerEntityRenderer(
                ModEntities.COAL_BALL.get(),
                net.minecraft.client.renderer.entity.ThrownItemRenderer::new
        );


        // 哈吉作 Boss
        event.registerEntityRenderer(
                ModEntities.HAJJI_AUTHOR.get(),
                HajjiAuthorRenderer::new
        );

        // 维度裂缝（结合 Core Shader 逐像素渲染）
        event.registerEntityRenderer(
                ModEntities.DIMENSIONAL_CRACK.get(),
                DimensionalCrackRenderer::new
        );

        // 钩爪实体渲染器
        event.registerEntityRenderer(
                ModEntities.GRAPPLING_HOOK.get(),
                com.fib.fib.client.render.entity.GrapplingHookRenderer::new
        );

        // 核弹实体渲染器
        event.registerEntityRenderer(
                ModEntities.NUKE.get(),
                com.fib.fib.client.render.entity.NukeRenderer::new
        );

        // 模块化炮塔（方案 A：单 geo + 骨骼显隐）
        event.registerEntityRenderer(
                ModEntities.MODULAR_TURRET.get(),
                com.fib.fib.client.render.entity.TurretRenderer::new
        );

        // 盖特地狱火防空机炮（三阶段自转 + 代码驱动雷达）
        event.registerEntityRenderer(
                ModEntities.HELLFIRE_TURRET.get(),
                com.fib.fib.client.render.entity.HellfireRenderer::new
        );

        // 炮塔曳光弹。
        // 【必须注册】已注册的实体类型若没有渲染器，
        // EntityRenderDispatcher 会拿到 null，在 shouldRender 里直接 NPE 崩客户端：
        //   "Cannot invoke EntityRenderer.shouldRender(...) because entityrenderer is null"
        event.registerEntityRenderer(
                ModEntities.TURRET_TRACER.get(),
                com.fib.fib.client.render.entity.TurretTracerRenderer::new
        );
    }

    /**
     * 注册 HUD 叠加层。
     */
    @SubscribeEvent
    public static void onRegisterKeyMappings(net.minecraftforge.client.event.RegisterKeyMappingsEvent event) {
        com.fib.fib.client.render.custom.turret.TurretKeyMappings.onRegisterKeyMappings(event);
    }

    @SubscribeEvent
    public static void onRegisterOverlays(net.minecraftforge.client.event.RegisterGuiOverlaysEvent event) {
        event.registerAbove(net.minecraftforge.client.gui.overlay.VanillaGuiOverlay.CROSSHAIR.id(),
                "grappling_hook_hud", GrapplingHookOverlay.HUD);
        // 呼叫器锁定 HUD（圆圈进度条）
        event.registerAbove(net.minecraftforge.client.gui.overlay.VanillaGuiOverlay.CROSSHAIR.id(),
                "nuke_caller_hud", NukeCallerOverlay.HUD);
        // 炮塔状态 HUD（看向炮塔时显示血量/电量/过热/弹药）
        // 作者要求：只保留这一个常驻 HUD，去掉左侧的护目镜面板（不戴护目镜也能看到）
        event.registerAbove(net.minecraftforge.client.gui.overlay.VanillaGuiOverlay.CROSSHAIR.id(),
                "turret_hud", com.fib.fib.client.render.custom.turret.TurretHudOverlay.HUD);
        // 方块交互准星进度环 HUD
        event.registerAbove(net.minecraftforge.client.gui.overlay.VanillaGuiOverlay.CROSSHAIR.id(),
                "block_interaction_hud", com.fib.fib.interaction.client.BlockInteractionOverlay.HUD);
    }

    /**
     * 注册物品栏能量双条渲染器。
     */
    @SubscribeEvent
    public static void onRegisterItemDecorations(net.minecraftforge.client.event.RegisterItemDecorationsEvent event) {
        event.register(com.fib.fib.init.item.ModItems.GRAPPLING_HOOK_GUN.get(),
                new GrapplingHookEnergyBarDecorator());
    }

    /**
     * 绑定 MenuType 与 Screen（GUI 界面绑定）。
     * 
     * 【原理解释】：
     * Menu 是在服务端和客户端之间同步槽位物品数据的“数据管道”；
     * Screen 是玩家在屏幕上能看到的带有按钮、背景图的“视觉窗口”；
     * 这里通过 MenuScreens.register 让游戏知道：当某个 Menu 打开时，该在玩家屏幕上绘制哪一个 Screen！
     */
    private static void registerScreens() {
        // 制冰机界面
        MenuScreens.register(
                ModMenuTypes.ICE_MAKER_MENU.get(),
                IceMakerScreen::new
        );

        // 木板箱界面
        MenuScreens.register(
                ModMenuTypes.CRATE_MENU.get(),
                CrateScreen::new
        );

        // 垃圾桶界面
        MenuScreens.register(
                ModMenuTypes.TRASH_CAN_MENU.get(),
                TrashCanScreen::new
        );

        // 尸体1 容器界面
        MenuScreens.register(
                ModMenuTypes.CORPSE1_MENU.get(),
                Corpse1Screen::new
        );

        // 尸体2 容器界面
        MenuScreens.register(
                ModMenuTypes.CORPSE2_MENU.get(),
                Corpse2Screen::new
        );

        // 钩爪枪改装界面
        MenuScreens.register(
                ModMenuTypes.GRAPPLING_HOOK_MENU.get(),
                com.fib.fib.gui.container.screen.GrapplingHookScreen::new
        );

        // 炮塔物品栏
        MenuScreens.register(
                ModMenuTypes.TURRET_MENU.get(),
                com.fib.fib.gui.container.screen.TurretScreen::new
        );

        // 战术电台（v3 新增）
        MenuScreens.register(
                ModMenuTypes.RADIO_MENU.get(),
                com.fib.fib.gui.container.screen.RadioScreen::new
        );
    }
}
