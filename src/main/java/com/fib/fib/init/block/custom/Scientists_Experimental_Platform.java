package com.fib.fib.init.block.custom;

import com.fib.fib.init.block.base.DoubleWorkbenchBlock;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.stats.Stats;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.MenuProvider;
import net.minecraft.world.SimpleMenuProvider;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.food.FoodProperties;
import net.minecraft.world.inventory.ContainerLevelAccess;
import net.minecraft.world.inventory.CraftingMenu;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.BlockHitResult;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/**
 * 科学家实验平台（横向双格多方块）：
 * <ul>
 *     <li>右键打开 3×3 实验合成工作台。</li>
 *     <li>潜行 + 手持物品右键：快速检测物品耐久、营养值或堆叠属性并输出实验报告。</li>
 * </ul>
 */
public class Scientists_Experimental_Platform extends DoubleWorkbenchBlock {

    private static final Component CONTAINER_TITLE = Component.translatable("block.fib_mod.scientists_experimental_platform");

    public Scientists_Experimental_Platform(Properties properties) {
        super(properties,
                Block.box(0, 0, 0, 16, 16, 16),
                Block.box(0, 0, 0, 16, 16, 16));
    }

    @Override
    public @NotNull InteractionResult use(@NotNull BlockState state, @NotNull Level level, @NotNull BlockPos pos,
                                          @NotNull Player player, @NotNull InteractionHand hand,
                                          @NotNull BlockHitResult hit) {
        if (player.isShiftKeyDown()) {
            ItemStack held = player.getItemInHand(hand);
            if (!held.isEmpty()) {
                if (!level.isClientSide) {
                    FoodProperties food = held.getFoodProperties(player);
                    if (food != null) {
                        player.displayClientMessage(Component.translatable(
                                "message.fib_mod.lab_platform.scan_food",
                                held.getHoverName(), food.getNutrition(),
                                String.format("%.1f", food.getSaturationModifier() * food.getNutrition() * 2.0F)), true);
                    } else if (held.isDamageableItem()) {
                        int remaining = held.getMaxDamage() - held.getDamageValue();
                        player.displayClientMessage(Component.translatable(
                                "message.fib_mod.lab_platform.scan_durability",
                                held.getHoverName(), remaining, held.getMaxDamage()), true);
                    } else {
                        player.displayClientMessage(Component.translatable(
                                "message.fib_mod.lab_platform.scan_item",
                                held.getHoverName(), held.getMaxStackSize()), true);
                    }
                    level.playSound(null, pos, SoundEvents.UI_BUTTON_CLICK.value(), SoundSource.BLOCKS, 0.45F, 1.35F);
                }
                return InteractionResult.sidedSuccess(level.isClientSide);
            }
        }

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
                        return stillValid(ContainerLevelAccess.create(level, pos), p, Scientists_Experimental_Platform.this);
                    }
                }, CONTAINER_TITLE);
    }
}
