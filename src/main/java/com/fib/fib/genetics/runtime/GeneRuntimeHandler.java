package com.fib.fib.genetics.runtime;

import com.fib.fib.FIBMod;
import com.fib.fib.genetics.capability.GeneDataProvider;
import com.fib.fib.genetics.capability.GeneSlot;
import com.fib.fib.genetics.capability.IGeneData;
import com.fib.fib.genetics.gene.GeneDefinition;
import com.fib.fib.genetics.gene.GeneRegistry;
import com.fib.fib.genetics.network.SyncGeneDataPacket;
import com.fib.fib.network.ModMessages;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.tags.DamageTypeTags;
import net.minecraft.tags.TagKey;
import net.minecraft.world.effect.MobEffect;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.PathfinderMob;
import net.minecraft.world.entity.ai.attributes.Attribute;
import net.minecraft.world.entity.ai.attributes.AttributeInstance;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.event.entity.living.LivingEntityUseItemEvent;
import net.minecraftforge.event.entity.living.LivingEvent;
import net.minecraftforge.event.entity.living.LivingHealEvent;
import net.minecraftforge.event.entity.living.LivingHurtEvent;
import net.minecraftforge.event.entity.player.PlayerEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.registries.ForgeRegistries;

import java.nio.charset.StandardCharsets;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;

/**
 * 基因运行时效果、属性修饰、代谢排异循环、伤害钩子、血肉重铸药剂联动与网络同步处理器。
 */
@Mod.EventBusSubscriber(modid = FIBMod.MOD_ID, bus = Mod.EventBusSubscriber.Bus.FORGE)
public final class GeneRuntimeHandler {

    private GeneRuntimeHandler() {}

    public static UUID modifierUuid(ResourceLocation geneId, int index) {
        return UUID.nameUUIDFromBytes(("fib_gene:" + geneId + ":" + index).getBytes(StandardCharsets.UTF_8));
    }

    /**
     * 重新同步实体所有基因对应的属性修饰器（纯合子 AA 的正面修饰享受 1.35× 加成）。
     */
    public static void refreshAttributes(LivingEntity entity) {
        GeneDataProvider.get(entity).ifPresent(data -> {
            Set<UUID> activeUuids = new HashSet<>();

            for (GeneSlot slot : data.getSlots()) {
                GeneDefinition def = GeneRegistry.get(slot.getDominant());
                if (def == null || !def.getHostFilter().allows(entity)) {
                    continue;
                }
                List<GeneDefinition.AttributeEntry> entries = def.getAttributes();
                for (int i = 0; i < entries.size(); i++) {
                    GeneDefinition.AttributeEntry entry = entries.get(i);
                    Attribute attr = ForgeRegistries.ATTRIBUTES.getValue(entry.attributeId());
                    if (attr == null) {
                        continue;
                    }
                    AttributeInstance instance = entity.getAttribute(attr);
                    if (instance == null) {
                        continue;
                    }
                    UUID uuid = modifierUuid(def.getId(), i);
                    activeUuids.add(uuid);

                    double mult = entry.amount() >= 0.0D ? slot.getAttributeMultiplier() : 1.0D;
                    double targetAmount = entry.amount() * mult;

                    AttributeModifier existing = instance.getModifier(uuid);
                    if (existing != null && Math.abs(existing.getAmount() - targetAmount) < 1e-6
                            && existing.getOperation() == entry.operation()) {
                        continue;
                    }
                    if (existing != null) {
                        instance.removeModifier(uuid);
                    }
                    instance.addPermanentModifier(new AttributeModifier(
                            uuid, "fib_gene:" + def.getId(), targetAmount, entry.operation()));
                }
            }

            // 清理已移除或数据包 /reload 后删改基因残留的修饰器
            for (Attribute attr : ForgeRegistries.ATTRIBUTES.getValues()) {
                AttributeInstance instance = entity.getAttribute(attr);
                if (instance == null) {
                    continue;
                }
                List<UUID> staleUuids = new java.util.ArrayList<>();
                for (AttributeModifier mod : instance.getModifiers()) {
                    if (mod.getName().startsWith("fib_gene:") && !activeUuids.contains(mod.getId())) {
                        staleUuids.add(mod.getId());
                    }
                }
                for (UUID stale : staleUuids) {
                    instance.removeModifier(stale);
                }
            }

            if (entity.getHealth() > entity.getMaxHealth()) {
                DarwinAdaptationHandler.enterManagedHurt();
                try {
                    entity.setHealth(entity.getMaxHealth());
                } finally {
                    DarwinAdaptationHandler.exitManagedHurt();
                }
            }
        });
    }

