package com.fib.fib.init.item.custom;

import com.fib.fib.compat.sporecold.CryoFreezeManager;
import com.fib.fib.compat.sporecold.SporeColdManager;
import com.fib.fib.fungified.SporeHierarchy;
import com.fib.fib.init.effect.ModEffects;
import com.fib.fib.miscellaneous.turret.TurretSporeCompat;
import com.simibubi.create.content.equipment.armor.BacktankUtil;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.Mth;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResultHolder;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.SlotAccess;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.ClickAction;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Rarity;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.item.UseAnim;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.material.Fluids;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.registries.ForgeRegistries;

import javax.annotation.Nullable;
import java.util.List;

/**
 * 机械动力风格冰冻喷射器（Create-style Cryo Sprayer）。
 * <ul>
 *   <li>需要佩戴/携带机械动力压缩空气背罐（Backtank）提供气压，并装填真菌感染模组的冰罐（{@code spore:ice_canister}）作为制冷剂；</li>
 *   <li>在背包中拿冰罐右键点击本物品（或反之），或潜行时副手持冰罐右键，即可快速补充制冷剂；</li>
 *   <li>长按右键持续喷射高压超低温寒流，造成范围冰冻伤害、减速与冻伤，扑灭火焰、冻结水面并净化小范围真菌感染方块。</li>
 * </ul>
 */
public class CryoSprayerItem extends Item {

    private static final String TAG_CRYO_FUEL = "CryoFuel";
    private static final ResourceLocation ICE_CANISTER_ID = new ResourceLocation("spore", "ice_canister");

    /** 内部制冷剂最大容量（每 2 tick 消耗 1 点，满罐可连续喷射约 60 秒） */
    public static final int MAX_CRYO_FUEL = 600;
    /** 单个真菌冰罐补充的制冷剂量（2 个冰罐即可完全装满） */
    public static final int REFILL_PER_CANISTER = 300;
    /** 每 2 tick 喷射消耗的机械动力背罐压缩空气量 */
    private static final float AIR_COST_PER_PULSE = 0.15F;

    /** 喷射最大有效射程（格） */
    private static final double SPRAY_RANGE = 9.0D;
    /** 喷射锥角半角余弦值（cos 20° ≈ 0.94，总锥角约 40°） */
    private static final double CONE_COS_THRESHOLD = 0.935D;

    public CryoSprayerItem() {
        super(new Item.Properties().stacksTo(1).rarity(Rarity.RARE));
    }

    public static int getCryoFuel(ItemStack stack) {
        CompoundTag tag = stack.getTag();
        return tag == null ? 0 : Mth.clamp(tag.getInt(TAG_CRYO_FUEL), 0, MAX_CRYO_FUEL);
    }

    public static void setCryoFuel(ItemStack stack, int fuel) {
        stack.getOrCreateTag().putInt(TAG_CRYO_FUEL, Mth.clamp(fuel, 0, MAX_CRYO_FUEL));
    }

    public static boolean isIceCanister(ItemStack stack) {
        if (stack.isEmpty()) {
            return false;
        }
        ResourceLocation key = ForgeRegistries.ITEMS.getKey(stack.getItem());
        return ICE_CANISTER_ID.equals(key);
    }

    private static boolean tryRefillFromCanister(ItemStack sprayer, ItemStack canister, Player player) {
        if (!isIceCanister(canister)) {
            return false;
        }
        int current = getCryoFuel(sprayer);
        if (current >= MAX_CRYO_FUEL) {
            return false;
        }
        int next = Math.min(MAX_CRYO_FUEL, current + REFILL_PER_CANISTER);
        setCryoFuel(sprayer, next);
        if (!player.getAbilities().instabuild) {
            canister.shrink(1);
        }
        player.playSound(SoundEvents.BOTTLE_FILL, 0.85F, 1.35F);
        player.playSound(SoundEvents.GLASS_PLACE, 0.5F, 1.4F);
        return true;
    }

    /**
     * 背包内拿冰罐右键点击冰冻喷射器 -> 补充制冷剂。
     */
    @Override
    public boolean overrideOtherStackedOnMe(ItemStack thisStack, ItemStack otherStack, Slot slot,
                                            ClickAction action, Player player, SlotAccess access) {
        if (action == ClickAction.SECONDARY && isIceCanister(otherStack)) {
            if (tryRefillFromCanister(thisStack, otherStack, player)) {
                return true;
            }
        }
        return super.overrideOtherStackedOnMe(thisStack, otherStack, slot, action, player, access);
    }

