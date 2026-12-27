package com.fib.fib.gui.container.menu.genetics;

import com.fib.fib.init.block.ModBlocks;
import com.fib.fib.init.blockentity.genetics.GeneSynthesizerBlockEntity;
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
 * 基因重组催化仪容器菜单。
 */
public class GeneSynthesizerMenu extends AbstractContainerMenu {

    public final GeneSynthesizerBlockEntity blockEntity;
    private final Level level;
    private final ContainerData data;

    public GeneSynthesizerMenu(int containerId, Inventory inv, FriendlyByteBuf extraData) {
        this(containerId, inv, inv.player.level().getBlockEntity(extraData.readBlockPos()), new SimpleContainerData(4));
    }

    public GeneSynthesizerMenu(int containerId, Inventory inv, BlockEntity entity, ContainerData data) {
        super(ModMenuTypes.GENE_SYNTHESIZER_MENU.get(), containerId);
        this.blockEntity = (GeneSynthesizerBlockEntity) entity;
        this.level = inv.player.level();
        this.data = data;

        addPlayerInventory(inv);
        addPlayerHotbar(inv);

        var handler = this.blockEntity.getItemHandler();
        this.addSlot(new SlotItemHandler(handler, GeneSynthesizerBlockEntity.SLOT_FRAG_0, 34, 22));
        this.addSlot(new SlotItemHandler(handler, GeneSynthesizerBlockEntity.SLOT_FRAG_1, 56, 22));
        this.addSlot(new SlotItemHandler(handler, GeneSynthesizerBlockEntity.SLOT_FRAG_2, 78, 22));
        this.addSlot(new SlotItemHandler(handler, GeneSynthesizerBlockEntity.SLOT_CATALYST, 56, 48));
        this.addSlot(new SlotItemHandler(handler, GeneSynthesizerBlockEntity.SLOT_OUTPUT, 134, 34) {
            @Override
            public boolean mayPlace(ItemStack stack) {
                return false;
            }
        });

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
            if (!moveItemStackTo(sourceStack, 36, 40, false)) return ItemStack.EMPTY;
        } else if (index < 41) {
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
                player, ModBlocks.GENE_SYNTHESIZER.get());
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
