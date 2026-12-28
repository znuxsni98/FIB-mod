package com.fib.fib.fungified;

import com.fib.fib.fungified.bridge.FungifiedGoetyBridge;
import com.fib.fib.fungified.capability.FungifiedDataProvider;
import com.fib.fib.fungified.capability.IFungifiedData;
import com.fib.fib.fungified.network.SyncFungifiedDataPacket;
import com.fib.fib.network.ModMessages;
import net.minecraft.ChatFormatting;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.effect.MobEffect;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.attributes.Attribute;
import net.minecraft.world.entity.ai.attributes.AttributeInstance;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.player.Player;
import top.theillusivec4.curios.api.CuriosApi;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * 真菌化核心业务调度器（感染重做 v1）：
 * - 300 血上限 + 每阶 +10% 攻击乘区 + 灾厄特质权重池属性同步
 * - 高两级吞噬结算（大幅掉稳定度、补充生物质、补充进化点、吸收灾厄特质）
 * - 遵从 Spore 原模组：每 80 tick 结算 FrostBite 冻伤、每 200 tick 扫描 CDU 作用域
 * - 生物质代谢、3 阶回血净化、稳定度回稳/灵魂抽魂/失控狂暴
 */
public final class FungifiedManager {

    private static final UUID ATTR_HEALTH_UUID = UUID.fromString("a81c4f01-5b11-4d9a-9120-7c1b6a001001");
    private static final UUID ATTR_DAMAGE_UUID = UUID.fromString("a81c4f02-5b11-4d9a-9120-7c1b6a001002");
    private static final UUID ATTR_ARMOR_UUID  = UUID.fromString("a81c4f03-5b11-4d9a-9120-7c1b6a001003");
    private static final UUID ATTR_ORGAN_UUID  = UUID.fromString("a81c4f04-5b11-4d9a-9120-7c1b6a001004");

    public static final int SKILL_HEALTH_MIN_STAGE = 3;
    public static final int SKILL_HEALTH_CD_TICKS = 2400; // 120s
    public static final int SKILL_HEALTH_BIOMASS_COST = 100;

    public static final float EMERGENCY_SOUL_THRESHOLD = 35.0F;
    public static final int EMERGENCY_SOUL_COST_PER_PULSE = 25;
    public static final float EMERGENCY_STABILITY_GAIN = 3.5F;
    public static final float PASSIVE_STABILITY_RECOVERY = 0.35F;
    public static final int FERAL_DURATION_TICKS = 160;
    public static final int FERAL_RECOVERY_COOLDOWN_TICKS = 400;
    public static final float FERAL_REBOUND_STABILITY = 45.0F;
    /** 主动活吞的最小冷却（15 ticks = 0.75 秒，防止主副手连点重复触发）与最大吞噬距离 */
    private static final long DEVOUR_COOLDOWN_TICKS = 15L;
    private static final double DEVOUR_KEY_RANGE = 4.8D;
    private static final Map<UUID, Long> LAST_DEVOUR_TICK = new ConcurrentHashMap<>();

    private FungifiedManager() {}

    public static void clearPlayerRuntimeCache(UUID playerUuid) {
        LAST_DEVOUR_TICK.remove(playerUuid);
    }

    public static void clearAllRuntimeCaches() {
        LAST_DEVOUR_TICK.clear();
    }

    public static void sync(ServerPlayer player) {
        FungifiedDataProvider.get(player).ifPresent(data ->
                ModMessages.sendToPlayer(new SyncFungifiedDataPacket(
                        data.getStage(),
                        data.getBiomass(),
                        data.getEvolution(),
                        data.getStability(),
                        data.getFeralTicks()
                ), player)
        );
    }

