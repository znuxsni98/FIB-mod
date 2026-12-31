package com.fib.fib.init.blockentity.genetics;

import com.fib.fib.genetics.gene.GeneDefinition;
import com.fib.fib.genetics.gene.GeneKind;
import com.fib.fib.genetics.gene.GeneRegistry;
import com.fib.fib.genetics.runtime.DarwinAdaptationHandler;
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
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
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

import java.util.ArrayList;
import java.util.List;

/**
 * 基因剪辑台方块实体：
 * <ul>
 *   <li>互动 DNA 剪辑：在 GUI 中直接点击样本 A 的基因节点即可精准剪切，点击样本 B 的基因节点即可拼接到样本 A 链上。</li>
 *   <li>模式 0（自动剔除坏基因）：移除已测序样本 A 中的 1 条纯负面基因，消耗 25 稳定度与 1500 FE；稳定度为 0 时强行剪辑将使样本变异为突变废液。</li>
 *   <li>模式 1（拆解碎片）：消耗纯度 ≥ 60% 的已测序样本 A，拆解为 1~2 枚基因碎片。</li>
 * </ul>
 */
public class GeneSplicerBlockEntity extends BlockEntity implements MenuProvider, GeoBlockEntity {

    public static final int SLOT_INPUT = 0;
    public static final int SLOT_INPUT_B = 1;
    public static final int SLOT_OUT_1 = 2;
    public static final int SLOT_OUT_2 = 3;

    public static final int MODE_PURGE = 0;
    public static final int MODE_DISSECT = 1;

    public static final int MAX_ENERGY = 30000;
    public static final int ENERGY_PER_TICK = 25;
    public static final int MAX_PROGRESS = 60;
    public static final int INTERACTIVE_CUT_ENERGY = 200;
    public static final int INTERACTIVE_SPLICE_ENERGY = 300;
    public static final int MAX_SAMPLE_GENES = 6;