    /**
     * 背包内拿冰冻喷射器右键点击冰罐 -> 同样可补充制冷剂。
     */
    @Override
    public boolean overrideStackedOnOther(ItemStack thisStack, Slot slot, ClickAction action, Player player) {
        if (action == ClickAction.SECONDARY) {
            ItemStack target = slot.getItem();
            if (isIceCanister(target) && tryRefillFromCanister(thisStack, target, player)) {
                return true;
            }
        }
        return super.overrideStackedOnOther(thisStack, slot, action, player);
    }

    private static boolean hasCompressedAir(Player player) {
        if (player.getAbilities().instabuild) {
            return true;
        }
        for (ItemStack tank : BacktankUtil.getAllWithAir(player)) {
            if (BacktankUtil.getAir(tank) >= AIR_COST_PER_PULSE) {
                return true;
            }
        }
        return false;
    }

    private static boolean consumeCompressedAir(Player player, float amount) {
        if (player.getAbilities().instabuild) {
            return true;
        }
        for (ItemStack tank : BacktankUtil.getAllWithAir(player)) {
            float air = BacktankUtil.getAir(tank);
            if (air >= amount) {
                BacktankUtil.consumeAir(player, tank, amount);
                return true;
            }
        }
        return false;
    }

    @Override
    public UseAnim getUseAnimation(ItemStack stack) {
        return UseAnim.BOW;
    }

    @Override
    public int getUseDuration(ItemStack stack) {
        return 72000;
    }

    @Override
    public InteractionResultHolder<ItemStack> use(Level level, Player player, InteractionHand hand) {
        ItemStack stack = player.getItemInHand(hand);

        // 潜行且另一只手持有冰罐时，直接装填
        if (player.isShiftKeyDown()) {
            InteractionHand otherHand = hand == InteractionHand.MAIN_HAND
                    ? InteractionHand.OFF_HAND : InteractionHand.MAIN_HAND;
            ItemStack otherStack = player.getItemInHand(otherHand);
            if (isIceCanister(otherStack)) {
                if (tryRefillFromCanister(stack, otherStack, player)) {
                    if (!level.isClientSide) {
                        player.displayClientMessage(
                                Component.translatable("message.fib_mod.cryo_sprayer.refilled",
                                        getCryoFuel(stack), MAX_CRYO_FUEL).withStyle(ChatFormatting.AQUA),
                                true);
                    }
                    return InteractionResultHolder.sidedSuccess(stack, level.isClientSide);
                } else {
                    if (!level.isClientSide) {
                        player.displayClientMessage(
                                Component.translatable("message.fib_mod.cryo_sprayer.full")
                                        .withStyle(ChatFormatting.AQUA),
                                true);
                    }
                    return InteractionResultHolder.fail(stack);
                }
            }
        }

        boolean creative = player.getAbilities().instabuild;
        if (!creative && getCryoFuel(stack) <= 0) {
            if (!level.isClientSide) {
                player.displayClientMessage(
                        Component.translatable("message.fib_mod.cryo_sprayer.no_fuel")
                                .withStyle(ChatFormatting.RED),
                        true);
                level.playSound(null, player.getX(), player.getY(), player.getZ(),
                        SoundEvents.DISPENSER_FAIL, SoundSource.PLAYERS, 0.7F, 1.3F);
            }
            return InteractionResultHolder.fail(stack);
        }

        if (!hasCompressedAir(player)) {
            if (!level.isClientSide) {
                player.displayClientMessage(
                        Component.translatable("message.fib_mod.cryo_sprayer.no_air")
                                .withStyle(ChatFormatting.GOLD),
                        true);
                level.playSound(null, player.getX(), player.getY(), player.getZ(),
                        SoundEvents.DISPENSER_FAIL, SoundSource.PLAYERS, 0.7F, 0.9F);
            }
            return InteractionResultHolder.fail(stack);
        }

        player.startUsingItem(hand);
        return InteractionResultHolder.consume(stack);
    }

