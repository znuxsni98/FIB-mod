package com.fib.fib.fungified;

import com.fib.fib.FIBMod;
import com.fib.fib.fungified.bridge.FungifiedGoetyBridge;
import com.fib.fib.fungified.capability.FungifiedDataProvider;
import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.tags.DamageTypeTags;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.effect.MobEffect;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.npc.AbstractVillager;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.event.entity.living.LivingAttackEvent;
import net.minecraftforge.event.entity.living.LivingDeathEvent;
import net.minecraftforge.event.entity.living.LivingEntityUseItemEvent;
import net.minecraftforge.event.entity.living.LivingHealEvent;
import net.minecraftforge.event.entity.living.LivingHurtEvent;
import net.minecraftforge.event.entity.living.MobEffectEvent;
import net.minecraftforge.event.entity.player.PlayerEvent;
import net.minecraftforge.event.entity.player.PlayerInteractEvent;
import net.minecraftforge.event.server.ServerStoppingEvent;
import net.minecraftforge.eventbus.api.Event;
import net.minecraftforge.eventbus.api.EventPriority;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.registries.ForgeRegistries;

import java.util.Set;

/**
 * 真菌化服务端事件总管（感染重做 v1）：
 * - 全包寒冷伤害 5 倍易伤（真菌化玩家无视类心智限伤；Spore 生物同样受全包寒冷 5 倍伤）
 * - 高两级主动活吞（独立吞噬键 V 或潜行右键直接活吞，普通击杀不再误触发吞噬）
 * - 灾厄特质战斗/治疗钩子（ballistic / corrosives / toxicity / rejuvenation）
 * - 类心智低阶菌群协同同步 + 10 格僵尸猪人式反击仇恨共享
 */
@Mod.EventBusSubscriber(modid = FIBMod.MOD_ID, bus = Mod.EventBusSubscriber.Bus.FORGE)
public final class FungifiedEvents {

    private static final float MYCELIUM_DAMAGE_MUL = 0.05F;
    private static final float COLD_DAMAGE_MULTIPLIER = 5.0F;
    private static final ResourceLocation FUNGIFIED_POTION_ID = new ResourceLocation("fib", "fungified_potion");
    private static final ResourceLocation UNDEATH_POTION_ID = new ResourceLocation("goety", "undeath_potion");
    private static final ResourceLocation MYCELIUM_EFFECT_ID = new ResourceLocation("spore", "mycelium_ef");

    private static final Set<String> IMMUNE_DAMAGE_IDS = Set.of("cactus", "mycelium.overtake");
    private static final Set<String> IMMUNE_EFFECT_DESC_IDS = Set.of(
            "effect.spore.mycelium_ef",
            "effect.spore.corrosion",
            "effect.spore.madness"
    );

    private FungifiedEvents() {}

    @SubscribeEvent
    public static void onPlayerLogin(PlayerEvent.PlayerLoggedInEvent event) {
        if (event.getEntity() instanceof ServerPlayer sp) {
            FungifiedManager.migrateFromLegacyKubeJSIfNeeded(sp);
            FungifiedDataProvider.get(sp).ifPresent(d ->
                    FungifiedManager.applyStageAttributes(sp, FungifiedStage.byLevel(d.getStage()))
            );
            FungifiedManager.sync(sp);
        }
    }

    @SubscribeEvent
    public static void onPlayerClone(PlayerEvent.Clone event) {
        event.getOriginal().reviveCaps();
        FungifiedDataProvider.get(event.getOriginal()).ifPresent(oldData ->
                FungifiedDataProvider.get(event.getEntity()).ifPresent(newData -> {
                    newData.copyFrom(oldData);
                    if (event.isWasDeath() && oldData.getStage() > 0) {
                        newData.setStage(1);
                        newData.setBiomass(FungifiedStage.STAGE_1.maxBiomass);
                        newData.setEvolution(0);
                        newData.setFeralTicks(0);
                        newData.setFeralRecoveryCooldown(0);
                        newData.setStability(100.0F);
                    }
                })
        );
        event.getOriginal().invalidateCaps();

        if (event.getEntity() instanceof ServerPlayer sp) {
            FungifiedDataProvider.get(sp).ifPresent(d ->
                    FungifiedManager.applyStageAttributes(sp, FungifiedStage.byLevel(d.getStage()))
            );
            FungifiedManager.sync(sp);
        }
    }

