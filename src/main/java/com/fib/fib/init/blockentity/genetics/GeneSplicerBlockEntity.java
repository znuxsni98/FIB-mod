package com.fib.fib.init.blockentity.genetics;

import com.fib.fib.genetics.gene.GeneDefinition;
import com.fib.fib.genetics.gene.GeneKind;
import com.fib.fib.genetics.gene.GeneRegistry;
import com.fib.fib.gui.container.menu.genetics.GeneSplicerMenu;
import com.fib.fib.init.block.custom.genetics.AbstractGeneMachineBlock;
import com.fib.fib.init.blockentity.ModBlockEntities;
import com.fib.fib.init.item.ModItems;
import com.fib.fib.init.item.custom.genetics.GeneFragmentItem;
import com.fib.fib.init.item.custom.genetics.GeneSampleItem;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.IntTag;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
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

import java.util.ArrayList;
import java.util.List;

/**
 * 基因剪辑台方块实体：
 * <ul>
 *   <li>模式 0（剔除坏基因）：移除已测序样本中的 1 条纯负面基因（不触碰共生基因），消耗 25 稳定度与 1500 FE；稳定度为 0 时强行剪辑将使样本变异为突变废液。</li>
 *   <li>模式 1（拆解碎片）：消耗纯度 ≥ 60% 的已测序样本，拆解为 1~2 枚基因碎片。</li>
 * </ul>
 */
public class GeneSplicerBlockEntity extends BlockEntity implements MenuProvider {

    public static final int SLOT_INPUT = 0;
    public static final int SLOT_OUT_1 = 1;
    public static final int SLOT_OUT_2 = 2;

    public static final int MODE_PURGE = 0;
    public static final int MODE_DISSECT = 1;

    public static final int MAX_ENERGY = 30000;
    public static final int ENERGY_PER_TICK = 25;
    public static final int MAX_PROGRESS = 60;

    private final ItemStackHandler itemHandler = new ItemStackHandler(3) {
        @Override
        protected void onContentsChanged(int slot) {
            setChanged();
        }

        @Override
        public boolean isItemValid(int slot, @NotNull ItemStack stack) {
            return slot == SLOT_INPUT && stack.getItem() instanceof GeneSampleItem;
        }
    };

