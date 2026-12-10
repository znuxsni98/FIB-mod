package com.fib.fib.fungified.client;

import com.fib.fib.FIBMod;
import com.fib.fib.fungified.network.FungifiedHealthSkillPacket;
import com.fib.fib.network.ModMessages;
import com.mojang.blaze3d.platform.InputConstants;
import net.minecraft.client.KeyMapping;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.ClientPlayerNetworkEvent;
import net.minecraftforge.client.event.RegisterKeyMappingsEvent;
import net.minecraftforge.client.settings.KeyConflictContext;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import org.lwjgl.glfw.GLFW;

/**
 * 承接原 KubeJS key_bind.js + client_tick.js 技能按键：
 * - 默认按键 H，触发 3 阶真菌化主动回血与净化技能
 * - 登出时清空客户端缓存防止跨存档污染
 */
public final class FungifiedKeyMappings {

    public static final KeyMapping SKILL_FUNGIFIED_HEALTH = new KeyMapping(
            "key.fib_mod.skill_fungified_health",
            KeyConflictContext.IN_GAME,
            InputConstants.Type.KEYSYM,
            GLFW.GLFW_KEY_H,
            "key.categories.fib_mod"
    );

    private FungifiedKeyMappings() {}

    @Mod.EventBusSubscriber(modid = FIBMod.MOD_ID, bus = Mod.EventBusSubscriber.Bus.MOD, value = Dist.CLIENT)
    public static final class Registration {
        @SubscribeEvent
        public static void onRegisterKeys(RegisterKeyMappingsEvent event) {
            event.register(SKILL_FUNGIFIED_HEALTH);
        }
    }

    @Mod.EventBusSubscriber(modid = FIBMod.MOD_ID, bus = Mod.EventBusSubscriber.Bus.FORGE, value = Dist.CLIENT)
    public static final class ClientEvents {
        @SubscribeEvent
        public static void onClientTick(TickEvent.ClientTickEvent event) {
            if (event.phase != TickEvent.Phase.END) return;
            while (SKILL_FUNGIFIED_HEALTH.consumeClick()) {
                if (ClientFungifiedState.getStage() > 0) {
                    ModMessages.sendToServer(new FungifiedHealthSkillPacket());
                }
            }
        }

        @SubscribeEvent
        public static void onClientLogout(ClientPlayerNetworkEvent.LoggingOut event) {
            ClientFungifiedState.reset();
        }
    }
}
