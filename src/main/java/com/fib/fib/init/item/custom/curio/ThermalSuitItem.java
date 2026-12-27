package com.fib.fib.init.item.custom.curio;

import com.fib.fib.compat.sporecold.LsoTemperatureBridge;
import net.minecraft.ChatFormatting;
import net.minecraft.core.Direction;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Rarity;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.level.Level;
import net.minecraftforge.common.capabilities.Capability;
import net.minecraftforge.common.capabilities.ForgeCapabilities;
import net.minecraftforge.common.capabilities.ICapabilityProvider;
import net.minecraftforge.common.util.LazyOptional;
import net.minecraftforge.energy.IEnergyStorage;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import top.theillusivec4.curios.api.CuriosApi;
import top.theillusivec4.curios.api.SlotContext;
import top.theillusivec4.curios.api.type.capability.ICurioItem;

import java.util.List;

/**
 * 电热保暖服（Curios 胸部饰品栏 {@code body}）。
 * <ul>
 *   <li>储电容量：5 FE；满电可连续工作现实 10 分钟（12,000 ticks，即 1 FE = 2,400 ticks / 2 分钟）；</li>
 *   <li>佩戴后每秒缓慢提升传说生存（Legendary Survival Overhaul）的玩家体温（+0.15°C/s）；</li>
 *   <li>当玩家体温达到或超过 20.0°C 时自动停止工作且不再消耗电力。</li>
 * </ul>
 */
public class ThermalSuitItem extends Item implements ICurioItem {

    private static final String TAG_ENERGY = "Energy";
    private static final String TAG_SUB_WORK_TICKS = "SubWorkTicks";

    /** 最大储电量（FE） */
    public static final int MAX_ENERGY = 5;
    /** 每 1 FE 对应的有效工作刻数（2,400 ticks = 现实 2 分钟；5 FE = 12,000 ticks = 现实 10 分钟） */
    public static final int TICKS_PER_FE = 2400;
    /** 满电总有效工作刻数（12,000 ticks = 现实 10 分钟） */
    public static final int MAX_TOTAL_WORK_TICKS = MAX_ENERGY * TICKS_PER_FE;

    /** 自动停机体温阈值（°C） */
    public static final float TARGET_BODY_TEMP = 20.0F;
    /** 每次加热周期（每 20 ticks = 1 秒）缓慢提升的体温量（°C） */
    private static final float HEATING_PER_SECOND = 0.15F;

    public ThermalSuitItem() {
        super(new Item.Properties().stacksTo(1).rarity(Rarity.UNCOMMON));
    }

    public static int getEnergy(ItemStack stack) {
        CompoundTag tag = stack.getTag();
        return tag == null ? 0 : Mth.clamp(tag.getInt(TAG_ENERGY), 0, MAX_ENERGY);
    }

    public static void setEnergy(ItemStack stack, int energy) {
        int clamped = Mth.clamp(energy, 0, MAX_ENERGY);
        CompoundTag tag = stack.getOrCreateTag();
        tag.putInt(TAG_ENERGY, clamped);
        // 充满 5 FE 时清空多余的亚刻缓冲，确保总续航严格不超过 10 分钟
        if (clamped >= MAX_ENERGY) {
            tag.putInt(TAG_SUB_WORK_TICKS, 0);
        }
    }

    public static int getSubWorkTicks(ItemStack stack) {
        CompoundTag tag = stack.getTag();
        return tag == null ? 0 : Mth.clamp(tag.getInt(TAG_SUB_WORK_TICKS), 0, TICKS_PER_FE);
    }

    public static void setSubWorkTicks(ItemStack stack, int ticks) {
        stack.getOrCreateTag().putInt(TAG_SUB_WORK_TICKS, Mth.clamp(ticks, 0, TICKS_PER_FE));
    }

    /**
     * 当前剩余总工作刻数（0 ~ 12,000 ticks）。
     */
    public static int getRemainingWorkTicks(ItemStack stack) {
        int total = getEnergy(stack) * TICKS_PER_FE + getSubWorkTicks(stack);
        return Mth.clamp(total, 0, MAX_TOTAL_WORK_TICKS);
    }

    /**
     * 消耗指定工作刻数；不足时从储电中兑换 1 FE -> 2,400 ticks。
     */
    public static boolean consumeWorkTicks(ItemStack stack, int ticks) {
        int sub = getSubWorkTicks(stack);
        int energy = getEnergy(stack);
        if (sub < ticks) {
            if (energy <= 0) {
                return false;
            }
            energy -= 1;
            sub += TICKS_PER_FE;
            setEnergy(stack, energy);
        }
        setSubWorkTicks(stack, sub - ticks);
        return true;
    }

