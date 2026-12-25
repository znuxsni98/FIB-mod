package com.fib.fib.client;

import com.fib.fib.FIBMod;
import com.fib.fib.init.item.custom.GrapplingHookGunItem;
import com.fib.fib.init.item.custom.PsychicDominatorItem;
import com.fib.fib.network.packet.MindControlActionPacket;
import com.fib.fib.network.ModMessages;
import com.fib.fib.network.packet.HookClimbPacket;
import com.fib.fib.network.packet.HookMiningTogglePacket;
import com.fib.fib.network.packet.HookModeSwitchPacket;
import com.mojang.blaze3d.platform.InputConstants;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.InputEvent;
import net.minecraftforge.client.event.RegisterKeyMappingsEvent;
import net.minecraftforge.client.settings.IKeyConflictContext;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import org.jetbrains.annotations.Nullable;
import org.lwjgl.glfw.GLFW;

/**
 * 客户端按键绑定与输入事件分发管理器。
 */
public class KeyBindings {
    public static final String KEY_CATEGORY = "key.categories.fib_mod";

    /** 钩爪专属按键上下文：仅在主手或副手持握钩爪枪且未打开界面时生效，不与其它上下文产生红色冲突 */
    public static final IKeyConflictContext HOLDING_HOOK_CONTEXT = new IKeyConflictContext() {
        @Override
        public boolean isActive() {
            Minecraft mc = Minecraft.getInstance();
            return mc.player != null && mc.screen == null && getHeldGun(mc.player) != null;
        }

        @Override
        public boolean conflicts(IKeyConflictContext other) {
            return other == this;
        }
    };

    public static final KeyMapping KEY_MODE_SWITCH = new KeyMapping(
            "key.fib_mod.hook_mode_switch",
            HOLDING_HOOK_CONTEXT,
            InputConstants.Type.KEYSYM,
            GLFW.GLFW_KEY_R,
            KEY_CATEGORY
    );

    public static final KeyMapping KEY_MINING_TOGGLE = new KeyMapping(
            "key.fib_mod.hook_mining_toggle",
            HOLDING_HOOK_CONTEXT,
            InputConstants.Type.KEYSYM,
            GLFW.GLFW_KEY_G,
            KEY_CATEGORY
    );

    public static final KeyMapping KEY_CLIMB = new KeyMapping(
            "key.fib_mod.hook_climb",
            HOLDING_HOOK_CONTEXT,
            InputConstants.Type.KEYSYM,
            GLFW.GLFW_KEY_Z,
            KEY_CATEGORY
    );

    /** 心灵控制仪专属按键上下文：仅在主手或副手持握心灵控制仪且未打开界面时生效 */
    public static final IKeyConflictContext HOLDING_PSYCHIC_DOMINATOR_CONTEXT = new IKeyConflictContext() {
        @Override
        public boolean isActive() {
            Minecraft mc = Minecraft.getInstance();
            return mc.player != null && mc.screen == null && isHoldingPsychicDominator(mc.player);
        }

        @Override
        public boolean conflicts(IKeyConflictContext other) {
            return other == this;
        }
    };

    public static final KeyMapping KEY_PSYCHIC_MODE_SWITCH = new KeyMapping(
            "key.fib_mod.psychic_mode_switch",
            HOLDING_PSYCHIC_DOMINATOR_CONTEXT,
            InputConstants.Type.KEYSYM,
            GLFW.GLFW_KEY_R,
            KEY_CATEGORY
    );

    public static final KeyMapping KEY_OPEN_GUI = new KeyMapping(
            "key.fib_mod.hook_open_gui",
            HOLDING_HOOK_CONTEXT,
            InputConstants.Type.KEYSYM,
            GLFW.GLFW_KEY_H,
            KEY_CATEGORY
    );

    public static boolean isHoldingPsychicDominator(@Nullable Player player) {
        if (player == null) return false;
        return player.getMainHandItem().getItem() instanceof PsychicDominatorItem
                || player.getOffhandItem().getItem() instanceof PsychicDominatorItem;
    }

    /** 供 KubeJS 路由与其它情境上下文查询当前是否手持钩爪枪。 */
    public static boolean isHoldingHook(@Nullable Player player) {
        return player != null && getHeldGun(player) != null;
    }

    /** 取玩家主手/副手中的钩爪枪（主手优先）。 */
    @Nullable
    private static ItemStack getHeldGun(Player player) {
        ItemStack main = player.getMainHandItem();
        if (main.getItem() instanceof GrapplingHookGunItem) return main;
        ItemStack off = player.getOffhandItem();
        if (off.getItem() instanceof GrapplingHookGunItem) return off;
        return null;
    }

    @Mod.EventBusSubscriber(modid = FIBMod.MOD_ID, value = Dist.CLIENT, bus = Mod.EventBusSubscriber.Bus.MOD)
    public static class ModBusEvents {
        @SubscribeEvent
        public static void registerKeys(RegisterKeyMappingsEvent event) {
            event.register(KEY_MODE_SWITCH);
            event.register(KEY_MINING_TOGGLE);
            event.register(KEY_CLIMB);
            event.register(KEY_OPEN_GUI);
            event.register(KEY_PSYCHIC_MODE_SWITCH);
        }
    }

    @Mod.EventBusSubscriber(modid = FIBMod.MOD_ID, value = Dist.CLIENT, bus = Mod.EventBusSubscriber.Bus.FORGE)
    public static class ForgeBusEvents {

