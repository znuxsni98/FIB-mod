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
import net.minecraftforge.eventbus.api.Event;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.registries.ForgeRegistries;

import java.util.Set;

/**
 * 真菌化服务端事件总管（100% 承接并取代所有旧 KubeJS 真菌化脚本）：
 * - item_right.js（fib:fungified_potion 右键开启 + goety:undeath_potion 互斥拦截）
 * - food_eaten.js（20 种食物生物质/进化度 + 血液槽共生效果）
 * - entity_death.js（击杀实体增加生物质与进化度，并修复原脚本 player 未定义报错）
 * - player_respawned.js（死亡复活后重置至 1 阶 + 10 生物质）
 * - player_tick.js / forge_attack / forge_hurt / forge_heal / forge_player_effect
 * - 人类阵营伪装校验（与稳定度无关）
 */
@Mod.EventBusSubscriber(modid = FIBMod.MOD_ID, bus = Mod.EventBusSubscriber.Bus.FORGE)
public final class FungifiedEvents {

    private static final float MYCELIUM_DAMAGE_MUL = 0.05F;
    private static final float FREEZE_DAMAGE_TOTAL_MUL = 3.0F;
    private static final ResourceLocation FUNGIFIED_POTION_ID = new ResourceLocation("fib", "fungified_potion");
    private static final ResourceLocation UNDEATH_POTION_ID = new ResourceLocation("goety", "undeath_potion");
    private static final ResourceLocation MYCELIUM_EFFECT_ID = new ResourceLocation("spore", "mycelium_ef");

