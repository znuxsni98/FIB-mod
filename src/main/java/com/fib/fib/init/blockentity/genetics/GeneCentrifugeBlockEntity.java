package com.fib.fib.init.blockentity.genetics;

import com.fib.fib.genetics.gene.GeneRegistry;
import com.fib.fib.gui.container.menu.genetics.GeneCentrifugeMenu;
import com.fib.fib.init.block.custom.genetics.AbstractGeneMachineBlock;
import com.fib.fib.init.blockentity.ModBlockEntities;
import com.fib.fib.init.item.ModItems;
import com.fib.fib.init.item.custom.genetics.GeneSampleItem;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.MenuProvider;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.inventory.ContainerData;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.alchemy.PotionUtils;
import net.minecraft.world.item.alchemy.Potions;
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
import software.bernie.geckolib.animatable.GeoBlockEntity;
import software.bernie.geckolib.core.animatable.instance.AnimatableInstanceCache;
import software.bernie.geckolib.core.animation.AnimatableManager;
import software.bernie.geckolib.core.animation.AnimationController;
import software.bernie.geckolib.core.animation.RawAnimation;
import software.bernie.geckolib.util.GeckoLibUtil;

import java.util.List;

/**
 * 基因离心提纯机方块实体：
 * <ul>
 *   <li>槽位 0：主输入（血肉重铸精华提取器产出的生物精华 {@code biomancy:essence}，或纯度 &lt; 100 的基因样本）</li>
 *   <li>槽位 1：培养基/溶剂（水瓶、糖、骨粉，或血肉重铸血清/药剂/营养膏；使用血肉重铸药剂作为高效溶剂时可显著提升提取纯度并降低稳定度损耗）</li>
 *   <li>槽位 2：主输出（基因样本）</li>
 *   <li>槽位 3：副产物输出（25% 概率产出突变废液）</li>
 * </ul>
 */
public class GeneCentrifugeBlockEntity extends BlockEntity implements MenuProvider, GeoBlockEntity {

    public static final int SLOT_INPUT = 0;
    public static final int SLOT_SOLVENT = 1;
    public static final int SLOT_OUTPUT = 2;
    public static final int SLOT_BYPRODUCT = 3;

    public static final int MAX_ENERGY = 40000;
    public static final int ENERGY_PER_TICK = 25;
    public static final int MAX_PROGRESS = 80;

