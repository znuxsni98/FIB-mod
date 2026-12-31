package com.fib.fib.init.blockentity.genetics;

import com.fib.fib.FIBMod;
import com.fib.fib.gui.container.menu.genetics.GeneSynthesizerMenu;
import com.fib.fib.init.block.custom.genetics.AbstractGeneMachineBlock;
import com.fib.fib.init.blockentity.ModBlockEntities;
import com.fib.fib.init.item.ModItems;
import com.fib.fib.init.item.custom.genetics.GeneFragmentItem;
import com.fib.fib.init.item.custom.genetics.GeneSampleItem;
import com.fib.fib.init.item.custom.genetics.StabilizerElixirItem;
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
import net.minecraft.world.item.Items;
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
import net.minecraftforge.registries.ForgeRegistries;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/**
 * 基因重组催化仪方块实体：
 * <ul>
 *   <li>槽位 0~2：放入 2~3 枚基因碎片，根据谱系标签重组为 T3/T4 嵌合基因或复合高纯度样本。</li>
 *   <li>槽位 3：催化剂（魔导基因稳定剂、血肉重铸血清/药剂、紫水晶碎片、回响碎片、下界之星等），提升至 100% 成功率与 100% 纯度，并解锁禁忌基因（虚空潜行者、奥术代谢）。</li>
 *   <li>槽位 4：产出已测序高纯度基因样本（无催化剂时有 25% 概率失败变为突变废液）。</li>
 * </ul>
 */
public class GeneSynthesizerBlockEntity extends BlockEntity implements MenuProvider {

    public static final int SLOT_FRAG_0 = 0;
    public static final int SLOT_FRAG_1 = 1;
    public static final int SLOT_FRAG_2 = 2;
    public static final int SLOT_CATALYST = 3;
    public static final int SLOT_OUTPUT = 4;

    public static final int MAX_ENERGY = 60000;
    public static final int ENERGY_PER_TICK = 40;
    public static final int MAX_PROGRESS = 100;

    private final ItemStackHandler itemHandler = new ItemStackHandler(5) {
        @Override
        protected void onContentsChanged(int slot) {
            setChanged();
        }

        @Override
        public boolean isItemValid(int slot, @NotNull ItemStack stack) {
            return switch (slot) {
                case SLOT_FRAG_0, SLOT_FRAG_1, SLOT_FRAG_2 -> stack.getItem() instanceof GeneFragmentItem;
                case SLOT_CATALYST -> isMagicCatalyst(stack);
                default -> false;
            };
        }
    };

    private final EnergyStorage energyStorage = new EnergyStorage(MAX_ENERGY, 800, 0) {
        @Override
        public int receiveEnergy(int maxReceive, boolean simulate) {
            int r = super.receiveEnergy(maxReceive, simulate);
            if (r > 0 && !simulate) setChanged();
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
            if (index == 0) progress = value;
        }

        @Override
        public int getCount() {
            return 4;
        }
    };

    public GeneSynthesizerBlockEntity(BlockPos pos, BlockState state) {
        super(ModBlockEntities.GENE_SYNTHESIZER_BE.get(), pos, state);
    }

    public ItemStackHandler getItemHandler() { return itemHandler; }
    public ContainerData getContainerData() { return data; }

    public static boolean isMagicCatalyst(ItemStack stack) {
        if (stack.isEmpty()) return false;
        if (stack.getItem() instanceof StabilizerElixirItem
                || stack.is(Items.AMETHYST_SHARD)
                || stack.is(Items.ECHO_SHARD)
                || stack.is(Items.GHAST_TEAR)
                || stack.is(Items.NETHER_STAR)
                || stack.is(Items.BLAZE_POWDER)) {
            return true;
        }
        ResourceLocation key = ForgeRegistries.ITEMS.getKey(stack.getItem());
        if (key == null) return false;
        String ns = key.getNamespace();
        String path = key.getPath();
        if ("biomancy".equals(ns) && (path.contains("serum")
                || path.equals("unstable_compound")
                || path.equals("healing_additive")
                || path.equals("absorption_boost")
                || path.equals("breeding_stimulant"))) {
            return true;
        }
        return path.contains("hex_essence") || path.contains("essenceoflife")
                || path.contains("soul") || path.contains("mana")
                || path.contains("arcane") || path.contains("catalyst");
    }

