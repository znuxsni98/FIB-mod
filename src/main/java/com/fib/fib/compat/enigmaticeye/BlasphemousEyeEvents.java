package com.fib.fib.compat.enigmaticeye;

import com.fib.fib.FIBMod;
import com.fib.fib.init.item.custom.curio.BlasphemousEyeItem;
import net.minecraft.ChatFormatting;
import net.minecraft.advancements.Advancement;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.DustParticleOptions;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.core.registries.Registries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.damagesource.DamageTypes;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.enchantment.Enchantment;
import net.minecraft.world.item.enchantment.EnchantmentHelper;
import net.minecraft.world.item.enchantment.Enchantments;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.event.entity.living.LivingDeathEvent;
import net.minecraftforge.eventbus.api.EventPriority;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.registries.ForgeRegistries;
import org.joml.Vector3f;
import top.theillusivec4.curios.api.CuriosApi;
import top.theillusivec4.curios.api.type.inventory.IDynamicStackHandler;

import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;

/**
 * 亵渎之眼（{@code fib_mod:blasphemous_eye}）核心机制：
 * <ul>
 *   <li>致命伤免死并拖拽传送至猩红肉渊（{@code fib_dimensions:flesh_wasteland_deep}），若维度不存在则回退至出生点；</li>
 *   <li>绑定诅咒同步与终末之环（{@code goety_revelation:halo_of_the_end}）破除绑定判定。</li>
 * </ul>
 */
@Mod.EventBusSubscriber(modid = FIBMod.MOD_ID, bus = Mod.EventBusSubscriber.Bus.FORGE)
public final class BlasphemousEyeEvents {

    public static final ResourceLocation BLASPHEMOUS_EYE_ID =
            new ResourceLocation(FIBMod.MOD_ID, "blasphemous_eye");
    public static final ResourceLocation HALO_OF_THE_END_ID =
            new ResourceLocation("goety_revelation", "halo_of_the_end");
    public static final ResourceLocation END_ADVANCEMENT_ID =
            new ResourceLocation("goety_revelation", "end");
    public static final ResourceLocation DEEP_FLESH_DIM_ID =
            new ResourceLocation("fib_dimensions", "flesh_wasteland_deep");
    public static final ResourceKey<Level> DEEP_FLESH_DIM_KEY =
            ResourceKey.create(Registries.DIMENSION, DEEP_FLESH_DIM_ID);

    private static final String NBT_DEATH_SAVE_COOLDOWN_UNTIL = "fib_blasphemous_eye_save_cd_until";
    private static final String NBT_UNBOUND_NOTIFIED = "fib_blasphemous_eye_unbound_notified";
    /** 已在猩红肉渊内触发免死时的冷却（60 秒），防止终局 Boss 战陷入无限不死循环 */
    private static final long DEEP_FLESH_COOLDOWN_TICKS = 20L * 60L;

    private static final DustParticleOptions CRIMSON_DUST =
            new DustParticleOptions(new Vector3f(0.76F, 0.06F, 0.14F), 1.4F);

    private BlasphemousEyeEvents() {
    }

    public static boolean isWearingBlasphemousEye(@Nullable LivingEntity entity) {
        if (entity == null) return false;
        try {
            return CuriosApi.getCuriosInventory(entity)
                    .map(inv -> !inv.findCurios(stack ->
                            stack.getItem() instanceof BlasphemousEyeItem
                                    || BLASPHEMOUS_EYE_ID.equals(ForgeRegistries.ITEMS.getKey(stack.getItem())))
                            .isEmpty())
                    .orElse(false);
        } catch (Throwable ignored) {
            return false;
        }
    }

    public static boolean isWearingHaloOfTheEnd(@Nullable LivingEntity entity) {
        if (entity == null) return false;
        try {
            return CuriosApi.getCuriosInventory(entity)
                    .map(inv -> !inv.findCurios(stack ->
                            HALO_OF_THE_END_ID.equals(ForgeRegistries.ITEMS.getKey(stack.getItem())))
                            .isEmpty())
                    .orElse(false);
        } catch (Throwable ignored) {
            return false;
        }
    }

