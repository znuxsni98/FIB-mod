package com.fib.fib.init.block.custom;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.LevelAccessor;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.IronBarsBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.state.properties.BooleanProperty;

/**
 * 铁丝网围栏方块。
 *
 * <p>继承原版 {@link IronBarsBlock}（底层为 {@code CrossCollisionBlock}），
 * 自动处理 {@code north/east/south/west/waterlogged} 四向连接与 24px 高防翻越碰撞箱；
 * 额外增加 {@link #UP} 属性用于上下堆叠时隐藏下层铁丝网刺并无缝延伸网格与立柱。</p>
 */
public class Chain_Link_Fence extends IronBarsBlock {

    /** 上方是否也连接着同款铁丝网（true 时隐藏顶部铁丝刺并上下无缝衔接）。 */
    public static final BooleanProperty UP = BlockStateProperties.UP;

    public Chain_Link_Fence(Properties pProperties) {
        super(pProperties);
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
        BlockState updated = super.updateShape(state, facing, facingState, level, currentPos, facingPos);
        if (facing == Direction.UP) {
            return updated.setValue(UP, facingState.is(this));
        }
        return updated;
    }
}
