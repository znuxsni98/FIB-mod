package com.fib.fib.miscellaneous;

import com.fib.fib.FIBMod;
import com.fib.fib.init.entity.custom.ExplosiveBandageEntity;
import com.fib.fib.init.item.ModItems;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.tags.BlockTags;
import net.minecraft.tags.DamageTypeTags;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.AABB;
import net.minecraftforge.event.entity.living.LivingChangeTargetEvent;
import net.minecraftforge.event.entity.living.LivingDeathEvent;
import net.minecraftforge.event.entity.living.LivingEvent;
import net.minecraftforge.event.entity.living.LivingHurtEvent;
import net.minecraftforge.event.entity.player.PlayerInteractEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayDeque;
import java.util.Deque;
import java.util.List;

/**
 * 炸绷（生物贴附/引爆/迭代连锁）与炸脾（4秒失目标锁定）统一事件处理器。
 */
@Mod.EventBusSubscriber(modid = FIBMod.MOD_ID, bus = Mod.EventBusSubscriber.Bus.FORGE)
public final class ExplosiveBandageHandler {

    public static final String TAG_BANDAGE_COUNT = "fib_explosive_bandage_count";
    public static final String TAG_BANDAGE_DETONATING = "fib_explosive_bandage_detonating";
    public static final String TAG_SNAP_DAZED_UNTIL = "fib_snap_dazed_until";

    private static final int MAX_CHAIN_BLASTS_PER_WAVE = 128;

    private record BlastNode(ServerLevel level, double x, double y, double z, int stacks,
                             @Nullable Entity igniter, @Nullable LivingEntity directHost) {}

    private static final Deque<BlastNode> PENDING_BLASTS = new ArrayDeque<>();
    private static boolean drainingBlasts = false;

    private ExplosiveBandageHandler() {}

    public static int getMobBandageCount(LivingEntity entity) {
        return Math.max(0, entity.getPersistentData().getInt(TAG_BANDAGE_COUNT));
    }

    public static int addBandageToMob(LivingEntity entity, int delta) {
        int next = Math.max(0, getMobBandageCount(entity) + delta);
        entity.getPersistentData().putInt(TAG_BANDAGE_COUNT, next);
        return next;
    }

    public static void detonateMobBandages(LivingEntity host, @Nullable Entity igniter) {
        if (host.level().isClientSide || !(host.level() instanceof ServerLevel sl)) return;
        int stacks = consumeMobBandages(host);
        if (stacks <= 0) return;
        triggerBandageBlast(sl, host.getX(), host.getY() + host.getBbHeight() * 0.5D, host.getZ(),
                stacks, igniter, host);
    }

    private static int consumeMobBandages(LivingEntity host) {
        int stacks = getMobBandageCount(host);
        if (stacks <= 0 || host.getPersistentData().getBoolean(TAG_BANDAGE_DETONATING)) {
            return 0;
        }
        host.getPersistentData().putBoolean(TAG_BANDAGE_DETONATING, true);
        host.getPersistentData().putInt(TAG_BANDAGE_COUNT, 0);
        return stacks;
    }

    /**
     * 使用迭代队列执行炸绷爆炸与连锁反应，避免大规模连锁导致递归栈溢出；
     * 伤害随无上限层数线性叠加，地形破坏半径对数封顶，并避免与原版爆炸重复计算一倍伤害。
     */
    public static void triggerBandageBlast(ServerLevel level, double x, double y, double z,
                                           int stacks, @Nullable Entity igniter, @Nullable LivingEntity directHost) {
        PENDING_BLASTS.addLast(new BlastNode(level, x, y, z, Math.max(1, stacks), igniter, directHost));
        if (drainingBlasts) {
            return;
        }
        drainingBlasts = true;
        int processed = 0;
        try {
            while (!PENDING_BLASTS.isEmpty() && processed < MAX_CHAIN_BLASTS_PER_WAVE) {
                BlastNode node = PENDING_BLASTS.pollFirst();
                processed++;
                executeSingleBlast(node.level(), node);
            }
        } finally {
            // 若达到单波上限或异常中断，清除未执行节点的引爆中标记，防止宿主生物永久卡死
            while (!PENDING_BLASTS.isEmpty()) {
                BlastNode remaining = PENDING_BLASTS.pollFirst();
                if (remaining != null && remaining.directHost() != null) {
                    remaining.directHost().getPersistentData().remove(TAG_BANDAGE_DETONATING);
                }
            }
            drainingBlasts = false;
        }
    }

