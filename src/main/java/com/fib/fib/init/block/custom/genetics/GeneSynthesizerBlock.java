package com.fib.fib.init.block.custom.genetics;

import com.fib.fib.init.blockentity.ModBlockEntities;
import com.fib.fib.init.blockentity.genetics.GeneSynthesizerBlockEntity;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.entity.BlockEntityTicker;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockState;
import org.jetbrains.annotations.Nullable;

/**
 * 基因重组催化仪方块：将 2~3 枚基因碎片配合魔法催化剂重组为高阶嵌合基因样本。
 */
public class GeneSynthesizerBlock extends AbstractGeneMachineBlock {

    public GeneSynthesizerBlock(Properties properties) {
        super(properties);
    }

    @Nullable
    @Override
    public BlockEntity newBlockEntity(BlockPos pos, BlockState state) {
        return new GeneSynthesizerBlockEntity(pos, state);
    }

    @Nullable
    @Override
    public <T extends BlockEntity> BlockEntityTicker<T> getTicker(Level level, BlockState state, BlockEntityType<T> type) {
        if (level.isClientSide) {
            return null;
        }
        return createTickerHelper(type, ModBlockEntities.GENE_SYNTHESIZER_BE.get(), GeneSynthesizerBlockEntity::serverTick);
    }
}
