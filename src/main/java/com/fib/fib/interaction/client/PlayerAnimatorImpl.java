package com.fib.fib.interaction.client;

import com.fib.fib.FIBMod;
import dev.kosmx.playerAnim.api.firstPerson.FirstPersonConfiguration;
import dev.kosmx.playerAnim.api.firstPerson.FirstPersonMode;
import dev.kosmx.playerAnim.api.layered.IAnimation;
import dev.kosmx.playerAnim.api.layered.KeyframeAnimationPlayer;
import dev.kosmx.playerAnim.api.layered.ModifierLayer;
import dev.kosmx.playerAnim.api.layered.modifier.AbstractFadeModifier;
import dev.kosmx.playerAnim.core.data.KeyframeAnimation;
import dev.kosmx.playerAnim.core.util.Ease;
import dev.kosmx.playerAnim.minecraftApi.PlayerAnimationAccess;
import dev.kosmx.playerAnim.minecraftApi.PlayerAnimationFactory;
import dev.kosmx.playerAnim.minecraftApi.PlayerAnimationRegistry;
import net.minecraft.client.player.AbstractClientPlayer;
import net.minecraft.resources.ResourceLocation;

/**
 * playerAnimator 实际实现类（仅在 {@code playeranimator} 已加载时由 {@link PlayerAnimatorBridge} 调用）。
 */
final class PlayerAnimatorImpl {

    private static final ResourceLocation LAYER_ID = new ResourceLocation(FIBMod.MOD_ID, "block_interaction");
    private static final int LAYER_PRIORITY = 42;
    private static final int FADE_TICKS = 4;

    private static final FirstPersonConfiguration FIRST_PERSON_CONFIG = new FirstPersonConfiguration()
            .setShowRightArm(true)
            .setShowLeftArm(true)
            .setShowRightItem(true)
            .setShowLeftItem(true);

    private PlayerAnimatorImpl() {
    }

    static void registerLayer() {
        PlayerAnimationFactory.ANIMATION_DATA_FACTORY.registerFactory(
                LAYER_ID,
                LAYER_PRIORITY,
                player -> new ModifierLayer<>()
        );
    }

    @SuppressWarnings("unchecked")
    private static ModifierLayer<IAnimation> getLayer(AbstractClientPlayer player) {
        return (ModifierLayer<IAnimation>) PlayerAnimationAccess.getPlayerAssociatedData(player).get(LAYER_ID);
    }

    static void play(AbstractClientPlayer player, ResourceLocation animationId) {
        ModifierLayer<IAnimation> layer = getLayer(player);
        if (layer == null) return;

        KeyframeAnimation anim = PlayerAnimationRegistry.getAnimation(animationId);
        if (anim == null) {
            FIBMod.LOGGER.debug("[BlockInteraction] 未找到 playerAnimator 动画资源: {}", animationId);
            return;
        }

        KeyframeAnimationPlayer animPlayer = new KeyframeAnimationPlayer(anim)
                .setFirstPersonMode(FirstPersonMode.THIRD_PERSON_MODEL)
                .setFirstPersonConfiguration(FIRST_PERSON_CONFIG);

        layer.replaceAnimationWithFade(
                AbstractFadeModifier.standardFadeIn(FADE_TICKS, Ease.INOUTSINE),
                animPlayer
        );
    }

    static void stop(AbstractClientPlayer player) {
        ModifierLayer<IAnimation> layer = getLayer(player);
        if (layer == null || layer.getAnimation() == null) return;
        layer.replaceAnimationWithFade(
                AbstractFadeModifier.standardFadeIn(FADE_TICKS, Ease.INOUTSINE),
                null
        );
    }
}
