package com.fib.fib.miscellaneous.nuke;

import com.fib.fib.FIBMod;
import com.fib.fib.init.effect.ModEffects;
import com.fib.fib.init.effect.RadiationMobEffect;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.entity.LivingEntity;
import net.minecraftforge.event.entity.living.BabyEntitySpawnEvent;
import net.minecraftforge.event.entity.living.LivingDeathEvent;
import net.minecraftforge.event.entity.living.MobEffectEvent;
import net.minecraftforge.event.entity.player.BonemealEvent;
import net.minecraftforge.event.level.SaplingGrowTreeEvent;
import net.minecraftforge.event.server.ServerStoppedEvent;
import net.minecraftforge.eventbus.api.Event;
import net.minecraftforge.eventbus.api.EventPriority;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.event.TickEvent;

/**
 * 核爆相关的 Forge 事件处理。
 *
 * <p>职责：</p>
 * <ol>
 *   <li>辐射效果到期时「降一级」而不是直接消失（{@link #onEffectExpired}）</li>
 *   <li>辐射 3 级以上时削弱自然回血（{@link #onHeal}；减伤兜底见 Mixin）</li>
 *   <li>火球内被气化生物的死亡提示（{@link #onLivingDeath}）</li>
 *   <li>辐射尘区域内：繁殖更容易失败、骨粉失效、树苗无法生长</li>
 *   <li>服务端 tick：驱动核爆队列</li>
 * </ol>
 */
@Mod.EventBusSubscriber(modid = FIBMod.MOD_ID, bus = Mod.EventBusSubscriber.Bus.FORGE)
public class NukeEventHandler {

    /** 火球「被气化」标记的 NBT 键。 */
    public static final String VAPORIZED_TAG = "fib_nuke_vaporized";

    // ==================================================================
    // 辐射到期 → 降一级
    // ==================================================================

    /**
     * 辐射效果自然到期时，换成低一级的新实例而不是直接消失。
     *
     * <p>实现要点：{@code MobEffectEvent.Expired} 不可取消，但可以在回调里
     * 立刻给实体重新挂上低一级的效果，下一 tick 的 activeEffects 里就又有辐射了。</p>
     */
    @SubscribeEvent
    public static void onEffectExpired(MobEffectEvent.Expired event) {
        LivingEntity entity = event.getEntity();
        MobEffectInstance instance = event.getEffectInstance();
        if (instance == null || instance.getEffect() != ModEffects.RADIATION.get()) {
            return;
        }
        if (entity.level().isClientSide || !(entity.level() instanceof ServerLevel level)) {
            return;
        }

        int currentLevel = RadiationMobEffect.levelOf(instance.getAmplifier());
        if (currentLevel <= RadiationMobEffect.LEVEL_MIN) {
            return; // 已经是 1 级，正常结束
        }

        // 若实体身上已经有一份更新/更强的辐射（例如刚被新的爆炸覆盖），就不再降级叠加
        MobEffectInstance existing = entity.getEffect(ModEffects.RADIATION.get());
        if (existing != null && existing != instance && existing.getDuration() > 1) {
            return;
        }

        int nextLevel = currentLevel - 1;
        int duration = RadiationHelper.durationForLevel(nextLevel, level.random);
        // 延迟到下一 tick 再挂，避免与当前的移除流程互相干扰
        level.getServer().execute(() -> {
            if (!entity.isAlive()) {
                return;
            }
            MobEffectInstance now = entity.getEffect(ModEffects.RADIATION.get());
            // 再次确认这段时间里没有被更高等级覆盖
            if (now != null && now.getDuration() > 1) {
                return;
            }
            entity.addEffect(RadiationMobEffect.makeInstance(nextLevel, duration, false));
            RadiationMobEffect.applySideEffects(entity, nextLevel, duration);
        });
    }

    // ==================================================================
    // 死亡提示
    // ==================================================================

