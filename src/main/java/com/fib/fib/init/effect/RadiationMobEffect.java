package com.fib.fib.init.effect;

import net.minecraft.world.effect.MobEffect;
import net.minecraft.world.effect.MobEffectCategory;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import org.jetbrains.annotations.NotNull;

/**
 * 辐射效果（核爆后的核心 Debuff）。
 *
 * <p>等级约定：{@code amplifier} 0~4 分别对应游戏内显示的「辐射 I ~ 辐射 V」，
 * 也就是说 {@link #LEVEL_MAX} = 5 级，{@code amplifier = 等级 - 1}。</p>
 *
 * <p>分级机制（与设计文档对齐，1/2 级按实际体验对调）：</p>
 * <ul>
 *   <li>1 级：极低回血速度 —— 几乎不再自然回血（每 12 秒回 1 点），且任何外部回血（含直接 setHealth）被强行压至 20%</li>
 *   <li>2 级：静止时才缓慢回血 —— 站立不动时每 4 秒回 1 点（外部回血亦减半），移动时彻底禁止任何回血</li>
 *   <li>3 级：彻底禁疗 + 持续扣血 + 虚弱 + 反胃</li>
 *   <li>4 级：3 级全部 + 失明 + 缓慢</li>
 *   <li>5 级：4 级全部 + 更快的扣血 + 更强反胃/虚弱/缓慢（等级最高、时长最短）</li>
 * </ul>
 */
public class RadiationMobEffect extends MobEffect {

    /** 最高等级（对应 amplifier 4）。 */
    public static final int LEVEL_MAX = 5;
    /** 最低等级（对应 amplifier 0）。 */
    public static final int LEVEL_MIN = 1;

    /** 1 级：极低回血 —— 每 240 tick（12 s）才回 1 点。 */
    private static final int LEVEL1_HEAL_INTERVAL = 240;
    /** 2 级：静止回血 —— 每 80 tick（4 s）回 1 点。 */
    private static final int LEVEL2_HEAL_INTERVAL = 80;

    /** 3 级扣血间隔（tick）。 */
    private static final int LEVEL3_HURT_INTERVAL = 40;
    /** 4 级扣血间隔（tick）。 */
    private static final int LEVEL4_HURT_INTERVAL = 30;
    /** 5 级扣血间隔（tick）。 */
    private static final int LEVEL5_HURT_INTERVAL = 20;

    /**
     * 内部放行标记：供 1/2 级辐射自身按周期触发的微弱回血使用，
     * 避免被 {@code LivingHealEvent} 与 {@code setHealth} Mixin 二次削减或拦截。
     */
    private static final ThreadLocal<Boolean> ALLOW_INTERNAL_HEAL = ThreadLocal.withInitial(() -> Boolean.FALSE);
    private static final ThreadLocal<Integer> IN_MANAGED_HEAL_DEPTH = ThreadLocal.withInitial(() -> 0);

    public RadiationMobEffect() {
        // 辐射 = 有害效果，颜色取脏黄绿色（核辐射尘的观感）
        super(MobEffectCategory.HARMFUL, 0x9BC53D);
    }

    /** 由 amplifier 换算成玩家看到的等级（1~5）。 */
    public static int levelOf(int amplifier) {
        return Math.max(LEVEL_MIN, Math.min(LEVEL_MAX, amplifier + 1));
    }

    /** 由等级换算成 amplifier。 */
    public static int amplifierOf(int level) {
        return Math.max(0, Math.min(LEVEL_MAX - 1, level - 1));
    }

    /** 当前调用栈是否处于辐射内部微弱回血放行上下文中。 */
    public static boolean isInternalHealBypassActive() {
        return Boolean.TRUE.equals(ALLOW_INTERNAL_HEAL.get());
    }

    public static void enterManagedHeal() {
        IN_MANAGED_HEAL_DEPTH.set(IN_MANAGED_HEAL_DEPTH.get() + 1);
    }

    public static void exitManagedHeal() {
        int d = IN_MANAGED_HEAL_DEPTH.get() - 1;
        IN_MANAGED_HEAL_DEPTH.set(Math.max(0, d));
    }

    /** 创造/旁观玩家豁免强制回血封锁。 */
    public static boolean isExemptFromHealBlock(LivingEntity entity) {
        return entity instanceof Player p && (p.isCreative() || p.isSpectator());
    }

    /**
     * 底层 {@code LivingEntity#setHealth(float)} 强力拦截过滤器：
     * 防止其他模组（如 Spore 自愈、Boss 强回血、吸血、急救模组）绕过 {@code heal()} 直接拉高血量。
     */
    public static float filterSetHealth(LivingEntity entity, float currentHealth, float requestedHealth) {
        if (requestedHealth <= currentHealth || currentHealth <= 0.0F) {
            return requestedHealth;
        }
        if (entity == null || entity.level() == null || entity.level().isClientSide) {
            return requestedHealth;
        }
        // 实体刚创建、读盘加载或死亡重生期间不干预，避免破坏存档血量初始化
        if (entity.tickCount <= 2 || !entity.isAlive() || isExemptFromHealBlock(entity) || isInternalHealBypassActive()) {
            return requestedHealth;
        }
        MobEffectInstance rad = entity.getEffect(ModEffects.RADIATION.get());
        if (rad == null) {
            return requestedHealth;
        }
        int level = levelOf(rad.getAmplifier());
        float delta = requestedHealth - currentHealth;
        // 3~5 级或 2 级移动：无论是否经过 heal()，一律彻底锁死血量上涨
        if (level >= 3 || (level == 2 && !isStandingStill(entity))) {
            return currentHealth;
        }
        // 1 级或 2 级静止：若刚由 LivingHealEvent 缩放过则不再二次乘算；直接调用 setHealth 的外部绕过则照常削减
        if (IN_MANAGED_HEAL_DEPTH.get() > 0) {
            return requestedHealth;
        }
        return level == 1 ? (currentHealth + delta * 0.2F) : (currentHealth + delta * 0.5F);
    }