    public static void syncToClient(LivingEntity entity) {
        if (entity.level().isClientSide) {
            return;
        }
        GeneDataProvider.get(entity).ifPresent(data -> {
            SyncGeneDataPacket pkt = new SyncGeneDataPacket(entity.getId(), data.serializeNBT());
            if (entity instanceof ServerPlayer sp) {
                ModMessages.sendToTrackingAndSelf(pkt, sp);
            } else {
                ModMessages.sendToTracking(pkt, entity);
            }
        });
    }

    /**
     * 血肉重铸（Biomancy）药剂/血清联动：
     * 饮用或使用血肉重铸血清时直接影响基因排异值或触发超频增幅。
     */
    @SubscribeEvent
    public static void onUseItemFinish(LivingEntityUseItemEvent.Finish event) {
        LivingEntity entity = event.getEntity();
        if (entity.level().isClientSide) {
            return;
        }
        ItemStack stack = event.getItem();
        if (stack.isEmpty()) {
            return;
        }
        ResourceLocation key = ForgeRegistries.ITEMS.getKey(stack.getItem());
        if (key == null || !"biomancy".equals(key.getNamespace())) {
            return;
        }
        String path = key.getPath();

        GeneDataProvider.get(entity).ifPresent(data -> {
            boolean changed = false;

            if (path.contains("cleansing_serum")) {
                if (data.getRejection() > 0.0F) {
                    data.addRejection(-35.0F);
                    changed = true;
                }
                entity.removeEffect(MobEffects.WEAKNESS);
                entity.removeEffect(MobEffects.CONFUSION);
                if (entity instanceof ServerPlayer sp) {
                    sp.displayClientMessage(
                            Component.translatable("message.fib_mod.genetics.biomancy_cleanse")
                                    .withStyle(ChatFormatting.AQUA), true);
                }
            } else if (path.contains("healing_additive") || path.contains("rejuvenation_serum")) {
                if (data.getRejection() > 0.0F) {
                    data.addRejection(-15.0F);
                    changed = true;
                }
                if (entity instanceof ServerPlayer sp) {
                    sp.displayClientMessage(
                            Component.translatable("message.fib_mod.genetics.biomancy_soothe")
                                    .withStyle(ChatFormatting.GREEN), true);
                }
            } else if (path.contains("frenzy_serum") || path.contains("unstable_compound") || path.contains("enlargement_serum")) {
                if (!data.getSlots().isEmpty()) {
                    data.addRejection(6.0F);
                    changed = true;
                    entity.addEffect(new MobEffectInstance(MobEffects.DAMAGE_BOOST, 240, 0));
                    entity.addEffect(new MobEffectInstance(MobEffects.MOVEMENT_SPEED, 240, 0));
                    if (entity instanceof ServerPlayer sp) {
                        sp.displayClientMessage(
                                Component.translatable("message.fib_mod.genetics.biomancy_overclock")
                                        .withStyle(ChatFormatting.GOLD), true);
                    }
                }
            } else if (path.contains("absorption_boost") || path.contains("breeding_stimulant")) {
                if (data.getRejection() > 0.0F) {
                    data.addRejection(-10.0F);
                    changed = true;
                }
                entity.addEffect(new MobEffectInstance(MobEffects.ABSORPTION, 200, 0));
                if (entity instanceof ServerPlayer sp) {
                    sp.displayClientMessage(
                            Component.translatable("message.fib_mod.genetics.biomancy_stabilize")
                                    .withStyle(ChatFormatting.LIGHT_PURPLE), true);
                }
            }

            if (changed) {
                syncToClient(entity);
            }
        });
    }