    public static void migrateFromLegacyKubeJSIfNeeded(ServerPlayer player) {
        FungifiedDataProvider.get(player).ifPresent(data -> {
            CompoundTag persisted = player.getPersistentData();
            CompoundTag kjs = persisted.contains(Player.PERSISTED_NBT_TAG)
                    ? persisted.getCompound(Player.PERSISTED_NBT_TAG)
                    : persisted;

            int legacyStage = kjs.contains("fungified") ? kjs.getInt("fungified") : persisted.getInt("fungified");
            if (legacyStage > 0 && data.getStage() == 0) {
                int legacyHighest = Math.max(legacyStage,
                        kjs.contains("highest_fungified_stage") ? kjs.getInt("highest_fungified_stage") : persisted.getInt("highest_fungified_stage"));
                int legacyBio = kjs.contains("fungified_biomass") ? kjs.getInt("fungified_biomass") : persisted.getInt("fungified_biomass");
                int legacyEvo = kjs.contains("fungified_evolution") ? kjs.getInt("fungified_evolution") : persisted.getInt("fungified_evolution");

                data.setStage(legacyStage);
                data.setHighestStage(legacyHighest);
                data.setBiomass(legacyBio);
                data.setEvolution(legacyEvo);
                data.setStability(100.0F);

                kjs.remove("fungified");
                kjs.remove("fungified_biomass");
                kjs.remove("fungified_evolution");
                persisted.remove("fungified");
                persisted.remove("fungified_biomass");
                persisted.remove("fungified_evolution");
            }
            if (!data.isMigratedFromKubeJS()) {
                data.setMigratedFromKubeJS(true);
            }
            applyStageAttributes(player, FungifiedStage.byLevel(data.getStage()));
            sync(player);
        });
    }

    public static void setStage(ServerPlayer player, int newStage) {
        FungifiedDataProvider.get(player).ifPresent(data -> {
            int prevHighest = data.getHighestStage();
            data.setStage(newStage);
            data.setEvolution(0);
            FungifiedStage stage = FungifiedStage.byLevel(data.getStage());
            applyStageAttributes(player, stage);

            if (stage.level == 5 && prevHighest < 5) {
                player.server.getPlayerList().broadcastSystemMessage(
                        Component.translatable("hivemind_summon_message"), false
                );
                SoundEvent rebirth = FungifiedSounds.resolveSpore("rebirth", SoundEvents.WITHER_SPAWN);
                for (ServerPlayer p : player.server.getPlayerList().getPlayers()) {
                    p.level().playSound(null, p.getX(), p.getY(), p.getZ(), rebirth, SoundSource.PLAYERS, 1.0F, 1.0F);
                }
            } else if (stage.level > 1 && stage.level > prevHighest) {
                FungifiedSounds.playServer(player.level(), player, "hyper_evolve", SoundEvents.PLAYER_LEVELUP, 1.0F, 0.95F);
            }
            sync(player);
        });
    }

    public static void setBiomass(ServerPlayer player, int value) {
        FungifiedDataProvider.get(player).ifPresent(data -> {
            data.setBiomass(value);
            sync(player);
        });
    }

    public static void addBiomass(ServerPlayer player, int delta) {
        if (delta == 0) return;
        FungifiedDataProvider.get(player).ifPresent(data -> {
            if (data.getStage() <= 0) return;
            data.setBiomass(data.getBiomass() + delta);
            sync(player);
        });
    }

    public static void setEvolution(ServerPlayer player, int value) {
        FungifiedDataProvider.get(player).ifPresent(data -> {
            FungifiedStage cur = FungifiedStage.byLevel(data.getStage());
            int evo = Math.max(0, value);
            if (cur.level > 0 && cur.level < FungifiedStage.maxLevel() && cur.maxEvolution > 0 && evo >= cur.maxEvolution) {
                setStage(player, cur.level + 1);
            } else {
                data.setEvolution(evo);
                sync(player);
            }
        });
    }

    public static void addEvolution(ServerPlayer player, int delta) {
        if (delta == 0) return;
        FungifiedDataProvider.get(player).ifPresent(data -> {
            if (data.getStage() <= 0 || data.getStage() >= FungifiedStage.maxLevel()) return;
            setEvolution(player, data.getEvolution() + delta);
        });
    }

