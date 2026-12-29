package com.fib.fib.init.block.custom.city;

import com.fib.fib.init.block.base.HorizontalModelBlock;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.LevelAccessor;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.state.properties.BooleanProperty;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.VoxelShape;
import org.jetbrains.annotations.NotNull;

/**
 * 医院病床隔帘方块：
 * <ul>
 *     <li>保留 {@link #UP} 垂直接缝拼接属性，上下无缝延长。</li>
 *     <li>新增 {@link #OPEN} 拉合状态：右键可拉起/放下隔帘，并自动联动上下相邻隔帘同步拉合。</li>
 * </ul>
 */
public class HospitalCurtainBlock extends HorizontalModelBlock {

    /** 上方是否也连接着同款隔帘（true 时隐藏顶部滑轨，上下无缝拼接）。 */
    public static final BooleanProperty UP = BlockStateProperties.UP;
    /** 隔帘是否已拉开（true 时收束至一侧 3px 宽度）。 */
    public static final BooleanProperty OPEN = BlockStateProperties.OPEN;

    private static final VoxelShape OPEN_N = Block.box(0, 0, 7, 3, 16, 9);
    private static final VoxelShape OPEN_S = rotateNorthShape(OPEN_N, Direction.SOUTH);
    private static final VoxelShape OPEN_W = rotateNorthShape(OPEN_N, Direction.WEST);
    private static final VoxelShape OPEN_E = rotateNorthShape(OPEN_N, Direction.EAST);

    public HospitalCurtainBlock(Properties properties, VoxelShape northShape) {
        super(properties, northShape, true);
        this.registerDefaultState(this.defaultBlockState().setValue(UP, false).setValue(OPEN, false));
    }

    @Override
    protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
        super.createBlockStateDefinition(builder);
        builder.add(UP, OPEN);
    }

    @Override
    public @NotNull VoxelShape getShape(@NotNull BlockState state, @NotNull BlockGetter level,
                                        @NotNull BlockPos pos, @NotNull CollisionContext ctx) {
        if (state.getValue(OPEN)) {
            return switch (state.getValue(FACING)) {
                case SOUTH -> OPEN_S;
                case WEST -> OPEN_W;
                case EAST -> OPEN_E;
                default -> OPEN_N;
            };
        }
        return super.getShape(state, level, pos, ctx);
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
        // 同步上下相连的同朝向隔帘（最多 4 格高）
        Direction facing = state.getValue(FACING);
        for (int dy = -3; dy <= 3; dy++) {
            if (dy == 0) {
                continue;
            }
            BlockPos adj = pos.above(dy);
            BlockState adjState = level.getBlockState(adj);
            if (adjState.is(this) && adjState.getValue(FACING) == facing && adjState.getValue(OPEN) != nextOpen) {
                level.setBlock(adj, adjState.setValue(OPEN, nextOpen), Block.UPDATE_ALL);
            }
        }
        level.playSound(null, pos, SoundEvents.WOOL_PLACE, SoundSource.BLOCKS, 0.55F, nextOpen ? 1.25F : 0.9F);
        return InteractionResult.CONSUME;
    }

    @Override
    public BlockState getStateForPlacement(BlockPlaceContext context) {
        BlockState state = super.getStateForPlacement(context);
        if (state == null) {
            return null;
        }
        boolean hasUp = context.getLevel().getBlockState(context.getClickedPos().above()).is(this);
        return state.setValue(UP, hasUp).setValue(OPEN, false);
    }

    @Override
    public BlockState updateShape(BlockState state, Direction facing, BlockState facingState,
                                  LevelAccessor level, BlockPos currentPos, BlockPos facingPos) {
        if (facing == Direction.UP) {
            return state.setValue(UP, facingState.is(this));
        }
        return super.updateShape(state, facing, facingState, level, currentPos, facingPos);
    }
}
