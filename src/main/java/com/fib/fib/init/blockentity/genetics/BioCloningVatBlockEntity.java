package com.fib.fib.init.blockentity.genetics;

import com.fib.fib.genetics.capability.GeneDataProvider;
import com.fib.fib.genetics.gene.GeneDefinition;
import com.fib.fib.genetics.gene.GeneRegistry;
import com.fib.fib.genetics.runtime.GeneRuntimeHandler;
import com.fib.fib.gui.container.menu.genetics.BioCloningVatMenu;
import com.fib.fib.init.block.custom.genetics.AbstractGeneMachineBlock;
import com.fib.fib.init.blockentity.ModBlockEntities;
import com.fib.fib.init.item.custom.genetics.GeneBlueprintItem;
import com.fib.fib.init.item.custom.genetics.GeneSampleItem;
import com.fib.fib.init.item.custom.genetics.MutagenSludgeItem;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.core.registries.Registries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.IntTag;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.tags.TagKey;
import net.minecraft.world.MenuProvider;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.TamableAnimal;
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
import software.bernie.geckolib.animatable.GeoBlockEntity;
import software.bernie.geckolib.core.animatable.instance.AnimatableInstanceCache;
import software.bernie.geckolib.core.animation.AnimatableManager;
import software.bernie.geckolib.core.animation.AnimationController;
import software.bernie.geckolib.core.animation.RawAnimation;
import software.bernie.geckolib.util.GeckoLibUtil;

import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.UUID;

/**
 * 生物克隆舱方块实体（Phase 3，软联动机械动力生物科技 create_biotech 与血肉模组）：
 * <ul>
 *   <li>槽位 0：主模板（基因蓝图（不消耗）或已测序基因样本（消耗）），决定物种与基础基因。</li>
 *   <li>槽位 1：生物质营养料（腐肉、生肉、骨粉、突变废液，或 biomancy/create_biotech 生物质）。</li>
 *   <li>槽位 2：可选强化基因样本（与主模板重叠的基因将自动纯合为 AA 1.35× 克隆体）。</li>
 * </ul>
 */
public class BioCloningVatBlockEntity extends BlockEntity implements MenuProvider, GeoBlockEntity {

    public static final int SLOT_TEMPLATE = 0;
    public static final int SLOT_BIOMASS = 1;
    public static final int SLOT_EXTRA_SAMPLE = 2;

    public static final int MAX_ENERGY = 80000;
    public static final int ENERGY_PER_TICK = 50;
    public static final int MAX_PROGRESS = 120;

    private static final TagKey<EntityType<?>> FORGE_BOSSES_TAG =
            TagKey.create(Registries.ENTITY_TYPE, new ResourceLocation("forge", "bosses"));
    private static final TagKey<EntityType<?>> COMMON_BOSSES_TAG =
            TagKey.create(Registries.ENTITY_TYPE, new ResourceLocation("c", "bosses"));

    private static final Set<String> BLOCKED_BOSS_IDS = Set.of(
            "minecraft:ender_dragon",
            "minecraft:wither",
            "minecraft:warden",
            "minecraft:elder_guardian",
            "minecraft:player",
            "spore:proto",
            "fib_mod:hajji_author"
    );

    private final ItemStackHandler itemHandler = new ItemStackHandler(3) {
        @Override
        protected void onContentsChanged(int slot) {
            setChanged();
        }

        @Override
        public boolean isItemValid(int slot, @NotNull ItemStack stack) {
            return switch (slot) {
                case SLOT_TEMPLATE -> stack.getItem() instanceof GeneBlueprintItem
                        || stack.getItem() instanceof GeneSampleItem;
                case SLOT_BIOMASS -> isBiomassItem(stack);
                case SLOT_EXTRA_SAMPLE -> stack.getItem() instanceof GeneSampleItem;
                default -> false;
            };
        }
    };

