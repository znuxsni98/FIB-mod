package com.fib.fib.init.block.custom;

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
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.FaceAttachedHorizontalDirectionalBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.AttachFace;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.state.properties.BooleanProperty;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.VoxelShape;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/**
 * 旋转警示灯方块。
 * <p>
 * 继承 {@link FaceAttachedHorizontalDirectionalBlock} 支持地面 ({@code floor})、墙面 ({@code wall})、
 * 天花板 ({@code ceiling}) 三种附着面及水平四向朝向，并具备 {@code lit} 亮灭状态，
 * 支持右键手动切换及红石信号控制。
 */
public class Rotating_Warning_Light extends FaceAttachedHorizontalDirectionalBlock {

    public static final BooleanProperty LIT = BlockStateProperties.LIT;

    private static final VoxelShape SHAPE_FLOOR = Block.box(4, 0, 4, 12, 10.5, 12);
    private static final VoxelShape SHAPE_CEILING = Block.box(4, 5.5, 4, 12, 16, 12);
    private static final VoxelShape SHAPE_WALL_NORTH = Block.box(4, 4, 5.5, 12, 12, 16);
    private static final VoxelShape SHAPE_WALL_SOUTH = Block.box(4, 4, 0, 12, 12, 10.5);
    private static final VoxelShape SHAPE_WALL_WEST = Block.box(5.5, 4, 4, 16, 12, 12);
    private static final VoxelShape SHAPE_WALL_EAST = Block.box(0, 4, 4, 10.5, 12, 12);

    public Rotating_Warning_Light(Properties pProperties) {
        super(pProperties);
        this.registerDefaultState(this.defaultBlockState()
                .setValue(FACE, AttachFace.FLOOR)
                .setValue(FACING, Direction.NORTH)
                .setValue(LIT, false));
    }

    @Override
    public @NotNull VoxelShape getShape(@NotNull BlockState pState, @NotNull BlockGetter pLevel,
                                        @NotNull BlockPos pPos, @NotNull CollisionContext pContext) {
        return switch (pState.getValue(FACE)) {
            case FLOOR -> SHAPE_FLOOR;
            case CEILING -> SHAPE_CEILING;
            case WALL -> switch (pState.getValue(FACING)) {
                case SOUTH -> SHAPE_WALL_SOUTH;
                case WEST -> SHAPE_WALL_WEST;
                case EAST -> SHAPE_WALL_EAST;
                default -> SHAPE_WALL_NORTH;
            };
        };
    }

    @Override
    public @Nullable BlockState getStateForPlacement(@NotNull BlockPlaceContext pContext) {
        BlockState placed = super.getStateForPlacement(pContext);
        if (placed == null) {
            return null;
        }
        return placed.setValue(LIT, pContext.getLevel().hasNeighborSignal(pContext.getClickedPos()));
    }

    @Override
    public @NotNull InteractionResult use(@NotNull BlockState state, @NotNull Level level, @NotNull BlockPos pos,
                                          @NotNull Player player, @NotNull InteractionHand hand, @NotNull BlockHitResult hit) {
        if (level.isClientSide) {
            return InteractionResult.SUCCESS;
        }
        boolean nextLit = !state.getValue(LIT);
        level.setBlock(pos, state.setValue(LIT, nextLit), Block.UPDATE_ALL);
        level.playSound(null, pos, SoundEvents.LEVER_CLICK, SoundSource.BLOCKS, 0.4F, nextLit ? 0.6F : 0.5F);
        return InteractionResult.CONSUME;
    }

    @Override
    public void neighborChanged(@NotNull BlockState state, @NotNull Level level, @NotNull BlockPos pos,
                                @NotNull Block neighborBlock, @NotNull BlockPos neighborPos, boolean movedByPiston) {
        if (!level.isClientSide) {
            boolean powered = level.hasNeighborSignal(pos);
            if (powered != state.getValue(LIT)) {
                level.setBlock(pos, state.setValue(LIT, powered), Block.UPDATE_ALL);
            }
        }
    }

    @Override
    protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> pBuilder) {
        pBuilder.add(FACE, FACING, LIT);
    }
}
