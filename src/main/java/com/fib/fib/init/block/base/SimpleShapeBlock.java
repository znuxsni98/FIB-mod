package com.fib.fib.init.block.base;

import net.minecraft.core.BlockPos;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.VoxelShape;
import org.jetbrains.annotations.NotNull;

/**
 * 无方向自定义碰撞箱方块基类。
 * <p>
 * 适用于无朝向属性、但需要非满格 {@link VoxelShape} 的装饰或功能方块（如路锥、井盖、石台）。
 */
public class SimpleShapeBlock extends Block {
    private final VoxelShape shape;

    /**
     * @param properties 方块属性
     * @param shape      统一碰撞箱
     */
    public SimpleShapeBlock(Properties properties, VoxelShape shape) {
        super(properties);
        this.shape = shape;
    }

    @Override
    public @NotNull VoxelShape getShape(@NotNull BlockState state, @NotNull BlockGetter level,
                                        @NotNull BlockPos pos, @NotNull CollisionContext ctx) {
        return shape;
    }
}
