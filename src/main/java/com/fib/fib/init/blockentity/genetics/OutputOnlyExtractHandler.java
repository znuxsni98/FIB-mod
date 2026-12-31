package com.fib.fib.init.blockentity.genetics;

import net.minecraft.world.item.ItemStack;
import net.minecraftforge.items.IItemHandler;
import org.jetbrains.annotations.NotNull;

/**
 * 基因工作方块外部自动化包装器：
 * 允许漏斗/管道按 {@link IItemHandler#isItemValid} 向输入槽位投入物品，但仅允许从指定输出槽位抽取，防止误抽未处理原料或蓝图。
 */
public final class OutputOnlyExtractHandler implements IItemHandler {

    private final IItemHandler delegate;
    private final int[] outputSlots;

    public OutputOnlyExtractHandler(IItemHandler delegate, int... outputSlots) {
        this.delegate = delegate;
        this.outputSlots = outputSlots;
    }

    private boolean isOutputSlot(int slot) {
        for (int s : outputSlots) {
            if (s == slot) {
                return true;
            }
        }
        return false;
    }

    @Override
    public int getSlots() {
        return delegate.getSlots();
    }

    @Override
    public @NotNull ItemStack getStackInSlot(int slot) {
        return delegate.getStackInSlot(slot);
    }

    @Override
    public @NotNull ItemStack insertItem(int slot, @NotNull ItemStack stack, boolean simulate) {
        if (isOutputSlot(slot)) {
            return stack;
        }
        return delegate.insertItem(slot, stack, simulate);
    }

    @Override
    public @NotNull ItemStack extractItem(int slot, int amount, boolean simulate) {
        if (!isOutputSlot(slot)) {
            return ItemStack.EMPTY;
        }
        return delegate.extractItem(slot, amount, simulate);
    }

    @Override
    public int getSlotLimit(int slot) {
        return delegate.getSlotLimit(slot);
    }

    @Override
    public boolean isItemValid(int slot, @NotNull ItemStack stack) {
        return !isOutputSlot(slot) && delegate.isItemValid(slot, stack);
    }
}