    /**
     * 独立吞噬键（默认 V）入口：
     * 优先锁定玩家准星方向 4.8 格内最近的低两级 Spore 活体目标，无需打死直接活吞
     */
    public static void tryActiveDevourKey(ServerPlayer player) {
        int stage = FungifiedNeutralityManager.getPlayerStage(player);
        if (stage < 3) {
            player.displayClientMessage(Component.literal("至少达到 3 阶才可吞噬低两级感染生物").withStyle(ChatFormatting.GRAY), true);
            return;
        }
        Vec3 eye = player.getEyePosition();
        Vec3 look = player.getLookAngle().normalize();
        AABB box = player.getBoundingBox().inflate(DEVOUR_KEY_RANGE);

        LivingEntity best = null;
        double bestScore = -1.0D;
        for (LivingEntity cand : player.level().getEntitiesOfClass(LivingEntity.class, box,
                e -> e != player && e.isAlive() && SporeHierarchy.canDevourMob(stage, SporeHierarchy.getMobTier(e)))) {
            Vec3 toTarget = cand.getBoundingBox().getCenter().subtract(eye);
            double dist = toTarget.length();
            if (dist > DEVOUR_KEY_RANGE || dist < 0.01D) continue;
            double dot = look.dot(toTarget.normalize());
            if (dot < 0.35D) continue;
            double score = dot * 2.0D - dist * 0.25D;
            if (score > bestScore) {
                bestScore = score;
                best = cand;
            }
        }

        if (best == null) {
            player.displayClientMessage(Component.literal("准星附近没有可吞噬的低两级感染生物").withStyle(ChatFormatting.GRAY), true);
            return;
        }
        tryLiveDevourTarget(player, best, InteractionHand.MAIN_HAND);
    }

    /** 主动活吞统一执行入口（支持独立吞噬键 V 与潜行右键）：无需打死，直接吞噬并触发周围 10 格同类警报 */
    public static boolean tryLiveDevourTarget(ServerPlayer player, LivingEntity target, InteractionHand hand) {
        if (target == null || !target.isAlive() || target == player) return false;
        int stage = FungifiedNeutralityManager.getPlayerStage(player);
        int mobTier = SporeHierarchy.getMobTier(target);
        if (!SporeHierarchy.canDevourMob(stage, mobTier)) return false;

        long now = player.level().getGameTime();
        Long last = LAST_DEVOUR_TICK.get(player.getUUID());
        if (last != null && now >= last && now - last < DEVOUR_COOLDOWN_TICKS) return false;
        LAST_DEVOUR_TICK.put(player.getUUID(), now);

        FungifiedNeutralityManager.provokeSporeMob(target, player);
        FungifiedNeutralityManager.clearAngerForMob(target.getUUID());

        player.serverLevel().sendParticles(
                ParticleTypes.DAMAGE_INDICATOR,
                target.getX(), target.getY() + target.getBbHeight() * 0.5D, target.getZ(),
                10, 0.35D, 0.35D, 0.35D, 0.08D
        );
        devourSporeMob(player, target, mobTier);
        target.discard();
        player.swing(hand, true);
        return true;
    }

    /**
     * 高两级吞噬结算：
     * - 大幅掉稳定度
     * - 补充生物质与进化点
     * - 若目标位于 Spore 灾厄合成表内，同步吸收并更新玩家真实 Spore 灾厄属性
     */
    public static void devourSporeMob(ServerPlayer player, LivingEntity victim, int mobTier) {
        int bioGain;
        int evoGain;
        float stabLoss;
        switch (mobTier) {
            case SporeHierarchy.TIER_INFECTED -> { bioGain = 15; evoGain = 12; stabLoss = 14.0F; }
            case SporeHierarchy.TIER_EVOLVED ->  { bioGain = 40; evoGain = 35; stabLoss = 22.0F; }
            default ->                           { bioGain = 90; evoGain = 85; stabLoss = 30.0F; }
        }

        addBiomass(player, bioGain);
        addEvolution(player, evoGain);
        damageStability(player, stabLoss);

        List<String> gainedTraits = CalamityTraitManager.absorbFromMob(player, victim, mobTier);
        FungifiedSounds.playServer(player.level(), player, "sieger_bite", SoundEvents.GENERIC_EAT, 1.15F, 0.85F);

        String traitSuffix = gainedTraits.isEmpty() ? "" : " | 灾厄特质+" + String.join("/", gainedTraits);
        player.displayClientMessage(
                Component.literal("吞噬成功：生物质+" + bioGain + " 进化点+" + evoGain + " 稳定度-" + (int) stabLoss + traitSuffix)
                        .withStyle(ChatFormatting.DARK_RED),
                true
        );
    }