        @SubscribeEvent
        public static void onClientTick(TickEvent.ClientTickEvent event) {
            if (event.phase != TickEvent.Phase.END) return;
            Minecraft mc = Minecraft.getInstance();
            Player player = mc.player;
            if (player == null || mc.screen != null) return;

            // 心灵控制仪 R 键切换模式
            if (isHoldingPsychicDominator(player)) {
                while (KEY_PSYCHIC_MODE_SWITCH.consumeClick()) {
                    ModMessages.sendToServer(new MindControlActionPacket(MindControlActionPacket.ACTION_CYCLE_MODE));
                }
            }

            // 主手优先、副手兜底
            ItemStack stack = getHeldGun(player);
            if (stack == null) return;

            // H 打开改装界面
            while (KEY_OPEN_GUI.consumeClick()) {
                ModMessages.sendToServer(new com.fib.fib.network.packet.HookOpenGuiPacket());
            }

            // R 模式切换（服务端按「主手优先、副手兜底」取枪）
            while (KEY_MODE_SWITCH.consumeClick()) {
                ModMessages.sendToServer(new HookModeSwitchPacket());
            }

            // G 挖掘模式切换
            while (KEY_MINING_TOGGLE.consumeClick()) {
                ModMessages.sendToServer(new HookMiningTogglePacket());
            }

            // 攀岩组合键：按住 Z 时持续收绳/放绳（左键放绳下降、右键收绳上升）
            // 读取用 GLFW 物理状态（不受 KeyMapping 影响）；
            // 同时清掉原版的 keyUse/keyAttack 状态，避免持续播放右键使用动画或挖方块。
            if (KEY_CLIMB.isDown() && GrapplingHookGunItem.getMode(stack) == GrapplingHookGunItem.Mode.CLIMB) {
                long window = mc.getWindow().getWindow();
                boolean left = GLFW.glfwGetMouseButton(window, GLFW.GLFW_MOUSE_BUTTON_LEFT) == GLFW.GLFW_PRESS;
                boolean right = GLFW.glfwGetMouseButton(window, GLFW.GLFW_MOUSE_BUTTON_RIGHT) == GLFW.GLFW_PRESS;

                // 清掉原版按键状态，阻断“持续使用物品/挖掘”动画
                mc.options.keyUse.setDown(false);
                mc.options.keyAttack.setDown(false);
                if (mc.player != null && mc.player.isUsingItem()) {
                    mc.player.stopUsingItem();
                }

                if (left != right) {
                    ModMessages.sendToServer(new HookClimbPacket(
                            left ? HookClimbPacket.ACTION_CLIMB_DOWN : HookClimbPacket.ACTION_CLIMB_UP));
                }
            }
        }

        @SubscribeEvent
        public static void onMouseClick(InputEvent.MouseButton.Pre event) {
            Minecraft mc = Minecraft.getInstance();
            Player player = mc.player;
            if (player == null || mc.screen != null) return;

            ItemStack stack = getHeldGun(player);
            if (stack == null) return;

            GrapplingHookGunItem.Mode mode = GrapplingHookGunItem.getMode(stack);

            // 攀岩操作中：左/右键被征用为收放绳，阻止其破坏/放置方块
            if (mode == GrapplingHookGunItem.Mode.CLIMB && KEY_CLIMB.isDown()) {
                int button = event.getButton();
                if (button == GLFW.GLFW_MOUSE_BUTTON_LEFT || button == GLFW.GLFW_MOUSE_BUTTON_RIGHT) {
                    event.setCanceled(true);
                    return;
                }
            }

            // 副手钩爪枪右键支持（仅快速模式）：
            // 主手拿着其它物品（非空、非钩爪枪）时，原版不会触发副手 use。
            // 快速模式需要在摆荡中边用主手做事，故由客户端主动转发。
            //
            // 注意：不 setCanceled —— 主手物品（食物、方块等）的右键必须照常生效，
            // 否则"边摆荡边吃东西/放方块"会被破坏。副手发包与主手使用互不冲突。
            // 其它模式不转发，避免干扰主手物品的正常功能。
            if (event.getButton() == GLFW.GLFW_MOUSE_BUTTON_RIGHT
                    && event.getAction() == GLFW.GLFW_PRESS) {
                ItemStack main = player.getMainHandItem();
                ItemStack off = player.getOffhandItem();
                if (!main.isEmpty()
                        && !(main.getItem() instanceof GrapplingHookGunItem)
                        && off.getItem() instanceof GrapplingHookGunItem
                        && GrapplingHookGunItem.getMode(off) == GrapplingHookGunItem.Mode.QUICK) {
                    ModMessages.sendToServer(new com.fib.fib.network.packet.OffhandGunUsePacket());
                }
            }

            // 中键：所有模式均为「先回收再发射」；
            // 攀岩模式下按住 Z + 中键 = 自动上升（自动拉取）。
            if (event.getButton() == GLFW.GLFW_MOUSE_BUTTON_MIDDLE && event.getAction() == GLFW.GLFW_PRESS) {
                if (mode == GrapplingHookGunItem.Mode.CLIMB && KEY_CLIMB.isDown()) {
                    ModMessages.sendToServer(new HookClimbPacket(HookClimbPacket.ACTION_AUTO_ASCEND_TOGGLE));
                } else {
                    ModMessages.sendToServer(new com.fib.fib.network.packet.HookQuickShootPacket());
                }
                event.setCanceled(true);
                return;
            }
        }
    }
}