    @SubscribeEvent
    public static void onPlayerRespawn(PlayerEvent.PlayerRespawnEvent event) {
        if (event.getEntity() instanceof ServerPlayer sp) {
            FungifiedDataProvider.get(sp).ifPresent(d ->
                    FungifiedManager.applyStageAttributes(sp, FungifiedStage.byLevel(d.getStage()))
            );
            FungifiedManager.sync(sp);
        }
    }

    @SubscribeEvent
    public static void onDimensionChange(PlayerEvent.PlayerChangedDimensionEvent event) {
        if (event.getEntity() instanceof ServerPlayer sp) {
            FungifiedManager.sync(sp);
        }
    }

    @SubscribeEvent
    public static void onPlayerLogout(PlayerEvent.PlayerLoggedOutEvent event) {
        FungifiedManager.clearPlayerRuntimeCache(event.getEntity().getUUID());
    }

    @SubscribeEvent
    public static void onServerStopping(ServerStoppingEvent event) {
        FungifiedManager.clearAllRuntimeCaches();
    }

    @SubscribeEvent
    public static void onPlayerTick(TickEvent.PlayerTickEvent event) {
        if (event.phase != TickEvent.Phase.END || event.player.level().isClientSide()) return;
        if (!(event.player instanceof ServerPlayer sp)) return;

        FungifiedManager.tickServerPlayer(sp);
    }

    @SubscribeEvent
    public static void onServerTick(TickEvent.ServerTickEvent event) {
        if (event.phase != TickEvent.Phase.END) return;
        long now = event.getServer().overworld().getGameTime();
        if (now % 6000L == 0L) {
            FungifiedNeutralityManager.cleanupExpired(now);
        }
    }

    @SubscribeEvent
    public static void onRightClickItem(PlayerInteractEvent.RightClickItem event) {
        ItemStack stack = event.getItemStack();
        if (stack.isEmpty()) return;
        ResourceLocation id = ForgeRegistries.ITEMS.getKey(stack.getItem());
        if (id == null) return;

        if (UNDEATH_POTION_ID.equals(id)) {
            if (FungifiedNeutralityManager.isFungified(event.getEntity())) {
                if (!event.getLevel().isClientSide()) {
                    event.getEntity().displayClientMessage(
                            Component.translatable("item.goety.undeath_potion.tip.failed"), true
                    );
                }
                event.setCanceled(true);
                event.setCancellationResult(InteractionResult.FAIL);
            }
            return;
        }

        if (FUNGIFIED_POTION_ID.equals(id)) {
            if (event.getLevel().isClientSide()) {
                event.setCanceled(true);
                event.setCancellationResult(InteractionResult.SUCCESS);
                return;
            }
            if (!(event.getEntity() instanceof ServerPlayer sp)) return;

            if (FungifiedGoetyBridge.isGoetyLich(sp)) {
                sp.displayClientMessage(Component.translatable("item.fib.fungified_potion.tip.failed.lichdom"), true);
                event.setCanceled(true);
                event.setCancellationResult(InteractionResult.FAIL);
                return;
            }

            FungifiedDataProvider.get(sp).ifPresent(data -> {
                if (data.getStage() != 0) {
                    sp.displayClientMessage(Component.translatable("item.fib.fungified_potion.tip.failed.already"), true);
                    event.setCanceled(true);
                    event.setCancellationResult(InteractionResult.FAIL);
                    return;
                }
                if (!sp.isCreative()) {
                    stack.shrink(1);
                }
                FungifiedManager.setStage(sp, 1);
                FungifiedManager.setBiomass(sp, FungifiedStage.STAGE_1.maxBiomass);
                data.setStability(75.0F);
                FungifiedSounds.playServer(sp.level(), sp, "syringe_inject", SoundEvents.SOUL_ESCAPE, 1.1F, 0.9F);
                sp.level().playSound(null, sp.blockPosition(), SoundEvents.SOUL_ESCAPE, SoundSource.PLAYERS, 1.0F, 0.8F);
                sp.displayClientMessage(Component.translatable("item.fib.fungified_potion.tip.success"), true);
                sp.swing(event.getHand(), true);
                FungifiedManager.sync(sp);
                event.setCanceled(true);
                event.setCancellationResult(InteractionResult.CONSUME);
            });
        }
    }