    public static void useHealthSkill(ServerPlayer player) {
        FungifiedDataProvider.get(player).ifPresent(data -> {
            if (data.getStage() < SKILL_HEALTH_MIN_STAGE) {
                player.displayClientMessage(Component.translatable("skill.fungified.health.failed.stage"), true);
                return;
            }
            long now = player.level().getGameTime();
            long remTicks = data.getHealthSkillReadyTick() - now;
            if (remTicks > 0) {
                String secStr = String.format(Locale.ROOT, "%.2f", remTicks / 20.0D);
                player.displayClientMessage(Component.translatable("skill.fungified.health.failed.cooldown", secStr), true);
                return;
            }
            if (data.getBiomass() < SKILL_HEALTH_BIOMASS_COST) {
                player.displayClientMessage(
                        Component.translatable("skill.fungified.health.failed.biomass", SKILL_HEALTH_BIOMASS_COST), true
                );
                return;
            }

            player.setHealth(player.getMaxHealth());
            List<MobEffect> toRemove = new ArrayList<>();
            for (MobEffectInstance inst : player.getActiveEffects()) {
                if (!inst.getEffect().isBeneficial()) {
                    toRemove.add(inst.getEffect());
                }
            }
            for (MobEffect eff : toRemove) {
                player.removeEffect(eff);
            }

            data.setBiomass(data.getBiomass() - SKILL_HEALTH_BIOMASS_COST);
            data.setHealthSkillReadyTick(now + SKILL_HEALTH_CD_TICKS);
            FungifiedSounds.playServer(player.level(), player, "fungal_burst", SoundEvents.BEACON_ACTIVATE, 0.9F, 1.15F);
            player.displayClientMessage(Component.translatable("skill.fungified.health.success"), true);
            sync(player);
        });
    }

    public static void setStability(ServerPlayer player, float value) {
        FungifiedDataProvider.get(player).ifPresent(data -> {
            data.setStability(value);
            checkFeralTrigger(player, data);
            sync(player);
        });
    }

    public static void damageStability(ServerPlayer player, float amount) {
        if (amount <= 0) return;
        FungifiedDataProvider.get(player).ifPresent(data -> {
            if (data.getStage() <= 0 || data.getFeralTicks() > 0) return;
            float actualDamage = amount;
            if (data.getFeralRecoveryCooldown() > 0) {
                actualDamage *= 0.25F;
            }
            data.addStability(-actualDamage);
            checkFeralTrigger(player, data);
            sync(player);
        });
    }

    public static void triggerFeral(ServerPlayer player, int durationTicks) {
        FungifiedDataProvider.get(player).ifPresent(data -> {
            if (data.getStage() <= 0) return;
            data.setStability(0.0F);
            data.setFeralTicks(Math.max(20, durationTicks));
            player.displayClientMessage(
                    Component.translatable("message.fib_mod.fungified.feral_start").withStyle(ChatFormatting.DARK_RED),
                    true
            );
            FungifiedSounds.playServer(player.level(), player, "howler_growl", SoundEvents.WARDEN_ROAR, 1.25F, 0.85F);
            FungifiedSounds.playServer(player.level(), player, "broken_screams", SoundEvents.WARDEN_HEARTBEAT, 0.85F, 0.80F);
            sync(player);
        });
    }

    private static void checkFeralTrigger(ServerPlayer player, IFungifiedData data) {
        if (data.getStage() > 0 && data.getStability() <= 0.0F && data.getFeralTicks() <= 0 && data.getFeralRecoveryCooldown() <= 0) {
            triggerFeral(player, FERAL_DURATION_TICKS);
        }
    }