    @Override
    public void onUseTick(Level level, LivingEntity entity, ItemStack stack, int remainingUseDuration) {
        if (!(entity instanceof Player player)) {
            return;
        }
        int usedTicks = getUseDuration(stack) - remainingUseDuration;
        boolean creative = player.getAbilities().instabuild;

        // 仅在服务端检查并消耗资源，每 2 tick 触发一次脉冲
        if (usedTicks % 2 != 0) {
            return;
        }

        if (!creative) {
            int fuel = getCryoFuel(stack);
            if (fuel <= 0) {
                if (!level.isClientSide) {
                    player.displayClientMessage(
                            Component.translatable("message.fib_mod.cryo_sprayer.no_fuel")
                                    .withStyle(ChatFormatting.RED),
                            true);
                }
                player.stopUsingItem();
                return;
            }
            if (!consumeCompressedAir(player, AIR_COST_PER_PULSE)) {
                if (!level.isClientSide) {
                    player.displayClientMessage(
                            Component.translatable("message.fib_mod.cryo_sprayer.no_air")
                                    .withStyle(ChatFormatting.GOLD),
                            true);
                }
                player.stopUsingItem();
                return;
            }
            if (!level.isClientSide) {
                setCryoFuel(stack, fuel - 1);
            }
        }

        Vec3 look = player.getLookAngle().normalize();
        Vec3 right = look.cross(new Vec3(0, 1, 0));
        if (right.lengthSqr() < 1.0E-4) {
            right = new Vec3(1, 0, 0);
        } else {
            right = right.normalize();
        }
        Vec3 nozzle = player.getEyePosition()
                .add(look.scale(0.85D))
                .add(right.scale(player.getUsedItemHand() == InteractionHand.MAIN_HAND ? 0.22D : -0.22D))
                .add(0.0D, -0.14D, 0.0D);

        Vec3 maxEnd = nozzle.add(look.scale(SPRAY_RANGE));
        BlockHitResult hit = level.clip(new ClipContext(
                nozzle, maxEnd, ClipContext.Block.COLLIDER, ClipContext.Fluid.ANY, player));
        double effectiveRange = hit.getType() == HitResult.Type.MISS
                ? SPRAY_RANGE
                : Math.min(SPRAY_RANGE, nozzle.distanceTo(hit.getLocation()));

        if (level instanceof ServerLevel serverLevel) {
            spawnCryoStreamParticles(serverLevel, nozzle, look, effectiveRange);

            if (usedTicks % 6 == 0) {
                serverLevel.playSound(null, player.getX(), player.getY(), player.getZ(),
                        SoundEvents.FIRE_EXTINGUISH, SoundSource.PLAYERS, 0.42F, 1.55F + serverLevel.random.nextFloat() * 0.25F);
                applyConeEntityEffects(serverLevel, player, nozzle, look, effectiveRange);
                applyBlockEffects(serverLevel, nozzle, look, effectiveRange, hit);
            }

            if (usedTicks % 10 == 0) {
                Vec3 impact = nozzle.add(look.scale(Math.max(1.0D, effectiveRange)));
                TurretSporeCompat.purifyBlocksOnly(serverLevel, impact, 2.5D);
            }
        }
    }

    private static void spawnCryoStreamParticles(ServerLevel level, Vec3 nozzle, Vec3 look, double range) {
        int steps = Math.max(4, (int) (range * 1.4D));
        for (int i = 0; i < steps; i++) {
            double dist = 0.4D + (range - 0.4D) * (i / (double) steps);
            double spread = 0.08D + dist * 0.16D;
            double px = nozzle.x + look.x * dist + (level.random.nextDouble() - 0.5D) * spread;
            double py = nozzle.y + look.y * dist + (level.random.nextDouble() - 0.5D) * spread;
            double pz = nozzle.z + look.z * dist + (level.random.nextDouble() - 0.5D) * spread;

            double vx = look.x * 0.35D + (level.random.nextDouble() - 0.5D) * 0.06D;
            double vy = look.y * 0.35D + (level.random.nextDouble() - 0.5D) * 0.06D;
            double vz = look.z * 0.35D + (level.random.nextDouble() - 0.5D) * 0.06D;

            level.sendParticles(ParticleTypes.SNOWFLAKE, px, py, pz, 1, vx, vy, vz, 0.15D);
            if (i % 2 == 0) {
                level.sendParticles(ParticleTypes.CLOUD, px, py, pz, 1, vx * 0.5D, vy * 0.5D, vz * 0.5D, 0.04D);
            }
            if (i % 4 == 0) {
                level.sendParticles(ParticleTypes.END_ROD, px, py, pz, 1, vx * 0.4D, vy * 0.4D, vz * 0.4D, 0.02D);
            }
        }
    }

