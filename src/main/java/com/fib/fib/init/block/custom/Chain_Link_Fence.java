package com.fib.fib.init.block.custom;

import net.minecraft.core.BlockPos;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.IronBarsBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.NotNull;

/**
 * 工业铁丝网围栏（带刺防线）：
 * <ul>
 *     <li>保留 {@link IronBarsBlock} 四向自动连接形态。</li>
 *     <li>非潜行生物触碰或踩踏铁丝网时受到减速与 1.0 点铁丝刮伤（潜行可安全翻越/维修）。</li>
 * </ul>
 */
public class Chain_Link_Fence extends IronBarsBlock {

    public Chain_Link_Fence(Properties pProperties) {
        super(pProperties);
    }

    @Override
    public void entityInside(@NotNull BlockState state, @NotNull Level level, @NotNull BlockPos pos, @NotNull Entity entity) {
        if (entity instanceof LivingEntity living && !living.isShiftKeyDown()) {
            living.makeStuckInBlock(state, new Vec3(0.7D, 0.85D, 0.7D));
            if (!level.isClientSide && (entity.xOld != entity.getX() || entity.zOld != entity.getZ())) {
                double dx = Math.abs(entity.getX() - entity.xOld);
                double dz = Math.abs(entity.getZ() - entity.zOld);
                if (dx >= 0.003D || dz >= 0.003D) {
                    living.hurt(level.damageSources().cactus(), 1.0F);
                }
            }
        }
        super.entityInside(state, level, pos, entity);
    }

    @Override
    public void stepOn(@NotNull Level level, @NotNull BlockPos pos, @NotNull BlockState state, @NotNull Entity entity) {
        if (!level.isClientSide && entity instanceof LivingEntity living && !living.isShiftKeyDown()) {
            if (level.getGameTime() % 10 == 0) {
                living.hurt(level.damageSources().cactus(), 1.0F);
            }
        }
        super.stepOn(level, pos, state, entity);
    }
}
