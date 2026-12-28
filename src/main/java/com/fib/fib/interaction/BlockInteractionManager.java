package com.fib.fib.interaction;

import com.fib.fib.FIBMod;
import com.fib.fib.interaction.network.BlockInteractionStateS2CPacket;
import com.fib.fib.interaction.network.SyncBlockInteractionsS2CPacket;
import com.fib.fib.network.ModMessages;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.core.GlobalPos;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.effect.MobEffect;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.ai.attributes.AttributeInstance;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.Property;
import net.minecraft.world.level.storage.loot.LootParams;
import net.minecraft.world.level.storage.loot.LootTable;
import net.minecraft.world.level.storage.loot.parameters.LootContextParamSets;
import net.minecraft.world.level.storage.loot.parameters.LootContextParams;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.event.AddReloadListenerEvent;
import net.minecraftforge.event.OnDatapackSyncEvent;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.event.entity.living.LivingDeathEvent;
import net.minecraftforge.event.entity.player.PlayerEvent;
import net.minecraftforge.event.entity.player.PlayerInteractEvent;
import net.minecraftforge.eventbus.api.EventPriority;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.registries.ForgeRegistries;

import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * 服务端权威方块交互状态机。
 *
 * <p>负责：数据包注册与同步、方块级占用锁、按住读条校验、方块裂纹同步、
 * 工具耐久/容器消耗、方块破坏/替换、原生 {@link LootTable} 掉落结算与异常清理。</p>
 */
@Mod.EventBusSubscriber(modid = FIBMod.MOD_ID, bus = Mod.EventBusSubscriber.Bus.FORGE)
public class BlockInteractionManager {

    private static final UUID SLOWNESS_MODIFIER_UUID = UUID.fromString("a7e3b940-5c12-4e8d-9b31-7f4d2c6a18e5");
    private static final double MAX_INTERACT_DIST_SQR = 42.25D; // 6.5 blocks

    private static final Map<UUID, ActiveInteraction> ACTIVE = new ConcurrentHashMap<>();
    private static final Map<GlobalPos, UUID> BLOCK_LOCKS = new ConcurrentHashMap<>();
    private static final Map<UUID, Long> COOLDOWNS = new HashMap<>();

    private static final class ActiveInteraction {
        final ServerPlayer player;
        final ServerLevel level;
        final BlockPos pos;
        final GlobalPos globalPos;
        final BlockInteractionRule rule;
        final int heldSlot;
        final int breakerId;
        int elapsedTicks = 0;

        ActiveInteraction(ServerPlayer player, ServerLevel level, BlockPos pos,
                          BlockInteractionRule rule, int heldSlot) {
            this.player = player;
            this.level = level;
            this.pos = pos.immutable();
            this.globalPos = GlobalPos.of(level.dimension(), this.pos);
            this.rule = rule;
            this.heldSlot = heldSlot;
            this.breakerId = player.getId() ^ 0x5A3C1E7B;
        }
    }

    @SubscribeEvent
    public static void onAddReloadListeners(AddReloadListenerEvent event) {
        event.addListener(BlockInteractionRegistry.INSTANCE);
    }

    @SubscribeEvent
    public static void onDatapackSync(OnDatapackSyncEvent event) {
        SyncBlockInteractionsS2CPacket packet =
                new SyncBlockInteractionsS2CPacket(BlockInteractionRegistry.INSTANCE.getServerRules());
        ServerPlayer player = event.getPlayer();
        if (player != null) {
            ModMessages.sendToPlayer(packet, player);
        } else {
            ModMessages.sendToAllPlayers(packet);
        }
    }

    /**
     * 服务端右键拦截：当目标方块与手持物品命中任意交互规则时，拦截原版右键行为
     * （避免误开容器、切换灯箱或放置方块），由按住读条接管。
     */
    @SubscribeEvent(priority = EventPriority.HIGH)
    public static void onRightClickBlock(PlayerInteractEvent.RightClickBlock event) {
        if (event.getLevel().isClientSide || event.getHand() != InteractionHand.MAIN_HAND) {
            return;
        }
        if (!(event.getEntity() instanceof ServerPlayer player)) {
            return;
        }
        BlockPos pos = event.getPos();
        BlockState state = event.getLevel().getBlockState(pos);
        ItemStack held = player.getMainHandItem();

        BlockInteractionRule rule = BlockInteractionRegistry.INSTANCE.findMatchingRule(
                event.getLevel(), pos, state, player, held
        );
        if (rule != null) {
            event.setCanceled(true);
            event.setCancellationResult(InteractionResult.CONSUME);
        }
    }

