package com.fib.fib.gui.container.menu.genetics;

import com.fib.fib.init.block.ModBlocks;
import com.fib.fib.init.blockentity.genetics.GeneSplicerBlockEntity;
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
 * 基因重组台容器菜单（紧凑 176×206 布局：左上样本 A 主链 + 右上替换供体槽 + 底部双输出槽）。
 */
public class GeneSplicerMenu extends AbstractContainerMenu {

    public final GeneSplicerBlockEntity blockEntity;
    private final Level level;
    private final ContainerData data;

    public GeneSplicerMenu(int containerId, Inventory inv, FriendlyByteBuf extraData) {
        this(containerId, inv, inv.player.level().getBlockEntity(extraData.readBlockPos()), new SimpleContainerData(5));
    }

    public GeneSplicerMenu(int containerId, Inventory inv, BlockEntity entity, ContainerData data) {
        super(ModMenuTypes.GENE_SPLICER_MENU.get(), containerId);
        this.blockEntity = (GeneSplicerBlockEntity) entity;
        this.level = inv.player.level();
        this.data = data;

        addPlayerInventory(inv);
        addPlayerHotbar(inv);

        var handler = this.blockEntity.getItemHandler();
        // 左上：样本 A 主链；右上：替换供体槽（基因碎片或供体样本）
        this.addSlot(new SlotItemHandler(handler, GeneSplicerBlockEntity.SLOT_INPUT, 18, 22));
        this.addSlot(new SlotItemHandler(handler, GeneSplicerBlockEntity.SLOT_INPUT_B, 146, 22));
        // 中下右侧：自动净化/拆解输出槽
        this.addSlot(new SlotItemHandler(handler, GeneSplicerBlockEntity.SLOT_OUT_1, 126, 100) {
            @Override
            public boolean mayPlace(ItemStack stack) {
                return false;
            }
        });
        this.addSlot(new SlotItemHandler(handler, GeneSplicerBlockEntity.SLOT_OUT_2, 148, 100) {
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
    public int getMode() { return data.get(4); }

    public ItemStack getSampleA() {
        return this.slots.get(36).getItem();
    }

    public ItemStack getSampleB() {
        return this.slots.get(37).getItem();
    }

    @Override
    public ItemStack quickMoveStack(Player player, int index) {
        Slot sourceSlot = slots.get(index);
        if (sourceSlot == null || !sourceSlot.hasItem()) {
            return ItemStack.EMPTY;
        }
        ItemStack sourceStack = sourceSlot.getItem();
        ItemStack copy = sourceStack.copy();

        if (index < 36) {
            if (!moveItemStackTo(sourceStack, 36, 38, false)) {
                return ItemStack.EMPTY;
            }
        } else if (index < 40) {
            if (!moveItemStackTo(sourceStack, 0, 36, false)) {
                return ItemStack.EMPTY;
            }
        } else {
            return ItemStack.EMPTY;
        }

        if (sourceStack.isEmpty()) {
            sourceSlot.set(ItemStack.EMPTY);
        } else {
            sourceSlot.setChanged();
        }
        sourceSlot.onTake(player, sourceStack);
        return copy;
    }

    @Override
    public boolean stillValid(Player player) {
        return stillValid(ContainerLevelAccess.create(level, blockEntity.getBlockPos()),
                player, ModBlocks.GENE_SPLICER.get());
    }

    private void addPlayerInventory(Inventory inv) {
        for (int row = 0; row < 3; row++) {
            for (int col = 0; col < 9; col++) {
                this.addSlot(new Slot(inv, col + row * 9 + 9, 8 + col * 18, 124 + row * 18));
            }
        }
    }

    private void addPlayerHotbar(Inventory inv) {
        for (int col = 0; col < 9; col++) {
            this.addSlot(new Slot(inv, col, 8 + col * 18, 182));
        }
    }
}
