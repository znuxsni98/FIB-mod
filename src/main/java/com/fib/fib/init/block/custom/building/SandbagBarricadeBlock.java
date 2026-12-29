package com.fib.fib.init.block.custom.building;

import com.fib.fib.init.block.base.HorizontalModelBlock;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.IntegerProperty;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.VoxelShape;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/**
 * 战术沙袋掩体（支持无缝堆叠）：
 * <ul>
 *     <li>1 层（8px 半高）：齐膝/蹲姿射击掩体；手持沙袋再次点击可直接叠高至 2 层（16px 满格）。</li>
 *     <li>2 层（16px 满格）：与上方沙袋无缝贴合垒墙，不再出现悬空缝隙；破坏时按层数全额返还。</li>
 *     <li>高抗爆（36.0F）并提供 60% 坠落缓冲减伤。</li>
 * </ul>
 */
public class SandbagBarricadeBlock extends HorizontalModelBlock {

    public static final IntegerProperty LAYERS = IntegerProperty.create("layers", 1, 2);

    private static final VoxelShape LOW_NS = Block.box(0, 0, 2, 16, 8, 14);
    private static final VoxelShape LOW_EW = Block.box(2, 0, 0, 14, 8, 16);
    private static final VoxelShape FULL_NS = Block.box(0, 0, 2, 16, 16, 14);
    private static final VoxelShape FULL_EW = Block.box(2, 0, 0, 14, 16, 16);

    public SandbagBarricadeBlock(Properties properties, VoxelShape northShape, boolean rotateFromNorth) {
        super(properties, northShape, rotateFromNorth);
        this.registerDefaultState(this.defaultBlockState().setValue(LAYERS, 1));
    }

    @Override
    protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
        super.createBlockStateDefinition(builder);
        builder.add(LAYERS);
    }

    @Override
    public boolean canBeReplaced(@NotNull BlockState state, @NotNull BlockPlaceContext ctx) {
        if (state.getValue(LAYERS) < 2 && ctx.getItemInHand().is(this.asItem())) {
            if (ctx.replacingClickedOnBlock()) {
                return ctx.getClickedFace() == Direction.UP || !ctx.isSecondaryUseActive();
            }
            return true;
        }
        return false;
    }

    @Override
    public @Nullable BlockState getStateForPlacement(@NotNull BlockPlaceContext ctx) {
        BlockState existing = ctx.getLevel().getBlockState(ctx.getClickedPos());
        if (existing.is(this)) {
            int nextLayers = Math.min(2, existing.getValue(LAYERS) + 1);
            return existing.setValue(LAYERS, nextLayers);
        }
        BlockState base = super.getStateForPlacement(ctx);
        return base != null ? base.setValue(LAYERS, 1) : null;
    }

    @Override
    public @NotNull VoxelShape getShape(@NotNull BlockState state, @NotNull BlockGetter level,
                                        @NotNull BlockPos pos, @NotNull CollisionContext ctx) {
        Direction facing = state.getValue(FACING);
        boolean ew = facing == Direction.EAST || facing == Direction.WEST;
        if (state.getValue(LAYERS) >= 2) {
            return ew ? FULL_EW : FULL_NS;
        }
        return ew ? LOW_EW : LOW_NS;
    }

    @Override
    public void fallOn(@NotNull Level level, @NotNull BlockState state, @NotNull BlockPos pos,
                       @NotNull Entity entity, float fallDistance) {
        entity.causeFallDamage(fallDistance, 0.4F, level.damageSources().fall());
    }
}
