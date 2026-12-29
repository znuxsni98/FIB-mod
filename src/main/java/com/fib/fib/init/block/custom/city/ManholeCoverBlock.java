package com.fib.fib.init.block.custom.city;

import com.fib.fib.init.block.base.SimpleShapeBlock;
import net.minecraft.core.BlockPos;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.state.properties.BooleanProperty;
import net.minecraft.world.level.pathfinder.PathComputationType;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.phys.shapes.VoxelShape;
import org.jetbrains.annotations.NotNull;

/**
 * 下水道井盖（可开启式重型垂直舱门）：
 * 右键或红石信号可掀开/盖合井盖，掀开后取消碰撞箱允许上下竖井梯子。
 */
public class ManholeCoverBlock extends SimpleShapeBlock {

    public static final BooleanProperty OPEN = BlockStateProperties.OPEN;
    // blockstate 中 open=true 对 y=[0..1], z=[1..15] 施加 x:90 绕块心旋转，
    // 旋转后实体位于 x=[1..15], y=[1..15], z=[15..16]（南侧边缘）
    private static final VoxelShape OPEN_SHAPE = Block.box(1, 1, 14.5, 15, 15, 16);

    public ManholeCoverBlock(Properties properties, VoxelShape closedShape) {
        super(properties, closedShape);
        this.registerDefaultState(this.stateDefinition.any().setValue(OPEN, false));
    }

    @Override
    protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
        builder.add(OPEN);
    }

    @Override
    public @NotNull VoxelShape getShape(@NotNull BlockState state, @NotNull BlockGetter level,
                                        @NotNull BlockPos pos, @NotNull CollisionContext ctx) {
        return state.getValue(OPEN) ? OPEN_SHAPE : super.getShape(state, level, pos, ctx);
    }

    @Override
    public @NotNull VoxelShape getCollisionShape(@NotNull BlockState state, @NotNull BlockGetter level,
                                                 @NotNull BlockPos pos, @NotNull CollisionContext ctx) {
        return state.getValue(OPEN) ? Shapes.empty() : super.getShape(state, level, pos, ctx);
    }

    @Override
    public boolean isPathfindable(@NotNull BlockState state, @NotNull BlockGetter level,
                                  @NotNull BlockPos pos, @NotNull PathComputationType type) {
        return state.getValue(OPEN);
    }

    @Override
    public @NotNull InteractionResult use(@NotNull BlockState state, @NotNull Level level, @NotNull BlockPos pos,
                                          @NotNull Player player, @NotNull InteractionHand hand,
                                          @NotNull BlockHitResult hit) {
        if (level.isClientSide) {
            return InteractionResult.SUCCESS;
        }
        boolean nextOpen = !state.getValue(OPEN);
        level.setBlock(pos, state.setValue(OPEN, nextOpen), Block.UPDATE_ALL);
        level.playSound(null, pos,
                nextOpen ? SoundEvents.IRON_TRAPDOOR_OPEN : SoundEvents.IRON_TRAPDOOR_CLOSE,
                SoundSource.BLOCKS, 0.7F, 0.9F);
        return InteractionResult.CONSUME;
    }

    @Override
    public void neighborChanged(@NotNull BlockState state, @NotNull Level level, @NotNull BlockPos pos,
                                @NotNull Block neighborBlock, @NotNull BlockPos neighborPos, boolean movedByPiston) {
        super.neighborChanged(state, level, pos, neighborBlock, neighborPos, movedByPiston);
        if (!level.isClientSide) {
            boolean powered = level.hasNeighborSignal(pos);
            if (powered != state.getValue(OPEN)) {
                level.setBlock(pos, state.setValue(OPEN, powered), Block.UPDATE_ALL);
                level.playSound(null, pos,
                        powered ? SoundEvents.IRON_TRAPDOOR_OPEN : SoundEvents.IRON_TRAPDOOR_CLOSE,
                        SoundSource.BLOCKS, 0.7F, 0.9F);
            }
        }
    }
}
