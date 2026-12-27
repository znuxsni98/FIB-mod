package com.fib.fib.init.block.custom;

import com.fib.fib.init.blockentity.RTGBlockEntity;
import com.fib.fib.init.blockentity.ModBlockEntities;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.BaseEntityBlock;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Mirror;
import net.minecraft.world.level.block.RenderShape;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.entity.BlockEntityTicker;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.state.properties.BooleanProperty;
import net.minecraft.world.level.block.state.properties.DirectionProperty;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.VoxelShape;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/**
 * RTG 同位素热发电机方块。
 * <p>
 * 具备六向朝向 ({@code facing}) 与工作发光状态 ({@code lit})，
 * 绑定 {@link RTGBlockEntity} 根据环境温度持续发电，并向<b>模型底部</b>输出能量。
 */
public class RTG extends BaseEntityBlock {

    /** 六向朝向：up / down / north / south / east / west。 */
    public static final DirectionProperty FACING = BlockStateProperties.FACING;
    public static final BooleanProperty LIT = BlockStateProperties.LIT;

    /**
     * 各朝向的碰撞/选中箱。
     * <p>
     * 模型是竖直建模的（底座在 y=0~2.5，顶盖在 y=14~15.5），{@code FACING} 指向顶盖方向，
     * 也就是模型的 +Y；底座贴在 FACING 的反面，机体沿 FACING 方向伸出 15.5 格。
     * <p>
     * 所以每个朝向的箱子都按「贴在反面、伸出 15.5 格」推导，不能共用一个竖直箱：
     * 贴墙/吊顶放置时模型会被 x:90 / x:180 倾倒，若选中框仍竖直就会和模型错位。
     */
    private static final VoxelShape[] SHAPES = new VoxelShape[6];

    static {
        SHAPES[Direction.DOWN.ordinal()] = Block.box(1, 0.5, 1, 15, 16, 15);
        SHAPES[Direction.UP.ordinal()] = Block.box(1, 0, 1, 15, 15.5, 15);
        SHAPES[Direction.NORTH.ordinal()] = Block.box(1, 1, 0.5, 15, 15, 16);
        SHAPES[Direction.SOUTH.ordinal()] = Block.box(1, 1, 0, 15, 15, 15.5);
        SHAPES[Direction.WEST.ordinal()] = Block.box(0.5, 1, 1, 16, 15, 15);
        SHAPES[Direction.EAST.ordinal()] = Block.box(0, 1, 1, 15.5, 15, 15);
    }

    public RTG(Properties pProperties) {
        super(pProperties);
        this.registerDefaultState(this.defaultBlockState()
                .setValue(FACING, Direction.NORTH)
                .setValue(LIT, false));
    }

    @Override
    public @NotNull VoxelShape getShape(@NotNull BlockState pState, @NotNull BlockGetter pLevel,
                                        @NotNull BlockPos pPos, @NotNull CollisionContext pContext) {
        return SHAPES[pState.getValue(FACING).ordinal()];
    }

    @Override
    public @NotNull BlockState rotate(BlockState pState, Rotation pRotation) {
        return pState.setValue(FACING, pRotation.rotate(pState.getValue(FACING)));
    }

    @Override
    public @NotNull BlockState mirror(BlockState pState, Mirror pMirror) {
        return pState.rotate(pMirror.getRotation(pState.getValue(FACING)));
    }

    @Override
    public @Nullable BlockState getStateForPlacement(BlockPlaceContext pContext) {
        // 6 向：取玩家放置时点击的面作为朝向
        return this.defaultBlockState().setValue(FACING, pContext.getClickedFace());
    }

    @Override
    protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> pBuilder) {
        pBuilder.add(FACING, LIT);
    }

    @Nullable
    @Override
    public BlockEntity newBlockEntity(@NotNull BlockPos pos, @NotNull BlockState state) {
        return new RTGBlockEntity(pos, state);
    }

    @Nullable
    @Override
    public <T extends BlockEntity> BlockEntityTicker<T> getTicker(
            Level level, @NotNull BlockState state, @NotNull BlockEntityType<T> type) {
        if (level.isClientSide()) return null;
        return createTickerHelper(type, ModBlockEntities.RTG_BE.get(),
                (lvl, pos, st, be) -> be.serverTick());
    }

    @Override
    public @NotNull RenderShape getRenderShape(@NotNull BlockState pState) {
        return RenderShape.MODEL;
    }
}
