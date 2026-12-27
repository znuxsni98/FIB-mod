package com.fib.fib.init.blockentity.corpse;


import com.fib.fib.gui.container.menu.corpse.Corpse1Menu;
import com.fib.fib.init.blockentity.ModBlockEntities;
import net.minecraft.nbt.Tag;
import com.fib.fib.init.block.custom.corpse.ICorpseSkinCarrier;
import com.fib.fib.init.block.custom.corpse.CorpseSkinHelper;
import com.fib.fib.init.sound.ModSounds;
import net.minecraft.sounds.SoundSource;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.NonNullList;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.world.Container;
import net.minecraft.world.ContainerHelper;
import net.minecraft.world.MenuProvider;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.entity.RandomizableContainerBlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraftforge.common.capabilities.Capability;
import net.minecraftforge.common.capabilities.ForgeCapabilities;
import net.minecraftforge.common.util.LazyOptional;
import net.minecraftforge.items.IItemHandler;
import net.minecraftforge.items.wrapper.InvWrapper;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

public class Corpse1BlockEntity extends RandomizableContainerBlockEntity implements MenuProvider, ICorpseSkinCarrier {
    private final int size = 27;
    private NonNullList<ItemStack> items = NonNullList.withSize(size, ItemStack.EMPTY);
    private final LazyOptional<IItemHandler> lazyItemHandler = LazyOptional.of(() -> new InvWrapper(this));


    public Corpse1BlockEntity(BlockPos pPos, BlockState pBlockState) {
        super(ModBlockEntities.CORPSE1_BE.get(), pPos, pBlockState);
    }


    @Override
    public @NotNull Component getDisplayName() {return Component.translatable("be.title.corpse1");}

    @Override
    protected @NotNull Component getDefaultName() {return Component.translatable("be.title.corpse1");}


    @Override
    protected @NotNull NonNullList<ItemStack> getItems() {
        return this.items;
    }

    @Override
    protected void setItems(@NotNull NonNullList<ItemStack> pItems) {
        this.items = pItems;
    }

    @Override
    public <T> @NotNull LazyOptional<T> getCapability(@NotNull Capability<T> cap, @Nullable Direction side) {
        if (!this.remove && cap == ForgeCapabilities.ITEM_HANDLER) {
            return lazyItemHandler.cast();
        }
        return super.getCapability(cap, side);
    }

    @Override
    public void invalidateCaps() {
        super.invalidateCaps();
        lazyItemHandler.invalidate();
    }

    @Override
    public void startOpen(@NotNull Player player) {
        super.startOpen(player);
        this.unpackLootTable(player);
        if (!player.isSpectator() && level != null && !level.isClientSide) {
            level.playSound(null, worldPosition, ModSounds.CORPSE_LOOT_OPEN.get(), SoundSource.BLOCKS,
                    0.65F, level.getRandom().nextFloat() * 0.22F + 0.88F);
        }
    }

    @Override
    public void stopOpen(@NotNull Player player) {
        super.stopOpen(player);
        if (!player.isSpectator() && level != null && !level.isClientSide) {
            level.playSound(null, worldPosition, ModSounds.CORPSE_LOOT_CLOSE.get(), SoundSource.BLOCKS,
                    0.6F, level.getRandom().nextFloat() * 0.20F + 0.88F);
        }
    }

    @Override
    protected void saveAdditional(@NotNull CompoundTag nbt) {
        super.saveAdditional(nbt);
        if (this.corpseSkinRolled) {
            nbt.putBoolean(CorpseSkinHelper.SKIN_ROLLED_TAG, true);
        }
        if (this.explicitCorpseSkin != null) {
            nbt.putInt(CorpseSkinHelper.CUSTOM_SKIN_TAG, this.explicitCorpseSkin);
        }

        if (!this.trySaveLootTable(nbt)) {
            ContainerHelper.saveAllItems(nbt, this.items);
        }
    }

    @Override
    public void load(@NotNull CompoundTag nbt) {
        super.load(nbt);
        this.corpseSkinRolled = nbt.getBoolean(CorpseSkinHelper.SKIN_ROLLED_TAG);
        if (nbt.contains(CorpseSkinHelper.CUSTOM_SKIN_TAG, Tag.TAG_ANY_NUMERIC)) {
            int val = nbt.getInt(CorpseSkinHelper.CUSTOM_SKIN_TAG);
            this.explicitCorpseSkin = (val >= 0 && val < CorpseSkinHelper.SKIN_COUNT) ? val : null;
        } else {
            this.explicitCorpseSkin = null;
        }

        this.items = NonNullList.withSize(this.getContainerSize(), ItemStack.EMPTY);
        if (!this.tryLoadLootTable(nbt)) {
            ContainerHelper.loadAllItems(nbt, this.items);
        }
    }

    @Override
    protected @NotNull AbstractContainerMenu createMenu(int id, @NotNull Inventory playerInventory) {
        return new Corpse1Menu(id, playerInventory, getInventory());
    }

    @Override
    public @Nullable AbstractContainerMenu createMenu(int id, @NotNull Inventory playerInventory, @NotNull Player player) {
        return this.createMenu(id, playerInventory);
    }

    public Container getInventory() {
        return this;
    }


    @Override
    public int getContainerSize() {
        return size;
    }

    private boolean corpseSkinRolled = false;
    @Nullable
    private Integer explicitCorpseSkin = null;

    @Override
    public boolean isCorpseSkinRolled() {
        return this.corpseSkinRolled;
    }

    @Override
    public void markCorpseSkinRolled(boolean markDirty) {
        if (!this.corpseSkinRolled) {
            this.corpseSkinRolled = true;
            if (markDirty) {
                this.setChanged();
            }
        }
    }

    @Override
    @Nullable
    public Integer getExplicitCorpseSkin() {
        return this.explicitCorpseSkin;
    }

    @Override
    public void onLoad() {
        super.onLoad();
        if (this.level != null && !this.level.isClientSide) {
            CorpseSkinHelper.scheduleAutoRollIfNeeded(this.level, this.worldPosition, this.getBlockState(), this);
        }
    }
}