    public static void serverTick(Level level, BlockPos pos, BlockState state, GeneSynthesizerBlockEntity be) {
        boolean canRun = be.countFragments() >= 2 && be.itemHandler.getStackInSlot(SLOT_OUTPUT).isEmpty();
        boolean running = false;

        if (canRun && be.energyStorage.getEnergyStored() >= ENERGY_PER_TICK) {
            be.energyStorage.deserializeNBT(IntTag.valueOf(be.energyStorage.getEnergyStored() - ENERGY_PER_TICK));
            be.progress++;
            running = true;
            if (be.progress >= MAX_PROGRESS) {
                be.finishSynthesis(level);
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

    private int countFragments() {
        int c = 0;
        for (int i = SLOT_FRAG_0; i <= SLOT_FRAG_2; i++) {
            if (itemHandler.getStackInSlot(i).getItem() instanceof GeneFragmentItem) c++;
        }
        return c;
    }

    private void finishSynthesis(Level level) {
        Set<String> tags = new HashSet<>();
        List<ResourceLocation> sourceGenes = new ArrayList<>();
        int fragCount = 0;

        for (int i = SLOT_FRAG_0; i <= SLOT_FRAG_2; i++) {
            ItemStack st = itemHandler.getStackInSlot(i);
            if (st.getItem() instanceof GeneFragmentItem) {
                tags.add(GeneFragmentItem.getFragmentTag(st));
                ResourceLocation g = GeneFragmentItem.getGeneId(st);
                if (g != null && !"archetype_darwin".equals(g.getPath()) && !sourceGenes.contains(g)) {
                    sourceGenes.add(g);
                }
                st.shrink(1);
                fragCount++;
            }
        }

        ItemStack catalyst = itemHandler.getStackInSlot(SLOT_CATALYST);
        boolean hasCatalyst = isMagicCatalyst(catalyst);
        if (hasCatalyst) {
            catalyst.shrink(1);
        }

        // 无催化剂时 25% 重组失败
        if (!hasCatalyst && level.random.nextFloat() < 0.25F) {
            itemHandler.setStackInSlot(SLOT_OUTPUT, new ItemStack(ModItems.MUTAGEN_SLUDGE.get()));
            return;
        }

        ResourceLocation chimeric = resolveChimericGene(tags, fragCount, hasCatalyst);
        List<ResourceLocation> outGenes = chimeric != null ? List.of(chimeric) : sourceGenes;
        int purity = hasCatalyst ? 100 : 85;
        int stability = hasCatalyst ? 100 : 80;
        itemHandler.setStackInSlot(SLOT_OUTPUT, GeneSampleItem.createSample(outGenes, purity, stability, true, null));
    }

    @Nullable
    private static ResourceLocation resolveChimericGene(Set<String> tags, int fragCount, boolean hasCatalyst) {
        if (hasCatalyst && tags.contains("void") && tags.contains("sensory")) {
            return new ResourceLocation(FIBMod.MOD_ID, "void_stalker");
        }
        if (hasCatalyst && tags.contains("vital") && tags.contains("sensory")) {
            return new ResourceLocation(FIBMod.MOD_ID, "arcane_metabolism");
        }
        if ((hasCatalyst || fragCount >= 3) && tags.contains("combat") && tags.contains("defense")) {
            return new ResourceLocation(FIBMod.MOD_ID, "chimera_overlord");
        }
        if (tags.contains("defense") && tags.contains("void")) {
            return new ResourceLocation(FIBMod.MOD_ID, "aether_carapace");
        }
        if (tags.contains("vital") && tags.contains("combat")) {
            return new ResourceLocation(FIBMod.MOD_ID, "phoenix_marrow");
        }
        if (tags.contains("toxin") && tags.contains("mobility")) {
            return new ResourceLocation(FIBMod.MOD_ID, "abyssal_predator");
        }
        return null;
    }

    @Override
    public Component getDisplayName() {
        return Component.translatable("block.fib_mod.gene_synthesizer");
    }

    @Nullable
    @Override
    public AbstractContainerMenu createMenu(int containerId, Inventory playerInv, Player player) {
        return new GeneSynthesizerMenu(containerId, playerInv, this, this.data);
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
        if (cap == ForgeCapabilities.ITEM_HANDLER) return lazyItemHandler.cast();
        if (cap == ForgeCapabilities.ENERGY) return lazyEnergyHandler.cast();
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
        if (tag.contains("Inventory")) itemHandler.deserializeNBT(tag.getCompound("Inventory"));
        energyStorage.deserializeNBT(IntTag.valueOf(tag.getInt("Energy")));
        progress = tag.getInt("Progress");
    }
}
