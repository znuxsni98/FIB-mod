package com.fib.fib.init.block.custom;

import com.fib.fib.FIBMod;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.projectile.Projectile;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.event.entity.ProjectileImpactEvent;
import net.minecraftforge.event.server.ServerStoppingEvent;
import net.minecraftforge.eventbus.api.EventPriority;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.Iterator;
import java.util.List;
import java.util.Set;
import java.util.UUID;

/**
 * 油桶（{@link Oil_Drum}）弹射物兜底监听与连锁爆炸延迟调度器：
 * <ul>
 *   <li>兜底监听 {@link ProjectileImpactEvent}：兼容部分重写 {@code onHitBlock} 却未调用 {@code super.onHitBlock} 的模组法术弹射物；</li>
 *   <li>按 3~7 tick 随机错峰引爆被其他爆炸波及的油桶，并限制每 tick 最多引爆 8 个，避免大型油库连环爆导致栈溢出或 TPS 骤降。</li>
 * </ul>
 */
@Mod.EventBusSubscriber(modid = FIBMod.MOD_ID, bus = Mod.EventBusSubscriber.Bus.FORGE)
public final class OilDrumExplosionHandler {

    private static final int MIN_CHAIN_DELAY_TICKS = 3;
    private static final int MAX_CHAIN_DELAY_EXTRA_TICKS = 5; // 3..7 ticks (0.15s..0.35s)
    private static final int MAX_DETONATIONS_PER_TICK = 8;

    private static final List<PendingDetonation> PENDING = new ArrayList<>();
    private static final Set<PendingKey> PENDING_KEYS = new HashSet<>();

    private OilDrumExplosionHandler() {
    }

    /**
     * 将被爆炸波及的油桶加入短延迟连锁引爆队列（自动按维度+坐标去重）。
     */
    public static void scheduleChainDetonation(ServerLevel level, BlockPos pos, @Nullable Entity igniter) {
        BlockPos immutablePos = pos.immutable();
        PendingKey key = new PendingKey(level.dimension(), immutablePos);
        if (!PENDING_KEYS.add(key)) {
            return;
        }
        int delay = MIN_CHAIN_DELAY_TICKS + level.random.nextInt(MAX_CHAIN_DELAY_EXTRA_TICKS);
        UUID igniterUuid = igniter != null ? igniter.getUUID() : null;
        PENDING.add(new PendingDetonation(key, igniterUuid, delay));

        // 连锁起爆前的短暂引燃火光与滋滋声提示
        double cx = immutablePos.getX() + 0.5D;
        double cy = immutablePos.getY() + 0.5D;
        double cz = immutablePos.getZ() + 0.5D;
        level.sendParticles(ParticleTypes.FLAME, cx, cy + 0.2D, cz, 6, 0.25D, 0.25D, 0.25D, 0.04D);
        level.sendParticles(ParticleTypes.SMOKE, cx, cy + 0.3D, cz, 4, 0.2D, 0.2D, 0.2D, 0.02D);
        level.playSound(null, immutablePos, SoundEvents.TNT_PRIMED, SoundSource.BLOCKS,
                0.85F, 1.15F + level.random.nextFloat() * 0.25F);
    }

    /**
     * 兜底监听弹射物命中方块事件（低优先级，尊重领地/保护插件的取消结果）。
     */
    @SubscribeEvent(priority = EventPriority.LOW)
    public static void onProjectileImpact(ProjectileImpactEvent event) {
        Projectile projectile = event.getProjectile();
        if (projectile == null || !(projectile.level() instanceof ServerLevel serverLevel)) {
            return;
        }
        if (!(event.getRayTraceResult() instanceof BlockHitResult hit) || hit.getType() != HitResult.Type.BLOCK) {
            return;
        }
        BlockPos pos = hit.getBlockPos();
        if (serverLevel.getBlockState(pos).getBlock() instanceof Oil_Drum
                && Oil_Drum.shouldProjectileDetonate(projectile)) {
            Oil_Drum.detonateNow(serverLevel, pos, projectile.getOwner(), projectile);
        }
    }

    @SubscribeEvent
    public static void onServerTick(TickEvent.ServerTickEvent event) {
        if (event.phase != TickEvent.Phase.END || PENDING.isEmpty()) {
            return;
        }
        MinecraftServer server = event.getServer();
        if (server == null) {
            return;
        }

        List<PendingDetonation> ready = null;
        Iterator<PendingDetonation> it = PENDING.iterator();
        while (it.hasNext()) {
            PendingDetonation entry = it.next();
            entry.ticksRemaining--;
            if (entry.ticksRemaining <= 0) {
                if (ready == null) {
                    ready = new ArrayList<>();
                }
                if (ready.size() < MAX_DETONATIONS_PER_TICK) {
                    ready.add(entry);
                    PENDING_KEYS.remove(entry.key);
                    it.remove();
                } else {
                    // 超过单 tick 上限时延后 1 tick，平滑分摊连锁负载
                    entry.ticksRemaining = 1;
                }
            }
        }

        if (ready == null) {
            return;
        }
        for (PendingDetonation entry : ready) {
            ServerLevel level = server.getLevel(entry.key.dimension);
            if (level == null || !level.isLoaded(entry.key.pos)) {
                continue;
            }
            Entity igniter = entry.igniterUuid != null ? level.getEntity(entry.igniterUuid) : null;
            Oil_Drum.executeExplosion(level, entry.key.pos, igniter, null);
        }
    }

    @SubscribeEvent
    public static void onServerStopping(ServerStoppingEvent event) {
        PENDING.clear();
        PENDING_KEYS.clear();
    }

    private record PendingKey(ResourceKey<Level> dimension, BlockPos pos) {
    }

    private static final class PendingDetonation {
        final PendingKey key;
        final @Nullable UUID igniterUuid;
        int ticksRemaining;

        PendingDetonation(PendingKey key, @Nullable UUID igniterUuid, int ticksRemaining) {
            this.key = key;
            this.igniterUuid = igniterUuid;
            this.ticksRemaining = ticksRemaining;
        }
    }
}
