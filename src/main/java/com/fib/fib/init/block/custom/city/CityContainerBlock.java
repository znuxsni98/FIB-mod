package com.fib.fib.init.block.custom.city;

import com.fib.fib.init.blockentity.CityContainerBlockEntity;
import com.fib.fib.init.block.base.HorizontalModelBlock;
import net.minecraft.core.BlockPos;
import net.minecraft.world.Containers;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.EntityBlock;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.shapes.VoxelShape;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/**
 * 城市建筑通用储物容器方块（废铁垃圾斗、双门铁皮储物柜等）。
 * <p>
 * 继承 {@link HorizontalModelBlock} 以支持水平四向摆放与碰撞箱旋转，
 * 绑定 {@link CityContainerBlockEntity} 提供 27 格可随机战利品化储物空间与红石比较器信号输出。
 */
public class CityContainerBlock extends HorizontalModelBlock implements EntityBlock {

    /**
     * @param properties      方块属性
     * @param northShape      北向基准碰撞箱
     * @param rotateFromNorth 是否自动旋转生成四向碰撞箱
     */
    public CityContainerBlock(Properties properties, VoxelShape northShape, boolean rotateFromNorth) {
        super(properties, northShape, rotateFromNorth);
    }

    @Nullable
    @Override
    public BlockEntity newBlockEntity(@NotNull BlockPos pos, @NotNull BlockState state) {
        return new CityContainerBlockEntity(pos, state);
    }

    @Override
    public @NotNull InteractionResult use(@NotNull BlockState state, @NotNull Level level, @NotNull BlockPos pos,
                                          @NotNull Player player, @NotNull InteractionHand hand, @NotNull BlockHitResult hit) {
        if (level.isClientSide) {
            return InteractionResult.SUCCESS;
        }
        if (level.getBlockEntity(pos) instanceof CityContainerBlockEntity container) {
            player.openMenu(container);
        }
        return InteractionResult.CONSUME;
    }

    @Override
    public void setPlacedBy(@NotNull Level level, @NotNull BlockPos pos, @NotNull BlockState state,
                            @Nullable LivingEntity placer, @NotNull ItemStack stack) {
        if (stack.hasCustomHoverName() && level.getBlockEntity(pos) instanceof CityContainerBlockEntity container) {
            container.setCustomName(stack.getHoverName());
        }
    }

    @Override
    public void onRemove(@NotNull BlockState state, @NotNull Level level, @NotNull BlockPos pos,
                         @NotNull BlockState newState, boolean isMoving) {
        if (!state.is(newState.getBlock())) {
            if (level.getBlockEntity(pos) instanceof CityContainerBlockEntity container) {
                Containers.dropContents(level, pos, container);
                level.updateNeighbourForOutputSignal(pos, this);
            }
            super.onRemove(state, level, pos, newState, isMoving);
        }
    }

    @Override
    public boolean hasAnalogOutputSignal(@NotNull BlockState state) {
        return true;
    }

    @Override
    public int getAnalogOutputSignal(@NotNull BlockState state, @NotNull Level level, @NotNull BlockPos pos) {
        return AbstractContainerMenu.getRedstoneSignalFromBlockEntity(level.getBlockEntity(pos));
    }
}
