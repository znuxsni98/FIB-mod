package com.fib.fib.init.block.custom.city;

import com.fib.fib.init.block.base.HorizontalModelBlock;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.LevelAccessor;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.state.properties.BooleanProperty;
import net.minecraft.world.phys.shapes.VoxelShape;

/**
 * 医院病床隔帘方块。
 *
 * <p>在 {@link HorizontalModelBlock} 水平四向朝向的基础上增加 {@link #UP} 属性：
 * 当上方也堆叠有同款隔帘时，隐藏下层顶部滑轨并将帘布无缝延伸至整格顶部。</p>
 */
public class HospitalCurtainBlock extends HorizontalModelBlock {

    /** 上方是否也连接着同款隔帘（true 时隐藏顶部滑轨，上下无缝拼接）。 */
    public static final BooleanProperty UP = BlockStateProperties.UP;

    public HospitalCurtainBlock(Properties properties, VoxelShape northShape) {
        super(properties, northShape, true);
        this.registerDefaultState(this.defaultBlockState().setValue(UP, false));
    }

    @Override
    protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
        super.createBlockStateDefinition(builder);
        builder.add(UP);
    }

    @Override
    public BlockState getStateForPlacement(BlockPlaceContext context) {
        BlockState state = super.getStateForPlacement(context);
        if (state == null) {
            return null;
        }
        boolean hasUp = context.getLevel().getBlockState(context.getClickedPos().above()).is(this);
        return state.setValue(UP, hasUp);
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
