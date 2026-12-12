package com.fib.fib.fungified;

import net.minecraft.resources.ResourceLocation;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.Level;
import net.minecraftforge.registries.ForgeRegistries;

/**
 * Spore 模组音效安全调度工具：
 * - 优先播放 spore:<soundName>，若未注册则自动回退到原版 SoundEvent
 */
public final class FungifiedSounds {

    private static final String[] FERAL_GROWL_POOL = {
            "inf_growl",
            "inf_villager_growl",
            "wendigo_screech",
            "phayres_screech"
    };

    private FungifiedSounds() {}

    public static SoundEvent resolveSpore(String name, SoundEvent fallback) {
        SoundEvent se = ForgeRegistries.SOUND_EVENTS.getValue(new ResourceLocation("spore", name));
        return se != null ? se : fallback;
    }

    public static void playServer(Level level, Entity anchor, String sporeName, SoundEvent fallback, float volume, float pitch) {
        if (level == null || anchor == null || level.isClientSide()) return;
        SoundEvent se = resolveSpore(sporeName, fallback);
        if (se == null) return;
        level.playSound(null, anchor.getX(), anchor.getY(), anchor.getZ(), se, SoundSource.PLAYERS, volume, pitch);
    }

    public static void playClient(Entity player, String sporeName, SoundEvent fallback, float volume, float pitch) {
        if (player == null) return;
        SoundEvent se = resolveSpore(sporeName, fallback);
        if (se == null) return;
        player.playSound(se, volume, pitch);
    }

    public static String pickRandomFeralGrowl(Level level) {
        int idx = level.getRandom().nextInt(FERAL_GROWL_POOL.length);
        return FERAL_GROWL_POOL[idx];
    }
}
