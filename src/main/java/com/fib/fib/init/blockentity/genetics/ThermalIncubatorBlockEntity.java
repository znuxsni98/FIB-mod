package com.fib.fib.init.blockentity.genetics;

import com.fib.fib.genetics.gene.GeneDefinition;
import com.fib.fib.genetics.gene.GeneKind;
import com.fib.fib.genetics.gene.GeneRegistry;
import com.fib.fib.genetics.runtime.DarwinAdaptationHandler;
import com.fib.fib.gui.container.menu.genetics.ThermalIncubatorMenu;
import com.fib.fib.init.block.custom.genetics.AbstractGeneMachineBlock;
import com.fib.fib.init.blockentity.ModBlockEntities;
import com.fib.fib.init.item.custom.genetics.AntiPlasmidItem;
import com.fib.fib.init.item.custom.genetics.GeneFragmentItem;
import com.fib.fib.init.item.custom.genetics.GeneSampleItem;
import com.fib.fib.init.item.custom.genetics.GeneSyringeItem;
import com.fib.fib.init.item.custom.genetics.MutagenPotionItem;
import com.fib.fib.init.item.custom.genetics.MutagenSludgeItem;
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
import net.minecraft.world.level.block.Blocks;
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
import java.util.List;

/**
 * 温控培养箱方块实体：
 * <ul>
 *   <li>自动侦测下方方块温度态：0 = 常温，1 = 高温（烈焰人燃烧室/岩浆/营火），2 = 低温（蓝冰/浮冰/冰/制冰机/低温源）。</li>
 *   <li>常温/高温：已污染的基因注射器高温/常压灭菌（槽 0 → 槽 2）。</li>
 *   <li>常温/低温：基因样本 + 稳定剂/紫水晶/糖 → 稳定度恢复至 100% 且纯度 +15%；放入血肉重铸净化/治疗/再生血清则恢复 100% 稳定度且纯度 +25%，其中净化血清（{@code biomancy:cleansing_serum}）还会自动清除样本中 1 条负面缺陷基因。</li>
 *   <li>低温（COLD）：基因碎片或已测序样本 + 玻璃瓶 → 培育目标基因的「反质粒药剂」。</li>
 *   <li>高温（HOT）：基因碎片或已测序样本 + 玻璃瓶/突变废液/血肉不稳定化合物或狂暴血清 → 反转生成可喷洒感染的「病毒突变药剂」。</li>
 * </ul>
 */
public class ThermalIncubatorBlockEntity extends BlockEntity implements MenuProvider {

    public static final int SLOT_MAIN = 0;
    public static final int SLOT_REAGENT = 1;
    public static final int SLOT_OUTPUT = 2;

    public static final int TEMP_NORMAL = 0;
    public static final int TEMP_HOT = 1;
    public static final int TEMP_COLD = 2;

    public static final int MAX_ENERGY = 40000;
    public static final int ENERGY_PER_TICK = 20;
    public static final int MAX_PROGRESS = 80;