    @SubscribeEvent
    public static void onLivingDeath(LivingDeathEvent event) {
        LivingEntity entity = event.getEntity();
        if (entity.level().isClientSide) {
            return;
        }
        if (!entity.getPersistentData().getBoolean(VAPORIZED_TAG)) {
            return;
        }
        entity.getPersistentData().remove(VAPORIZED_TAG);

        if (entity instanceof ServerPlayer player) {
            player.displayClientMessage(
                    net.minecraft.network.chat.Component.translatable("fib_mod.nuke.vaporized"), false);
        }
        FIBMod.LOGGER.debug("[FIBMod] {} 被核爆气化", entity.getName().getString());
    }

    /**
     * 辐射 1 级「极低回血」的兜底：把任何回血削减到 20%。
     * 2 级及以上由 {@link RadiationMobEffect} 自己控制，不再额外削减。
     */
    @SubscribeEvent(priority = EventPriority.LOWEST)
    public static void onHeal(net.minecraftforge.event.entity.living.LivingHealEvent event) {
        LivingEntity entity = event.getEntity();
        if (RadiationMobEffect.isInternalHealBypassActive()
                || RadiationMobEffect.isExemptFromHealBlock(entity)) {
            return;
        }
        MobEffectInstance rad = entity.getEffect(ModEffects.RADIATION.get());
        if (rad == null) {
            return;
        }
        int level = RadiationMobEffect.levelOf(rad.getAmplifier());
        if (level == 1) {
            event.setAmount(event.getAmount() * 0.2F);
        } else if (level == 2) {
            // 2 级：移动时彻底禁止任何外部回血，静止时才允许缓慢恢复（50%）
            if (!RadiationMobEffect.isStandingStill(entity)) {
                event.setAmount(0.0F);
                event.setCanceled(true);
            } else {
                event.setAmount(event.getAmount() * 0.5F);
            }
        } else if (level >= 3) {
            // 3 级以上彻底取消事件并清零，防止后续模组回写或触发回血回调
            event.setAmount(0.0F);
            event.setCanceled(true);
        }
    }

    // ==================================================================
    // 辐射尘区域：繁殖 / 骨粉 / 树苗
    // ==================================================================

    /** 繁殖更容易失败；成功时尝试替换为血肉幼年变种（开发环境无该模组时保持原样）。 */
    @SubscribeEvent
    public static void onBabySpawn(BabyEntitySpawnEvent event) {
        if (!(event.getParentA().level() instanceof ServerLevel level)) {
            return;
        }
        FalloutSavedData data = FalloutSavedData.get(level);
        long now = level.getGameTime();
        if (!data.isEntityInside(event.getParentA(), now)) {
            return;
        }
        // 50% 直接失败
        if (level.random.nextFloat() < 0.5F) {
            event.setResult(Event.Result.DENY);
            event.setCanceled(true);
            return;
        }
        tryReplaceWithFleshVariant(event, level);
    }

    /**
     * 尝试把幼年生物替换成 {@code biomancy:flesh_*} 系列。
     * 开发环境没装 Biomancy，因此走注册表软查询：找不到就保持原样。
     */
    private static void tryReplaceWithFleshVariant(BabyEntitySpawnEvent event, ServerLevel level) {
        var child = event.getChild();
        if (child == null) {
            return;
        }
        String path = child.getType().builtInRegistryHolder().key().location().getPath();
        String mapping = switch (path) {
            case "chicken" -> "biomancy:flesh_chicken";
            case "cow" -> "biomancy:flesh_cow";
            case "sheep" -> "biomancy:flesh_sheep";
            case "pig" -> "biomancy:flesh_pig";
            default -> null;
        };
        if (mapping == null) {
            return;
        }
        var id = net.minecraft.resources.ResourceLocation.tryParse(mapping);
        if (id == null) {
            return;
        }
        var type = net.minecraft.core.registries.BuiltInRegistries.ENTITY_TYPE.getOptional(id);
        if (type.isEmpty()) {
            return; // 该模组不存在，保持原版幼年生物
        }
        var newChild = type.get().create(level);
        if (newChild instanceof net.minecraft.world.entity.AgeableMob ageable) {
            ageable.setBaby(true);
            ageable.moveTo(child.getX(), child.getY(), child.getZ(), child.getYRot(), child.getXRot());
            event.setChild(ageable);
        }
    }

