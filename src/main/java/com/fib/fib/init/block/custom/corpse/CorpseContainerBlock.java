package com.fib.fib.init.block.custom.corpse;

import com.fib.fib.init.block.custom.city.CityContainerBlock;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.shapes.VoxelShape;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.util.List;

/**
 * 通用多皮肤尸体容器方块（供 corpse_3 ~ corpse_6 使用，支持 27 格战利品与 24 套随机/指定玩家皮肤）。
 */
public class CorpseContainerBlock extends CityContainerBlock {

    public CorpseContainerBlock(Properties properties, VoxelShape northShape, boolean rotateFromNorth) {
        super(properties, northShape, rotateFromNorth);
        this.registerDefaultState(this.defaultBlockState().setValue(CorpseSkinHelper.SKIN, 0));
    }

    @Override
    protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
        super.createBlockStateDefinition(builder);
        builder.add(CorpseSkinHelper.SKIN);
    }

    @Nullable
    @Override
    public BlockState getStateForPlacement(@NotNull BlockPlaceContext context) {
        BlockState base = super.getStateForPlacement(context);
        if (base == null) return null;
        int skin = CorpseSkinHelper.resolvePlacementSkin(context.getItemInHand(), context.getLevel().getRandom());
        return base.setValue(CorpseSkinHelper.SKIN, skin);
    }

    @Override
    public ItemStack getCloneItemStack(BlockState state, HitResult target, BlockGetter level, BlockPos pos, Player player) {
        return CorpseSkinHelper.applySkinToStack(super.getCloneItemStack(state, target, level, pos, player), state);
    }

    @Override
    public void appendHoverText(@NotNull ItemStack stack, @Nullable BlockGetter level,
                                @NotNull List<Component> tooltip, @NotNull TooltipFlag flag) {
        super.appendHoverText(stack, level, tooltip, flag);
        CorpseSkinHelper.appendSkinTooltip(stack, tooltip, flag.isAdvanced());
    }
}