    private final ItemStackHandler itemHandler = new ItemStackHandler(3) {
        @Override
        protected void onContentsChanged(int slot) {
            setChanged();
        }

        @Override
        public boolean isItemValid(int slot, @NotNull ItemStack stack) {
            return switch (slot) {
                case SLOT_MAIN -> stack.getItem() instanceof GeneSyringeItem
                        || (stack.getItem() instanceof GeneSampleItem && !GeneSampleItem.isBloodSample(stack))
                        || stack.getItem() instanceof GeneFragmentItem;
                case SLOT_REAGENT -> stack.is(Items.GLASS_BOTTLE)
                        || stack.is(Items.SUGAR)
                        || stack.is(Items.AMETHYST_SHARD)
                        || stack.getItem() instanceof StabilizerElixirItem
                        || stack.getItem() instanceof MutagenSludgeItem
                        || isBiomancyStabilizerReagent(stack)
                        || isBiomancyMutagenReagent(stack);
                default -> false;
            };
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
    private int currentTemp = TEMP_NORMAL;

    protected final ContainerData data = new ContainerData() {
        @Override
        public int get(int index) {
            return switch (index) {
                case 0 -> progress;
                case 1 -> MAX_PROGRESS;
                case 2 -> energyStorage.getEnergyStored() / 10;
                case 3 -> MAX_ENERGY / 10;
                case 4 -> currentTemp;
                default -> 0;
            };
        }

        @Override
        public void set(int index, int value) {
            if (index == 0) progress = value;
            else if (index == 4) currentTemp = value;
        }

        @Override
        public int getCount() {
            return 5;
        }
    };

    public ThermalIncubatorBlockEntity(BlockPos pos, BlockState state) {
        super(ModBlockEntities.THERMAL_INCUBATOR_BE.get(), pos, state);
    }

    public ItemStackHandler getItemHandler() {
        return itemHandler;
    }

    public ContainerData getContainerData() {
        return data;
    }

    public static boolean isBiomancyMutagenReagent(ItemStack stack) {
        if (stack.isEmpty()) {
            return false;
        }
        ResourceLocation key = ForgeRegistries.ITEMS.getKey(stack.getItem());
        if (key == null || !"biomancy".equals(key.getNamespace())) {
            return false;
        }
        String path = key.getPath();
        return path.equals("unstable_compound")
                || path.contains("frenzy_serum")
                || path.contains("ageing_serum");
    }

    public static boolean isBiomancyStabilizerReagent(ItemStack stack) {
        if (stack.isEmpty()) {
            return false;
        }
        ResourceLocation key = ForgeRegistries.ITEMS.getKey(stack.getItem());
        if (key == null || !"biomancy".equals(key.getNamespace())) {
            return false;
        }
        String path = key.getPath();
        if (isBiomancyMutagenReagent(stack)) {
            return false;
        }
        return path.contains("serum")
                || path.equals("healing_additive")
                || path.equals("nutrient_paste")
                || path.equals("absorption_boost")
                || path.equals("breeding_stimulant");
    }

    private static boolean isBiomancyCleansingSerum(ItemStack stack) {
        ResourceLocation key = ForgeRegistries.ITEMS.getKey(stack.getItem());
        return key != null && "biomancy".equals(key.getNamespace()) && key.getPath().contains("cleansing_serum");
    }

    public static int detectTemperature(Level level, BlockPos pos) {
        BlockState below = level.getBlockState(pos.below());
        if (below.is(Blocks.MAGMA_BLOCK) || below.is(Blocks.CAMPFIRE) || below.is(Blocks.SOUL_CAMPFIRE)
                || below.is(Blocks.LAVA) || below.is(Blocks.FIRE) || below.is(Blocks.SOUL_FIRE)) {
            return TEMP_HOT;
        }
        if (below.is(Blocks.BLUE_ICE) || below.is(Blocks.PACKED_ICE) || below.is(Blocks.ICE)
                || below.is(Blocks.SNOW_BLOCK)) {
            return TEMP_COLD;
        }
        ResourceLocation key = ForgeRegistries.BLOCKS.getKey(below.getBlock());
        if (key != null) {
            String path = key.getPath();
            if (path.contains("blaze_burner") || path.contains("heater") || path.contains("furnace")) {
                return TEMP_HOT;
            }
            if (path.contains("cryo") || path.contains("ice_maker") || path.contains("freezer") || path.contains("ammonia")) {
                return TEMP_COLD;
            }
        }
        return TEMP_NORMAL;
    }

    public static void serverTick(Level level, BlockPos pos, BlockState state, ThermalIncubatorBlockEntity be) {
        be.currentTemp = detectTemperature(level, pos);
        ItemStack result = be.computeOutput();
        boolean running = false;

        if (!result.isEmpty() && be.itemHandler.getStackInSlot(SLOT_OUTPUT).isEmpty()
                && be.energyStorage.getEnergyStored() >= ENERGY_PER_TICK) {
            be.energyStorage.deserializeNBT(IntTag.valueOf(be.energyStorage.getEnergyStored() - ENERGY_PER_TICK));
            be.progress++;
            running = true;
            if (be.progress >= MAX_PROGRESS) {
                be.consumeInputs(result);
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

    private ItemStack computeOutput() {
        ItemStack main = itemHandler.getStackInSlot(SLOT_MAIN);
        ItemStack reagent = itemHandler.getStackInSlot(SLOT_REAGENT);
        if (main.isEmpty()) {
            return ItemStack.EMPTY;
        }

        // 1. 注射器灭菌（无需试剂）
        if (main.getItem() instanceof GeneSyringeItem && GeneSyringeItem.isContaminated(main)) {
            ItemStack clean = main.copy();
            clean.setCount(1);
            GeneSyringeItem.setContaminated(clean, false);
            return clean;
        }

        // 2. 样本稳定/提纯（常温或低温 + 稳定剂/紫水晶/糖 或 血肉重铸稳定血清）
        if (main.getItem() instanceof GeneSampleItem && !GeneSampleItem.isBloodSample(main) && currentTemp != TEMP_HOT) {
            boolean bioStab = isBiomancyStabilizerReagent(reagent);
            boolean stdStab = reagent.getItem() instanceof StabilizerElixirItem
                    || reagent.is(Items.AMETHYST_SHARD)
                    || reagent.is(Items.SUGAR);
            if (bioStab || stdStab) {
                boolean isCleansing = bioStab && isBiomancyCleansingSerum(reagent);
                boolean hasNegative = false;
                if (isCleansing) {
                    for (ResourceLocation gId : GeneSampleItem.getGenes(main)) {
                        GeneDefinition def = GeneRegistry.get(gId);
                        if (def != null && def.getKind() == GeneKind.NEGATIVE) {
                            hasNegative = true;
                            break;
                        }
                    }
                }
                if (GeneSampleItem.getStability(main) < 100
                        || GeneSampleItem.getPurity(main) < 100
                        || hasNegative) {
                    ItemStack out = main.copy();
                    out.setCount(1);
                    GeneSampleItem.setStability(out, 100);
                    int purityGain = bioStab ? 25 : 15;
                    GeneSampleItem.setPurity(out, Math.min(100, GeneSampleItem.getPurity(out) + purityGain));
                    if (hasNegative) {
                        List<ResourceLocation> updated = new ArrayList<>(GeneSampleItem.getGenes(out));
                        for (int i = 0; i < updated.size(); i++) {
                            GeneDefinition def = GeneRegistry.get(updated.get(i));
                            if (def != null && def.getKind() == GeneKind.NEGATIVE) {
                                updated.remove(i);
                                break;
                            }
                        }
                        GeneSampleItem.setGenes(out, updated);
                    }
                    return out;
                }
            }
        }

        // 3. 反质粒培育（低温）或 病毒突变反转（高温）
        ResourceLocation targetGene = null;
        if (main.getItem() instanceof GeneFragmentItem) {
            targetGene = GeneFragmentItem.getGeneId(main);
        } else if (main.getItem() instanceof GeneSampleItem && !GeneSampleItem.isBloodSample(main) && GeneSampleItem.isIdentified(main)) {
            List<ResourceLocation> genes = GeneSampleItem.getGenes(main);
            if (!genes.isEmpty()) {
                targetGene = genes.get(0);
            }
        }

        if (targetGene != null && !DarwinAdaptationHandler.DARWIN_GENE_ID.equals(targetGene)) {
            if (currentTemp == TEMP_COLD
                    && (reagent.is(Items.GLASS_BOTTLE) || reagent.getItem() instanceof MutagenSludgeItem)) {
                return AntiPlasmidItem.createForGene(targetGene);
            }
            if (currentTemp == TEMP_HOT
                    && (reagent.is(Items.GLASS_BOTTLE)
                    || reagent.getItem() instanceof MutagenSludgeItem
                    || isBiomancyMutagenReagent(reagent))) {
                return MutagenPotionItem.createViralAgent(targetGene);
            }
        }

        return ItemStack.EMPTY;
    }

    private void consumeInputs(ItemStack output) {
        ItemStack main = itemHandler.getStackInSlot(SLOT_MAIN);
        ItemStack reagent = itemHandler.getStackInSlot(SLOT_REAGENT);
        boolean wasSyringe = main.getItem() instanceof GeneSyringeItem;
        main.shrink(1);
        if (!wasSyringe && !reagent.isEmpty()) {
            reagent.shrink(1);
        }
        itemHandler.setStackInSlot(SLOT_OUTPUT, output);
    }

    @Override
    public Component getDisplayName() {
        return Component.translatable("block.fib_mod.thermal_incubator");
    }

    @Nullable
    @Override
    public AbstractContainerMenu createMenu(int containerId, Inventory playerInv, Player player) {
        return new ThermalIncubatorMenu(containerId, playerInv, this, this.data);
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