    private static final Set<String> IMMUNE_DAMAGE_IDS = Set.of("cactus", "mycelium.overtake");
    private static final Set<String> IMMUNE_EFFECT_DESC_IDS = Set.of(
            "effect.spore.mycelium_ef",
            "effect.spore.corrosion",
            "effect.spore.madness"
    );
    private static final Set<String> FREEZE_DAMAGE_IDS = Set.of(
            "freeze", "goety.frostBreath", "goety.indirectFreeze", "goety.directFreeze"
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
                        // 完整承接原 player_respawned.js：死亡复活后退回 1 阶 + 10 生物质，保留历史最高阶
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
    public static void onPlayerTick(TickEvent.PlayerTickEvent event) {
        if (event.phase != TickEvent.Phase.END || event.player.level().isClientSide()) return;
        if (!(event.player instanceof ServerPlayer sp)) return;

        FungifiedManager.tickServerPlayer(sp);

        if (sp.tickCount % 6000 == 0) {
            FungifiedNeutralityManager.cleanupExpired(sp.level().getGameTime());
        }
    }

    /**
     * 完整承接原 item_right.js：
     * - fib:fungified_potion 右键直接消耗并开启真菌化 1 阶（因该物品为普通物品而非食物）
     * - goety:undeath_potion 真菌化后禁止饮用万灵药
     */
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

    /** 进食结算：20 种生物质/进化食物 + 血液饰品槽共生效果（原 food_eaten.js） */
    @SubscribeEvent
    public static void onFinishUseItem(LivingEntityUseItemEvent.Finish event) {
        if (!(event.getEntity() instanceof ServerPlayer sp) || sp.level().isClientSide()) return;
        FungifiedFoodTable.handleFoodFinished(sp, event.getItem());
    }

    /** 免疫特定伤害（原 forge_attack.js） */
    @SubscribeEvent
    public static void onLivingAttack(LivingAttackEvent event) {
        if (event.getEntity() instanceof Player player && FungifiedNeutralityManager.isFungified(player)) {
            String msgId = event.getSource().type().msgId();
            if (IMMUNE_DAMAGE_IDS.contains(msgId)) {
                event.setCanceled(true);
            }
        }
    }

    @SubscribeEvent
    public static void onLivingHurt(LivingHurtEvent event) {
        LivingEntity victim = event.getEntity();

        // 1. 真菌化玩家攻击目标
        if (event.getSource().getEntity() instanceof ServerPlayer attacker && FungifiedNeutralityManager.isFungified(attacker)) {
            if (FungifiedNeutralityManager.isSporeMob(victim)) {
                FungifiedNeutralityManager.provokeSporeMob(victim, attacker);
            } else {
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

        // 2. 真菌化玩家受击（冰冻 3 倍弱点、5 阶 20 点单次承伤上限、受创掉稳定度）
        if (victim instanceof ServerPlayer sp) {
            FungifiedDataProvider.get(sp).ifPresent(data -> {
                int stage = data.getStage();
                if (stage <= 0) return;

                String msgId = event.getSource().type().msgId();
                boolean isFreeze = FREEZE_DAMAGE_IDS.contains(msgId);
                if (isFreeze) {
                    event.setAmount(event.getAmount() * FREEZE_DAMAGE_TOTAL_MUL);
                } else if (stage >= 5) {
                    event.setAmount(Math.min(event.getAmount(), 20.0F));
                }

                float stabLoss = Math.min(22.0F, event.getAmount() * (isFreeze ? 1.4F : 0.65F));
                if (stabLoss >= 1.5F) {
                    FungifiedManager.damageStability(sp, stabLoss);
                }
            });
        }
    }

    /** 生物质为 0 时禁止常规回血（原 forge_heal.js） */
    @SubscribeEvent
    public static void onLivingHeal(LivingHealEvent event) {
        if (!(event.getEntity() instanceof Player player)) return;
        FungifiedDataProvider.get(player).ifPresent(data -> {
            if (data.getStage() > 0 && data.getBiomass() <= 0 && data.getFeralTicks() <= 0) {
                event.setCanceled(true);
            }
        });
    }

    /** 免疫菌丝/腐蚀/疯狂效果（原 forge_player_effect.js） */
    @SubscribeEvent
    public static void onEffectApplicable(MobEffectEvent.Applicable event) {
        if (!(event.getEntity() instanceof Player player)) return;
        if (!FungifiedNeutralityManager.isFungified(player)) return;
        MobEffectInstance inst = event.getEffectInstance();
        if (inst != null && IMMUNE_EFFECT_DESC_IDS.contains(inst.getEffect().getDescriptionId())) {
            event.setResult(Event.Result.DENY);
        }
    }

    /** 人类阵营伪装规则：未伪装的真菌化玩家无法与村民交易（与稳定度无关） */
    @SubscribeEvent
    public static void onInteractVillager(PlayerInteractEvent.EntityInteract event) {
        if (event.getLevel().isClientSide()) return;
        if (!(event.getTarget() instanceof AbstractVillager)) return;
        Player player = event.getEntity();
        if (!FungifiedNeutralityManager.isFungified(player)) return;
        if (!FungifiedNeutralityManager.isDisguisedForHumans(player)) {
            event.setCanceled(true);
            player.displayClientMessage(
                    Component.translatable("message.fib_mod.fungified.need_disguise").withStyle(ChatFormatting.YELLOW),
                    true
            );
        }
    }

    /** 实体死亡：清理仇恨表 + 击杀增加进化度与生物质（原 entity_death.js，修复 player 未定义 bug） */
    @SubscribeEvent
    public static void onMobDeath(LivingDeathEvent event) {
        if (event.getEntity().level().isClientSide()) return;
        FungifiedNeutralityManager.clearAngerForMob(event.getEntity().getUUID());

        if (event.getSource().getEntity() instanceof ServerPlayer killer) {
            FungifiedDataProvider.get(killer).ifPresent(data -> {
                int stage = data.getStage();
                if (stage <= 0) return;
                FungifiedManager.addBiomass(killer, 1);
                if (stage < FungifiedStage.maxLevel()) {
                    FungifiedManager.addEvolution(killer, 1);
                }
            });
        }
    }
}
