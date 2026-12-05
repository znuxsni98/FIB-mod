package com.fib.fib.miscellaneous.turret;

import com.fib.fib.FIBMod;
import com.fib.fib.init.entity.custom.ModularTurretEntity;
import net.minecraft.core.Direction;
import net.minecraftforge.common.capabilities.Capability;
import net.minecraftforge.common.capabilities.ForgeCapabilities;
import net.minecraftforge.common.capabilities.ICapabilityProvider;
import net.minecraftforge.common.util.LazyOptional;
import net.minecraftforge.energy.IEnergyStorage;
import net.minecraftforge.event.AttachCapabilitiesEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/**
 * 把炮塔的自带电池暴露成 Forge 的 {@code IEnergyStorage} 能力。
 *
 * <p><b>没有这一步，任何外部供能都接不上</b>：炮塔的 {@code EnergyStorage} 只是
 * 一个普通字段，别的机器（充电器、能量管道、Create 的电动机…）靠
 * {@code ForgeCapabilities.ENERGY} 找它，找不到就会认为「这实体不收电」。</p>
 *
 * <p>注册在 {@code AttachCapabilitiesEvent<Entity>} 上，只对
 * {@link ModularTurretEntity} 生效。</p>
 */
@Mod.EventBusSubscriber(modid = FIBMod.MOD_ID, bus = Mod.EventBusSubscriber.Bus.FORGE)
public final class TurretEnergyCapability {

    private static final net.minecraft.resources.ResourceLocation KEY =
            new net.minecraft.resources.ResourceLocation(FIBMod.MOD_ID, "turret_energy");

    private TurretEnergyCapability() {
    }

    @SubscribeEvent
    public static void onAttachCapabilities(AttachCapabilitiesEvent<net.minecraft.world.entity.Entity> event) {
        if (!(event.getObject() instanceof ModularTurretEntity turret)) {
            return;
        }
        event.addCapability(KEY, new Provider(turret));
    }

    /**
     * 能力提供者。
     *
     * <p>只提供 {@code ENERGY}，其余能力一律返回空 Optional，
     * 避免和其它模组的 capability 冲突。</p>
     */
    public static final class Provider implements ICapabilityProvider {

        private final LazyOptional<IEnergyStorage> energy;

        Provider(ModularTurretEntity turret) {
            IEnergyStorage storage = turret.getEnergyStorage();
            // 只允许「输入」：炮塔不对外放电，所以 canExtract 恒为 false
            IEnergyStorage wrapped = new IEnergyStorage() {
                @Override
                public int receiveEnergy(int maxReceive, boolean simulate) {
                    return storage.receiveEnergy(maxReceive, simulate);
                }

                @Override
                public int extractEnergy(int maxExtract, boolean simulate) {
                    return 0;
                }

                @Override
                public int getEnergyStored() {
                    return storage.getEnergyStored();
                }

                @Override
                public int getMaxEnergyStored() {
                    return storage.getMaxEnergyStored();
                }

                @Override
                public boolean canExtract() {
                    return false;
                }

                @Override
                public boolean canReceive() {
                    return true;
                }
            };
            this.energy = LazyOptional.of(() -> wrapped);
        }

        @Override
        public @NotNull <T> LazyOptional<T> getCapability(@NotNull Capability<T> cap,
                                                          @Nullable Direction side) {
            if (cap == ForgeCapabilities.ENERGY) {
                return this.energy.cast();
            }
            return LazyOptional.empty();
        }
    }
}
