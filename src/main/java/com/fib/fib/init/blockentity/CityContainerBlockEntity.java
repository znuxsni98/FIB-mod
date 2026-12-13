package com.fib.fib.init.blockentity;

import com.fib.fib.init.ModBlockEntities;
import net.minecraft.nbt.Tag;
import com.fib.fib.init.block.custom.corpse.ICorpseSkinCarrier;
import com.fib.fib.init.block.custom.corpse.CorpseSkinHelper;
import com.fib.fib.init.block.custom.corpse.CorpseContainerBlock;
import com.fib.fib.init.sound.ModSounds;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.NonNullList;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.ContainerHelper;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.inventory.ChestMenu;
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

/**
 * 城市建筑通用储物容器方块实体（供废铁垃圾斗、双门铁皮储物柜等复用）。
 * <p>
 * 继承 {@link RandomizableContainerBlockEntity}，原生支持战利品表与 {@code fibloot} 填充，
 * 复用原版 27 格 {@link ChestMenu#threeRows} 界面并暴露 {@link ForgeCapabilities#ITEM_HANDLER} 能力。
 */
public class CityContainerBlockEntity extends RandomizableContainerBlockEntity implements ICorpseSkinCarrier {
    public static final int CONTAINER_SIZE = 27;

    private NonNullList<ItemStack> items = NonNullList.withSize(CONTAINER_SIZE, ItemStack.EMPTY);
    private final LazyOptional<IItemHandler> itemHandler = LazyOptional.of(() -> new InvWrapper(this));

    public CityContainerBlockEntity(BlockPos pos, BlockState state) {
        super(ModBlockEntities.CITY_CONTAINER_BE.get(), pos, state);
    }

    @Override
    protected @NotNull Component getDefaultName() {
        return getBlockState().getBlock().getName();
    }

    @Override
    protected @NotNull NonNullList<ItemStack> getItems() {
        return this.items;
    }

    @Override
    protected void setItems(@NotNull NonNullList<ItemStack> items) {
        this.items = items;
    }

    @Override
    public int getContainerSize() {
        return CONTAINER_SIZE;
    }

    @Override
    protected @NotNull AbstractContainerMenu createMenu(int containerId, @NotNull Inventory playerInventory) {
        return ChestMenu.threeRows(containerId, playerInventory, this);
    }

    @Override
    public void startOpen(@NotNull Player player) {
        super.startOpen(player);
        if (!player.isSpectator() && level != null && !level.isClientSide) {
            if (getBlockState().getBlock() instanceof CorpseContainerBlock) {
                level.playSound(null, worldPosition, ModSounds.CORPSE_LOOT_OPEN.get(), SoundSource.BLOCKS,
                        0.65F, level.getRandom().nextFloat() * 0.22F + 0.88F);
            } else {
                level.playSound(null, worldPosition, SoundEvents.BARREL_OPEN, SoundSource.BLOCKS,
                        0.5F, level.getRandom().nextFloat() * 0.1F + 0.9F);
            }
        }
    }

    @Override
    public void stopOpen(@NotNull Player player) {
        super.stopOpen(player);
        if (!player.isSpectator() && level != null && !level.isClientSide) {
            if (getBlockState().getBlock() instanceof CorpseContainerBlock) {
                level.playSound(null, worldPosition, ModSounds.CORPSE_LOOT_CLOSE.get(), SoundSource.BLOCKS,
                        0.6F, level.getRandom().nextFloat() * 0.20F + 0.88F);
            } else {
                level.playSound(null, worldPosition, SoundEvents.BARREL_CLOSE, SoundSource.BLOCKS,
                        0.5F, level.getRandom().nextFloat() * 0.1F + 0.9F);
            }
        }
    }

    @Override
    protected void saveAdditional(@NotNull CompoundTag tag) {
        super.saveAdditional(tag);
        if (this.corpseSkinRolled) {
            tag.putBoolean(CorpseSkinHelper.SKIN_ROLLED_TAG, true);
        }
        if (this.explicitCorpseSkin != null) {
            tag.putInt(CorpseSkinHelper.CUSTOM_SKIN_TAG, this.explicitCorpseSkin);
        }
        if (!this.trySaveLootTable(tag)) {
            ContainerHelper.saveAllItems(tag, this.items);
        }
    }

    @Override
    public void load(@NotNull CompoundTag tag) {
        super.load(tag);
        this.corpseSkinRolled = tag.getBoolean(CorpseSkinHelper.SKIN_ROLLED_TAG);
        if (tag.contains(CorpseSkinHelper.CUSTOM_SKIN_TAG, Tag.TAG_ANY_NUMERIC)) {
            int val = tag.getInt(CorpseSkinHelper.CUSTOM_SKIN_TAG);
            this.explicitCorpseSkin = (val >= 0 && val < CorpseSkinHelper.SKIN_COUNT) ? val : null;
        } else {
            this.explicitCorpseSkin = null;
        }
        this.items = NonNullList.withSize(this.getContainerSize(), ItemStack.EMPTY);
        if (!this.tryLoadLootTable(tag)) {
            ContainerHelper.loadAllItems(tag, this.items);
        }
    }

    @Override
    public <T> @NotNull LazyOptional<T> getCapability(@NotNull Capability<T> cap, @Nullable Direction side) {
        if (!this.remove && cap == ForgeCapabilities.ITEM_HANDLER) {
            return itemHandler.cast();
        }
        return super.getCapability(cap, side);
    }

    @Override
    public void invalidateCaps() {
        super.invalidateCaps();
        itemHandler.invalidate();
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
