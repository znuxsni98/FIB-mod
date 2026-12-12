package com.fib.fib.fungified.client;

import com.fib.fib.FIBMod;
import com.fib.fib.fungified.network.FungifiedDevourPacket;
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
 * 真菌化客户端按键映射：
 * - H：3 阶主动回血与净化技能
 * - V：高两级主动活吞（直接吞噬准星附近低两级 Spore 感染生物）
 */
public final class FungifiedKeyMappings {

    public static final KeyMapping SKILL_FUNGIFIED_HEALTH = new KeyMapping(
            "key.fib_mod.skill_fungified_health",
            KeyConflictContext.IN_GAME,
            InputConstants.Type.KEYSYM,
            GLFW.GLFW_KEY_H,
            "key.categories.fib_mod"
    );

    public static final KeyMapping SKILL_FUNGIFIED_DEVOUR = new KeyMapping(
            "key.fib_mod.skill_fungified_devour",
            KeyConflictContext.IN_GAME,
            InputConstants.Type.KEYSYM,
            GLFW.GLFW_KEY_V,
            "key.categories.fib_mod"
    );

    private FungifiedKeyMappings() {}

    @Mod.EventBusSubscriber(modid = FIBMod.MOD_ID, bus = Mod.EventBusSubscriber.Bus.MOD, value = Dist.CLIENT)
    public static final class Registration {
        @SubscribeEvent
        public static void onRegisterKeys(RegisterKeyMappingsEvent event) {
            event.register(SKILL_FUNGIFIED_HEALTH);
            event.register(SKILL_FUNGIFIED_DEVOUR);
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
            while (SKILL_FUNGIFIED_DEVOUR.consumeClick()) {
                if (ClientFungifiedState.getStage() >= 3) {
                    ModMessages.sendToServer(new FungifiedDevourPacket());
                }
            }
        }

        @SubscribeEvent
        public static void onClientLogout(ClientPlayerNetworkEvent.LoggingOut event) {
            ClientFungifiedState.reset();
        }
    }
}
