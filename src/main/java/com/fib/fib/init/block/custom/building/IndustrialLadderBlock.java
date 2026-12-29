package com.fib.fib.init.block.custom.building;

import net.minecraft.core.BlockPos;
import net.minecraft.world.level.LevelReader;
import net.minecraft.world.level.block.LadderBlock;
import net.minecraft.world.level.block.state.BlockState;
import org.jetbrains.annotations.NotNull;

/**
 * 工业防滑钢梯：
 * 除了贴墙放置外，只要正上方或正下方连接同款钢梯即可自承重悬空延展，
 * 专为巨构竖井、导弹发射井与反应堆检修通道设计。
 */
public class IndustrialLadderBlock extends LadderBlock {

    public IndustrialLadderBlock(Properties properties) {
        super(properties);
    }

    @Override
    public boolean canSurvive(@NotNull BlockState state, @NotNull LevelReader level, @NotNull BlockPos pos) {
        if (super.canSurvive(state, level, pos)) {
            return true;
        }
        BlockState above = level.getBlockState(pos.above());
        BlockState below = level.getBlockState(pos.below());
        return above.is(this) || below.is(this);
    }
}