    /**
     * 响应客户端 C2S 开始请求。
     */
    public static void handleStartRequest(ServerPlayer player, BlockPos pos, @Nullable ResourceLocation requestedRuleId) {
        if (player.isSpectator() || !player.isAlive()) return;
        ServerLevel level = player.serverLevel();
        if (!level.isLoaded(pos)) return;

        Vec3 center = Vec3.atCenterOf(pos);
        if (player.distanceToSqr(center) > MAX_INTERACT_DIST_SQR) return;

        long now = level.getGameTime();
        Long cdUntil = COOLDOWNS.get(player.getUUID());
        if (cdUntil != null && now < cdUntil) return;

        BlockState state = level.getBlockState(pos);
        ItemStack held = player.getMainHandItem();

        BlockInteractionRule authoritative = BlockInteractionRegistry.INSTANCE.findMatchingRule(level, pos, state, player, held);
        BlockInteractionRule rule = authoritative;
        if (requestedRuleId != null) {
            BlockInteractionRule candidate = BlockInteractionRegistry.INSTANCE.getRule(false, requestedRuleId);
            if (candidate != null
                    && (!candidate.requireSneak || player.isShiftKeyDown())
                    && candidate.matchesBlock(state)
                    && candidate.matchesTool(held)) {
                if (candidate.onlyIfEmpty && !BlockInteractionRegistry.isContainerEmpty(level, pos)) {
                    player.displayClientMessage(
                            Component.translatable("fib_mod.interaction.container_not_empty")
                                    .withStyle(ChatFormatting.YELLOW),
                            true
                    );
                    return;
                }
                // 仅当客户端指定规则优先级不低于服务端最高优先级匹配规则时采纳，防止绕过高优先级规则
                if (authoritative == null || candidate.priority >= authoritative.priority) {
                    rule = candidate;
                }
            }
        }
        if (rule == null) return;

        GlobalPos gpos = GlobalPos.of(level.dimension(), pos);
        UUID existingOwner = BLOCK_LOCKS.get(gpos);
        if (existingOwner != null && !existingOwner.equals(player.getUUID())) {
            player.displayClientMessage(
                    Component.translatable("fib_mod.interaction.busy").withStyle(ChatFormatting.YELLOW),
                    true
            );
            return;
        }

        // 若该玩家已有进行中的交互，先清理旧状态
        cancelInteraction(player, false);

        ActiveInteraction active = new ActiveInteraction(
                player, level, pos, rule, player.getInventory().selected
        );
        ACTIVE.put(player.getUUID(), active);
        BLOCK_LOCKS.put(gpos, player.getUUID());
        applySlowness(player, rule.slownessFactor);

        broadcastState(player, BlockInteractionStateS2CPacket.start(
                player.getId(), pos, rule.id, rule.durationTicks, rule.animation
        ));
    }

    @SubscribeEvent
    public static void onServerTick(TickEvent.ServerTickEvent event) {
        if (event.phase != TickEvent.Phase.END || ACTIVE.isEmpty()) return;

        List<ActiveInteraction> snapshot = new ArrayList<>(ACTIVE.values());
        for (ActiveInteraction active : snapshot) {
            ServerPlayer player = active.player;
            if (player.hasDisconnected() || !player.isAlive()
                    || player.serverLevel() != active.level
                    || player.getInventory().selected != active.heldSlot
                    || player.distanceToSqr(Vec3.atCenterOf(active.pos)) > MAX_INTERACT_DIST_SQR) {
                cancelInteraction(player, false);
                continue;
            }

            BlockState state = active.level.getBlockState(active.pos);
            ItemStack held = player.getMainHandItem();
            if (!active.rule.matchesBlock(state) || !active.rule.matchesTool(held)
                    || (active.rule.requireSneak && !player.isShiftKeyDown())) {
                cancelInteraction(player, false);
                continue;
            }

            active.elapsedTicks++;

            // 同步原版方块破坏裂纹（周围玩家可见）
            int stage = Math.min(9, (int) ((active.elapsedTicks / (float) active.rule.durationTicks) * 10.0F));
            active.level.destroyBlockProgress(active.breakerId, active.pos, stage);

            // 阶段音效
            if (active.rule.progressSound != null
                    && active.elapsedTicks % active.rule.progressSoundInterval == 0) {
                playSound(active.level, active.pos, active.rule.progressSound, 0.7F,
                        0.92F + active.level.random.nextFloat() * 0.16F);
            }

            if (active.elapsedTicks >= active.rule.durationTicks) {
                completeInteraction(active, state, held);
            }
        }
    }