    @SubscribeEvent
    public static void onLivingTick(LivingEvent.LivingTickEvent event) {
        LivingEntity entity = event.getEntity();
        if (entity.level().isClientSide || !entity.isAlive()) {
            return;
        }
        if (entity.tickCount % 20 != 0) {
            return;
        }

        GeneDataProvider.get(entity).ifPresent(data -> {
            if (data.getSkillCooldown() > 0) {
                data.setSkillCooldown(Math.max(0, data.getSkillCooldown() - 20));
            }
            if (data.getSlots().isEmpty() && data.getRejection() <= 0.0F) {
                return;
            }

            boolean weakImmunity = false;
            float totalHungerDrain = 0.0F;

            for (GeneSlot slot : data.getSlots()) {
                GeneDefinition def = GeneRegistry.get(slot.getDominant());
                if (def == null || !def.getHostFilter().allows(entity)) {
                    continue;
                }
                if (def.isWeakImmunity()) {
                    weakImmunity = true;
                }
                totalHungerDrain += def.getExtraHungerDrain();

                // 药水效果
                for (GeneDefinition.PotionEntry pot : def.getPotions()) {
                    MobEffect effect = ForgeRegistries.MOB_EFFECTS.getValue(pot.effectId());
                    if (effect != null) {
                        int dur = effect == MobEffects.NIGHT_VISION ? 260 : 80;
                        entity.addEffect(new MobEffectInstance(effect, dur, pot.amplifier(), true, false));
                    }
                }

                // 畏光缺陷
                if (def.isPhotophobia() && entity.level().isDay()
                        && entity.level().canSeeSky(entity.blockPosition())
                        && !entity.isInWaterRainOrBubble()
                        && entity.getItemBySlot(EquipmentSlot.HEAD).isEmpty()) {
                    entity.addEffect(new MobEffectInstance(MobEffects.BLINDNESS, 50, 0, true, false));
                    entity.addEffect(new MobEffectInstance(MobEffects.WEAKNESS, 50, 0, true, false));
                }

                // 寒耐受缺陷
                if (def.isColdIntolerant()) {
                    BlockPos pos = entity.blockPosition();
                    if (entity.level().getBiome(pos).value().coldEnoughToSnow(pos)) {
                        entity.addEffect(new MobEffectInstance(MobEffects.MOVEMENT_SLOWDOWN, 60, 0, true, false));
                        entity.setTicksFrozen(Math.min(140, entity.getTicksFrozen() + 25));
                    }
                }

                // 威慑生物光环
                if (def.getScaresEntityTag() != null && !def.getScaresEntityTag().isEmpty()) {
                    ResourceLocation tagLoc = ResourceLocation.tryParse(def.getScaresEntityTag());
                    if (tagLoc != null) {
                        TagKey<EntityType<?>> tagKey = TagKey.create(Registries.ENTITY_TYPE, tagLoc);
                        AABB box = entity.getBoundingBox().inflate(8.0D);
                        for (PathfinderMob mob : entity.level().getEntitiesOfClass(PathfinderMob.class, box)) {
                            if (mob != entity && mob.getType().is(tagKey)) {
                                if (mob.getTarget() == entity) {
                                    mob.setTarget(null);
                                }
                                Vec3 away = mob.position().subtract(entity.position());
                                if (away.lengthSqr() > 0.01D) {
                                    Vec3 dir = away.normalize().scale(0.18D);
                                    mob.setDeltaMovement(mob.getDeltaMovement().add(dir.x, 0.02D, dir.z));
                                }
                            }
                        }
                    }
                }
            }

            // 代谢预算与排异累积/自然衰减
            int cost = data.getTotalMetabolismCost();
            int budget = data.getMetabolismBudget();
            if (cost > budget) {
                int over = cost - budget;
                data.addRejection(over * 0.25F);
                totalHungerDrain += over * 0.15F;
            } else if (data.getRejection() > 0.0F) {
                float decay = weakImmunity ? 0.075F : 0.15F;
                data.addRejection(-decay);
            }

            if (entity instanceof Player player && totalHungerDrain > 0.0F) {
                player.causeFoodExhaustion(totalHungerDrain);
            }

            // 排异分级惩罚
            float rej = data.getRejection();
            if (rej > 40.0F) {
                entity.addEffect(new MobEffectInstance(MobEffects.WEAKNESS, 60, 0, true, false));
            }
            if (rej > 75.0F) {
                entity.addEffect(new MobEffectInstance(MobEffects.CONFUSION, 80, 0, true, false));
                if (entity.tickCount % 60 == 0) {
                    entity.hurt(entity.damageSources().magic(), 1.0F);
                }
            }
            if (rej >= 100.0F) {
                ResourceLocation lost = data.removeRandomGene(entity.getRandom());
                data.setRejection(55.0F);
                entity.hurt(entity.damageSources().magic(), 4.0F);
                refreshAttributes(entity);
                if (entity instanceof ServerPlayer sp) {
                    Component lostName = lost != null
                            ? Component.translatable("gene." + lost.getNamespace() + "." + lost.getPath())
                            : Component.literal("?");
                    sp.displayClientMessage(
                            Component.translatable("message.fib_mod.genetics.collapse", lostName)
                                    .withStyle(ChatFormatting.DARK_RED), false);
                }
                syncToClient(entity);
            } else if (entity instanceof ServerPlayer && entity.tickCount % 60 == 0) {
                syncToClient(entity);
            }
        });
    }