    private static void executeSingleBlast(ServerLevel level, BlastNode node) {
        int safeStacks = node.stacks();
        double x = node.x();
        double y = node.y();
        double z = node.z();
        Entity igniter = node.igniter();
        LivingEntity directHost = node.directHost();

        try {
            float terrainPower = (float) Math.min(10.0D, 1.8D + Math.log1p(safeStacks) * 1.9D);
            double damageRadius = Math.min(14.0D, 3.0D + Math.log1p(safeStacks) * 2.2D);
            float directDamage = 6.0F * safeStacks;

            level.explode(igniter, x, y, z, terrainPower, Level.ExplosionInteraction.TNT);
            level.sendParticles(ParticleTypes.EXPLOSION_EMITTER, x, y, z, Math.min(6, 1 + safeStacks / 5),
                    0.6D, 0.6D, 0.6D, 0.0D);
            level.sendParticles(ParticleTypes.FLAME, x, y, z, Math.min(60, 12 + safeStacks * 3),
                    0.8D, 0.8D, 0.8D, 0.14D);

            DamageSource dmgSrc = igniter != null
                    ? level.damageSources().explosion(igniter, igniter)
                    : level.damageSources().explosion(null, null);

            // 对直贴宿主施加全额线性叠加伤害（绕过无敌帧以便高层数瞬间清算）
            if (directHost != null && directHost.isAlive()) {
                directHost.invulnerableTime = 0;
                directHost.hurt(dmgSrc, directDamage);
            }

            // 仅对多层叠加补充额外溅射伤害（1 层由原版爆炸结算，避免双倍伤害）+ 收集连锁节点
            AABB box = new AABB(x - damageRadius, y - damageRadius, z - damageRadius,
                    x + damageRadius, y + damageRadius, z + damageRadius);

            List<LivingEntity> nearbyLiving = level.getEntitiesOfClass(LivingEntity.class, box, LivingEntity::isAlive);
            for (LivingEntity target : nearbyLiving) {
                if (target == directHost) continue;
                double dist = Math.sqrt(target.distanceToSqr(x, y, z));
                if (dist <= damageRadius) {
                    if (safeStacks > 1) {
                        float bonusSplash = 5.0F * (safeStacks - 1);
                        float falloff = (float) Math.max(0.2D, 1.0D - (dist / (damageRadius + 0.5D)));
                        target.invulnerableTime = 0;
                        target.hurt(dmgSrc, bonusSplash * falloff);
                    }
                    int chainedMobStacks = consumeMobBandages(target);
                    if (chainedMobStacks > 0) {
                        ServerLevel targetLevel = target.level() instanceof ServerLevel tsl ? tsl : level;
                        PENDING_BLASTS.addLast(new BlastNode(
                                targetLevel,
                                target.getX(), target.getY() + target.getBbHeight() * 0.5D, target.getZ(),
                                chainedMobStacks, igniter, target));
                    }
                }
            }

            List<ExplosiveBandageEntity> nearbyBlockBandages = level.getEntitiesOfClass(
                    ExplosiveBandageEntity.class, box, Entity::isAlive);
            for (ExplosiveBandageEntity bandage : nearbyBlockBandages) {
                int chainedStacks = bandage.consumeForDetonation();
                if (chainedStacks > 0) {
                    ServerLevel bandageLevel = bandage.level() instanceof ServerLevel bsl ? bsl : level;
                    PENDING_BLASTS.addLast(new BlastNode(
                            bandageLevel,
                            bandage.getX(), bandage.getY() + ExplosiveBandageEntity.HALF_HEIGHT, bandage.getZ(),
                            chainedStacks, igniter, null));
                }
            }
        } finally {
            if (directHost != null) {
                directHost.getPersistentData().remove(TAG_BANDAGE_DETONATING);
            }
        }
    }