    private static void completeInteraction(ActiveInteraction active, BlockState originalState, ItemStack held) {
        ServerPlayer player = active.player;
        ServerLevel level = active.level;
        BlockPos pos = active.pos;
        BlockInteractionRule rule = active.rule;

        // 1. 先解除占用锁、减速、裂纹与动画
        ACTIVE.remove(player.getUUID());
        BLOCK_LOCKS.remove(active.globalPos, player.getUUID());
        removeSlowness(player);
        level.destroyBlockProgress(active.breakerId, pos, -1);
        broadcastState(player, BlockInteractionStateS2CPacket.stop(player.getId()));
        COOLDOWNS.put(player.getUUID(), level.getGameTime() + rule.cooldownTicks);

        // 2. 再次校验空容器，防止读条期间被别人塞入物品
        if (rule.onlyIfEmpty && !BlockInteractionRegistry.isContainerEmpty(level, pos)) {
            player.displayClientMessage(
                    Component.translatable("fib_mod.interaction.container_not_empty")
                            .withStyle(ChatFormatting.YELLOW),
                    true
            );
            return;
        }

        // 3. 消耗工具耐久或采样容器（创造模式不消耗）
        ItemStack toolSnapshot = held.copy();
        if (!player.isCreative()) {
            if (rule.consumeItem && !held.isEmpty()) {
                held.shrink(1);
            } else if (rule.durabilityCost > 0 && held.isDamageableItem()) {
                held.hurtAndBreak(rule.durabilityCost, player, p -> p.broadcastBreakEvent(EquipmentSlot.MAINHAND));
            }
        }

        // 4. 判定成功/失败
        boolean success = rule.successChance >= 1.0F || level.random.nextFloat() < rule.successChance;

        if (success) {
            applyBlockAction(level, pos, originalState, rule.resultAction, rule.replaceWith);
            if (rule.lootTable != null) {
                spawnLoot(level, pos, originalState, player, toolSnapshot, rule.lootTable);
            }
            if (rule.completeSound != null) {
                playSound(level, pos, rule.completeSound, 0.9F, 1.0F);
            }
        } else {
            applyBlockAction(level, pos, originalState, rule.failAction, rule.failReplaceWith);
            if (rule.failLootTable != null) {
                spawnLoot(level, pos, originalState, player, toolSnapshot, rule.failLootTable);
            }
            if (rule.failDamage > 0.0F) {
                player.hurt(level.damageSources().generic(), rule.failDamage);
            }
            for (BlockInteractionRule.EffectEntry entry : rule.failEffects) {
                if (entry.chance() >= 1.0F || level.random.nextFloat() < entry.chance()) {
                    MobEffect effect = entry.resolveEffect();
                    if (effect != null) {
                        player.addEffect(new MobEffectInstance(effect, entry.duration(), entry.amplifier()));
                    }
                }
            }
            if (rule.failSound != null) {
                playSound(level, pos, rule.failSound, 0.9F, 0.9F);
            }
            player.displayClientMessage(
                    Component.translatable("fib_mod.interaction.failed").withStyle(ChatFormatting.RED),
                    true
            );
        }
    }

    private static void applyBlockAction(ServerLevel level, BlockPos pos, BlockState originalState,
                                         BlockInteractionRule.BlockAction action,
                                         @Nullable ResourceLocation replaceWith) {
        switch (action) {
            case DESTROY -> level.setBlock(pos, Blocks.AIR.defaultBlockState(), Block.UPDATE_ALL);
            case REPLACE -> {
                if (replaceWith != null && ForgeRegistries.BLOCKS.containsKey(replaceWith)) {
                    Block target = ForgeRegistries.BLOCKS.getValue(replaceWith);
                    if (target != null) {
                        BlockState newState = copySharedProperties(originalState, target.defaultBlockState());
                        level.setBlock(pos, newState, Block.UPDATE_ALL);
                        return;
                    }
                }
                level.setBlock(pos, Blocks.AIR.defaultBlockState(), Block.UPDATE_ALL);
            }
            case KEEP -> {
                // 保持方块不变
            }
        }
    }