    /**
     * 玩家拥有/佩戴终末之环或已达成终末神明进度时，允许无视绑定诅咒摘下亵渎之眼。
     */
    public static boolean canBypassBinding(@Nullable LivingEntity entity) {
        if (entity == null) return false;
        if (isWearingHaloOfTheEnd(entity)) {
            return true;
        }
        if (entity instanceof Player player) {
            Inventory inv = player.getInventory();
            for (int i = 0; i < inv.getContainerSize(); i++) {
                ItemStack stack = inv.getItem(i);
                if (!stack.isEmpty() && HALO_OF_THE_END_ID.equals(ForgeRegistries.ITEMS.getKey(stack.getItem()))) {
                    return true;
                }
            }
        }
        if (entity instanceof ServerPlayer serverPlayer && serverPlayer.server != null) {
            Advancement adv = serverPlayer.server.getAdvancements().getAdvancement(END_ADVANCEMENT_ID);
            if (adv != null && serverPlayer.getAdvancements().getOrStartProgress(adv).isDone()) {
                return true;
            }
        }
        return false;
    }

    /**
     * 同步 Curios 槽位中亵渎之眼的绑定诅咒状态：
     * <ul>
     *   <li>未达成终末条件时自动附加绑定诅咒；</li>
     *   <li>拥有/佩戴终末之环或达成终末神明进度后剥离绑定诅咒，使其可直接摘下。</li>
     * </ul>
     */
    public static void syncBlasphemousEyeBinding(
            ServerPlayer player, IDynamicStackHandler stacks, int slotIndex, ItemStack stack) {
        boolean bypass = canBypassBinding(player);
        boolean hasBinding = EnchantmentHelper.hasBindingCurse(stack);

        if (bypass) {
            if (hasBinding) {
                ItemStack unbound = stripBindingCurse(stack);
                stacks.setStackInSlot(slotIndex, unbound);

                CompoundTag root = player.getPersistentData();
                CompoundTag persisted = root.getCompound(Player.PERSISTED_NBT_TAG);
                if (!persisted.getBoolean(NBT_UNBOUND_NOTIFIED)) {
                    persisted.putBoolean(NBT_UNBOUND_NOTIFIED, true);
                    root.put(Player.PERSISTED_NBT_TAG, persisted);
                    player.level().playSound(null, player.blockPosition(),
                            SoundEvents.BEACON_DEACTIVATE, SoundSource.MASTER, 0.8F, 0.7F);
                    player.sendSystemMessage(Component.translatable("message.fib_mod.blasphemous_eye.unbound")
                            .withStyle(ChatFormatting.GOLD));
                }
            }
        } else {
            if (!hasBinding) {
                ItemStack bound = stack.copy();
                bound.enchant(Enchantments.BINDING_CURSE, 1);
                stacks.setStackInSlot(slotIndex, bound);
            }
        }
    }

    private static ItemStack stripBindingCurse(ItemStack stack) {
        ItemStack copy = stack.copy();
        Map<Enchantment, Integer> enchants = EnchantmentHelper.getEnchantments(copy);
        if (enchants.remove(Enchantments.BINDING_CURSE) != null) {
            EnchantmentHelper.setEnchantments(enchants, copy);
        }
        return copy;
    }

    @SubscribeEvent(priority = EventPriority.HIGHEST)
    public static void onLivingDeath(LivingDeathEvent event) {
        if (event.isCanceled()) return;
        if (!(event.getEntity() instanceof ServerPlayer player)) return;
        if (player.level().isClientSide()) return;
        if (event.getSource().is(DamageTypes.GENERIC_KILL)) return;
        if (!isWearingBlasphemousEye(player)) return;

        ServerLevel currentLevel = player.serverLevel();
        boolean inDeepFlesh = currentLevel.dimension().equals(DEEP_FLESH_DIM_KEY);

        CompoundTag root = player.getPersistentData();
        CompoundTag persisted = root.getCompound(Player.PERSISTED_NBT_TAG);
        long now = currentLevel.getGameTime();

        if (inDeepFlesh) {
            long cdUntil = persisted.getLong(NBT_DEATH_SAVE_COOLDOWN_UNTIL);
            if (now < cdUntil) {
                return;
            }
            persisted.putLong(NBT_DEATH_SAVE_COOLDOWN_UNTIL, now + DEEP_FLESH_COOLDOWN_TICKS);
            root.put(Player.PERSISTED_NBT_TAG, persisted);
        }

        // 取消死亡并恢复生命与净化负面效果
        event.setCanceled(true);
        player.setHealth(Math.max(6.0F, player.getMaxHealth() * 0.6F));
        player.clearFire();
        player.fallDistance = 0.0F;

        List<MobEffectInstance> active = new ArrayList<>(player.getActiveEffects());
        for (MobEffectInstance inst : active) {
            if (!inst.getEffect().isBeneficial()) {
                player.removeEffect(inst.getEffect());
            }
        }
        player.addEffect(new MobEffectInstance(MobEffects.DAMAGE_RESISTANCE, 60, 3, false, false, true));
        player.addEffect(new MobEffectInstance(MobEffects.BLINDNESS, 30, 0, false, false, false));

        ServerLevel deepFlesh = player.server.getLevel(DEEP_FLESH_DIM_KEY);
        if (deepFlesh != null) {
            Vec3 landing = findOrBuildDeepFleshLanding(deepFlesh);
            player.teleportTo(deepFlesh, landing.x, landing.y, landing.z, player.getYRot(), player.getXRot());
            spawnWarpEffects(deepFlesh, landing.x, landing.y, landing.z);
            player.sendSystemMessage(Component.translatable("message.fib_mod.blasphemous_eye.death_save_flesh")
                    .withStyle(ChatFormatting.DARK_RED));
        } else {
            teleportToSpawnFallback(player);
            player.sendSystemMessage(Component.translatable("message.fib_mod.blasphemous_eye.death_save_spawn")
                    .withStyle(ChatFormatting.DARK_RED));
        }
    }