    @SubscribeEvent
    public static void onEntityInteract(PlayerInteractEvent.EntityInteract event) {
        if (!(event.getTarget() instanceof LivingEntity target)) return;
        int stacks = getMobBandageCount(target);
        if (stacks <= 0) return;

        ItemStack held = event.getItemStack();
        if (!held.is(Items.FLINT_AND_STEEL) && !held.is(Items.FIRE_CHARGE)) return;

        Player player = event.getEntity();
        if (!event.getLevel().isClientSide) {
            if (!player.getAbilities().instabuild) {
                if (held.is(Items.FLINT_AND_STEEL)) {
                    held.hurtAndBreak(1, player, p -> p.broadcastBreakEvent(event.getHand()));
                } else {
                    held.shrink(1);
                }
            }
            event.getLevel().playSound(null, target.blockPosition(), SoundEvents.FLINTANDSTEEL_USE,
                    SoundSource.PLAYERS, 1.0F, 1.0F);
            detonateMobBandages(target, player);
        }
        event.setCancellationResult(InteractionResult.sidedSuccess(event.getLevel().isClientSide));
        event.setCanceled(true);
    }

    @SubscribeEvent
    public static void onLivingTick(LivingEvent.LivingTickEvent event) {
        LivingEntity entity = event.getEntity();
        if (entity.level().isClientSide) return;
        int stacks = getMobBandageCount(entity);
        if (stacks <= 0) return;

        if (entity.isOnFire() || entity.isInLava()
                || entity.level().getBlockState(entity.blockPosition()).is(BlockTags.FIRE)) {
            detonateMobBandages(entity, null);
            return;
        }

        if (entity.tickCount % 12 == 0 && entity.level() instanceof ServerLevel sl) {
            sl.sendParticles(ParticleTypes.SMOKE,
                    entity.getX(), entity.getY() + entity.getBbHeight() * 0.65D, entity.getZ(),
                    Math.min(6, 1 + stacks / 3), 0.25D, 0.3D, 0.25D, 0.01D);
        }
    }

    @SubscribeEvent
    public static void onLivingHurt(LivingHurtEvent event) {
        LivingEntity entity = event.getEntity();
        if (entity.level().isClientSide) return;
        if (getMobBandageCount(entity) <= 0) return;

        DamageSource src = event.getSource();
        if (src.is(DamageTypeTags.IS_FIRE) || src.is(DamageTypeTags.IS_EXPLOSION)) {
            detonateMobBandages(entity, src.getEntity());
        }
    }

    @SubscribeEvent
    public static void onLivingDeath(LivingDeathEvent event) {
        LivingEntity entity = event.getEntity();
        if (entity.level().isClientSide) return;
        int stacks = getMobBandageCount(entity);
        if (stacks <= 0 || entity.getPersistentData().getBoolean(TAG_BANDAGE_DETONATING)) return;

        entity.getPersistentData().putInt(TAG_BANDAGE_COUNT, 0);
        int remaining = stacks;
        while (remaining > 0) {
            int drop = Math.min(64, remaining);
            entity.spawnAtLocation(new ItemStack(ModItems.EXPLOSIVE_BANDAGE.get(), drop));
            remaining -= drop;
        }
    }

    /** 炸脾失目标硬直期（4 秒内）阻止受击敌对生物重新锁定追逐目标。 */
    @SubscribeEvent
    public static void onLivingChangeTarget(LivingChangeTargetEvent event) {
        LivingEntity entity = event.getEntity();
        if (entity.level().isClientSide || event.getNewTarget() == null) return;
        long until = entity.getPersistentData().getLong(TAG_SNAP_DAZED_UNTIL);
        if (until > entity.level().getGameTime()) {
            event.setNewTarget(null);
        }
    }
}