    /** 辐射尘内骨粉失效。 */
    @SubscribeEvent
    public static void onBonemeal(BonemealEvent event) {
        if (!(event.getLevel() instanceof ServerLevel level)) {
            return;
        }
        FalloutSavedData data = FalloutSavedData.get(level);
        if (data.isInsideAny(net.minecraft.world.phys.Vec3.atCenterOf(event.getPos()), level.getGameTime())) {
            event.setCanceled(true);
            if (event.getEntity() instanceof ServerPlayer player) {
                player.displayClientMessage(
                        net.minecraft.network.chat.Component.translatable("fib_mod.fallout.no_growth"), true);
            }
        }
    }

    /** 辐射尘内树苗无法生长。 */
    @SubscribeEvent
    public static void onSaplingGrow(SaplingGrowTreeEvent event) {
        if (!(event.getLevel() instanceof ServerLevel level)) {
            return;
        }
        FalloutSavedData data = FalloutSavedData.get(level);
        if (data.isInsideAny(net.minecraft.world.phys.Vec3.atCenterOf(event.getPos()), level.getGameTime())) {
            event.setResult(Event.Result.DENY);
        }
    }

    /**
     * 辐射尘区域内「静止区块生成生物」= 禁止自然生成。
     *
     * <p>拦截 {@code MobSpawnEvent.PositionCheck}，对 {@code NATURAL} 与
     * {@code CHUNK_GENERATION} 直接拒绝；刷怪笼、刷怪蛋、召唤、繁殖等其它来源不受影响。</p>
     */
    @SubscribeEvent
    public static void onMobSpawnPosition(net.minecraftforge.event.entity.living.MobSpawnEvent.PositionCheck event) {
        if (!(event.getLevel() instanceof ServerLevel level)) {
            return;
        }
        var spawnType = event.getSpawnType();
        if (spawnType != net.minecraft.world.entity.MobSpawnType.NATURAL
                && spawnType != net.minecraft.world.entity.MobSpawnType.CHUNK_GENERATION) {
            return;
        }
        FalloutSavedData data = FalloutSavedData.get(level);
        if (data.isInsideAny(new net.minecraft.world.phys.Vec3(
                event.getX(), event.getY(), event.getZ()), level.getGameTime())) {
            event.setResult(Event.Result.DENY);
        }
    }

    /** 辐射尘区域内树叶枯死：每 40 tick 清一次玩家附近的树叶。 */
    @SubscribeEvent
    public static void onLevelTickLitter(TickEvent.LevelTickEvent event) {
        if (event.phase != TickEvent.Phase.END) {
            return;
        }
        if (!(event.level instanceof ServerLevel level) || level.getGameTime() % 40L != 0L) {
            return;
        }
        FalloutSavedData data = FalloutSavedData.get(level);
        if (data.zones().isEmpty()) {
            return;
        }
        for (ServerPlayer player : level.players()) {
            if (!data.isPlayerInside(player, level.getGameTime())) {
                continue;
            }
            BlockPos origin = player.blockPosition();
            int r = 16;
            var rand = level.random;
            BlockPos.MutableBlockPos mpos = new BlockPos.MutableBlockPos();
            // 改为有界随机采样 + flag 2（仅同步客户端，避免 18,513 格全扫与 flag 3 邻接枯叶级联卡顿）
            for (int i = 0; i < 96; i++) {
                int dx = rand.nextInt(r * 2 + 1) - r;
                int dy = rand.nextInt(17) - 8;
                int dz = rand.nextInt(r * 2 + 1) - r;
                mpos.set(origin.getX() + dx, origin.getY() + dy, origin.getZ() + dz);
                if (level.isLoaded(mpos) && NukeBlockRules.isLeaves(level.getBlockState(mpos))) {
                    level.setBlock(mpos, net.minecraft.world.level.block.Blocks.AIR.defaultBlockState(), 2);
                }
            }
        }
    }

    // ==================================================================
    // 服务端 tick 驱动
    // ==================================================================

