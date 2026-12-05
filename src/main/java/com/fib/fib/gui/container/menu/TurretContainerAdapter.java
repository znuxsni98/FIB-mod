package com.fib.fib.gui.container.menu;

import com.fib.fib.init.entity.custom.ModularTurretEntity;
import net.minecraft.world.Container;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraftforge.items.ItemStackHandler;

/**
 * 把炮塔的 {@link ItemStackHandler} 包成原版 {@link Container}。
 *
 * <p>原版 {@code AbstractContainerMenu} 只认 {@link Container}，而炮塔用的是
 * Forge 的 {@code ItemStackHandler}，所以需要这一层适配。</p>
 */
public class TurretContainerAdapter implements Container {

    private final ModularTurretEntity turret;
    private final ItemStackHandler handler;

    public TurretContainerAdapter(ModularTurretEntity turret) {
        this.turret = turret;
        this.handler = turret.getInventory();
    }

    @Override
    public int getContainerSize() {
        return this.handler.getSlots();
    }

    @Override
    public boolean isEmpty() {
        for (int i = 0; i < getContainerSize(); i++) {
            if (!this.handler.getStackInSlot(i).isEmpty()) {
                return false;
            }
        }
        return true;
    }

    @Override
    public ItemStack getItem(int slot) {
        return this.handler.getStackInSlot(slot);
    }

    @Override
    public ItemStack removeItem(int slot, int amount) {
        ItemStack extracted = this.handler.extractItem(slot, amount, false);
        return extracted;
    }

    @Override
    public ItemStack removeItemNoUpdate(int slot) {
        ItemStack stack = this.handler.getStackInSlot(slot);
        this.handler.setStackInSlot(slot, ItemStack.EMPTY);
        return stack;
    }

    @Override
    public void setItem(int slot, ItemStack stack) {
        this.handler.setStackInSlot(slot, stack);
    }

    @Override
    public void setChanged() {
        // ItemStackHandler 自己会通知，这里无需额外动作
    }

    @Override
    public boolean stillValid(Player player) {
        return !this.turret.isRemoved()
                && player.distanceToSqr(this.turret) <= 64.0D;
    }

    @Override
    public void clearContent() {
        for (int i = 0; i < getContainerSize(); i++) {
            this.handler.setStackInSlot(i, ItemStack.EMPTY);
        }
    }
}