    private final ItemStackHandler itemHandler = new ItemStackHandler(4) {
        @Override
        protected void onContentsChanged(int slot) {
            setChanged();
        }

        @Override
        public boolean isItemValid(int slot, @NotNull ItemStack stack) {
            return switch (slot) {
                case SLOT_INPUT -> isEssenceItem(stack) || (stack.getItem() instanceof GeneSampleItem && !GeneSampleItem.isBloodSample(stack));
                case SLOT_SOLVENT -> isEmptyContainer(stack) || isSolventItem(stack);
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

    public GeneCentrifugeBlockEntity(BlockPos pos, BlockState state) {
        super(ModBlockEntities.GENE_CENTRIFUGE_BE.get(), pos, state);
    }

    public ItemStackHandler getItemHandler() {
        return itemHandler;
    }

    public ContainerData getContainerData() {
        return data;
    }

    /**
     * 仅接受血肉重铸（Biomancy）精华提取器提取的生物精华（如 {@code biomancy:essence}）。
     */
    public static boolean isEssenceItem(ItemStack stack) {
        if (stack.isEmpty()) {
            return false;
        }
        ResourceLocation key = ForgeRegistries.ITEMS.getKey(stack.getItem());
        if (key == null) {
            return false;
        }
        return "biomancy".equals(key.getNamespace()) && key.getPath().contains("essence");
    }

    /**
     * 是否为血肉重铸（Biomancy）血清/药剂/营养介质（作为高效增强溶剂）。
     */
    public static boolean isBiomancySerumSolvent(ItemStack stack) {
        if (stack.isEmpty()) {
            return false;
        }
        ResourceLocation key = ForgeRegistries.ITEMS.getKey(stack.getItem());
        if (key == null || !"biomancy".equals(key.getNamespace())) {
            return false;
        }
        String path = key.getPath();
        return path.contains("serum")
                || path.equals("healing_additive")
                || path.equals("unstable_compound")
                || path.equals("nutrient_paste")
                || path.equals("nutrient_bar")
                || path.equals("absorption_boost")
                || path.equals("breeding_stimulant")
                || path.equals("insomnia_cure");
    }

    public static boolean isEmptyContainer(ItemStack stack) {
        return !stack.isEmpty() && stack.is(ModItems.EMPTY_SAMPLE_CONTAINER.get());
    }

    public static boolean isSolventItem(ItemStack stack) {
        if (stack.isEmpty()) {
            return false;
        }
        if (isBiomancySerumSolvent(stack)) {
            return true;
        }
        if (stack.is(Items.SUGAR) || stack.is(Items.BONE_MEAL)) {
            return true;
        }
        if (stack.is(Items.POTION) && PotionUtils.getPotion(stack) == Potions.WATER) {
            return true;
        }
        ResourceLocation key = ForgeRegistries.ITEMS.getKey(stack.getItem());
        return key != null && (key.getPath().contains("nutrient") || key.getPath().contains("serum"));
    }

    public static void serverTick(Level level, BlockPos pos, BlockState state, GeneCentrifugeBlockEntity be) {
        boolean canRun = be.canProcess();
        boolean running = false;

        if (canRun && be.energyStorage.getEnergyStored() >= ENERGY_PER_TICK) {
            be.consumeEnergy(ENERGY_PER_TICK);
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

    private void consumeEnergy(int amount) {
        int current = energyStorage.getEnergyStored();
        int next = Math.max(0, current - amount);
        energyStorage.deserializeNBT(net.minecraft.nbt.IntTag.valueOf(next));
    }

    private boolean canProcess() {
        ItemStack input = itemHandler.getStackInSlot(SLOT_INPUT);
        if (input.isEmpty()) {
            return false;
        }
        if (!itemHandler.getStackInSlot(SLOT_OUTPUT).isEmpty()) {
            return false;
        }
        if (isEssenceItem(input)) {
            return isEmptyContainer(itemHandler.getStackInSlot(SLOT_SOLVENT));
        }
        if (input.getItem() instanceof GeneSampleItem && !GeneSampleItem.isBloodSample(input)) {
            return GeneSampleItem.getPurity(input) < 100;
        }
        return false;
    }

    private void finishProcess(Level level) {
        ItemStack input = itemHandler.getStackInSlot(SLOT_INPUT);
        ItemStack solvent = itemHandler.getStackInSlot(SLOT_SOLVENT);
        boolean bioBoost = isBiomancySerumSolvent(solvent);

        if (isEssenceItem(input)) {
            String sourceEntity = extractSourceEntityFromEssence(input);
            List<ResourceLocation> rolled = GeneRegistry.rollSampleGenes(sourceEntity, level.random);
            int basePurity = bioBoost ? 55 : 30;
            int baseStability = bioBoost ? 92 : 85;
            ItemStack sample = GeneSampleItem.createSample(rolled, basePurity, baseStability, false, sourceEntity);
            itemHandler.setStackInSlot(SLOT_OUTPUT, sample);
            input.shrink(1);
            solvent.shrink(1);
        } else if (input.getItem() instanceof GeneSampleItem) {
            ItemStack purified = input.copy();
            purified.setCount(1);
            int purityGain = bioBoost ? 30 : 20;
            int stabPenalty = bioBoost ? 4 : (isSolventItem(solvent) ? 8 : 15);
            int nextPurity = Math.min(100, GeneSampleItem.getPurity(purified) + purityGain);
            int nextStability = Math.max(0, GeneSampleItem.getStability(purified) - stabPenalty);
            GeneSampleItem.setPurity(purified, nextPurity);
            GeneSampleItem.setStability(purified, nextStability);
            itemHandler.setStackInSlot(SLOT_OUTPUT, purified);
            input.shrink(1);
            if (isSolventItem(solvent)) {
                consumeSolvent(solvent);
            }
        }

        // 25% 概率产出突变废液副产物
        if (level.random.nextFloat() < 0.25F) {
            ItemStack byp = itemHandler.getStackInSlot(SLOT_BYPRODUCT);
            if (byp.isEmpty()) {
                itemHandler.setStackInSlot(SLOT_BYPRODUCT, new ItemStack(ModItems.MUTAGEN_SLUDGE.get()));
            } else if (byp.is(ModItems.MUTAGEN_SLUDGE.get()) && byp.getCount() < byp.getMaxStackSize()) {
                byp.grow(1);
            }
        }
    }

    private void consumeSolvent(ItemStack solvent) {
        if (solvent.isEmpty()) {
            return;
        }
        if (solvent.is(Items.POTION) && solvent.getCount() == 1) {
            itemHandler.setStackInSlot(SLOT_SOLVENT, new ItemStack(Items.GLASS_BOTTLE));
        } else {
            solvent.shrink(1);
        }
    }

    @Nullable
    private static String extractSourceEntityFromEssence(ItemStack essence) {
        CompoundTag tag = essence.getTag();
        if (tag == null) {
            return null;
        }
        if (tag.contains("essence_data", CompoundTag.TAG_COMPOUND)) {
            CompoundTag sub = tag.getCompound("essence_data");
            if (sub.contains("entity_type")) {
                return sub.getString("entity_type");
            }
            if (sub.contains("entity_id")) {
                return sub.getString("entity_id");
            }
        }
        if (tag.contains("entity_type")) {
            return tag.getString("entity_type");
        }
        if (tag.contains("EntityType")) {
            return tag.getString("EntityType");
        }
        if (tag.contains("entity_id")) {
            return tag.getString("entity_id");
        }
        if (tag.contains("Entity")) {
            return tag.getString("Entity");
        }
        return null;
    }

    @Override
    public Component getDisplayName() {
        return Component.translatable("block.fib_mod.gene_centrifuge");
    }

    @Nullable
    @Override
    public AbstractContainerMenu createMenu(int containerId, Inventory playerInv, Player player) {
        return new GeneCentrifugeMenu(containerId, playerInv, this, this.data);
    }

    @Override
    public void onLoad() {
        super.onLoad();
        lazyItemHandler = LazyOptional.of(() -> new OutputOnlyExtractHandler(itemHandler, SLOT_OUTPUT, SLOT_BYPRODUCT));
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
        energyStorage.deserializeNBT(net.minecraft.nbt.IntTag.valueOf(tag.getInt("Energy")));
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
