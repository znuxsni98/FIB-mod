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
                        ModBlocks.VAULT_GATE.get(),
                        ModBlocks.VAULT_WALL.get(),
                        ModBlocks.OIL_DRUM.get(),
                        ModBlocks.TRASH_CAN.get(),
                        ModBlocks.ICE_MAKER.get(),
                        ModBlocks.RADIO_STATION.get(),
                        ModBlocks.TURRET_POWER_SUPPLY.get(),
                        ModBlocks.BOWL_BLOCK.get(),
                        ModBlocks.ENGINEER_WORKBENCH.get(),
                        ModBlocks.SCIENTISTS_EXPERIMENTAL_PLATFORM.get(),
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
                        ModBlocks.NEON_SIGN_BOARD.get(),
                        ModBlocks.RUINED_OBSIDIAN_PILLAR.get(),
                        ModBlocks.ANCIENT_BRONZE_BRAZIER.get(),
                        ModBlocks.CHARRED_RELIC_ALTAR.get(),
                        ModBlocks.RTG.get(),
                        ModBlocks.SOLAR_PANEL.get(),
                        ModBlocks.ROTATING_WARNING_LIGHT.get(),
                        ModBlocks.CHAIN_LINK_FENCE.get(),
                        ModBlocks.BIO_REACTOR.get(),
                        ModBlocks.CRYO_BOMB.get(),
                        ModBlocks.GENE_CENTRIFUGE.get(),
                        ModBlocks.GENE_SEQUENCER.get(),
                        ModBlocks.GENE_SPLICER.get(),
                        ModBlocks.THERMAL_INCUBATOR.get(),
                        ModBlocks.GENE_SYNTHESIZER.get(),
                        ModBlocks.BIO_CLONING_VAT.get(),
                        ModBlocks.RIBBED_CONCRETE_WALL.get(),
                        ModBlocks.HAZARD_STRIPE_CONCRETE.get(),
                        ModBlocks.REINFORCED_STEEL_PLATING.get(),
                        ModBlocks.CORRUGATED_METAL_SHEET.get(),
                        ModBlocks.HEAVY_REINFORCED_GLASS.get(),
                        ModBlocks.BLAST_AIRLOCK_DOOR.get(),
                        ModBlocks.INDUSTRIAL_CATWALK_GRATE.get(),
                        ModBlocks.CATWALK_RAILING.get(),
                        ModBlocks.STEEL_INDUSTRIAL_LADDER.get(),
                        ModBlocks.CLEANROOM_WALL_PANEL.get(),
                        ModBlocks.CLEANROOM_FLOOR_TILE.get(),
                        ModBlocks.EMERGENCY_BULKHEAD_LAMP.get(),
                        ModBlocks.INDUSTRIAL_VENT_DUCT.get(),
                        ModBlocks.STEEL_FIRING_EMBRASURE.get(),
                        ModBlocks.DECONTAMINATION_SHOWER.get()
                );

        this.tag(BlockTags.MINEABLE_WITH_AXE)
                .add(
                        ModBlocks.CRATE.get(),
                        ModBlocks.RU_MENG_DOLL.get(),
                        ModBlocks.TRAFFIC_CONE.get(),
                        ModBlocks.HOSPITAL_CURTAIN.get(),
                        ModBlocks.SHUTTERED_WINDOW.get(),
                        ModBlocks.OFFICE_CUBICLE_WALL.get(),
                        ModBlocks.CARBONIZED_LOG.get(),
                        ModBlocks.CARBONIZED_PLANKS.get(),
                        ModBlocks.CARBONIZED_STAIRS.get(),
                        ModBlocks.CARBONIZED_SLAB.get(),
                        ModBlocks.CHARRED_WOOD_PILE.get(),
                        ModBlocks.LARGE_CHARRED_WOOD_PILE.get()
                );

        this.tag(BlockTags.MINEABLE_WITH_SHOVEL)
                .add(
                        ModBlocks.CONTAMINATED_SOIL.get(),
                        ModBlocks.RADIOACTIVE_DUST.get(),
                        ModBlocks.CORPSE_1.get(),
                        ModBlocks.CORPSE_2.get(),
                        ModBlocks.CORPSE_3.get(),
                        ModBlocks.CORPSE_4.get(),
                        ModBlocks.CORPSE_5.get(),
                        ModBlocks.CORPSE_6.get(),
                        ModBlocks.CORPSE_7.get(),
                        ModBlocks.CORPSE_8.get(),
                        ModBlocks.CORPSE_9.get(),
                        ModBlocks.CORPSE_10.get(),
                        ModBlocks.CORPSE_11.get(),
                        ModBlocks.CORPSE_12.get(),
                        ModBlocks.SANDBAG_BARRICADE.get()
                );
    }
}
