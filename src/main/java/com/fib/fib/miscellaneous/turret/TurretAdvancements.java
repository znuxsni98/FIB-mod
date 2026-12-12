package com.fib.fib.miscellaneous.turret;

import com.fib.fib.FIBMod;
import net.minecraft.advancements.Advancement;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;

/**
 * 炮塔 v5 成就触发器。
 */
public final class TurretAdvancements {

    public static final ResourceLocation HELLFIRE_STARFIELD =
            new ResourceLocation(FIBMod.MOD_ID, "turret/hellfire_starfield");

    public static final ResourceLocation DEFENSE_POSITION =
            new ResourceLocation(FIBMod.MOD_ID, "turret/defense_position");

    private TurretAdvancements() {
    }

    public static void grant(ServerPlayer player, ResourceLocation advancementId) {
        if (player == null || !(player.level() instanceof ServerLevel sl)) return;
        Advancement adv = sl.getServer().getAdvancements().getAdvancement(advancementId);
        if (adv == null) return;
        var progress = player.getAdvancements().getOrStartProgress(adv);
        if (!progress.isDone()) {
            for (String criterion : progress.getRemainingCriteria()) {
                player.getAdvancements().award(adv, criterion);
            }
        }
    }
}
