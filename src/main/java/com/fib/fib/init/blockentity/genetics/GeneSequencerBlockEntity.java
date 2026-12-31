package com.fib.fib.init.blockentity.genetics;

import com.fib.fib.gui.container.menu.genetics.GeneSequencerMenu;
import com.fib.fib.init.block.custom.genetics.AbstractGeneMachineBlock;
import com.fib.fib.init.blockentity.ModBlockEntities;
import com.fib.fib.init.item.custom.genetics.GeneBlueprintItem;
import com.fib.fib.init.item.custom.genetics.GeneSampleItem;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.IntTag;
import net.minecraft.network.chat.Component;
import net.minecraft.world.MenuProvider;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.inventory.ContainerData;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraftforge.common.capabilities.Capability;
import net.minecraftforge.common.capabilities.ForgeCapabilities;
import net.minecraftforge.common.util.LazyOptional;
import net.minecraftforge.energy.EnergyStorage;
import net.minecraftforge.energy.IEnergyStorage;
import net.minecraftforge.items.IItemHandler;
import net.minecraftforge.items.ItemStackHandler;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import software.bernie.geckolib.animatable.GeoBlockEntity;
import software.bernie.geckolib.core.animatable.instance.AnimatableInstanceCache;
import software.bernie.geckolib.core.animation.AnimatableManager;
import software.bernie.geckolib.core.animation.AnimationController;
import software.bernie.geckolib.core.animation.RawAnimation;
import software.bernie.geckolib.util.GeckoLibUtil;

/**
 * 基因测序仪方块实体：
 * <ul>
 *   <li>槽位 0：未测序的基因样本</li>
 *   <li>槽位 1：已测序的基因样本输出</li>
 *   <li>槽位 2：可选基因蓝图槽（点击界面按钮可将已测序样本刻录到蓝图上）</li>
 * </ul>
 */
public class GeneSequencerBlockEntity extends BlockEntity implements MenuProvider, GeoBlockEntity {

    public static final int SLOT_INPUT = 0;
    public static final int SLOT_OUTPUT = 1;
    public static final int SLOT_BLUEPRINT = 2;

    public static final int MAX_ENERGY = 20000;
    public static final int ENERGY_PER_TICK = 20;
    public static final int MAX_PROGRESS = 50;

    private final ItemStackHandler itemHandler = new ItemStackHandler(3) {
        @Override
        protected void onContentsChanged(int slot) {
            setChanged();
        }

        @Override
        public boolean isItemValid(int slot, @NotNull ItemStack stack) {
            return switch (slot) {
                case SLOT_INPUT -> stack.getItem() instanceof GeneSampleItem && !GeneSampleItem.isBloodSample(stack);
                case SLOT_BLUEPRINT -> stack.getItem() instanceof GeneBlueprintItem;
                default -> false;
            };
        }
    };

    private final EnergyStorage energyStorage = new EnergyStorage(MAX_ENERGY, 400, 0) {
        @Override
        public int receiveEnergy(int maxReceive, boolean simulate) {
            int r = super.receiveEnergy(maxReceive, simulate);
            if (r > 0 && !simulate) {
                setChanged();
            }
            return r;
        }
    };

    private LazyOptional<IItemHandler> lazyItemHandler = LazyOptional.empty();
    private LazyOptional<IEnergyStorage> lazyEnergyHandler = LazyOptional.empty();

    private int progress = 0;

    protected final ContainerData data = new ContainerData() {
        @Override
        public int get(int index) {
            return switch (index) {
                case 0 -> progress;
                case 1 -> MAX_PROGRESS;
                case 2 -> energyStorage.getEnergyStored() / 10;
                case 3 -> MAX_ENERGY / 10;
                default -> 0;
            };
        }

        @Override
        public void set(int index, int value) {
            if (index == 0) {
                progress = value;
            }
        }

        @Override
        public int getCount() {
            return 4;
        }
    };

    public GeneSequencerBlockEntity(BlockPos pos, BlockState state) {
        super(ModBlockEntities.GENE_SEQUENCER_BE.get(), pos, state);
    }

    public ItemStackHandler getItemHandler() {
        return itemHandler;
    }

    public ContainerData getContainerData() {
        return data;
    }

    public static void serverTick(Level level, BlockPos pos, BlockState state, GeneSequencerBlockEntity be) {
        boolean canRun = be.canProcess();
        boolean running = false;

        if (canRun && be.energyStorage.getEnergyStored() >= ENERGY_PER_TICK) {
            int next = Math.max(0, be.energyStorage.getEnergyStored() - ENERGY_PER_TICK);
            be.energyStorage.deserializeNBT(IntTag.valueOf(next));
            be.progress++;
            running = true;
            if (be.progress >= MAX_PROGRESS) {
                be.finishProcess();
                be.progress = 0;
            }
            be.setChanged();
        } else if (be.progress > 0) {
            be.progress = Math.max(0, be.progress - 2);
            be.setChanged();
        }

        if (state.getValue(AbstractGeneMachineBlock.LIT) != running) {
            level.setBlock(pos, state.setValue(AbstractGeneMachineBlock.LIT, running), 3);
        }
    }

