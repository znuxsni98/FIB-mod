package com.fib.fib.init.block.custom.building;

import com.fib.fib.init.block.base.HorizontalModelBlock;
import net.minecraft.core.BlockPos;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.shapes.VoxelShape;
import org.jetbrains.annotations.NotNull;

/**
 * 战术沙袋掩体：
 * <ul>
 *     <li>12px 齐腰射击掩体高度，高抗爆（36.0F）可吸收手雷与爆炸冲击。</li>
 *     <li>踩踏坠落时提供 60% 缓冲减伤，适合哨塔与战壕防御工事。</li>
 * </ul>
 */
public class SandbagBarricadeBlock extends HorizontalModelBlock {

    public SandbagBarricadeBlock(Properties properties, VoxelShape northShape, boolean rotateFromNorth) {
        super(properties, northShape, rotateFromNorth);
    }

    @Override
    public void fallOn(@NotNull Level level, @NotNull BlockState state, @NotNull BlockPos pos,
                       @NotNull Entity entity, float fallDistance) {
        entity.causeFallDamage(fallDistance, 0.4F, level.damageSources().fall());
    }
}
