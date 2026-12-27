package com.fib.fib.compat.sporecold;

import com.fib.fib.FIBMod;
import com.fib.fib.fungified.SporeHierarchy;
import com.fib.fib.init.effect.ModEffects;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.event.entity.living.LivingAttackEvent;
import net.minecraftforge.event.entity.living.LivingEvent;
import net.minecraftforge.event.server.ServerStoppingEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * 低温喷射持续冻结调度器（清理者 + 物品冰冻喷射器共用）。
 * <ul>
 *   <li>目标连续受到低温喷射累计满 8 秒（160 ticks）后，触发 3 秒（60 ticks）寒冰封冻（{@link ModEffects#FROZEN_SOLID}）；</li>
 *   <li>封冻状态下生物无法移动、无法攻击，并由客户端渲染 Mixin 将纹理替换为冰块材质。</li>
 * </ul>
 */
@Mod.EventBusSubscriber(modid = FIBMod.MOD_ID, bus = Mod.EventBusSubscriber.Bus.FORGE)
public final class CryoFreezeManager {

    /** 触发封冻所需的持续喷射累计时间：8 秒 = 160 ticks */
    public static final int FREEZE_BUILDUP_REQUIRED_TICKS = 160;
    /** 封冻持续时间：3 秒 = 60 ticks */
    public static final int FROZEN_SOLID_DURATION_TICKS = 60;
    /** 两次喷射命中之间允许的最大间隔（超过则视为中断，重新累计） */
    private static final long MAX_SPRAY_GAP_TICKS = 28L;

    private static final class SprayBuildup {
        int ticks;
        long lastHitGameTime;

        SprayBuildup(int ticks, long lastHitGameTime) {
            this.ticks = ticks;
            this.lastHitGameTime = lastHitGameTime;
        }
    }

    private static final Map<UUID, SprayBuildup> SPRAY_BUILDUP = new ConcurrentHashMap<>();

    private CryoFreezeManager() {
    }

    /**
     * 当生物被清理者或冰冻喷射器的寒流命中时调用。
     *
     * @param target     被喷射的目标生物
     * @param addedTicks 本次喷射脉冲代表的持续时间（ticks）
     */
    public static void onCryoSprayHit(LivingEntity target, int addedTicks) {
        if (target == null || !target.isAlive() || target.level().isClientSide) {
            return;
        }
        // 已处于封冻状态期间不重复累计，避免无限连冻
        if (target.hasEffect(ModEffects.FROZEN_SOLID.get())) {
            return;
        }

        long now = target.level().getGameTime();
        UUID uuid = target.getUUID();
        SprayBuildup buildup = SPRAY_BUILDUP.get(uuid);
        if (buildup == null || now - buildup.lastHitGameTime > MAX_SPRAY_GAP_TICKS) {
            buildup = new SprayBuildup(addedTicks, now);
            SPRAY_BUILDUP.put(uuid, buildup);
        } else {
            buildup.ticks += addedTicks;
            buildup.lastHitGameTime = now;
        }

        if (buildup.ticks >= FREEZE_BUILDUP_REQUIRED_TICKS) {
            SPRAY_BUILDUP.remove(uuid);
            target.addEffect(new MobEffectInstance(
                    ModEffects.FROZEN_SOLID.get(),
                    FROZEN_SOLID_DURATION_TICKS,
                    0,
                    false,
                    true,
                    true
            ));
            if (target.level() instanceof ServerLevel sl) {
                sl.playSound(null, target.getX(), target.getY(), target.getZ(),
                        SoundEvents.GLASS_PLACE, SoundSource.HOSTILE, 1.1F, 1.4F);
                sl.playSound(null, target.getX(), target.getY(), target.getZ(),
                        SoundEvents.PLAYER_HURT_FREEZE, SoundSource.HOSTILE, 0.9F, 0.85F);
                sl.sendParticles(ParticleTypes.SNOWFLAKE,
                        target.getX(), target.getY() + target.getBbHeight() * 0.5D, target.getZ(),
                        24, target.getBbWidth() * 0.6D, target.getBbHeight() * 0.4D, target.getBbWidth() * 0.6D,
                        0.05D);
            }
        }
    }

    /**
     * 封冻期间改为大幅减速（不再完全定身/禁止攻击罚站）。
     */
    @SubscribeEvent
    public static void onLivingTick(LivingEvent.LivingTickEvent event) {
        LivingEntity entity = event.getEntity();
        if (!entity.hasEffect(ModEffects.FROZEN_SOLID.get())) {
            return;
        }

        boolean isHighTierSpore = SporeHierarchy.isSporeMob(entity)
                && SporeHierarchy.getMobTier(entity) >= SporeHierarchy.TIER_HYPER_MID;
        double slowFactor = isHighTierSpore ? 0.35D : 0.20D;

        Vec3 vel = entity.getDeltaMovement();
        entity.setDeltaMovement(vel.x * slowFactor, vel.y, vel.z * slowFactor);
        entity.setSprinting(false);

        if (!entity.level().isClientSide) {
            if (entity.tickCount % 10 == 0) {
                entity.addEffect(new MobEffectInstance(
                        MobEffects.MOVEMENT_SLOWDOWN,
                        25,
                        isHighTierSpore ? 2 : 3,
                        true,
                        false
                ));
            }
            if (entity.tickCount % 6 == 0 && entity.level() instanceof ServerLevel sl) {
                sl.sendParticles(ParticleTypes.SNOWFLAKE,
                        entity.getX(), entity.getY() + entity.getBbHeight() * 0.5D, entity.getZ(),
                        3, entity.getBbWidth() * 0.45D, entity.getBbHeight() * 0.35D, entity.getBbWidth() * 0.45D,
                        0.01D);
            }
        }
    }

    /**
     * 封冻改为大幅减速后不再禁用攻击，保留该事件占位以便后续按需扩展。
     */
    @SubscribeEvent
    public static void onLivingAttack(LivingAttackEvent event) {
        // 已改为大幅减速，允许目标正常反击
    }

    @SubscribeEvent
    public static void onServerStopping(ServerStoppingEvent event) {
        SPRAY_BUILDUP.clear();
    }
}