    @Override
    public boolean canEquip(SlotContext slotContext, ItemStack stack) {
        LivingEntity entity = slotContext.entity();
        if (entity == null) {
            return true;
        }
        return CuriosApi.getCuriosInventory(entity)
                .map(inv -> inv.findCurios(s -> s.getItem() instanceof ThermalSuitItem).isEmpty())
                .orElse(true);
    }

    @Override
    public boolean canEquipFromUse(SlotContext slotContext, ItemStack stack) {
        return canEquip(slotContext, stack);
    }

    @Override
    public void curioTick(SlotContext slotContext, ItemStack stack) {
        LivingEntity entity = slotContext.entity();
        if (entity == null || entity.level().isClientSide) {
            return;
        }
        if (!(entity instanceof ServerPlayer player)) {
            return;
        }
        // 每秒（20 ticks）检查并缓慢升温一次
        if (player.tickCount % 20 != 0) {
            return;
        }
        if (getRemainingWorkTicks(stack) <= 0) {
            return;
        }

        Float bodyTemp = LsoTemperatureBridge.getPlayerBodyTemperature(player);
        if (bodyTemp == null || bodyTemp >= TARGET_BODY_TEMP) {
            // 体温已达 20°C 或未启用 LSO 温度系统：停止工作，不消耗电力
            return;
        }

        if (!consumeWorkTicks(stack, 20)) {
            return;
        }

        float nextTemp = Math.min(TARGET_BODY_TEMP, bodyTemp + HEATING_PER_SECOND);
        LsoTemperatureBridge.setPlayerBodyTemperature(player, nextTemp);
    }

    @Override
    public @Nullable ICapabilityProvider initCapabilities(ItemStack stack, @Nullable CompoundTag nbt) {
        return new ThermalSuitEnergyProvider(stack);
    }

    @Override
    public boolean isBarVisible(ItemStack stack) {
        return true;
    }

    @Override
    public int getBarWidth(ItemStack stack) {
        return Math.round(13.0F * getRemainingWorkTicks(stack) / (float) MAX_TOTAL_WORK_TICKS);
    }

    @Override
    public int getBarColor(ItemStack stack) {
        return 0xFF8C32;
    }

    @Override
    public void appendHoverText(ItemStack stack, @Nullable Level level, List<Component> tooltip, TooltipFlag flag) {
        int energy = getEnergy(stack);
        int remainingSec = getRemainingWorkTicks(stack) / 20;
        int minutes = remainingSec / 60;
        int seconds = remainingSec % 60;
        String timeText = String.format("%d:%02d", minutes, seconds);

        tooltip.add(Component.translatable("tooltip.fib_mod.thermal_suit.energy", energy, MAX_ENERGY, timeText)
                .withStyle(remainingSec > 0 ? ChatFormatting.GOLD : ChatFormatting.RED));
        tooltip.add(Component.translatable("tooltip.fib_mod.thermal_suit.desc1")
                .withStyle(ChatFormatting.GRAY));
        tooltip.add(Component.translatable("tooltip.fib_mod.thermal_suit.desc2")
                .withStyle(ChatFormatting.YELLOW));
        super.appendHoverText(stack, level, tooltip, flag);
    }

    private static final class ThermalSuitEnergyProvider implements ICapabilityProvider {
        private final LazyOptional<IEnergyStorage> holder;

        ThermalSuitEnergyProvider(ItemStack stack) {
            this.holder = LazyOptional.of(() -> new IEnergyStorage() {
                @Override
                public int receiveEnergy(int maxReceive, boolean simulate) {
                    if (maxReceive <= 0) {
                        return 0;
                    }
                    int current = getEnergy(stack);
                    int space = MAX_ENERGY - current;
                    int accepted = Math.min(space, maxReceive);
                    if (accepted > 0 && !simulate) {
                        setEnergy(stack, current + accepted);
                    }
                    return accepted;
                }

                @Override
                public int extractEnergy(int maxExtract, boolean simulate) {
                    return 0;
                }

                @Override
                public int getEnergyStored() {
                    return getEnergy(stack);
                }

                @Override
                public int getMaxEnergyStored() {
                    return MAX_ENERGY;
                }

                @Override
                public boolean canExtract() {
                    return false;
                }

                @Override
                public boolean canReceive() {
                    return true;
                }
            });
        }

        @Override
        public @NotNull <T> LazyOptional<T> getCapability(@NotNull Capability<T> cap, @Nullable Direction side) {
            return cap == ForgeCapabilities.ENERGY ? holder.cast() : LazyOptional.empty();
        }
    }
}