    /**
     * 与 {@code end_gateway_to_flesh.js} 一致的安全落点查找：
     * 扫描 {@code (0, 120..40, 0)} 寻找非流体实心落点；若无安全陆地，则在 {@code y = 84} 搭设 3x3 黑曜石平台。
     */
    private static Vec3 findOrBuildDeepFleshLanding(ServerLevel level) {
        BlockPos.MutableBlockPos cursor = new BlockPos.MutableBlockPos();
        for (int y = 120; y >= 40; y--) {
            cursor.set(0, y, 0);
            BlockState ground = level.getBlockState(cursor);
            if (ground.isAir() || !ground.getFluidState().isEmpty()) {
                continue;
            }
            BlockState above1 = level.getBlockState(cursor.above(1));
            BlockState above2 = level.getBlockState(cursor.above(2));
            if (above1.isAir() && above2.isAir()) {
                return new Vec3(0.5D, y + 1.0D, 0.5D);
            }
        }

        int platY = 85;
        for (int dx = -1; dx <= 1; dx++) {
            for (int dz = -1; dz <= 1; dz++) {
                level.setBlockAndUpdate(new BlockPos(dx, platY - 1, dz), Blocks.OBSIDIAN.defaultBlockState());
                level.setBlockAndUpdate(new BlockPos(dx, platY, dz), Blocks.AIR.defaultBlockState());
                level.setBlockAndUpdate(new BlockPos(dx, platY + 1, dz), Blocks.AIR.defaultBlockState());
            }
        }
        return new Vec3(0.5D, platY, 0.5D);
    }

    private static void teleportToSpawnFallback(ServerPlayer player) {
        ServerLevel respawnLevel = player.server.getLevel(player.getRespawnDimension());
        if (respawnLevel == null) {
            respawnLevel = player.server.overworld();
        }
        BlockPos respawnPos = player.getRespawnPosition();
        float respawnAngle = player.getRespawnAngle();

        if (respawnPos != null) {
            Optional<Vec3> valid = Player.findRespawnPositionAndUseSpawnBlock(
                    respawnLevel, respawnPos, respawnAngle, player.isRespawnForced(), true);
            if (valid.isPresent()) {
                Vec3 pos = valid.get();
                player.teleportTo(respawnLevel, pos.x, pos.y, pos.z, respawnAngle, 0.0F);
                spawnWarpEffects(respawnLevel, pos.x, pos.y, pos.z);
                return;
            }
        }

        ServerLevel overworld = player.server.overworld();
        BlockPos sharedSpawn = overworld.getSharedSpawnPos();
        double x = sharedSpawn.getX() + 0.5D;
        double y = sharedSpawn.getY() + 0.5D;
        double z = sharedSpawn.getZ() + 0.5D;
        player.teleportTo(overworld, x, y, z, overworld.getSharedSpawnAngle(), 0.0F);
        spawnWarpEffects(overworld, x, y, z);
    }

    private static void spawnWarpEffects(ServerLevel level, double x, double y, double z) {
        level.playSound(null, x, y, z, SoundEvents.ENDERMAN_TELEPORT, SoundSource.PLAYERS, 1.0F, 0.55F);
        level.playSound(null, x, y, z, SoundEvents.WARDEN_HEARTBEAT, SoundSource.PLAYERS, 0.9F, 0.7F);
        level.sendParticles(CRIMSON_DUST, x, y + 1.0D, z, 40, 0.6D, 0.9D, 0.6D, 0.04D);
        level.sendParticles(ParticleTypes.PORTAL, x, y + 1.0D, z, 30, 0.5D, 0.8D, 0.5D, 0.15D);
    }
}