    private final EnergyStorage energyStorage = new EnergyStorage(MAX_ENERGY, 1000, 0) {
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
    @Nullable
    private UUID ownerUuid = null;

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

    public BioCloningVatBlockEntity(BlockPos pos, BlockState state) {
        super(ModBlockEntities.BIO_CLONING_VAT_BE.get(), pos, state);
    }

    public ItemStackHandler getItemHandler() { return itemHandler; }
    public ContainerData getContainerData() { return data; }

    public void setOwnerUuid(@Nullable UUID uuid) {
        this.ownerUuid = uuid;
        setChanged();
    }

    public static boolean isBiomassItem(ItemStack stack) {
        if (stack.isEmpty()) return false;
        if (stack.is(Items.ROTTEN_FLESH) || stack.is(Items.BEEF) || stack.is(Items.PORKCHOP)
                || stack.is(Items.MUTTON) || stack.is(Items.BONE_MEAL)
                || stack.getItem() instanceof MutagenSludgeItem) {
            return true;
        }
        ResourceLocation key = ForgeRegistries.ITEMS.getKey(stack.getItem());
        if (key == null) return false;
        String ns = key.getNamespace();
        String path = key.getPath();
        return "create_biotech".equals(ns) || "biomancy".equals(ns)
                || path.contains("biomass") || path.contains("flesh") || path.contains("nutrient");
    }

    public static void serverTick(Level level, BlockPos pos, BlockState state, BioCloningVatBlockEntity be) {
        boolean canRun = be.canClone();
        boolean running = false;

        if (canRun && be.energyStorage.getEnergyStored() >= ENERGY_PER_TICK) {
            be.energyStorage.deserializeNBT(IntTag.valueOf(be.energyStorage.getEnergyStored() - ENERGY_PER_TICK));
            be.progress++;
            running = true;
            if (be.progress >= MAX_PROGRESS) {
                if (level instanceof ServerLevel sl) {
                    be.spawnClone(sl, pos);
                }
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

    private boolean canClone() {
        ItemStack tpl = itemHandler.getStackInSlot(SLOT_TEMPLATE);
        ItemStack bio = itemHandler.getStackInSlot(SLOT_BIOMASS);
        if (tpl.isEmpty() || !isBiomassItem(bio) || bio.getCount() < 2) {
            return false;
        }
        if (tpl.getItem() instanceof GeneBlueprintItem) {
            return !GeneBlueprintItem.getGenes(tpl).isEmpty();
        }
        if (tpl.getItem() instanceof GeneSampleItem) {
            return GeneSampleItem.isIdentified(tpl) && !GeneSampleItem.getGenes(tpl).isEmpty();
        }
        return false;
    }

    private void spawnClone(ServerLevel level, BlockPos pos) {
        ItemStack tpl = itemHandler.getStackInSlot(SLOT_TEMPLATE);
        ItemStack bio = itemHandler.getStackInSlot(SLOT_BIOMASS);
        ItemStack extra = itemHandler.getStackInSlot(SLOT_EXTRA_SAMPLE);

        List<ResourceLocation> genes = new ArrayList<>();
        String sourceEntityId = null;
        boolean consumeTemplate = false;
        boolean consumeExtra = false;

        if (tpl.getItem() instanceof GeneBlueprintItem) {
            genes.addAll(GeneBlueprintItem.getGenes(tpl));
            CompoundTag tag = tpl.getTag();
            if (tag != null && tag.contains(GeneBlueprintItem.TAG_SOURCE)) {
                sourceEntityId = tag.getString(GeneBlueprintItem.TAG_SOURCE);
            }
        } else if (tpl.getItem() instanceof GeneSampleItem) {
            genes.addAll(GeneSampleItem.getGenes(tpl));
            sourceEntityId = GeneSampleItem.getSourceEntity(tpl);
            consumeTemplate = true;
        }

        if (extra.getItem() instanceof GeneSampleItem && GeneSampleItem.isIdentified(extra)) {
            genes.addAll(GeneSampleItem.getGenes(extra));
            consumeExtra = true;
        }

        EntityType<?> entityType = resolveEntityType(sourceEntityId);
        Entity created = entityType.create(level);
        if (!(created instanceof LivingEntity living)) {
            if (created != null) {
                created.discard();
            }
            return;
        }

        if (consumeTemplate) {
            tpl.shrink(1);
        }
        if (consumeExtra) {
            extra.shrink(1);
        }
        bio.shrink(2);

        BlockPos spawnPos = pos.above();
        if (!level.getBlockState(spawnPos).isAir()) {
            spawnPos = pos.relative(getBlockState().getValue(AbstractGeneMachineBlock.FACING));
        }
        living.moveTo(spawnPos.getX() + 0.5D, spawnPos.getY() + 0.1D, spawnPos.getZ() + 0.5D,
                level.random.nextFloat() * 360.0F, 0.0F);

        GeneDataProvider.get(living).ifPresent(data -> {
            for (ResourceLocation geneId : genes) {
                GeneDefinition def = GeneRegistry.get(geneId);
                if (def != null && def.getHostFilter().allows(living)) {
                    data.addOrUpgradeGene(geneId);
                }
            }
        });

        GeneRuntimeHandler.refreshAttributes(living);
        living.setHealth(living.getMaxHealth());

        CompoundTag persistent = living.getPersistentData();
        persistent.putBoolean("FIBClone", true);
        if (ownerUuid != null) {
            persistent.putUUID("FIBCloneOwner", ownerUuid);
        }
        if (living instanceof Mob mob) {
            mob.setPersistenceRequired();
        }
        if (living instanceof TamableAnimal tamable && ownerUuid != null) {
            tamable.setTame(true);
            tamable.setOwnerUUID(ownerUuid);
        }
        living.setCustomName(Component.translatable("entity.fib_mod.clone_prefix", living.getType().getDescription())
                .withStyle(ChatFormatting.AQUA));

        level.addFreshEntity(living);
        level.sendParticles(ParticleTypes.HAPPY_VILLAGER,
                living.getX(), living.getY() + 0.8D, living.getZ(), 20, 0.5, 0.6, 0.5, 0.05);
        level.playSound(null, pos, SoundEvents.BREWING_STAND_BREW, SoundSource.BLOCKS, 1.0F, 1.1F);
    }

    private static EntityType<?> resolveEntityType(@Nullable String entityId) {
        if (entityId != null && !entityId.isEmpty() && !BLOCKED_BOSS_IDS.contains(entityId)) {
            ResourceLocation rl = ResourceLocation.tryParse(entityId);
            if (rl != null && ForgeRegistries.ENTITY_TYPES.containsKey(rl)) {
                EntityType<?> type = ForgeRegistries.ENTITY_TYPES.getValue(rl);
                if (type != null && !type.is(FORGE_BOSSES_TAG) && !type.is(COMMON_BOSSES_TAG)) {
                    return type;
                }
            }
        }
        return EntityType.WOLF;
    }

    @Override
    public Component getDisplayName() {
        return Component.translatable("block.fib_mod.bio_cloning_vat");
    }

    @Nullable
    @Override
    public AbstractContainerMenu createMenu(int containerId, Inventory playerInv, Player player) {
        return new BioCloningVatMenu(containerId, playerInv, this, this.data);
    }

    @Override
    public void onLoad() {
        super.onLoad();
        lazyItemHandler = LazyOptional.of(() -> new OutputOnlyExtractHandler(itemHandler));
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
        if (ownerUuid != null) {
            tag.putUUID("OwnerUuid", ownerUuid);
        }
    }

    @Override
    public void load(CompoundTag tag) {
        super.load(tag);
        if (tag.contains("Inventory")) itemHandler.deserializeNBT(tag.getCompound("Inventory"));
        energyStorage.deserializeNBT(IntTag.valueOf(tag.getInt("Energy")));
        progress = tag.getInt("Progress");
        ownerUuid = tag.hasUUID("OwnerUuid") ? tag.getUUID("OwnerUuid") : null;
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
