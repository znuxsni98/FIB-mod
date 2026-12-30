package com.fib.fib.init.block.custom;

import com.fib.fib.genetics.runtime.GeneRuntimeHandler;
import com.fib.fib.init.block.base.DoubleWorkbenchBlock;
import com.fib.fib.init.blockentity.genetics.ScientistLabBlockEntity;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.Containers;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.SimpleContainer;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.food.FoodProperties;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.EntityBlock;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraftforge.network.NetworkHooks;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/**
 * 科学家实验平台（基因检测分析终端，横向双格多方块）：
 * <ul>
 *     <li>右键打开基因检测分析终端，支持放入血液/基因样本分析，或在空槽下实时扫描玩家自身已植入的基因强化、排异值、代谢负荷与达尔文适应进度。</li>
 *     <li>潜行 + 手持物品右键：快速检测物品耐久、营养值或堆叠属性并输出实验报告。</li>
 * </ul>
 */
public class Scientists_Experimental_Platform extends DoubleWorkbenchBlock implements EntityBlock {

    public Scientists_Experimental_Platform(Properties properties) {
        super(properties,
                Block.box(0, 0, 0, 16, 16, 16),
                Block.box(0, 0, 0, 16, 16, 16));
    }

    private static BlockPos getMasterPos(BlockState state, BlockPos pos) {
        if (state.getValue(PART) == WorkbenchPart.RIGHT) {
            Direction facing = state.getValue(FACING);
            return pos.relative(facing.getCounterClockWise());
        }
        return pos;
    }

    @Override
    public @Nullable BlockEntity newBlockEntity(@NotNull BlockPos pos, @NotNull BlockState state) {
        return state.getValue(PART) == WorkbenchPart.LEFT ? new ScientistLabBlockEntity(pos, state) : null;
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

        if (!level.isClientSide && player instanceof ServerPlayer serverPlayer) {
            BlockPos masterPos = getMasterPos(state, pos);
            BlockEntity be = level.getBlockEntity(masterPos);
            if (be instanceof ScientistLabBlockEntity labBe) {
                // 打开前主动同步一次玩家最新基因与达尔文适应数据到客户端
                GeneRuntimeHandler.syncToClient(serverPlayer);
                NetworkHooks.openScreen(serverPlayer, labBe, masterPos);
            }
        }
        return InteractionResult.sidedSuccess(level.isClientSide);
    }

    @Override
    public void onRemove(@NotNull BlockState state, @NotNull Level level, @NotNull BlockPos pos,
                         @NotNull BlockState newState, boolean isMoving) {
        if (!state.is(newState.getBlock()) && state.getValue(PART) == WorkbenchPart.LEFT) {
            BlockEntity be = level.getBlockEntity(pos);
            if (be instanceof ScientistLabBlockEntity labBe) {
                var handler = labBe.getItemHandler();
                SimpleContainer inv = new SimpleContainer(handler.getSlots());
                for (int i = 0; i < handler.getSlots(); i++) {
                    inv.setItem(i, handler.getStackInSlot(i));
                }
                Containers.dropContents(level, pos, inv);
            }
        }
        super.onRemove(state, level, pos, newState, isMoving);
    }
}
