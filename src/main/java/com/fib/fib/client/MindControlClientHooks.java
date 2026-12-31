package com.fib.fib.client;

import net.minecraft.client.Minecraft;
import net.minecraft.world.phys.HitResult;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.api.distmarker.OnlyIn;

/**
 * 心灵控制器客户端判定辅助类（隔离 Minecraft 客户端引用，确保专用服务端安全）。
 */
@OnlyIn(Dist.CLIENT)
public final class MindControlClientHooks {

    private MindControlClientHooks() {}

    public static boolean isAimingAtAir() {
        Minecraft mc = Minecraft.getInstance();
        return mc.hitResult == null || mc.hitResult.getType() == HitResult.Type.MISS;
    }
}
