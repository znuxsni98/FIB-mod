package com.fib.fib.datagen;

import com.fib.fib.FIBMod;
import com.fib.fib.init.block.ModBlocks;
import net.minecraft.core.HolderLookup;
import net.minecraft.data.PackOutput;
import net.minecraft.tags.BlockTags;
import net.minecraftforge.common.data.BlockTagsProvider;
import net.minecraftforge.common.data.ExistingFileHelper;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.util.concurrent.CompletableFuture;

/**
 * 方块标签数据生成器（与 {@code data/minecraft/tags/blocks/mineable/} 手写标签保持一致）。
 */
public class ModBlockTagsProvider extends BlockTagsProvider {
    public ModBlockTagsProvider(PackOutput output, CompletableFuture<HolderLookup.Provider> lookupProvider,
                                @Nullable ExistingFileHelper existingFileHelper) {
        super(output, lookupProvider, FIBMod.MOD_ID, existingFileHelper);
    }

    @Override
    protected void addTags(HolderLookup.@NotNull Provider pProvider) {
        this.tag(BlockTags.MINEABLE_WITH_PICKAXE)
                .add(
                        ModBlocks.CONCRETE_BARRIER.get(),
                        ModBlocks.STREET_HYDRANT.get(),
                        ModBlocks.RUSTED_DUMPSTER.get(),
                        ModBlocks.BROKEN_STREET_LAMP_POST.get(),
                        ModBlocks.MANHOLE_COVER.get(),
                        ModBlocks.WEATHERED_CONCRETE_PANEL.get(),
                        ModBlocks.CRACKED_TILE_FLOOR.get(),
                        ModBlocks.METAL_LOCKER.get(),
                        ModBlocks.POLAR_VENT_RADIATOR.get(),
                        ModBlocks.INSULATED_BULKHEAD_DOOR.get(),
                        ModBlocks.RUINED_OBSIDIAN_PILLAR.get(),
                        ModBlocks.ANCIENT_BRONZE_BRAZIER.get(),
                        ModBlocks.CHARRED_RELIC_ALTAR.get(),
                        ModBlocks.RTG.get(),
                        ModBlocks.SOLAR_PANEL.get(),
                        ModBlocks.ROTATING_WARNING_LIGHT.get(),
                        ModBlocks.CHAIN_LINK_FENCE.get()
                );

        this.tag(BlockTags.MINEABLE_WITH_AXE)
                .add(
                        ModBlocks.SHUTTERED_WINDOW.get(),
                        ModBlocks.OFFICE_CUBICLE_WALL.get(),
                        ModBlocks.CARBONIZED_LOG.get(),
                        ModBlocks.CARBONIZED_PLANKS.get(),
                        ModBlocks.CARBONIZED_STAIRS.get(),
                        ModBlocks.CARBONIZED_SLAB.get(),
                        ModBlocks.CHARRED_WOOD_PILE.get(),
                        ModBlocks.LARGE_CHARRED_WOOD_PILE.get()
                );
    }
}