    private static void applyConeEntityEffects(ServerLevel level, Player shooter, Vec3 nozzle, Vec3 look, double range) {
        Vec3 end = nozzle.add(look.scale(range));
        AABB box = new AABB(nozzle, end).inflate(2.5D);
        List<LivingEntity> targets = level.getEntitiesOfClass(LivingEntity.class, box,
                e -> e.isAlive() && e != shooter && !e.isAlliedTo(shooter));

        for (LivingEntity target : targets) {
            Vec3 toTarget = target.getBoundingBox().getCenter().subtract(nozzle);
            double dist = toTarget.length();
            if (dist > range + 0.8D || dist < 0.05D) {
                continue;
            }
            double cos = toTarget.normalize().dot(look);
            if (cos < CONE_COS_THRESHOLD && dist > 1.8D) {
                continue;
            }

            // 扑灭目标身上的火
            if (target.isOnFire()) {
                target.clearFire();
            }

            // 冰冻伤害与控制效果（增强伤害 + 虚弱 + 持续喷射 8s 封冻 3s）
            float dmg = SporeHierarchy.isSporeMob(target) ? 8.5F : 6.5F;
            target.hurt(level.damageSources().freeze(), dmg);
            target.setTicksFrozen(Math.min(target.getTicksRequiredToFreeze() + 140, target.getTicksFrozen() + 60));
            target.addEffect(new MobEffectInstance(ModEffects.FREEZING.get(), 120, 0));
            target.addEffect(new MobEffectInstance(MobEffects.MOVEMENT_SLOWDOWN, 80, 1));
            target.addEffect(new MobEffectInstance(MobEffects.WEAKNESS, 100, 1));
            SporeColdManager.applyCryoRocketFrostbite(target);
            CryoFreezeManager.onCryoSprayHit(target, 6);
        }
    }

    private static void applyBlockEffects(ServerLevel level, Vec3 nozzle, Vec3 look, double range, BlockHitResult hit) {
        // 沿射线灭火与冻结水面
        for (double d = 1.0D; d <= range; d += 1.0D) {
            BlockPos pos = BlockPos.containing(nozzle.add(look.scale(d)));
            extinguishOrFreeze(level, pos);
        }
        if (hit.getType() == HitResult.Type.BLOCK) {
            BlockPos hitPos = hit.getBlockPos();
            extinguishOrFreeze(level, hitPos);
            extinguishOrFreeze(level, hitPos.relative(hit.getDirection()));
        }
    }

    private static void extinguishOrFreeze(ServerLevel level, BlockPos pos) {
        if (!level.isLoaded(pos)) {
            return;
        }
        BlockState state = level.getBlockState(pos);
        if (state.is(Blocks.FIRE) || state.is(Blocks.SOUL_FIRE)) {
            level.setBlockAndUpdate(pos, Blocks.AIR.defaultBlockState());
        } else if (state.getFluidState().is(Fluids.WATER) && state.getFluidState().isSource()
                && state.getBlock() == Blocks.WATER) {
            level.setBlockAndUpdate(pos, Blocks.ICE.defaultBlockState());
        }
    }

    @Override
    public boolean isBarVisible(ItemStack stack) {
        return true;
    }

    @Override
    public int getBarWidth(ItemStack stack) {
        return Math.round(13.0F * getCryoFuel(stack) / (float) MAX_CRYO_FUEL);
    }

    @Override
    public int getBarColor(ItemStack stack) {
        return 0x5CE1FF;
    }

    @Override
    public boolean shouldCauseReequipAnimation(ItemStack oldStack, ItemStack newStack, boolean slotChanged) {
        return slotChanged || oldStack.getItem() != newStack.getItem();
    }

    @Override
    public void appendHoverText(ItemStack stack, @Nullable Level level, List<Component> tooltip, TooltipFlag flag) {
        int fuel = getCryoFuel(stack);
        tooltip.add(Component.translatable("tooltip.fib_mod.cryo_sprayer.fuel", fuel, MAX_CRYO_FUEL)
                .withStyle(fuel > 0 ? ChatFormatting.AQUA : ChatFormatting.RED));
        tooltip.add(Component.translatable("tooltip.fib_mod.cryo_sprayer.desc1")
                .withStyle(ChatFormatting.GRAY));
        tooltip.add(Component.translatable("tooltip.fib_mod.cryo_sprayer.desc2")
                .withStyle(ChatFormatting.GOLD));
        tooltip.add(Component.translatable("tooltip.fib_mod.cryo_sprayer.desc3")
                .withStyle(ChatFormatting.DARK_AQUA));
        super.appendHoverText(stack, level, tooltip, flag);
    }
}
