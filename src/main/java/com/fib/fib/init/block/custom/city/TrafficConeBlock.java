package com.fib.fib.init.block.custom.city;

import com.fib.fib.init.block.base.SimpleShapeBlock;
import net.minecraft.core.BlockPos;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Equipable;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.shapes.VoxelShape;
import org.jetbrains.annotations.NotNull;

/**
 * 警示路锥方块：
 * <ul>
 *     <li>实现 {@link Equipable}，可直接装备到头盔槽位作为末日彩蛋头饰。</li>
 *     <li>空手潜行右键可快速收起路锥入背包，方便道路清理与布障。</li>
 * </ul>
 */
public class TrafficConeBlock extends SimpleShapeBlock implements Equipable {

    public TrafficConeBlock(Properties properties, VoxelShape shape) {
        super(properties, shape);
    }

    @Override
    public @NotNull EquipmentSlot getEquipmentSlot() {
        return EquipmentSlot.HEAD;
    }

    @Override
    public @NotNull InteractionResult use(@NotNull BlockState state, @NotNull Level level, @NotNull BlockPos pos,
                                          @NotNull Player player, @NotNull InteractionHand hand,
                                          @NotNull BlockHitResult hit) {
        if (player.isShiftKeyDown() && player.getItemInHand(hand).isEmpty()) {
            if (!level.isClientSide) {
                level.removeBlock(pos, false);
                if (!player.getAbilities().instabuild) {
                    ItemStack drop = new ItemStack(this.asItem());
                    if (!player.getInventory().add(drop)) {
                        player.drop(drop, false);
                    }
                }
                level.playSound(null, pos, SoundEvents.ITEM_PICKUP, SoundSource.BLOCKS, 0.5F, 1.1F);
            }
            return InteractionResult.sidedSuccess(level.isClientSide);
        }
        return InteractionResult.PASS;
    }
}
