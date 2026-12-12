package com.fib.fib.fungified.client;

import com.fib.fib.FIBMod;
import com.fib.fib.client.KeyBindings;
import com.fib.fib.client.render.custom.nuke.NukeCallerClientHandler;
import com.fib.fib.fungified.network.FungifiedDevourPacket;
import com.fib.fib.fungified.network.FungifiedHealthSkillPacket;
import com.fib.fib.network.ModMessages;
import com.mojang.blaze3d.platform.InputConstants;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.ClientPlayerNetworkEvent;
import net.minecraftforge.client.event.RegisterKeyMappingsEvent;
import net.minecraftforge.client.settings.IKeyConflictContext;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.registries.ForgeRegistries;
import org.lwjgl.glfw.GLFW;

/**
 * 真菌化客户端按键映射（叠加型情境上下文）：
 * - H：3 阶主动回血与净化技能（在炮塔/核弹视角/持枪/持钩爪/法杖/载具占用 H 时自动退让）
 * - V：高两级主动活吞（在炮塔/核弹视角或呼叫器/持枪/持钩爪占用 V 时自动退让）
 */
public final class FungifiedKeyMappings {

    private static final ResourceLocation TACZ_GUN_ID = new ResourceLocation("tacz", "modern_kinetic_gun");

    public static final IKeyConflictContext FUNGIFIED_HEALTH_CONTEXT = new IKeyConflictContext() {
        @Override
        public boolean isActive() {
            Minecraft mc = Minecraft.getInstance();
            Player player = mc.player;
            if (player == null || mc.screen != null) return false;
            if (ClientFungifiedState.getStage() <= 0) return false;
            if (isInTurretVehicle(player) || NukeCallerClientHandler.isTopdown()) return false;
            if (isHoldingGun(player) || KeyBindings.isHoldingHook(player)) return false;
            if (isHoldingGoetyCastItem(player) || player.isPassenger()) return false;
            return true;
        }

        @Override
        public boolean conflicts(IKeyConflictContext other) {
            return other == this;
        }
    };

    public static final IKeyConflictContext FUNGIFIED_DEVOUR_CONTEXT = new IKeyConflictContext() {
        @Override
        public boolean isActive() {
            Minecraft mc = Minecraft.getInstance();
            Player player = mc.player;
            if (player == null || mc.screen != null) return false;
            if (ClientFungifiedState.getStage() < 3) return false;
            if (isInTurretVehicle(player) || NukeCallerClientHandler.isTopdown() || NukeCallerClientHandler.isHoldingCaller(player)) {
                return false;
            }
            if (isHoldingGun(player) || KeyBindings.isHoldingHook(player)) return false;
            return true;
        }

        @Override
        public boolean conflicts(IKeyConflictContext other) {
            return other == this;
        }
    };

    public static final KeyMapping SKILL_FUNGIFIED_HEALTH = new KeyMapping(
            "key.fib_mod.skill_fungified_health",
            FUNGIFIED_HEALTH_CONTEXT,
            InputConstants.Type.KEYSYM,
            GLFW.GLFW_KEY_H,
            "key.categories.fib_mod"
    );

    public static final KeyMapping SKILL_FUNGIFIED_DEVOUR = new KeyMapping(
            "key.fib_mod.skill_fungified_devour",
            FUNGIFIED_DEVOUR_CONTEXT,
            InputConstants.Type.KEYSYM,
            GLFW.GLFW_KEY_V,
            "key.categories.fib_mod"
    );

    private FungifiedKeyMappings() {}

    private static boolean isInTurretVehicle(Player player) {
        Entity vehicle = player.getVehicle();
        if (vehicle == null) return false;
        ResourceLocation id = ForgeRegistries.ENTITY_TYPES.getKey(vehicle.getType());
        if (id == null || !FIBMod.MOD_ID.equals(id.getNamespace())) return false;
        return id.getPath().contains("turret");
    }

    private static boolean isHoldingGun(Player player) {
        ItemStack main = player.getMainHandItem();
        if (main.isEmpty()) return false;
        ResourceLocation id = ForgeRegistries.ITEMS.getKey(main.getItem());
        return TACZ_GUN_ID.equals(id);
    }

    private static boolean isHoldingGoetyCastItem(Player player) {
        ItemStack main = player.getMainHandItem();
        if (main.isEmpty()) return false;
        ResourceLocation id = ForgeRegistries.ITEMS.getKey(main.getItem());
        if (id == null) return false;
        String ns = id.getNamespace();
        if (!"goety".equals(ns) && !"goety_revelation".equals(ns)) return false;
        String path = id.getPath();
        return path.endsWith("_staff") || path.endsWith("_wand") || path.endsWith("_scroll");
    }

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
                if (FUNGIFIED_HEALTH_CONTEXT.isActive()) {
                    ModMessages.sendToServer(new FungifiedHealthSkillPacket());
                }
            }
            while (SKILL_FUNGIFIED_DEVOUR.consumeClick()) {
                if (FUNGIFIED_DEVOUR_CONTEXT.isActive()) {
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
