package com.fib.fib.init.block.custom.city;

import com.fib.fib.init.block.base.HorizontalModelBlock;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.VoxelShape;
import org.jetbrains.annotations.NotNull;

/**
 * 重型水泥防撞墩（反翻越战术掩体）：
 * <ul>
 *     <li>视觉轮廓保持 14px 高，方便玩家架枪射击与保持视野。</li>
 *     <li>实体碰撞箱抬高至 24px（1.5 格），阻止常规感染体/丧尸直接跳过路障。</li>
 * </ul>
 */
public class ConcreteBarrierBlock extends HorizontalModelBlock {

    private static final VoxelShape COLLISION_NS = Block.box(0, 0, 2, 16, 24, 14);
    private static final VoxelShape COLLISION_EW = Block.box(2, 0, 0, 14, 24, 16);

    public ConcreteBarrierBlock(Properties properties, VoxelShape northShape, boolean rotateFromNorth) {
        super(properties, northShape, rotateFromNorth);
    }

    @Override
    public @NotNull VoxelShape getCollisionShape(@NotNull BlockState state, @NotNull BlockGetter level,
                                                 @NotNull BlockPos pos, @NotNull CollisionContext ctx) {
        Direction facing = state.getValue(FACING);
        return (facing == Direction.EAST || facing == Direction.WEST) ? COLLISION_EW : COLLISION_NS;
    }
}
