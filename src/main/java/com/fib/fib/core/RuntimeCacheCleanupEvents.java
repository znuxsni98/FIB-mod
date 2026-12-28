package com.fib.fib.core;

import com.fib.fib.FIBMod;
import com.fib.fib.init.entity.custom.QuickShootQueue;
import com.fib.fib.miscellaneous.turret.RadarMapUnionManager;
import com.fib.fib.miscellaneous.turret.TurretAggro;
import com.fib.fib.miscellaneous.turret.TurretFireLease;
import com.fib.fib.miscellaneous.turret.TurretTargetMark;
import com.fib.fib.miscellaneous.turret.module.TurretManualControlModule;
import com.fib.fib.network.packet.RadioMapSyncC2SPacket;
import net.minecraftforge.event.entity.player.PlayerEvent;
import net.minecraftforge.event.server.ServerStoppingEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

/**
 * 服务端静态运行时缓存生命周期清理总管，防止跨存档或玩家登出后残留脏状态与内存泄漏。
 */
@Mod.EventBusSubscriber(modid = FIBMod.MOD_ID, bus = Mod.EventBusSubscriber.Bus.FORGE)
public final class RuntimeCacheCleanupEvents {

    private RuntimeCacheCleanupEvents() {
    }

    @SubscribeEvent
    public static void onPlayerLoggedOut(PlayerEvent.PlayerLoggedOutEvent event) {
        RadioMapSyncC2SPacket.clearPlayerRateLimit(event.getEntity().getUUID());
    }

    @SubscribeEvent
    public static void onServerStopping(ServerStoppingEvent event) {
        RadioMapSyncC2SPacket.clearRateLimitCache();
        RadarMapUnionManager.clearServerCache();
        TurretAggro.clearAll();
        TurretFireLease.clearAll();
        TurretTargetMark.clearAll();
        QuickShootQueue.clear();
        TurretManualControlModule.clearAllOperators();
    }
}