    @SubscribeEvent
    public static void onLivingHurt(LivingHurtEvent event) {
        LivingEntity defender = event.getEntity();
        if (defender.level().isClientSide) {
            return;
        }

        // 防守方基因修正（易燃、脆骨、低温反伤）
        GeneDataProvider.get(defender).ifPresent(data -> {
            float mult = 1.0F;
            boolean isFire = event.getSource().is(DamageTypeTags.IS_FIRE);
            boolean chillAttacker = false;
            for (GeneSlot slot : data.getSlots()) {
                GeneDefinition def = GeneRegistry.get(slot.getDominant());
                if (def == null || !def.getHostFilter().allows(defender)) {
                    continue;
                }
                if (isFire && def.getFireDamageMultiplier() != 1.0F) {
                    mult *= def.getFireDamageMultiplier();
                }
                if (def.getIncomingDamageMultiplier() != 1.0F) {
                    mult *= def.getIncomingDamageMultiplier();
                }
                if (def.isChillAttacker()) {
                    chillAttacker = true;
                }
            }
            if (mult != 1.0F) {
                event.setAmount(event.getAmount() * mult);
            }
            if (chillAttacker && event.getSource().getEntity() instanceof LivingEntity attacker && attacker != defender) {
                attacker.addEffect(new MobEffectInstance(MobEffects.MOVEMENT_SLOWDOWN, 60, 1));
                attacker.setTicksFrozen(Math.min(200, attacker.getTicksFrozen() + 60));
            }
        });

        // 攻击方基因修正（近战毒素）
        Entity srcEntity = event.getSource().getEntity();
        if (srcEntity instanceof LivingEntity attacker && attacker != defender) {
            GeneDataProvider.get(attacker).ifPresent(data -> {
                for (GeneSlot slot : data.getSlots()) {
                    GeneDefinition def = GeneRegistry.get(slot.getDominant());
                    if (def != null && def.isPoisonOnMelee() && def.getHostFilter().allows(attacker)) {
                        defender.addEffect(new MobEffectInstance(MobEffects.POISON, 80, 0));
                        break;
                    }
                }
            });
        }
    }

    @SubscribeEvent
    public static void onLivingHeal(LivingHealEvent event) {
        LivingEntity entity = event.getEntity();
        if (entity.level().isClientSide) {
            return;
        }
        GeneDataProvider.get(entity).ifPresent(data -> {
            if (data.getRejection() > 40.0F) {
                event.setAmount(event.getAmount() * 0.65F);
            }
        });
    }