    public static void tickServerPlayer(ServerPlayer player) {
        FungifiedDataProvider.get(player).ifPresent(data -> {
            int stage = data.getStage();
            if (stage <= 0) return;

            boolean dirty = false;

            // A. 生物质代谢与饱食度维持
            if (player.tickCount % 20 == 0) {
                int bio = data.getBiomass();
                if (bio <= 5) {
                    if (bio <= 0 && !player.isCreative() && !player.isSpectator()) {
                        player.hurt(player.damageSources().starve(), 2.0F);
                    }
                } else {
                    player.getFoodData().setFoodLevel(20);
                }

                if (player.tickCount % 600 == 0 && bio > 0 && !player.isCreative()) {
                    data.setBiomass(bio - 1);
                    dirty = true;
                }

                // 心智仇恨广播检测（每 20 ticks）
                FungifiedNeutralityManager.tickHivemindBroadcast(player);
            }

            // B. Spore 冻伤效果（每 80 ticks，遵从原模组 FrostBite）与再生灾厄特质回血
            if (player.tickCount % 80 == 0) {
                SporeHierarchy.tickFrostbiteForPlayer(player, stage);
                CalamityTraitManager.tickRejuvenation(player, data);
            }

            // C. Spore CDU 低温装置扫描（每 200 ticks，遵从原模组 CDUBlockEntity#cleanInfection）
            if (player.tickCount % 200 == 0) {
                SporeHierarchy.tickCduExposureForPlayer(player, stage);
            }

            if (data.getFeralRecoveryCooldown() > 0) {
                data.setFeralRecoveryCooldown(data.getFeralRecoveryCooldown() - 1);
            }

            // D. 失控自主行动倒计时
            if (data.getFeralTicks() > 0) {
                int left = data.getFeralTicks() - 1;
                data.setFeralTicks(left);
                if (left == 0) {
                    data.setStability(FERAL_REBOUND_STABILITY);
                    data.setFeralRecoveryCooldown(FERAL_RECOVERY_COOLDOWN_TICKS);
                    player.displayClientMessage(
                            Component.translatable("message.fib_mod.fungified.feral_recover").withStyle(ChatFormatting.AQUA),
                            true
                    );
                    player.level().playSound(null, player.blockPosition(), SoundEvents.SOUL_ESCAPE, SoundSource.PLAYERS, 1.0F, 1.1F);
                    dirty = true;
                } else {
                    if (left % 34 == 0) {
                        String growl = FungifiedSounds.pickRandomFeralGrowl(player.level());
                        float pitch = 0.80F + player.getRandom().nextFloat() * 0.18F;
                        FungifiedSounds.playServer(player.level(), player, growl, SoundEvents.ZOMBIE_AMBIENT, 1.1F, pitch);
                    }
                    if (left % 10 == 0) {
                        dirty = true;
                    }
                }
            } else {
                // E. 应急灵魂锚定（稳定度 <= 35%）
                if (data.getStability() <= EMERGENCY_SOUL_THRESHOLD && player.tickCount % 10 == 0) {
                    if (FungifiedGoetyBridge.tryConsumeSouls(player, EMERGENCY_SOUL_COST_PER_PULSE)) {
                        data.addStability(EMERGENCY_STABILITY_GAIN);
                        dirty = true;
                    }
                }
                // F. 常规自然缓慢回稳（每 20 tick）
                if (data.getStability() < 100.0F && player.tickCount % 20 == 0) {
                    data.addStability(PASSIVE_STABILITY_RECOVERY);
                    dirty = true;
                }
            }

            if (dirty) {
                sync(player);
            }
        });
    }

    public static void applyStageAttributes(Player player, FungifiedStage stage) {
        applyModifier(player, Attributes.MAX_HEALTH, ATTR_HEALTH_UUID, "fib_fungified_health",
                stage.maxHealthBonus, AttributeModifier.Operation.ADDITION);
        applyModifier(player, Attributes.ATTACK_DAMAGE, ATTR_DAMAGE_UUID, "fib_fungified_damage_mul",
                stage.attackDamageMultiplier, AttributeModifier.Operation.MULTIPLY_TOTAL);
        applyModifier(player, Attributes.ARMOR, ATTR_ARMOR_UUID, "fib_fungified_armor",
                stage.armorBonus, AttributeModifier.Operation.ADDITION);

        FungifiedDataProvider.get(player).ifPresent(data -> CalamityTraitManager.applyTraitAttributes(player, data));

        try {
            CuriosApi.getCuriosInventory(player).ifPresent(inv ->
                    inv.getStacksHandler("organ").ifPresent(handler -> {
                        handler.removeModifier(ATTR_ORGAN_UUID);
                        if (stage.organSlots > 0) {
                            handler.addPermanentModifier(new AttributeModifier(
                                    ATTR_ORGAN_UUID,
                                    "fib_fungified_organ_slots",
                                    stage.organSlots,
                                    AttributeModifier.Operation.ADDITION
                            ));
                        }
                    })
            );
        } catch (Throwable ignored) {}

        if (player.getHealth() > player.getMaxHealth()) {
            player.setHealth(player.getMaxHealth());
        }
    }

    private static void applyModifier(Player player, Attribute attr, UUID uuid, String name,
                                      double amount, AttributeModifier.Operation op) {
        AttributeInstance inst = player.getAttribute(attr);
        if (inst == null) return;
        inst.removeModifier(uuid);
        if (amount != 0.0D) {
            inst.addPermanentModifier(new AttributeModifier(uuid, name, amount, op));
        }
    }
}
