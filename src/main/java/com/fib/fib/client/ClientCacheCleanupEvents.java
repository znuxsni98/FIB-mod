package com.fib.fib.client;

import com.fib.fib.FIBMod;
import com.fib.fib.client.render.custom.nuke.MushroomCloud;
import com.fib.fib.client.render.custom.nuke.ShockwaveEffect;
import com.fib.fib.client.render.custom.turret.RadarExternalMapBridge;
import com.fib.fib.client.render.custom.turret.TurretHudOverlay;
import com.fib.fib.client.render.custom.turret.TurretLocatorRenderer;
import com.fib.fib.miscellaneous.turret.RadarMapUnionManager;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.ClientPlayerNetworkEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

/**
 * 客户端静态渲染/地图缓存生命周期清理总管，在退出世界或断线时统一释放。
 */
@Mod.EventBusSubscriber(modid = FIBMod.MOD_ID, bus = Mod.EventBusSubscriber.Bus.FORGE, value = Dist.CLIENT)
public final class ClientCacheCleanupEvents {

    private ClientCacheCleanupEvents() {
    }

    @SubscribeEvent
    public static void onClientLoggingOut(ClientPlayerNetworkEvent.LoggingOut event) {
        RadarMapUnionManager.clearClientCache();
        TurretLocatorRenderer.clearAll();
        TurretHudOverlay.clearRenderCaches();
        RadarExternalMapBridge.clearCache();
        MushroomCloud.reset();
        ShockwaveEffect.reset();
    }
}