    private final EnergyStorage energyStorage = new EnergyStorage(MAX_ENERGY, 500, 0) {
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
    private int mode = MODE_PURGE;

    protected final ContainerData data = new ContainerData() {
        @Override
        public int get(int index) {
            return switch (index) {
                case 0 -> progress;
                case 1 -> MAX_PROGRESS;
                case 2 -> energyStorage.getEnergyStored() / 10;
                case 3 -> MAX_ENERGY / 10;
                case 4 -> mode;
                default -> 0;
            };
        }

        @Override
        public void set(int index, int value) {
            if (index == 0) {
                progress = value;
            } else if (index == 4) {
                mode = value == MODE_DISSECT ? MODE_DISSECT : MODE_PURGE;
            }
        }

        @Override
        public int getCount() {
            return 5;
        }
    };

    public GeneSplicerBlockEntity(BlockPos pos, BlockState state) {
        super(ModBlockEntities.GENE_SPLICER_BE.get(), pos, state);
    }

    public ItemStackHandler getItemHandler() {
        return itemHandler;
    }

    public ContainerData getContainerData() {
        return data;
    }

    public int getMode() {
        return mode;
    }

    public void setMode(int newMode) {
        int clamped = newMode == MODE_DISSECT ? MODE_DISSECT : MODE_PURGE;
        if (this.mode != clamped) {
            this.mode = clamped;
            this.progress = 0;
            setChanged();
        }
    }

    public static void serverTick(Level level, BlockPos pos, BlockState state, GeneSplicerBlockEntity be) {
        boolean canRun = be.canProcess();
        boolean running = false;

        if (canRun && be.energyStorage.getEnergyStored() >= ENERGY_PER_TICK) {
            int next = Math.max(0, be.energyStorage.getEnergyStored() - ENERGY_PER_TICK);
            be.energyStorage.deserializeNBT(IntTag.valueOf(next));
            be.progress++;
            running = true;
            if (be.progress >= MAX_PROGRESS) {
                be.finishProcess(level);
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
        if (input.isEmpty() || !(input.getItem() instanceof GeneSampleItem) || !GeneSampleItem.isIdentified(input)) {
            return false;
        }
        if (!itemHandler.getStackInSlot(SLOT_OUT_1).isEmpty()) {
            return false;
        }
        List<ResourceLocation> genes = GeneSampleItem.getGenes(input);
        if (genes.isEmpty()) {
            return false;
        }

        if (mode == MODE_PURGE) {
            for (ResourceLocation id : genes) {
                GeneDefinition def = GeneRegistry.get(id);
                if (def != null && def.getKind() == GeneKind.NEGATIVE) {
                    return true;
                }
            }
            return false;
        } else {
            return GeneSampleItem.getPurity(input) >= 60 && itemHandler.getStackInSlot(SLOT_OUT_2).isEmpty();
        }
    }

    private void finishProcess(Level level) {
        ItemStack input = itemHandler.getStackInSlot(SLOT_INPUT);
        List<ResourceLocation> genes = new ArrayList<>(GeneSampleItem.getGenes(input));

        if (mode == MODE_PURGE) {
            int stability = GeneSampleItem.getStability(input);
            if (stability <= 0) {
                // 稳定度归零强行剪辑：样本崩解为突变废液
                itemHandler.setStackInSlot(SLOT_OUT_1, new ItemStack(ModItems.MUTAGEN_SLUDGE.get()));
                input.shrink(1);
                return;
            }

            // 移除第一条纯负面基因
            for (int i = 0; i < genes.size(); i++) {
                GeneDefinition def = GeneRegistry.get(genes.get(i));
                if (def != null && def.getKind() == GeneKind.NEGATIVE) {
                    genes.remove(i);
                    break;
                }
            }
            ItemStack out = input.copy();
            out.setCount(1);
            GeneSampleItem.setGenes(out, genes);
            GeneSampleItem.setStability(out, Math.max(0, stability - 25));
            itemHandler.setStackInSlot(SLOT_OUT_1, out);
            input.shrink(1);
        } else {
            // 拆解为 1~2 枚基因碎片
            int count = genes.size() >= 2 && level.random.nextFloat() < 0.65F ? 2 : 1;
            for (int i = 0; i < count && !genes.isEmpty(); i++) {
                ResourceLocation pick = genes.remove(level.random.nextInt(genes.size()));
                GeneDefinition def = GeneRegistry.get(pick);
                String fragTag = def != null ? def.getFragmentTag() : "vital";
                ItemStack frag = GeneFragmentItem.createFragment(pick, fragTag);
                itemHandler.setStackInSlot(i == 0 ? SLOT_OUT_1 : SLOT_OUT_2, frag);
            }
            input.shrink(1);
        }
    }

    @Override
    public Component getDisplayName() {
        return Component.translatable("block.fib_mod.gene_splicer");
    }

    @Nullable
    @Override
    public AbstractContainerMenu createMenu(int containerId, Inventory playerInv, Player player) {
        return new GeneSplicerMenu(containerId, playerInv, this, this.data);
    }

    @Override
    public void onLoad() {
        super.onLoad();
        lazyItemHandler = LazyOptional.of(() -> itemHandler);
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
        tag.putInt("Mode", mode);
    }

    @Override
    public void load(CompoundTag tag) {
        super.load(tag);
        if (tag.contains("Inventory")) {
            itemHandler.deserializeNBT(tag.getCompound("Inventory"));
        }
        energyStorage.deserializeNBT(IntTag.valueOf(tag.getInt("Energy")));
        progress = tag.getInt("Progress");
        mode = tag.getInt("Mode") == MODE_DISSECT ? MODE_DISSECT : MODE_PURGE;
    }
}
