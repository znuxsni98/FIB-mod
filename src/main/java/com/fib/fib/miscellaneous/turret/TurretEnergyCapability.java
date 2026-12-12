package com.fib.fib.miscellaneous.turret;

import com.fib.fib.FIBMod;
import com.fib.fib.init.entity.custom.AbstractTurretEntity;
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
 * {@link AbstractTurretEntity} 生效。</p>
 */
@Mod.EventBusSubscriber(modid = FIBMod.MOD_ID, bus = Mod.EventBusSubscriber.Bus.FORGE)
public final class TurretEnergyCapability {

    private static final net.minecraft.resources.ResourceLocation KEY =
            new net.minecraft.resources.ResourceLocation(FIBMod.MOD_ID, "turret_energy");

    private TurretEnergyCapability() {
    }

    @SubscribeEvent
    public static void onAttachCapabilities(AttachCapabilitiesEvent<net.minecraft.world.entity.Entity> event) {
        if (!(event.getObject() instanceof AbstractTurretEntity turret)) {
            return;
        }
        event.addCapability(KEY, new Provider(turret));
    }

    /**
     * 能力提供者。
     *
     * <h3>⚠ 绝不能在这里直接取 storage</h3>
     * <p>Forge 在 {@code Entity} 的<b>构造函数内部</b>就调用了
     * {@code gatherCapabilities()}（反编译确认：{@code Entity.<init>} 末尾）。</p>
     * <pre>
     *   AbstractTurretEntity(...) {
     *       super(type, level);      ← 这里就 gatherCapabilities()
     *       this.energy = new ...;   ← 我们的电池在这之后才赋值
     *   }
     * </pre>
     * <p>所以 Provider 构造时 {@code turret.getEnergyStorage()} 返回
     * <b>null</b>。旧实现把它捕获进匿名内部类，之后每次
     * {@code getMaxEnergyStored()} 都抛 NPE —— Jade 就是这样炸的
     * （{@code JadeErrorOutput.txt}：{@code this.val$storage is null}）。</p>
     *
     * <p>修法：<b>延迟取值</b> —— 每次调用时才向实体要 storage，
     * 而不是构造时抓一次。</p>
     */
    public static final class Provider implements ICapabilityProvider {

        private final AbstractTurretEntity turret;
        private final LazyOptional<IEnergyStorage> energy;

        Provider(AbstractTurretEntity turret) {
            this.turret = turret;
            this.energy = LazyOptional.of(() -> new TurretEnergyStorageView(turret));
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

    /**
     * 只读/只进的能量视图。
     *
     * <p>所有方法都是<b>调用时</b>才去实体取 storage，因此不受构造顺序影响。
     * 实体被移除或 storage 尚未就绪时，安全地退化为「无能量」，
     * 而不是抛 NPE 把别的模组（Jade / 管道 / 充电器）一起炸掉。</p>
     */
    private static final class TurretEnergyStorageView implements IEnergyStorage {

        private final AbstractTurretEntity turret;

        TurretEnergyStorageView(AbstractTurretEntity turret) {
            this.turret = turret;
        }

        /** 取当前电池；实体已失效时返回 null。 */
        private AbstractTurretEntity.TurretEnergyStorage storage() {
            if (this.turret.isRemoved()) {
                return null;
            }
            return this.turret.getEnergyStorage();
        }

        @Override
        public int receiveEnergy(int maxReceive, boolean simulate) {
            var s = storage();
            return s == null ? 0 : s.receiveEnergy(maxReceive, simulate);
        }

        @Override
        public int extractEnergy(int maxExtract, boolean simulate) {
            // 炮塔不对外放电
            return 0;
        }

        @Override
        public int getEnergyStored() {
            var s = storage();
            return s == null ? 0 : s.getEnergyStored();
        }

        @Override
        public int getMaxEnergyStored() {
            var s = storage();
            return s == null ? 0 : s.getMaxEnergyStored();
        }

        @Override
        public boolean canExtract() {
            return false;
        }

        @Override
        public boolean canReceive() {
            return storage() != null;
        }
    }
}