    @SubscribeEvent
    public static void onPlayerClone(PlayerEvent.Clone event) {
        Player original = event.getOriginal();
        Player cloned = event.getEntity();
        original.reviveCaps();
        try {
            GeneDataProvider.get(original).ifPresent(oldData ->
                    GeneDataProvider.get(cloned).ifPresent(newData -> newData.copyFrom(oldData)));
        } finally {
            original.invalidateCaps();
        }
        if (!cloned.level().isClientSide) {
            refreshAttributes(cloned);
            syncToClient(cloned);
        }
    }

    @SubscribeEvent
    public static void onPlayerLoggedIn(PlayerEvent.PlayerLoggedInEvent event) {
        refreshAttributes(event.getEntity());
        syncToClient(event.getEntity());
    }

    @SubscribeEvent
    public static void onPlayerRespawn(PlayerEvent.PlayerRespawnEvent event) {
        refreshAttributes(event.getEntity());
        syncToClient(event.getEntity());
    }

    @SubscribeEvent
    public static void onPlayerChangedDimension(PlayerEvent.PlayerChangedDimensionEvent event) {
        refreshAttributes(event.getEntity());
        syncToClient(event.getEntity());
    }

    /**
     * 触发玩家已装备的首个主动技能基因（例如 {@code ender_blink}、{@code venom_spit}）。
     */
    public static boolean triggerActiveSkill(ServerPlayer player) {
        IGeneData data = GeneDataProvider.get(player).orElse(null);
        if (data == null || data.getSkillCooldown() > 0) {
            return false;
        }
        for (GeneSlot slot : data.getSlots()) {
            GeneDefinition def = GeneRegistry.get(slot.getDominant());
            if (def == null || def.getActiveSkillId() == null || !def.getHostFilter().allows(player)) {
                continue;
            }
            if ("ender_blink".equals(def.getActiveSkillId())) {
                Vec3 look = player.getLookAngle();
                Vec3 dest = player.position().add(look.scale(7.5D));
                BlockPos targetPos = BlockPos.containing(dest);
                if (player.level().getBlockState(targetPos).isAir()
                        && player.level().getBlockState(targetPos.above()).isAir()) {
                    player.teleportTo(dest.x, dest.y, dest.z);
                    player.level().playSound(null, targetPos, SoundEvents.ENDERMAN_TELEPORT, SoundSource.PLAYERS, 0.9F, 1.0F);
                    if (player.level() instanceof ServerLevel sl) {
                        sl.sendParticles(ParticleTypes.PORTAL, dest.x, dest.y + 1.0D, dest.z, 20, 0.4D, 0.6D, 0.4D, 0.1D);
                    }
                    data.setSkillCooldown(def.getSkillCooldownTicks());
                    syncToClient(player);
                    return true;
                }
            } else if ("venom_spit".equals(def.getActiveSkillId())) {
                Vec3 eye = player.getEyePosition();
                Vec3 end = eye.add(player.getLookAngle().scale(12.0D));
                AABB search = player.getBoundingBox().expandTowards(player.getLookAngle().scale(12.0D)).inflate(1.2D);
                LivingEntity hit = null;
                double bestDist = Double.MAX_VALUE;
                for (LivingEntity cand : player.level().getEntitiesOfClass(LivingEntity.class, search)) {
                    if (cand == player) continue;
                    if (cand.getBoundingBox().inflate(0.5D).clip(eye, end).isPresent()) {
                        double d = cand.distanceToSqr(player);
                        if (d < bestDist) {
                            bestDist = d;
                            hit = cand;
                        }
                    }
                }
                if (hit != null) {
                    hit.hurt(player.damageSources().magic(), 5.0F);
                    hit.addEffect(new MobEffectInstance(MobEffects.POISON, 120, 1));
                    player.level().playSound(null, player.blockPosition(), SoundEvents.LLAMA_SPIT, SoundSource.PLAYERS, 1.0F, 0.8F);
                    if (player.level() instanceof ServerLevel sl) {
                        sl.sendParticles(ParticleTypes.SNEEZE, hit.getX(), hit.getY() + 1.0D, hit.getZ(), 14, 0.3D, 0.3D, 0.3D, 0.05D);
                    }
                    data.setSkillCooldown(def.getSkillCooldownTicks());
                    syncToClient(player);
                    return true;
                }
            }
        }
        return false;
    }
}
