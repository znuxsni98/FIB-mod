package com.fib.fib.fungified;

import com.fib.fib.fungified.bridge.FungifiedGoetyBridge;
import com.fib.fib.fungified.capability.FungifiedDataProvider;
import com.fib.fib.fungified.capability.IFungifiedData;
import com.fib.fib.fungified.network.SyncFungifiedDataPacket;
import com.fib.fib.network.ModMessages;
import net.minecraft.ChatFormatting;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.effect.MobEffect;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.entity.ai.attributes.Attribute;
import net.minecraft.world.entity.ai.attributes.AttributeInstance;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.player.Player;
import net.minecraftforge.registries.ForgeRegistries;
import top.theillusivec4.curios.api.CuriosApi;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.UUID;

/**
 * 真菌化核心业务调度器（完全独立于 KubeJS）：
 * - 属性与 Curios organ 槽位同步
 * - 旧版 KubeJS persistentData 一次性无缝迁移
 * - 生物质定时消耗、饱食度锁定、归零饥饿扣血
 * - 3 阶主动技能（消耗 100 生物质满血并净化负面效果，120 秒冷却）
 * - 主体稳定度自然回稳 + 临界点自动抽取 Goety 灵魂能量（含灵魂方舟）+ 归零失控触发
 */
public final class FungifiedManager {

    private static final UUID ATTR_HEALTH_UUID = UUID.fromString("a81c4f01-5b11-4d9a-9120-7c1b6a001001");
    private static final UUID ATTR_DAMAGE_UUID = UUID.fromString("a81c4f02-5b11-4d9a-9120-7c1b6a001002");
    private static final UUID ATTR_ARMOR_UUID  = UUID.fromString("a81c4f03-5b11-4d9a-9120-7c1b6a001003");
    private static final UUID ATTR_ORGAN_UUID  = UUID.fromString("a81c4f04-5b11-4d9a-9120-7c1b6a001004");

    /** 3 阶主动回血技能参数（原 constdef.js） */
    public static final int SKILL_HEALTH_MIN_STAGE = 3;
    public static final int SKILL_HEALTH_CD_TICKS = 2400; // 120s
    public static final int SKILL_HEALTH_BIOMASS_COST = 100;

    /** 稳定度低于此阈值时，启动 Goety 灵魂能量应急抽取 */
    public static final float EMERGENCY_SOUL_THRESHOLD = 35.0F;
    /** 每次应急抽取（每 10 tick）消耗的灵魂能量与换取的稳定度 */
    public static final int EMERGENCY_SOUL_COST_PER_PULSE = 25;
    public static final float EMERGENCY_STABILITY_GAIN = 3.5F;
    /** 常规自然回稳速度（每 20 tick） */
    public static final float PASSIVE_STABILITY_RECOVERY = 0.35F;
    /** 归零失控持续时间（8 秒 = 160 ticks）与缓回保护冷却（20 秒 = 400 ticks） */
    public static final int FERAL_DURATION_TICKS = 160;
    public static final int FERAL_RECOVERY_COOLDOWN_TICKS = 400;
    public static final float FERAL_REBOUND_STABILITY = 45.0F;

    private FungifiedManager() {}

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

    /**
     * 无缝迁移旧版 KubeJS persistentData（老存档兼容，迁移后清理旧键避免冲突）
     */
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

                // 清理旧 KubeJS 键防止重复迁移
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
     * 3 阶主动回血与净化技能（原 kubejs_event/network_received.js）
     */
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

    /**
     * 每服务端 tick 驱动：
     * - 生物质自然消耗（每 30 秒 -1）、饱食度维持（>5 锁满 20）、归零饥饿扣血（每秒 -2）
     * - 稳定度自然回稳 + <=35% 应急抽取 Goety 灵魂方舟/图腾 + 失控倒计时
     */
    public static void tickServerPlayer(ServerPlayer player) {
        FungifiedDataProvider.get(player).ifPresent(data -> {
            if (data.getStage() <= 0) return;

            boolean dirty = false;

            // A. 生物质代谢与饱食度维持（完整承接原 player_tick.js）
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
            }

            if (data.getFeralRecoveryCooldown() > 0) {
                data.setFeralRecoveryCooldown(data.getFeralRecoveryCooldown() - 1);
            }

            // B. 失控自主行动倒计时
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
                // C. 应急灵魂锚定（稳定度 <= 35% 时，每 10 tick 优先从灵魂方舟/图腾高速抽魂回稳）
                if (data.getStability() <= EMERGENCY_SOUL_THRESHOLD && player.tickCount % 10 == 0) {
                    if (FungifiedGoetyBridge.tryConsumeSouls(player, EMERGENCY_SOUL_COST_PER_PULSE)) {
                        data.addStability(EMERGENCY_STABILITY_GAIN);
                        dirty = true;
                    }
                }
                // D. 常规自然缓慢回稳（每 20 tick）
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
        applyModifier(player, Attributes.MAX_HEALTH, ATTR_HEALTH_UUID, "fib_fungified_health", stage.maxHealthBonus);
        applyModifier(player, Attributes.ATTACK_DAMAGE, ATTR_DAMAGE_UUID, "fib_fungified_damage", stage.attackDamageBonus);
        applyModifier(player, Attributes.ARMOR, ATTR_ARMOR_UUID, "fib_fungified_armor", stage.armorBonus);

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
        } catch (Throwable ignored) {
            // 若 Curios 未定义 organ 槽则静默跳过
        }

        if (player.getHealth() > player.getMaxHealth()) {
            player.setHealth(player.getMaxHealth());
        }
    }

    private static void applyModifier(Player player, Attribute attr, UUID uuid, String name, double amount) {
        AttributeInstance inst = player.getAttribute(attr);
        if (inst == null) return;
        inst.removeModifier(uuid);
        if (amount != 0.0D) {
            inst.addPermanentModifier(new AttributeModifier(uuid, name, amount, AttributeModifier.Operation.ADDITION));
        }
    }
}
