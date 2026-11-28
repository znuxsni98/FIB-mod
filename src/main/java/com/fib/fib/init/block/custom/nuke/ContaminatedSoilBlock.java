package com.fib.fib.init.block.custom.nuke;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;

/**
 * 污染土（Contaminated Soil）。
 *
 * <p>核爆的两种结果都会产出它：</p>
 * <ul>
 *   <li><b>热辐射瞬间</b>：爆心周围的表层草方块被烧成污染土</li>
 *   <li><b>辐射尘长期</b>：辐射区内的草方块/泥土随时间被同化</li>
 * </ul>
 *
 * <p>行为：</p>
 * <ul>
 *   <li>没有随机生长、不能种东西</li>
 *   <li>向四个水平方向 + 下方<b>缓慢扩散</b>，把相邻的可同化土壤变成污染土</li>
 *   <li>上方被不透明方块压住时有小概率退化成泥土，避免留下浮空的死土</li>
 * </ul>
 */
public class ContaminatedSoilBlock extends Block {

    /** 每次随机 tick 向邻居扩散的概率（1/N）。 */
    private static final int SPREAD_CHANCE = 6;
    /** 被压住后退化成泥土的概率（1/N）。 */
    private static final int DECAY_CHANCE = 8;

    public ContaminatedSoilBlock(Properties properties) {
        super(properties);
    }

    @Override
    public boolean isRandomlyTicking(BlockState state) {
        return true;
    }

    @Override
    public void randomTick(BlockState state, ServerLevel level, BlockPos pos, RandomSource random) {
        // 1) 被压住 -> 缓慢退化成泥土
        BlockPos above = pos.above();
        BlockState aboveState = level.getBlockState(above);
        if (aboveState.canOcclude() && aboveState.isSolidRender(level, above)
                && random.nextInt(DECAY_CHANCE) == 0) {
            level.setBlock(pos, Blocks.DIRT.defaultBlockState(), 3);
            return;
        }

        // 2) 向四周扩散
        if (random.nextInt(SPREAD_CHANCE) != 0) {
            return;
        }
        for (Direction dir : Direction.values()) {
            BlockPos target = pos.relative(dir);
            if (!level.isLoaded(target)) {
                continue;
            }
            if (isContaminable(level.getBlockState(target))) {
                level.setBlock(target, defaultBlockState(), 2);
            }
        }
    }

    /** 哪些方块会被同化成污染土。 */
    public static boolean isContaminable(BlockState state) {
        Block block = state.getBlock();
        return block == Blocks.GRASS_BLOCK || block == Blocks.DIRT
                || block == Blocks.COARSE_DIRT || block == Blocks.ROOTED_DIRT
                || block == Blocks.PODZOL || block == Blocks.MYCELIUM
                || block == Blocks.DIRT_PATH || block == Blocks.FARMLAND;
    }
}