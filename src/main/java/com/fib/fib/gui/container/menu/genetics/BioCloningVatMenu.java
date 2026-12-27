package com.fib.fib.gui.container.menu.genetics;

import com.fib.fib.init.block.ModBlocks;
import com.fib.fib.init.blockentity.genetics.BioCloningVatBlockEntity;
import com.fib.fib.init.menu.ModMenuTypes;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.inventory.ContainerData;
import net.minecraft.world.inventory.ContainerLevelAccess;
import net.minecraft.world.inventory.SimpleContainerData;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraftforge.items.SlotItemHandler;

/**
 * 生物克隆舱容器菜单。
 */
public class BioCloningVatMenu extends AbstractContainerMenu {

    public final BioCloningVatBlockEntity blockEntity;
    private final Level level;
    private final ContainerData data;

    public BioCloningVatMenu(int containerId, Inventory inv, FriendlyByteBuf extraData) {
        this(containerId, inv, inv.player.level().getBlockEntity(extraData.readBlockPos()), new SimpleContainerData(4));
    }

    public BioCloningVatMenu(int containerId, Inventory inv, BlockEntity entity, ContainerData data) {
        super(ModMenuTypes.BIO_CLONING_VAT_MENU.get(), containerId);
        this.blockEntity = (BioCloningVatBlockEntity) entity;
        this.level = inv.player.level();
        this.data = data;

        addPlayerInventory(inv);
        addPlayerHotbar(inv);

        var handler = this.blockEntity.getItemHandler();
        this.addSlot(new SlotItemHandler(handler, BioCloningVatBlockEntity.SLOT_TEMPLATE, 44, 24));
        this.addSlot(new SlotItemHandler(handler, BioCloningVatBlockEntity.SLOT_BIOMASS, 44, 48));
        this.addSlot(new SlotItemHandler(handler, BioCloningVatBlockEntity.SLOT_EXTRA_SAMPLE, 76, 36));

        addDataSlots(data);
    }

    public int getProgress() { return data.get(0); }
    public int getMaxProgress() { return Math.max(1, data.get(1)); }
    public int getEnergy() { return data.get(2) * 10; }
    public int getMaxEnergy() { return Math.max(1, data.get(3) * 10); }

    @Override
    public ItemStack quickMoveStack(Player player, int index) {
        Slot sourceSlot = slots.get(index);
        if (sourceSlot == null || !sourceSlot.hasItem()) return ItemStack.EMPTY;
        ItemStack sourceStack = sourceSlot.getItem();
        ItemStack copy = sourceStack.copy();

        if (index < 36) {
            if (!moveItemStackTo(sourceStack, 36, 39, false)) return ItemStack.EMPTY;
        } else if (index < 39) {
            if (!moveItemStackTo(sourceStack, 0, 36, false)) return ItemStack.EMPTY;
        } else {
            return ItemStack.EMPTY;
        }

        if (sourceStack.isEmpty()) sourceSlot.set(ItemStack.EMPTY);
        else sourceSlot.setChanged();
        sourceSlot.onTake(player, sourceStack);
        return copy;
    }

    @Override
    public boolean stillValid(Player player) {
        return stillValid(ContainerLevelAccess.create(level, blockEntity.getBlockPos()),
                player, ModBlocks.BIO_CLONING_VAT.get());
    }

    private void addPlayerInventory(Inventory inv) {
        for (int row = 0; row < 3; row++) {
            for (int col = 0; col < 9; col++) {
                this.addSlot(new Slot(inv, col + row * 9 + 9, 8 + col * 18, 84 + row * 18));
            }
        }
    }

    private void addPlayerHotbar(Inventory inv) {
        for (int col = 0; col < 9; col++) {
            this.addSlot(new Slot(inv, col, 8 + col * 18, 142));
        }
    }
}
