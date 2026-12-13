package com.fib.fib.interaction.client;

import net.minecraft.client.player.AbstractClientPlayer;
import net.minecraft.resources.ResourceLocation;
import net.minecraftforge.fml.ModList;

import javax.annotation.Nullable;

/**
 * playerAnimator 软依赖桥接层。
 *
 * <p>未安装 {@code playeranimator} 时安全静默跳过，避免在开发环境或精简客户端抛 {@link NoClassDefFoundError}。</p>
 */
public final class PlayerAnimatorBridge {

    private static final String MOD_ID = "playeranimator";

    private PlayerAnimatorBridge() {
    }

    public static void init() {
        if (ModList.get().isLoaded(MOD_ID)) {
            PlayerAnimatorImpl.registerLayer();
        }
    }

    public static void play(AbstractClientPlayer player, @Nullable ResourceLocation animationId) {
        if (animationId != null && ModList.get().isLoaded(MOD_ID)) {
            PlayerAnimatorImpl.play(player, animationId);
        }
    }

    public static void stop(AbstractClientPlayer player) {
        if (ModList.get().isLoaded(MOD_ID)) {
            PlayerAnimatorImpl.stop(player);
        }
    }
}
