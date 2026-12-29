package com.fib.fib.init.block.custom.city;

import net.minecraft.core.BlockPos;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.IronBarsBlock;
import net.minecraft.world.level.block.state.BlockState;
import org.jetbrains.annotations.NotNull;

/**
 * 办公隔断板（吸音软包隔断墙）：
 * <ul>
 *     <li>保留 {@link IronBarsBlock} 自动连接特性。</li>
 *     <li>软包材质提供 50% 摔落缓冲减伤，且不阻挡室内天光扩散。</li>
 * </ul>
 */
public class OfficeCubicleWallBlock extends IronBarsBlock {

    public OfficeCubicleWallBlock(Properties properties) {
        super(properties);
    }

    @Override
    public void fallOn(@NotNull Level level, @NotNull BlockState state, @NotNull BlockPos pos,
                       @NotNull Entity entity, float fallDistance) {
        entity.causeFallDamage(fallDistance, 0.5F, level.damageSources().fall());
    }

    @Override
    public boolean propagatesSkylightDown(@NotNull BlockState state, @NotNull BlockGetter level, @NotNull BlockPos pos) {
        return true;
    }
}