    private boolean canProcess() {
        ItemStack input = itemHandler.getStackInSlot(SLOT_INPUT);
        if (input.isEmpty() || !(input.getItem() instanceof GeneSampleItem)) {
            return false;
        }
        if (GeneSampleItem.isIdentified(input)) {
            return false;
        }
        return itemHandler.getStackInSlot(SLOT_OUTPUT).isEmpty();
    }

    private void finishProcess() {
        ItemStack input = itemHandler.getStackInSlot(SLOT_INPUT);
        ItemStack decoded = input.copy();
        decoded.setCount(1);
        GeneSampleItem.setIdentified(decoded, true);
        itemHandler.setStackInSlot(SLOT_OUTPUT, decoded);
        input.shrink(1);
    }

    /**
     * 将已测序样本的基因序列刻录到蓝图槽中（消耗 200 FE）。
     */
    public void triggerBlueprintCopy() {
        ItemStack bp = itemHandler.getStackInSlot(SLOT_BLUEPRINT);
        if (bp.isEmpty() || !(bp.getItem() instanceof GeneBlueprintItem)) {
            return;
        }
        ItemStack sample = itemHandler.getStackInSlot(SLOT_OUTPUT);
        if (sample.isEmpty() || !GeneSampleItem.isIdentified(sample)) {
            sample = itemHandler.getStackInSlot(SLOT_INPUT);
        }
        if (sample.isEmpty() || !(sample.getItem() instanceof GeneSampleItem) || !GeneSampleItem.isIdentified(sample)) {
            return;
        }
        if (energyStorage.getEnergyStored() < 200) {
            return;
        }
        energyStorage.deserializeNBT(IntTag.valueOf(energyStorage.getEnergyStored() - 200));
        GeneBlueprintItem.writeProfile(bp, GeneSampleItem.getGenes(sample), GeneSampleItem.getSourceEntity(sample));
        setChanged();
    }

    @Override
    public Component getDisplayName() {
        return Component.translatable("block.fib_mod.gene_sequencer");
    }

    @Nullable
    @Override
    public AbstractContainerMenu createMenu(int containerId, Inventory playerInv, Player player) {
        return new GeneSequencerMenu(containerId, playerInv, this, this.data);
    }

    @Override
    public void onLoad() {
        super.onLoad();
        lazyItemHandler = LazyOptional.of(() -> new OutputOnlyExtractHandler(itemHandler, SLOT_OUTPUT));
        lazyEnergyHandler = LazyOptional.of(() -> energyStorage);
    }

    @Override
    public void invalidateCaps() {
        super.invalidateCaps();
        lazyItemHandler.invalidate();
        lazyEnergyHandler.invalidate();
    }

    @Override
    public @NotNull <T> LazyOptional<T> getCapability(@NotNull Capability<T> cap, @Nullable Direction side) {
        if (cap == ForgeCapabilities.ITEM_HANDLER) {
            return lazyItemHandler.cast();
        }
        if (cap == ForgeCapabilities.ENERGY) {
            return lazyEnergyHandler.cast();
        }
        return super.getCapability(cap, side);
    }

    @Override
    protected void saveAdditional(CompoundTag tag) {
        super.saveAdditional(tag);
        tag.put("Inventory", itemHandler.serializeNBT());
        tag.putInt("Energy", energyStorage.getEnergyStored());
        tag.putInt("Progress", progress);
    }

    @Override
    public void load(CompoundTag tag) {
        super.load(tag);
        if (tag.contains("Inventory")) {
            itemHandler.deserializeNBT(tag.getCompound("Inventory"));
        }
        energyStorage.deserializeNBT(IntTag.valueOf(tag.getInt("Energy")));
        progress = tag.getInt("Progress");
    }

    private static final RawAnimation ANIM_IDLE = RawAnimation.begin().thenLoop("idle");
    private static final RawAnimation ANIM_WORKING = RawAnimation.begin().thenLoop("working");
    private final AnimatableInstanceCache geoCache = GeckoLibUtil.createInstanceCache(this);

    @Override
    public void registerControllers(AnimatableManager.ControllerRegistrar controllers) {
        controllers.add(new AnimationController<>(this, "machine_ctrl", 4, state -> {
            BlockState bs = this.getBlockState();
            boolean working = bs.hasProperty(AbstractGeneMachineBlock.LIT) && bs.getValue(AbstractGeneMachineBlock.LIT);
            return state.setAndContinue(working ? ANIM_WORKING : ANIM_IDLE);
        }));
    }

    @Override
    public AnimatableInstanceCache getAnimatableInstanceCache() {
        return this.geoCache;
    }
}