    /**
     * 底层 {@code LivingEntity#heal(float)} 是否应直接取消（零回血）。
     */
    public static boolean shouldCancelHealCompletely(LivingEntity entity) {
        if (entity == null || entity.level() == null || entity.level().isClientSide) {
            return false;
        }
        if (entity.tickCount <= 2 || !entity.isAlive() || isExemptFromHealBlock(entity) || isInternalHealBypassActive()) {
            return false;
        }
        MobEffectInstance rad = entity.getEffect(ModEffects.RADIATION.get());
        if (rad == null) {
            return false;
        }
        int level = levelOf(rad.getAmplifier());
        return level >= 3 || (level == 2 && !isStandingStill(entity));
    }

    @Override
    public void applyEffectTick(@NotNull LivingEntity entity, int amplifier) {
        int level = levelOf(amplifier);
        boolean client = entity.level().isClientSide;

        switch (level) {
            case 1 -> {
                // 极低回血：几乎不自然回血
                if (!client && entity.tickCount % LEVEL1_HEAL_INTERVAL == 0) {
                    healSmall(entity, 1.0F);
                }
            }
            case 2 -> {
                // 静止回血：站着不动才回血
                if (!client && isStandingStill(entity) && entity.tickCount % LEVEL2_HEAL_INTERVAL == 0) {
                    healSmall(entity, 1.0F);
                }
            }
            case 3 -> {
                if (!client && entity.tickCount % LEVEL3_HURT_INTERVAL == 0) {
                    hurtByRadiation(entity, 1.0F);
                }
            }
            case 4 -> {
                if (!client && entity.tickCount % LEVEL4_HURT_INTERVAL == 0) {
                    hurtByRadiation(entity, 1.5F);
                }
            }
            case 5 -> {
                if (!client && entity.tickCount % LEVEL5_HURT_INTERVAL == 0) {
                    hurtByRadiation(entity, 2.0F);
                }
            }
            default -> {
                // 理论上不会走到这里
            }
        }
    }

    /**
     * 是否处于「静止」状态：水平位移速度与垂直速度都非常小。
     * 用速度而不是位置差，避免玩家被轻微推挤时判定抖动。
     */
    public static boolean isStandingStill(LivingEntity entity) {
        double horizontal = entity.getDeltaMovement().horizontalDistanceSqr();
        return horizontal < 1.0E-4D && Math.abs(entity.getDeltaMovement().y) < 0.03D;
    }

    /** 回血，但不允许把血量回满后继续叠加（通过内部放行标记避免被自身限制二次削减）。 */
    private static void healSmall(LivingEntity entity, float amount) {
        if (entity.getHealth() < entity.getMaxHealth()) {
            ALLOW_INTERNAL_HEAL.set(Boolean.TRUE);
            try {
                entity.heal(amount);
            } finally {
                ALLOW_INTERNAL_HEAL.set(Boolean.FALSE);
            }
        }
    }

    /** 辐射扣血：走魔法伤害类型，不会被护甲抵消，但会被抗性提升等正常削减。 */
    private static void hurtByRadiation(LivingEntity entity, float amount) {
        if (entity.getHealth() > 1.0F) {
            entity.hurt(entity.damageSources().magic(), amount);
        }
    }

    @Override
    public boolean isDurationEffectTick(int duration, int amplifier) {
        return true;
    }

    /**
     * 效果被施加时要同时挂上的「附带效果」。
     */
    public static void applySideEffects(LivingEntity entity, int level, int durationTicks) {
        int buffer = durationTicks + 20;
        switch (level) {
            case 3 -> {
                entity.addEffect(new MobEffectInstance(MobEffects.WEAKNESS, buffer, 0, true, false, true));
                entity.addEffect(new MobEffectInstance(MobEffects.CONFUSION, buffer, 0, true, false, true));
            }
            case 4 -> {
                entity.addEffect(new MobEffectInstance(MobEffects.WEAKNESS, buffer, 1, true, false, true));
                entity.addEffect(new MobEffectInstance(MobEffects.CONFUSION, buffer, 0, true, false, true));
                entity.addEffect(new MobEffectInstance(MobEffects.BLINDNESS, buffer, 0, true, false, true));
                entity.addEffect(new MobEffectInstance(MobEffects.MOVEMENT_SLOWDOWN, buffer, 1, true, false, true));
            }
            case 5 -> {
                entity.addEffect(new MobEffectInstance(MobEffects.WEAKNESS, buffer, 2, true, false, true));
                entity.addEffect(new MobEffectInstance(MobEffects.CONFUSION, buffer, 1, true, false, true));
                entity.addEffect(new MobEffectInstance(MobEffects.BLINDNESS, buffer, 0, true, false, true));
                entity.addEffect(new MobEffectInstance(MobEffects.MOVEMENT_SLOWDOWN, buffer, 2, true, false, true));
            }
            default -> {
                // 1、2 级只有回血相关的机制，不追加附带效果
            }
        }
    }

    public static MobEffectInstance makeInstance(int level, int durationTicks, boolean ambient) {
        int amplifier = amplifierOf(level);
        return new MobEffectInstance(ModEffects.RADIATION.get(), durationTicks, amplifier, ambient, true, true);
    }

    /** 玩家是否处于「移动中」（给 2 级回血判定复用，也方便 HUD 提示）。 */
    public static boolean isPlayerMoving(Player player) {
        return !isStandingStill(player);
    }
}
