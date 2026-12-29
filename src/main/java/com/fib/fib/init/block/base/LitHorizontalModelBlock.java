package com.fib.fib.init.block.base;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.state.properties.BooleanProperty;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.shapes.VoxelShape;
import org.jetbrains.annotations.NotNull;

/**
 * 带开关亮灭状态 ({@code lit}) 的水平四向装饰方块基类。
 * <p>
 * 继承 {@link HorizontalModelBlock} 的朝向与四向碰撞箱自动旋转能力，
 * 支持玩家右键切换 {@code LIT} 状态与红石信号联动控制（如壁挂暖气片、幸存者商店灯箱）。
 */
public class LitHorizontalModelBlock extends HorizontalModelBlock {
    public static final BooleanProperty LIT = BlockStateProperties.LIT;

    /**
     * @param properties      方块属性
     * @param northShape      北向基准碰撞箱
     * @param rotateFromNorth 是否自动旋转生成四向碰撞箱
     * @param defaultLit      默认是否点亮
     */
    public LitHorizontalModelBlock(Properties properties, VoxelShape northShape,
                                   boolean rotateFromNorth, boolean defaultLit) {
        super(properties, northShape, rotateFromNorth);
        this.registerDefaultState(this.defaultBlockState()
                .setValue(FACING, Direction.NORTH)
                .setValue(LIT, defaultLit));
    }

    @Override
    protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
        super.createBlockStateDefinition(builder);
        builder.add(LIT);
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
        super.neighborChanged(state, level, pos, neighborBlock, neighborPos, movedByPiston);
        if (!level.isClientSide) {
            boolean powered = level.hasNeighborSignal(pos);
            if (powered != state.getValue(LIT)) {
                level.setBlock(pos, state.setValue(LIT, powered), Block.UPDATE_CLIENTS);
            }
        }
    }
}
