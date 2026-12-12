package com.fib.fib.gui.container.menu;

import com.fib.fib.init.entity.custom.AbstractTurretEntity;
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

    private final AbstractTurretEntity turret;
    private final ItemStackHandler handler;

    public TurretContainerAdapter(AbstractTurretEntity turret) {
        this.turret = turret;
        this.handler = turret.getInventory();
    }

    /** 关联的炮塔实体（GUI 设置面板需要读它）。 */
    public AbstractTurretEntity getTurret() {
        return this.turret;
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

    /**
     * 容器的单格上限。
     *
     * <p>{@link Container} 默认返回 64。弹药格的上限由
     * {@code AbstractTurretEntity.AMMO_STACK_LIMIT}（128）决定，
     * 这里必须同步，否则 {@code Slot} 在合并物品时仍按 64 截断。</p>
     */
    @Override
    public int getMaxStackSize() {
        return Math.max(64, AbstractTurretEntity.AMMO_STACK_LIMIT);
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