    private final ItemStackHandler itemHandler = new ItemStackHandler(4) {
        @Override
        protected void onContentsChanged(int slot) {
            setChanged();
        }

        @Override
        public boolean isItemValid(int slot, @NotNull ItemStack stack) {
            if (slot == SLOT_INPUT) {
                return stack.getItem() instanceof GeneSampleItem && !GeneSampleItem.isBloodSample(stack);
            }
            if (slot == SLOT_INPUT_B) {
                return (stack.getItem() instanceof GeneSampleItem && !GeneSampleItem.isBloodSample(stack))
                        || stack.getItem() instanceof GeneFragmentItem;
            }
            return false;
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

    /**
     * 互动剪切：精准移除样本 A 中指定索引位置的基因节点。
     */
    public boolean cutGeneAt(int index) {
        ItemStack inputA = itemHandler.getStackInSlot(SLOT_INPUT);
        if (inputA.isEmpty() || !(inputA.getItem() instanceof GeneSampleItem)
                || GeneSampleItem.isBloodSample(inputA) || !GeneSampleItem.isIdentified(inputA)) {
            return false;
        }
        if (energyStorage.getEnergyStored() < INTERACTIVE_CUT_ENERGY) {
            return false;
        }
        List<ResourceLocation> genes = new ArrayList<>(GeneSampleItem.getGenes(inputA));
        if (index < 0 || index >= genes.size() || DarwinAdaptationHandler.DARWIN_GENE_ID.equals(genes.get(index))) {
            return false;
        }

        int nextEnergy = Math.max(0, energyStorage.getEnergyStored() - INTERACTIVE_CUT_ENERGY);
        energyStorage.deserializeNBT(IntTag.valueOf(nextEnergy));

        int stability = GeneSampleItem.getStability(inputA);
        if (stability <= 0) {
            itemHandler.setStackInSlot(SLOT_INPUT, new ItemStack(ModItems.MUTAGEN_SLUDGE.get()));
        } else {
            genes.remove(index);
            ItemStack updated = inputA.copy();
            GeneSampleItem.setGenes(updated, genes);
            GeneSampleItem.setStability(updated, Math.max(0, stability - 15));
            itemHandler.setStackInSlot(SLOT_INPUT, updated);
        }
        if (level != null) {
            level.playSound(null, worldPosition, SoundEvents.SHEEP_SHEAR, SoundSource.BLOCKS, 0.7F, 1.35F);
        }
        setChanged();
        return true;
    }

    /**
     * 互动拼接：将样本 B 中指定索引的基因节点剪切并拼接到样本 A 的 DNA 链上。
     */
    public boolean spliceGeneFromB(int indexFromB) {
        ItemStack inputA = itemHandler.getStackInSlot(SLOT_INPUT);
        ItemStack inputB = itemHandler.getStackInSlot(SLOT_INPUT_B);
        if (inputA.isEmpty() || inputB.isEmpty()
                || !(inputA.getItem() instanceof GeneSampleItem) || !(inputB.getItem() instanceof GeneSampleItem)
                || GeneSampleItem.isBloodSample(inputA) || GeneSampleItem.isBloodSample(inputB)
                || !GeneSampleItem.isIdentified(inputA) || !GeneSampleItem.isIdentified(inputB)) {
            return false;
        }
        if (energyStorage.getEnergyStored() < INTERACTIVE_SPLICE_ENERGY) {
            return false;
        }

        List<ResourceLocation> genesA = new ArrayList<>(GeneSampleItem.getGenes(inputA));
        List<ResourceLocation> genesB = new ArrayList<>(GeneSampleItem.getGenes(inputB));
        if (indexFromB < 0 || indexFromB >= genesB.size() || genesA.size() >= MAX_SAMPLE_GENES) {
            return false;
        }

        ResourceLocation donorGene = genesB.get(indexFromB);
        if (DarwinAdaptationHandler.DARWIN_GENE_ID.equals(donorGene) || genesA.contains(donorGene)) {
            return false;
        }

        int nextEnergy = Math.max(0, energyStorage.getEnergyStored() - INTERACTIVE_SPLICE_ENERGY);
        energyStorage.deserializeNBT(IntTag.valueOf(nextEnergy));

        int stabilityA = GeneSampleItem.getStability(inputA);
        if (stabilityA <= 0) {
            itemHandler.setStackInSlot(SLOT_INPUT, new ItemStack(ModItems.MUTAGEN_SLUDGE.get()));
        } else {
            genesA.add(donorGene);
            ItemStack updatedA = inputA.copy();
            GeneSampleItem.setGenes(updatedA, genesA);
            GeneSampleItem.setStability(updatedA, Math.max(0, stabilityA - 15));
            int mergedPurity = (GeneSampleItem.getPurity(inputA) + GeneSampleItem.getPurity(inputB)) / 2;
            GeneSampleItem.setPurity(updatedA, mergedPurity);
            itemHandler.setStackInSlot(SLOT_INPUT, updatedA);
        }

        genesB.remove(indexFromB);
        if (genesB.isEmpty()) {
            inputB.shrink(1);
            itemHandler.setStackInSlot(SLOT_INPUT_B, inputB);
        } else {
            ItemStack updatedB = inputB.copy();
            GeneSampleItem.setGenes(updatedB, genesB);
            GeneSampleItem.setStability(updatedB, Math.max(0, GeneSampleItem.getStability(inputB) - 10));
            itemHandler.setStackInSlot(SLOT_INPUT_B, updatedB);
        }

        if (level != null) {
            level.playSound(null, worldPosition, SoundEvents.AMETHYST_BLOCK_CHIME, SoundSource.BLOCKS, 0.8F, 1.4F);
        }
        setChanged();
        return true;
    }

    /**
     * 互动替换：用右侧供体槽（基因碎片或已测序供体样本）的指定基因，替换样本 A 链上 targetIndex 位置的基因片段。
     */
    public boolean replaceGeneAt(int targetIndex, int donorIndex) {
        ItemStack inputA = itemHandler.getStackInSlot(SLOT_INPUT);
        ItemStack donor = itemHandler.getStackInSlot(SLOT_INPUT_B);
        if (inputA.isEmpty() || donor.isEmpty()
                || !(inputA.getItem() instanceof GeneSampleItem)
                || GeneSampleItem.isBloodSample(inputA)
                || !GeneSampleItem.isIdentified(inputA)) {
            return false;
        }
        if (energyStorage.getEnergyStored() < INTERACTIVE_SPLICE_ENERGY) {
            return false;
        }

        List<ResourceLocation> genesA = new ArrayList<>(GeneSampleItem.getGenes(inputA));
        if (targetIndex < 0 || targetIndex >= genesA.size() || DarwinAdaptationHandler.DARWIN_GENE_ID.equals(genesA.get(targetIndex))) {
            return false;
        }

        ResourceLocation replacementGene;
        boolean donorIsFragment = donor.getItem() instanceof GeneFragmentItem;
        List<ResourceLocation> genesB = null;
        if (donorIsFragment) {
            replacementGene = GeneFragmentItem.getGeneId(donor);
            if (replacementGene == null) {
                return false;
            }
        } else if (donor.getItem() instanceof GeneSampleItem
                && !GeneSampleItem.isBloodSample(donor)
                && GeneSampleItem.isIdentified(donor)) {
            genesB = new ArrayList<>(GeneSampleItem.getGenes(donor));
            if (donorIndex < 0 || donorIndex >= genesB.size()) {
                return false;
            }
            replacementGene = genesB.get(donorIndex);
        } else {
            return false;
        }

        if (DarwinAdaptationHandler.DARWIN_GENE_ID.equals(replacementGene)) {
            return false;
        }
        // 不允许替换为链上其他位置已存在的重复基因
        for (int i = 0; i < genesA.size(); i++) {
            if (i != targetIndex && replacementGene.equals(genesA.get(i))) {
                return false;
            }
        }

        int nextEnergy = Math.max(0, energyStorage.getEnergyStored() - INTERACTIVE_SPLICE_ENERGY);
        energyStorage.deserializeNBT(IntTag.valueOf(nextEnergy));

        int stabilityA = GeneSampleItem.getStability(inputA);
        if (stabilityA <= 0) {
            itemHandler.setStackInSlot(SLOT_INPUT, new ItemStack(ModItems.MUTAGEN_SLUDGE.get()));
        } else {
            genesA.set(targetIndex, replacementGene);
            ItemStack updatedA = inputA.copy();
            GeneSampleItem.setGenes(updatedA, genesA);
            GeneSampleItem.setStability(updatedA, Math.max(0, stabilityA - 15));
            if (!donorIsFragment) {
                int mergedPurity = (GeneSampleItem.getPurity(inputA) + GeneSampleItem.getPurity(donor)) / 2;
                GeneSampleItem.setPurity(updatedA, mergedPurity);
            }
            itemHandler.setStackInSlot(SLOT_INPUT, updatedA);
        }

        if (donorIsFragment) {
            donor.shrink(1);
            itemHandler.setStackInSlot(SLOT_INPUT_B, donor);
        } else if (genesB != null) {
            genesB.remove(donorIndex);
            if (genesB.isEmpty()) {
                donor.shrink(1);
                itemHandler.setStackInSlot(SLOT_INPUT_B, donor);
            } else {
                ItemStack updatedB = donor.copy();
                GeneSampleItem.setGenes(updatedB, genesB);
                GeneSampleItem.setStability(updatedB, Math.max(0, GeneSampleItem.getStability(donor) - 10));
                itemHandler.setStackInSlot(SLOT_INPUT_B, updatedB);
            }
        }

        if (level != null) {
            level.playSound(null, worldPosition, SoundEvents.AMETHYST_BLOCK_CHIME, SoundSource.BLOCKS, 0.85F, 1.5F);
        }
        setChanged();
        return true;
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
        if (input.isEmpty() || !(input.getItem() instanceof GeneSampleItem)
                || GeneSampleItem.isBloodSample(input) || !GeneSampleItem.isIdentified(input)) {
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
            return !genes.contains(DarwinAdaptationHandler.DARWIN_GENE_ID) && GeneSampleItem.getPurity(input) >= 60 && itemHandler.getStackInSlot(SLOT_OUT_2).isEmpty();
        }
    }

    private void finishProcess(Level level) {
        ItemStack input = itemHandler.getStackInSlot(SLOT_INPUT);
        List<ResourceLocation> genes = new ArrayList<>(GeneSampleItem.getGenes(input));

        if (mode == MODE_PURGE) {
            int stability = GeneSampleItem.getStability(input);
            if (stability <= 0) {
                itemHandler.setStackInSlot(SLOT_OUT_1, new ItemStack(ModItems.MUTAGEN_SLUDGE.get()));
                input.shrink(1);
                return;
            }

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
        lazyItemHandler = LazyOptional.of(() -> new OutputOnlyExtractHandler(itemHandler, SLOT_OUT_1, SLOT_OUT_2));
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
            if (itemHandler.getSlots() < 4) {
                itemHandler.setSize(4);
            }
        }
        energyStorage.deserializeNBT(IntTag.valueOf(tag.getInt("Energy")));
        progress = tag.getInt("Progress");
        mode = tag.getInt("Mode") == MODE_DISSECT ? MODE_DISSECT : MODE_PURGE;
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
