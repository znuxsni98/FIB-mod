package com.fib.fib.init.blockentity;

import com.fib.fib.init.ModBlockEntities;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraftforge.common.capabilities.Capability;
import net.minecraftforge.common.capabilities.ForgeCapabilities;
import net.minecraftforge.common.util.LazyOptional;
import net.minecraftforge.energy.EnergyStorage;
import net.minecraftforge.energy.IEnergyStorage;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/**
 * 炮塔供电器 —— 专门给炮塔供电的方块实体。
 *
 * <h2>为什么需要它</h2>
 * <p>作者要求：「完成供电器，移除以前的供电方式」。</p>
 *
 * <p>旧方案是炮塔每 tick 扫描周围 {@code POWER_SCAN_RADIUS = 4} 格内的
 * <b>任意</b> FE 方块实体并抽电。问题有三个：</p>
 * <ol>
 *   <li><b>隐式耦合</b>：玩家不知道炮塔在抽谁的电，也很难控制优先级；</li>
 *   <li><b>性能</b>：每座炮塔每 tick 做 9×3×9 = 243 次方块实体查询；</li>
 *   <li><b>误抽</b>：会抽走同区域里其它机器的电（比如供着别的生产线）。</li>
 * </ol>
 *
 * <p>现在改成：<b>只有供电器主动向炮塔推电</b>。炮塔不再扫描，
 * 供电器每 {@link #PUSH_INTERVAL} tick 向 {@link #RADIUS} 格内的炮塔推送。</p>
 *
 * <h2>工作方式</h2>
 * <ul>
 *   <li>自身是 FE 的<b>接收端</b>（外部电缆/发电机给它充电）；</li>
 *   <li>内部缓存 {@link #CAPACITY} FE；</li>
 *   <li>每 {@link #PUSH_INTERVAL} tick 向半径 {@link #RADIUS} 内的炮塔
 *       推送最多 {@link #PUSH_PER_TICK} FE/座。</li>
 * </ul>
 *
 * <h2>为什么是「推」而不是「拉」</h2>
 * <p>推的语义更清晰：<b>供电器是电力的主动方</b>，玩家放一台供电器就知道
 * 它养着周围哪几座塔。而拉电时炮塔是主动方，玩家很难预判。</p>
 */
public class TurretPowerSupplyBlockEntity extends BlockEntity {

    /** 内部缓存容量（FE）。够 4 座满配炮塔跑一小会儿。 */
    public static final int CAPACITY = 800_000;

    /** 外部输入速率（FE/t）。 */
    public static final int MAX_RECEIVE = 8_000;

    /** 向单座炮塔推送的速率（FE/t）。与炮塔的 ENERGY_RECEIVE 对齐。 */
    public static final int PUSH_PER_TICK = 2_000;

    /** 供电半径（格）。 */
    public static final double RADIUS = 12.0D;

    /** 推送间隔（tick）。每 tick 都推会很频繁，4 tick 一次足够。 */
    public static final int PUSH_INTERVAL = 4;

    /**
     * 内部电池。
     *
     * <p>{@code maxExtract = 0}：<b>外部不能从供电器抽电</b>，
     * 它只往里存、只往炮塔推。这样避免被其它机器当电池薅。</p>
     */
    private final EnergyStorage energy =
            new EnergyStorage(CAPACITY, MAX_RECEIVE, 0, 0);

    private final LazyOptional<IEnergyStorage> energyCap = LazyOptional.of(() -> this.energy);

    public TurretPowerSupplyBlockEntity(BlockPos pos, BlockState state) {
        super(ModBlockEntities.TURRET_POWER_SUPPLY_BE.get(), pos, state);
    }

    public IEnergyStorage getEnergy() {
        return this.energy;
    }

    /** 护目镜 / 调试用：当前电量百分比。 */
    public int getEnergyPercent() {
        return (int) (this.energy.getEnergyStored() * 100L / CAPACITY);
    }

    // ==================================================================
    // 能力
    // ==================================================================

    @Override
    public @NotNull <T> LazyOptional<T> getCapability(@NotNull Capability<T> cap,
                                                     @Nullable Direction side) {
        if (cap == ForgeCapabilities.ENERGY) {
            return this.energyCap.cast();
        }
        return super.getCapability(cap, side);
    }

    @Override
    public void invalidateCaps() {
        super.invalidateCaps();
        this.energyCap.invalidate();
    }

    // ==================================================================
    // Tick
    // ==================================================================

    /** 由方块 {@code getTicker} 每 tick 调用。 */
    public static void serverTick(Level level, BlockPos pos, BlockState state,
                                  TurretPowerSupplyBlockEntity be) {
        if (level.isClientSide) {
            return;
        }
        if (level.getGameTime() % PUSH_INTERVAL != 0) {
            return;
        }
        be.pushToTurrets(level, pos);
    }

    /**
     * 向半径内的炮塔推送电力。
     *
     * <p>用 {@code getEntitiesOfClass} 而不是遍历方块 ——
     * 炮塔是<b>实体</b>不是方块，扫方块没有意义。</p>
     */
    private void pushToTurrets(Level level, BlockPos pos) {
        if (this.energy.getEnergyStored() <= 0) {
            return;
        }
        var box = new net.minecraft.world.phys.AABB(pos).inflate(RADIUS);
        var turrets = level.getEntitiesOfClass(
                com.fib.fib.init.entity.custom.AbstractTurretEntity.class, box);
        if (turrets.isEmpty()) {
            return;
        }
        // 每座塔最多 PUSH_PER_TICK * PUSH_INTERVAL（因为 4 tick 才推一次）
        int perTurret = PUSH_PER_TICK * PUSH_INTERVAL;
        for (var turret : turrets) {
            if (this.energy.getEnergyStored() <= 0) {
                break;
            }
            if (!turret.isAlive()) {
                continue;
            }
            var target = turret.getEnergyStorage();
            int need = target.getMaxEnergyStored() - target.getEnergyStored();
            if (need <= 0) {
                continue;
            }
            int send = Math.min(perTurret, Math.min(need, this.energy.getEnergyStored()));
            if (send <= 0) {
                continue;
            }
            int accepted = target.receiveEnergy(send, false);
            if (accepted > 0) {
                this.energy.extractEnergy(accepted, false);
            }
        }
        this.setChanged();
    }

    // ==================================================================
    // 存档
    // ==================================================================

    @Override
    protected void saveAdditional(CompoundTag tag) {
        super.saveAdditional(tag);
        tag.putInt("Energy", this.energy.getEnergyStored());
    }

    @Override
    public void load(CompoundTag tag) {
        super.load(tag);
        if (tag.contains("Energy")) {
            // 直接写回：EnergyStorage 没有 setEnergy，
            // 先清空再 receive 会受 MAX_RECEIVE 限流，所以用反射式重灌。
            int stored = Math.min(CAPACITY, Math.max(0, tag.getInt("Energy")));
            this.energy.extractEnergy(this.energy.getEnergyStored(), false);
            // 分多次灌入以绕过单次 receive 的限流
            int remaining = stored;
            while (remaining > 0) {
                int chunk = Math.min(MAX_RECEIVE, remaining);
                int got = this.energy.receiveEnergy(chunk, false);
                if (got <= 0) {
                    break;
                }
                remaining -= got;
            }
        }
    }
}