    @SubscribeEvent
    public static void onLevelTick(TickEvent.LevelTickEvent event) {
        if (event.phase != TickEvent.Phase.END) {
            return;
        }
        if (event.level instanceof ServerLevel serverLevel) {
            NukeExplosion.tickQueues(serverLevel);
        }
    }

    /**
     * 服务器启动时把持久化的调试开关应用回运行时。
     *
     * <p>否则 {@code /fibnuke blindness false} 在重启后就丢失了。</p>
     */
    @SubscribeEvent
    public static void onServerStarted(net.minecraftforge.event.server.ServerStartedEvent event) {
        try {
            net.minecraft.server.level.ServerLevel overworld = event.getServer().overworld();
            if (overworld != null) {
                NukeSettings.applyToRuntime(NukeSettings.get(overworld));
                com.fib.fib.FIBMod.LOGGER.info("[FIBMod] 已从存档恢复核武设置：致盲={}",
                        NukeExplosion.isBlindnessEnabled());
            }
        } catch (Throwable t) {
            com.fib.fib.FIBMod.LOGGER.warn("[FIBMod] 恢复核武设置失败：{}", t.toString());
        }
    }

    /** 玩家登录时同步存档中的迷雾开关与当前所在区块的辐射灰化强度。 */
    @SubscribeEvent
    public static void onPlayerLoggedIn(net.minecraftforge.event.entity.player.PlayerEvent.PlayerLoggedInEvent event) {
        if (event.getEntity() instanceof ServerPlayer player) {
            syncFalloutToPlayer(player);
        }
    }

    /** 玩家切换维度时同步迷雾开关与新维度当前位置的辐射灰化强度。 */
    @SubscribeEvent
    public static void onPlayerChangedDimension(
            net.minecraftforge.event.entity.player.PlayerEvent.PlayerChangedDimensionEvent event) {
        if (event.getEntity() instanceof ServerPlayer player) {
            syncFalloutToPlayer(player);
        }
    }

    private static void syncFalloutToPlayer(ServerPlayer player) {
        ServerLevel level = player.serverLevel();
        float ash = FalloutSavedData.get(level).intensityAt(
                player.getX(), player.getZ(), level.getGameTime());
        boolean fog = NukeSettings.get(level).isFog();
        com.fib.fib.network.ModMessages.sendToPlayer(
                new com.fib.fib.network.packet.FalloutSyncPacket(ash, fog), player);
    }

    /** 区块加载时 O(1) 检查是否存在未处理的核爆延迟标记，命中则推入分帧队列。 */
    @SubscribeEvent
    public static void onChunkLoad(net.minecraftforge.event.level.ChunkEvent.Load event) {
        if (!(event.getLevel() instanceof ServerLevel serverLevel)) {
            return;
        }
        if (!(event.getChunk() instanceof net.minecraft.world.level.chunk.LevelChunk chunk)) {
            return;
        }
        java.util.List<PendingNukeChunksSavedData.NukeRecord> hits =
                PendingNukeChunksSavedData.get(serverLevel).consumeChunk(chunk.getPos().toLong());
        if (hits.isEmpty()) {
            return;
        }
        for (PendingNukeChunksSavedData.NukeRecord record : hits) {
            BlockEditQueue.submitDeferredChunk(serverLevel, chunk.getPos(), record);
        }
    }

    /** 维度卸载时清理该维度的核爆队列与辐射尘管理器，防止静态 Map 泄漏 ServerLevel。 */
    @SubscribeEvent
    public static void onLevelUnload(net.minecraftforge.event.level.LevelEvent.Unload event) {
        if (event.getLevel() instanceof ServerLevel serverLevel) {
            NukeExplosion.clearAll(serverLevel);
            FalloutZoneManager.remove(serverLevel);
        }
    }

    @SubscribeEvent
    public static void onServerStopped(ServerStoppedEvent event) {
        NukeExplosion.clearAll();
        BlockEditQueue.clearAll();
        FalloutZoneManager.clearAll();
        CallerLockManager.clearAll();
    }
}
