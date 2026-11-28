package com.fib.fib.client.render.custom.nuke;

import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.fml.DistExecutor;

/**
 * 辐射区迷雾开关的跨端访问器。
 *
 * <p>开关状态存在客户端（{@code FalloutClientEffects}），但指令是服务端的。
 * 直接引用客户端类会让专用服务器在类加载阶段就抛 {@code NoClassDefFoundError}
 * （服务端没有 {@code net.minecraft.client.*}）。</p>
 *
 * <p>所以统一用 {@link DistExecutor#unsafeRunWhenOn} 包一层：
 * 只有在客户端才真正去碰那个类，服务端调用时返回默认值、不做任何事。</p>
 */
public final class FalloutClientEffectsAccess {

    /** 服务端拿不到客户端状态时的返回值。 */
    private static final boolean DEFAULT = true;

    private FalloutClientEffectsAccess() {
    }

    public static boolean isFogEnabled() {
        return DistExecutor.unsafeCallWhenOn(Dist.CLIENT,
                () -> () -> FalloutClientEffects.isFogEnabled());
    }

    public static void setFogEnabled(boolean enabled) {
        DistExecutor.unsafeRunWhenOn(Dist.CLIENT,
                () -> () -> FalloutClientEffects.setFogEnabled(enabled));
    }
}