    @SubscribeEvent
    public static void onFinishUseItem(LivingEntityUseItemEvent.Finish event) {
        if (!(event.getEntity() instanceof ServerPlayer sp) || sp.level().isClientSide()) return;
        FungifiedFoodTable.handleFoodFinished(sp, event.getItem());
    }

    @SubscribeEvent
    public static void onLivingAttack(LivingAttackEvent event) {
        if (event.getEntity() instanceof Player player && FungifiedNeutralityManager.isFungified(player)) {
            String msgId = event.getSource().type().msgId();
            if (IMMUNE_DAMAGE_IDS.contains(msgId)) {
                event.setCanceled(true);
            }
        }
    }

    @SubscribeEvent(priority = EventPriority.HIGH)
    public static void onLivingHurt(LivingHurtEvent event) {
        LivingEntity victim = event.getEntity();

        // 1. 真菌化玩家攻击目标
        if (event.getSource().getEntity() instanceof ServerPlayer attacker && FungifiedNeutralityManager.isFungified(attacker)) {
            // 灾厄特质战斗增伤/负面状态（弹道/腐蚀/剧毒）
            float boosted = CalamityTraitManager.applyCombatTraitsOnHit(
                    attacker, victim, event.getSource().isIndirect(), event.getAmount());
            event.setAmount(boosted);

            if (SporeHierarchy.isSporeMob(victim)) {
                // 攻击感染生物：触发 10 格范围仇恨共享（同僵尸猪人）
                FungifiedNeutralityManager.provokeSporeMob(victim, attacker);
            } else {
                // 类心智（5 阶）攻击非真菌目标：同步附近 <= 超进化级别菌群协同作战
                FungifiedNeutralityManager.syncPseudoHivemindTarget(attacker, victim);

                MobEffect mycelium = ForgeRegistries.MOB_EFFECTS.getValue(MYCELIUM_EFFECT_ID);
                if (mycelium != null) {
                    MobEffectInstance existing = victim.getEffect(mycelium);
                    if (existing == null) {
                        victim.addEffect(new MobEffectInstance(mycelium, 8 * 20, 0));
                    } else {
                        int amp = existing.getAmplifier() + 1;
                        int dur = existing.getDuration();
                        event.setAmount(event.getAmount() * (MYCELIUM_DAMAGE_MUL * amp + 1.0F));
                        if (dur >= 30 * 20 && dur < 40 * 20 && amp < 10) {
                            dur = 8 * 20;
                            amp += 1;
                        } else {
                            dur = Math.min(40 * 20, dur + 8 * 20);
                        }
                        victim.addEffect(new MobEffectInstance(mycelium, dur, amp - 1));
                    }
                }
            }

            FungifiedDataProvider.get(attacker).ifPresent(d -> {
                if (d.getFeralTicks() > 0 && event.getAmount() > 0) {
                    attacker.heal(Math.min(4.0F, event.getAmount() * 0.2F));
                    FungifiedSounds.playServer(attacker.level(), attacker, "sieger_bite", SoundEvents.PHANTOM_BITE, 0.9F, 0.85F);
                }
            });
        }

        // 2. 真菌化玩家受击：全包寒冷伤害 5 倍且无视类心智限伤
        if (victim instanceof ServerPlayer sp) {
            FungifiedDataProvider.get(sp).ifPresent(data -> {
                int stage = data.getStage();
                if (stage <= 0) return;

                boolean isCold = SporeHierarchy.isColdDamage(event.getSource());
                if (isCold) {
                    // Spore FrostBite 原版百分比公式不重复乘 5x，但同样无视类心智 20 限伤
                    if (!SporeHierarchy.isInFrostbiteTickDamage()) {
                        event.setAmount(event.getAmount() * COLD_DAMAGE_MULTIPLIER);
                    }
                } else if (stage >= 5) {
                    event.setAmount(Math.min(event.getAmount(), 20.0F));
                }

                float stabLoss = Math.min(25.0F, event.getAmount() * (isCold ? 1.5F : 0.65F));
                if (stabLoss >= 1.5F) {
                    FungifiedManager.damageStability(sp, stabLoss);
                }
            });
            return;
        }

        // 3. 真菌方生物调整：整合包内各种寒冷伤害均视为 5 倍受伤（豁免无主原版冰冻与 FrostBite 百分比跳伤，避免二次放大）
        if (SporeHierarchy.isSporeMob(victim) && SporeHierarchy.isColdDamage(event.getSource())) {
            boolean isPassiveVanillaFreeze = event.getSource().is(DamageTypeTags.IS_FREEZING)
                    && event.getSource().getEntity() == null;
            if (!isPassiveVanillaFreeze && !SporeHierarchy.isInFrostbiteTickDamage()) {
                event.setAmount(event.getAmount() * COLD_DAMAGE_MULTIPLIER);
                victim.setTicksFrozen(Math.min(victim.getTicksRequiredToFreeze() + 40, victim.getTicksFrozen() + 20));
            }
        }
    }

