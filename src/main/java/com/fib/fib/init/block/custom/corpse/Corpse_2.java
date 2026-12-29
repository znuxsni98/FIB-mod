package com.fib.fib.init.block.custom.corpse;

import com.fib.fib.init.blockentity.corpse.Corpse2BlockEntity;
import net.minecraft.core.BlockPos;
import net.minecraft.world.Containers;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.shapes.BooleanOp;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.phys.shapes.VoxelShape;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/**
 * 尸体姿势 2（旧版兼容薄壳）：
 * 统一继承 {@link CorpseContainerBlock} 复用所有皮肤、朝向、提示与 1-tick 自动抽取逻辑，
 * 仅保留 {@link Corpse2BlockEntity} 绑定以确保 100% 兼容旧存档容器数据。
 */
public class Corpse_2 extends CorpseContainerBlock {

    public static final VoxelShape SHAPE_S = Shapes.join(Block.box(1, 0, 4, 15, 4, 14), Block.box(1, 0, 0, 15, 8.25, 16), BooleanOp.OR);
    public static final VoxelShape SHAPE_W = Shapes.join(Block.box(2, 0, 0.9375, 12, 4, 14.9375), Block.box(0, 0, 1, 16, 8.25, 15), BooleanOp.OR);
    public static final VoxelShape SHAPE_E = Shapes.join(Block.box(4, 0, 0.9375, 14, 4, 14.9375), Block.box(0, 0, 1, 16, 8.25, 15), BooleanOp.OR);
    public static final VoxelShape SHAPE_N = Shapes.join(Block.box(1, 0, 2, 15, 4, 12), Block.box(1, 0, 0, 15, 8.25, 16), BooleanOp.OR);

    public Corpse_2(Properties pProperties) {
        super(pProperties, SHAPE_N, false);
    }

    @Override
    public @NotNull VoxelShape getShape(@NotNull BlockState pState, @NotNull BlockGetter pLevel,
                                        @NotNull BlockPos pPos, @NotNull CollisionContext pContext) {
        return switch (pState.getValue(FACING)) {
            case SOUTH -> SHAPE_S;
            case WEST -> SHAPE_W;
            case EAST -> SHAPE_E;
            default -> SHAPE_N;
        };
    }

    @Nullable
    @Override
    public BlockEntity newBlockEntity(@NotNull BlockPos blockPos, @NotNull BlockState blockState) {
        return new Corpse2BlockEntity(blockPos, blockState);
    }

    @Override
    public @NotNull InteractionResult use(@NotNull BlockState state, @NotNull Level level, @NotNull BlockPos pos,
                                          @NotNull Player player, @NotNull InteractionHand hand,
                                          @NotNull BlockHitResult hit) {
        if (!level.isClientSide()) {
            BlockEntity entity = level.getBlockEntity(pos);
            if (entity instanceof Corpse2BlockEntity corpseBe) {
                player.openMenu(corpseBe);
            } else {
                throw new IllegalStateException("Missing Corpse2BlockEntity!");
            }
        }
        return InteractionResult.sidedSuccess(level.isClientSide());
    }

    @Override
    public void onRemove(BlockState state, @NotNull Level level, @NotNull BlockPos pos,
                         BlockState newState, boolean isMoving) {
        if (state.getBlock() != newState.getBlock()) {
            BlockEntity blockEntity = level.getBlockEntity(pos);
            if (blockEntity instanceof Corpse2BlockEntity corpseBe) {
                Containers.dropContents(level, pos, corpseBe.getInventory());
            }
            level.removeBlockEntity(pos);
        }
    }
}
