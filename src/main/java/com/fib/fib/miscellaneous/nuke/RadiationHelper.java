package com.fib.fib.miscellaneous.nuke;

import com.fib.fib.init.effect.RadiationMobEffect;
import net.minecraft.util.RandomSource;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.entity.LivingEntity;

/**
 * 辐射数值总表。
 *
 * <p>把「距离 → 等级」「等级 → 时长」这类纯数值规则集中在这里，
 * 方便以后调整而不必翻 {@link NukeExplosion}。</p>
 */
public final class RadiationHelper {

    /** 辐射尘半径为 120 格。 */
    public static final double FALLOUT_RADIUS = 120.0D;

    private RadiationHelper() {
    }

    /**
     * 按到爆心的距离换算初始辐射等级（1~5）。
     *
     * <p>文档里「辐射范围 60 格 = 3~5 级」与「辐射尘 120 格 = 1~3 级」两段在 60 格处重叠，
     * 这里按「越近越高」统一成一条连续曲线：
     * 16 格内 5 级，16~35 格 4 级，35~60 格 3 级，60~90 格 2 级，90~120 格 1 级。</p>
     */
    public static int levelForDistance(double distance) {
        if (distance <= 16.0D) return 5;
        if (distance <= 35.0D) return 4;
        if (distance <= 60.0D) return 3;
        if (distance <= 90.0D) return 2;
        if (distance <= FALLOUT_RADIUS) return 1;
        return 0;
    }

    /**
     * 各等级的基础持续时长（tick）。等级越高持续越短：
     * 5 级 20~30 s、4 级 60~80 s、3 级 100~120 s、2 级 3~5 min、1 级 4~8 min。
     */
    public static int durationForLevel(int level, RandomSource random) {
        return switch (level) {
            case 5 -> 400 + random.nextInt(200);      // 20~30 s
            case 4 -> 1200 + random.nextInt(400);     // 60~80 s
            case 3 -> 2000 + random.nextInt(400);     // 100~120 s
            case 2 -> 3600 + random.nextInt(2400);    // 3~5 min
            case 1 -> 4800 + random.nextInt(4800);    // 4~8 min
            default -> 0;
        };
    }

    /**
     * 给生物挂上辐射（含该等级的附带减益）。
     *
     * @return 实际生效的效果实例，等级非法时返回 null
     */
    public static MobEffectInstance apply(LivingEntity entity, int level, RandomSource random) {
        if (level < RadiationMobEffect.LEVEL_MIN || level > RadiationMobEffect.LEVEL_MAX) {
            return null;
        }
        int duration = durationForLevel(level, random);
        MobEffectInstance instance = RadiationMobEffect.makeInstance(level, duration, false);
        entity.addEffect(instance);
        RadiationMobEffect.applySideEffects(entity, level, duration);
        return instance;
    }

    /** 效果自然到期后降一级时使用：给出「下一级」的实例。 */
    public static MobEffectInstance decayedInstance(int currentLevel, RandomSource random) {
        int next = Math.max(RadiationMobEffect.LEVEL_MIN, currentLevel - 1);
        int duration = durationForLevel(next, random);
        return RadiationMobEffect.makeInstance(next, duration, false);
    }
}
