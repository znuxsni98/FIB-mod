package com.fib.fib.gui.container.menu.genetics;

import com.fib.fib.init.block.ModBlocks;
import com.fib.fib.init.blockentity.genetics.ScientistLabBlockEntity;
import com.fib.fib.init.menu.ModMenuTypes;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.inventory.ContainerLevelAccess;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraftforge.items.SlotItemHandler;

/**
 * 科学家实验平台（基因分析仪）容器菜单。
 */
public class ScientistLabMenu extends AbstractContainerMenu {

    public final ScientistLabBlockEntity blockEntity;
    private final Level level;

    public ScientistLabMenu(int containerId, Inventory inv, FriendlyByteBuf extraData) {
        this(containerId, inv, inv.player.level().getBlockEntity(extraData.readBlockPos()));
    }

    public ScientistLabMenu(int containerId, Inventory inv, BlockEntity entity) {
        super(ModMenuTypes.SCIENTIST_LAB_MENU.get(), containerId);
        this.blockEntity = (ScientistLabBlockEntity) entity;
        this.level = inv.player.level();

        addPlayerInventory(inv);
        addPlayerHotbar(inv);

        var handler = this.blockEntity.getItemHandler();
        // 左侧血液/基因样本检测六边形槽位
        this.addSlot(new SlotItemHandler(handler, ScientistLabBlockEntity.SLOT_SAMPLE, 20, 30));
    }

    public ItemStack getAnalyzedSample() {
        return this.slots.get(36).getItem();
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
            if (!moveItemStackTo(sourceStack, 36, 37, false)) {
                return ItemStack.EMPTY;
            }
        } else if (index == 36) {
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
                player, ModBlocks.SCIENTISTS_EXPERIMENTAL_PLATFORM.get());
    }

    private void addPlayerInventory(Inventory inv) {
        for (int row = 0; row < 3; row++) {
            for (int col = 0; col < 9; col++) {
                this.addSlot(new Slot(inv, col + row * 9 + 9, 32 + col * 18, 132 + row * 18));
            }
        }
    }

    private void addPlayerHotbar(Inventory inv) {
        for (int col = 0; col < 9; col++) {
            this.addSlot(new Slot(inv, col, 32 + col * 18, 190));
        }
    }
}
