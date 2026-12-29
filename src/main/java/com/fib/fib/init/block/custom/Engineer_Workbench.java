package com.fib.fib.init.block.custom;

import com.fib.fib.init.block.base.DoubleWorkbenchBlock;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.stats.Stats;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.MenuProvider;
import net.minecraft.world.SimpleMenuProvider;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.ContainerLevelAccess;
import net.minecraft.world.inventory.CraftingMenu;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.BlockHitResult;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/**
 * 工程师工作台（横向双格多方块）：
 * 右键任意一格即可打开 3×3 工业合成台界面。
 */
public class Engineer_Workbench extends DoubleWorkbenchBlock {

    private static final Component CONTAINER_TITLE = Component.translatable("block.fib_mod.engineer_workbench");

    public Engineer_Workbench(Properties properties) {
        super(properties,
                Block.box(0, 0, 0, 16, 16, 16),
                Block.box(0, 0, 0, 16, 16, 16));
    }

    @Override
    public @NotNull InteractionResult use(@NotNull BlockState state, @NotNull Level level, @NotNull BlockPos pos,
                                          @NotNull Player player, @NotNull InteractionHand hand,
                                          @NotNull BlockHitResult hit) {
        if (level.isClientSide) {
            return InteractionResult.SUCCESS;
        }
        player.openMenu(state.getMenuProvider(level, pos));
        player.awardStat(Stats.INTERACT_WITH_CRAFTING_TABLE);
        return InteractionResult.CONSUME;
    }

    @Override
    public @Nullable MenuProvider getMenuProvider(@NotNull BlockState state, @NotNull Level level, @NotNull BlockPos pos) {
        return new SimpleMenuProvider((containerId, inventory, player) ->
                new CraftingMenu(containerId, inventory, ContainerLevelAccess.create(level, pos)) {
                    @Override
                    public boolean stillValid(@NotNull Player p) {
                        return stillValid(ContainerLevelAccess.create(level, pos), p, Engineer_Workbench.this);
                    }
                }, CONTAINER_TITLE);
    }
}