    @SuppressWarnings({"unchecked", "rawtypes"})
    private static BlockState copySharedProperties(BlockState from, BlockState to) {
        BlockState result = to;
        for (Property prop : from.getProperties()) {
            if (result.hasProperty(prop)) {
                result = result.setValue(prop, from.getValue(prop));
            }
        }
        return result;
    }

    private static void spawnLoot(ServerLevel level, BlockPos pos, BlockState state,
                                  ServerPlayer player, ItemStack tool, ResourceLocation tableId) {
        LootTable table = level.getServer().getLootData().getLootTable(tableId);
        if (table == LootTable.EMPTY) {
            return;
        }
        Vec3 center = Vec3.atCenterOf(pos);
        LootParams params = new LootParams.Builder(level)
                .withParameter(LootContextParams.ORIGIN, center)
                .withParameter(LootContextParams.TOOL, tool)
                .withParameter(LootContextParams.THIS_ENTITY, player)
                .withParameter(LootContextParams.BLOCK_STATE, state)
                .withLuck(player.getLuck())
                .create(LootContextParamSets.BLOCK);

        List<ItemStack> drops = table.getRandomItems(params);
        for (ItemStack drop : drops) {
            if (drop.isEmpty()) continue;
            ItemEntity entity = new ItemEntity(level, center.x, center.y + 0.15D, center.z, drop);
            entity.setDeltaMovement(
                    (level.random.nextDouble() - 0.5D) * 0.12D,
                    0.18D + level.random.nextDouble() * 0.08D,
                    (level.random.nextDouble() - 0.5D) * 0.12D
            );
            entity.setDefaultPickUpDelay();
            level.addFreshEntity(entity);
        }
    }

    public static void cancelInteraction(ServerPlayer player, boolean silent) {
        ActiveInteraction active = ACTIVE.remove(player.getUUID());
        if (active == null) return;
        BLOCK_LOCKS.remove(active.globalPos, player.getUUID());
        removeSlowness(player);
        active.level.destroyBlockProgress(active.breakerId, active.pos, -1);
        if (!silent) {
            broadcastState(player, BlockInteractionStateS2CPacket.stop(player.getId()));
        }
    }

    private static void broadcastState(ServerPlayer player, BlockInteractionStateS2CPacket packet) {
        ModMessages.sendToTrackingAndSelf(packet, player);
    }

    private static void applySlowness(ServerPlayer player, double factor) {
        if (factor >= 0.0D) return;
        AttributeInstance attr = player.getAttribute(Attributes.MOVEMENT_SPEED);
        if (attr == null) return;
        attr.removeModifier(SLOWNESS_MODIFIER_UUID);
        attr.addTransientModifier(new AttributeModifier(
                SLOWNESS_MODIFIER_UUID,
                "fib_block_interaction_slow",
                Math.max(-0.9D, factor),
                AttributeModifier.Operation.MULTIPLY_TOTAL
        ));
    }

    private static void removeSlowness(ServerPlayer player) {
        AttributeInstance attr = player.getAttribute(Attributes.MOVEMENT_SPEED);
        if (attr != null) {
            attr.removeModifier(SLOWNESS_MODIFIER_UUID);
        }
    }

    private static void playSound(ServerLevel level, BlockPos pos, ResourceLocation soundId, float volume, float pitch) {
        SoundEvent sound = ForgeRegistries.SOUND_EVENTS.getValue(soundId);
        if (sound != null) {
            level.playSound(null, pos, sound, SoundSource.BLOCKS, volume, pitch);
        }
    }

    @SubscribeEvent
    public static void onPlayerLogout(PlayerEvent.PlayerLoggedOutEvent event) {
        if (event.getEntity() instanceof ServerPlayer player) {
            cancelInteraction(player, true);
            COOLDOWNS.remove(player.getUUID());
        }
    }

    @SubscribeEvent
    public static void onPlayerDeath(LivingDeathEvent event) {
        if (event.getEntity() instanceof ServerPlayer player) {
            cancelInteraction(player, false);
        }
    }

    @SubscribeEvent
    public static void onPlayerChangeDim(PlayerEvent.PlayerChangedDimensionEvent event) {
        if (event.getEntity() instanceof ServerPlayer player) {
            cancelInteraction(player, false);
        }
    }
}
