package com.fib.fib.gui.container.menu;

import com.fib.fib.init.menu.ModMenuTypes;
import com.fib.fib.init.block.ModBlocks;
import com.fib.fib.init.blockentity.CryoBombBlockEntity;
import net.minecraft.core.BlockPos;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.inventory.ContainerData;
import net.minecraft.world.inventory.ContainerLevelAccess;
import net.minecraft.world.inventory.SimpleContainerData;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.entity.BlockEntity;

/**
 * 冰冻炸弹战术控制终端容器菜单（纯控制界面，无物品槽，通过 ContainerData 实时同步倒计时与状态）。
 */
public class CryoBombMenu extends AbstractContainerMenu {

    public final BlockPos blockPos;
    private final ContainerLevelAccess access;
    private final ContainerData data;

    public CryoBombMenu(int id, Inventory inv, FriendlyByteBuf buf) {
        this(id, inv, buf.readBlockPos());
    }

    private CryoBombMenu(int id, Inventory inv, BlockPos pos) {
        this(id, inv, inv.player.level().getBlockEntity(pos),
                new SimpleContainerData(CryoBombBlockEntity.DATA_COUNT), pos);
    }

    public CryoBombMenu(int id, Inventory inv, BlockEntity be, ContainerData data) {
        this(id, inv, be, data, be != null ? be.getBlockPos() : BlockPos.ZERO);
    }

    private CryoBombMenu(int id, Inventory inv, BlockEntity be, ContainerData data, BlockPos pos) {
        super(ModMenuTypes.CRYO_BOMB_MENU.get(), id);
        this.blockPos = pos;
        this.access = be != null && be.getLevel() != null
                ? ContainerLevelAccess.create(be.getLevel(), pos)
                : ContainerLevelAccess.NULL;
        this.data = data;
        this.addDataSlots(data);
    }

    public int getCountdownSeconds() {
        return data.get(CryoBombBlockEntity.DATA_COUNTDOWN_SECONDS);
    }

    public boolean isArmed() {
        return data.get(CryoBombBlockEntity.DATA_ARMED) != 0;
    }

    public int getRemainingTicks() {
        return data.get(CryoBombBlockEntity.DATA_REMAINING_TICKS);
    }

    public boolean isRedstoneEnabled() {
        return data.get(CryoBombBlockEntity.DATA_REDSTONE_ENABLED) != 0;
    }

    @Override
    public ItemStack quickMoveStack(Player player, int index) {
        return ItemStack.EMPTY;
    }

    @Override
    public boolean stillValid(Player player) {
        return stillValid(access, player, ModBlocks.CRYO_BOMB.get());
    }
}