    @SubscribeEvent
    public static void onLivingHeal(LivingHealEvent event) {
        if (!(event.getEntity() instanceof Player player)) return;
        FungifiedDataProvider.get(player).ifPresent(data -> {
            if (data.getStage() > 0) {
                if (data.getBiomass() <= 0 && data.getFeralTicks() <= 0) {
                    event.setCanceled(true);
                    return;
                }
                float mul = CalamityTraitManager.getRejuvenationHealMultiplier(player);
                if (mul > 1.001F) {
                    event.setAmount(event.getAmount() * mul);
                }
            }
        });
    }

    @SubscribeEvent
    public static void onEffectApplicable(MobEffectEvent.Applicable event) {
        if (!(event.getEntity() instanceof Player player)) return;
        if (!FungifiedNeutralityManager.isFungified(player)) return;
        MobEffectInstance inst = event.getEffectInstance();
        if (inst != null && IMMUNE_EFFECT_DESC_IDS.contains(inst.getEffect().getDescriptionId())) {
            event.setResult(Event.Result.DENY);
        }
    }

    /**
     * 交互事件：
     * 1. 未伪装无法与村民交易
     * 2. 潜行右键残血（<= 35%）且低两级的 Spore 生物可直接吞噬处决
     */
    @SubscribeEvent
    public static void onEntityInteract(PlayerInteractEvent.EntityInteract event) {
        if (event.getLevel().isClientSide()) return;
        Player player = event.getEntity();
        if (!FungifiedNeutralityManager.isFungified(player)) return;

        if (event.getTarget() instanceof AbstractVillager) {
            if (!FungifiedNeutralityManager.isDisguisedForHumans(player)) {
                event.setCanceled(true);
                player.displayClientMessage(
                        Component.translatable("message.fib_mod.fungified.need_disguise").withStyle(ChatFormatting.YELLOW),
                        true
                );
            }
            return;
        }

        // 潜行右键任意低两级存活 Spore 生物直接活吞（无需压血或打死）
        if (player instanceof ServerPlayer sp && sp.isShiftKeyDown() && event.getTarget() instanceof LivingEntity target && target.isAlive()) {
            if (FungifiedManager.tryLiveDevourTarget(sp, target, event.getHand())) {
                event.setCanceled(true);
                event.setCancellationResult(InteractionResult.CONSUME);
            }
        }
    }

    /** 实体死亡：清理仇恨表 + 击杀成长（高两级 Spore 目标触发完整吞噬结算） */
    @SubscribeEvent
    public static void onMobDeath(LivingDeathEvent event) {
        if (event.getEntity().level().isClientSide()) return;
        LivingEntity victim = event.getEntity();
        FungifiedNeutralityManager.clearAngerForMob(victim.getUUID());

        if (event.getSource().getEntity() instanceof ServerPlayer killer) {
            FungifiedDataProvider.get(killer).ifPresent(data -> {
                int stage = data.getStage();
                if (stage <= 0) return;

                // 普通击杀仅增加常规生物质与进化点（高两级吞噬改为 V 键或潜行右键主动活吞）
                FungifiedManager.addBiomass(killer, 1);
                if (stage < FungifiedStage.maxLevel()) {
                    FungifiedManager.addEvolution(killer, 1);
                }
            });
        }
    }
}
