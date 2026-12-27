package com.fib.fib.init.block.custom.genetics;

import com.fib.fib.init.blockentity.ModBlockEntities;
import com.fib.fib.init.blockentity.genetics.ThermalIncubatorBlockEntity;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.entity.BlockEntityTicker;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockState;
import org.jetbrains.annotations.Nullable;

/**
 * 温控培养箱方块：自动侦测下方冷/热源（烈焰人燃烧室/岩浆块/冰块/低温源）切换培养模式。
 */
public class ThermalIncubatorBlock extends AbstractGeneMachineBlock {

    public ThermalIncubatorBlock(Properties properties) {
        super(properties);
    }

    @Nullable
    @Override
    public BlockEntity newBlockEntity(BlockPos pos, BlockState state) {
        return new ThermalIncubatorBlockEntity(pos, state);
    }

    @Nullable
    @Override
    public <T extends BlockEntity> BlockEntityTicker<T> getTicker(Level level, BlockState state, BlockEntityType<T> type) {
        if (level.isClientSide) {
            return null;
        }
        return createTickerHelper(type, ModBlockEntities.THERMAL_INCUBATOR_BE.get(), ThermalIncubatorBlockEntity::serverTick);
    }
}
