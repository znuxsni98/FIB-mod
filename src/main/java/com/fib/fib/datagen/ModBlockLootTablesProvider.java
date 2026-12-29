package com.fib.fib.datagen;

import com.fib.fib.init.block.ModBlocks;
import net.minecraft.data.loot.BlockLootSubProvider;
import net.minecraft.world.flag.FeatureFlags;
import net.minecraft.world.level.block.Block;
import net.minecraftforge.registries.RegistryObject;

import java.util.Set;

public class ModBlockLootTablesProvider extends BlockLootSubProvider {

    public ModBlockLootTablesProvider() {
        super(Set.of(), FeatureFlags.REGISTRY.allFlags());
    }

    @Override
    protected void generate() {
        //方块掉落
        dropSelf(ModBlocks.ICE_MAKER.get());
        dropSelf(ModBlocks.RADIO_STATION.get());
        dropSelf(ModBlocks.SCIENTISTS_EXPERIMENTAL_PLATFORM.get());
        dropSelf(ModBlocks.BOWL_BLOCK.get());
        dropSelf(ModBlocks.ENGINEER_WORKBENCH.get());
        dropSelf(ModBlocks.CRATE.get());
        dropSelf(ModBlocks.OIL_DRUM.get());
        dropSelf(ModBlocks.TRASH_CAN.get());
        dropSelf(ModBlocks.CORPSE_1.get());
        dropSelf(ModBlocks.CORPSE_2.get());
        dropSelf(ModBlocks.CORPSE_3.get());
        dropSelf(ModBlocks.CORPSE_4.get());
        dropSelf(ModBlocks.CORPSE_5.get());
        dropSelf(ModBlocks.CORPSE_6.get());
        dropSelf(ModBlocks.CORPSE_7.get());
        dropSelf(ModBlocks.CORPSE_8.get());
        dropSelf(ModBlocks.CORPSE_9.get());
        dropSelf(ModBlocks.CORPSE_10.get());
        dropSelf(ModBlocks.CORPSE_11.get());
        dropSelf(ModBlocks.CORPSE_12.get());
        dropSelf(ModBlocks.CHAIN_LINK_FENCE.get());
        dropSelf(ModBlocks.RU_MENG_DOLL.get());
        dropSelf(ModBlocks.ROTATING_WARNING_LIGHT.get());
        dropSelf(ModBlocks.RTG.get());
        // 炮塔供电方块：炮塔 v5 重构新增，此前漏登记导致 runData 的 knownBlocks 校验直接失败
        dropSelf(ModBlocks.TURRET_POWER_SUPPLY.get());

        // 核爆产物方块（手写战利品表在 data/fib_mod/loot_tables/blocks 下已有同名文件，
        // 这里仍然登记，保证 datagen 的 knownBlocks 校验不会报「缺表」）
        dropSelf(ModBlocks.CARBONIZED_LOG.get());
        dropSelf(ModBlocks.CARBONIZED_PLANKS.get());
        dropSelf(ModBlocks.CONTAMINATED_SOIL.get());
        dropSelf(ModBlocks.RADIOACTIVE_DUST.get());
        dropSelf(ModBlocks.CARBONIZED_STAIRS.get());
        dropSelf(ModBlocks.CARBONIZED_SLAB.get());
        dropSelf(ModBlocks.CHARRED_WOOD_PILE.get());
        dropSelf(ModBlocks.LARGE_CHARRED_WOOD_PILE.get());

        // 城市建筑与功能方块
        dropSelf(ModBlocks.TRAFFIC_CONE.get());
        dropSelf(ModBlocks.CONCRETE_BARRIER.get());
        dropSelf(ModBlocks.STREET_HYDRANT.get());
        dropSelf(ModBlocks.RUSTED_DUMPSTER.get());
        dropSelf(ModBlocks.BROKEN_STREET_LAMP_POST.get());
        dropSelf(ModBlocks.MANHOLE_COVER.get());
        dropSelf(ModBlocks.WEATHERED_CONCRETE_PANEL.get());
        dropSelf(ModBlocks.CRACKED_TILE_FLOOR.get());
        dropSelf(ModBlocks.SHUTTERED_WINDOW.get());
        dropSelf(ModBlocks.OFFICE_CUBICLE_WALL.get());
        dropSelf(ModBlocks.HOSPITAL_CURTAIN.get());
        dropSelf(ModBlocks.METAL_LOCKER.get());
        dropSelf(ModBlocks.POLAR_VENT_RADIATOR.get());
        add(ModBlocks.INSULATED_BULKHEAD_DOOR.get(),
                block -> createDoorTable(ModBlocks.INSULATED_BULKHEAD_DOOR.get()));
        dropSelf(ModBlocks.NEON_SIGN_BOARD.get());
        dropSelf(ModBlocks.RUINED_OBSIDIAN_PILLAR.get());
        dropSelf(ModBlocks.ANCIENT_BRONZE_BRAZIER.get());
        dropSelf(ModBlocks.CHARRED_RELIC_ALTAR.get());

        // Stage 2 巨构与战术建筑方块
        dropSelf(ModBlocks.RIBBED_CONCRETE_WALL.get());
        dropSelf(ModBlocks.HAZARD_STRIPE_CONCRETE.get());
        dropSelf(ModBlocks.REINFORCED_STEEL_PLATING.get());
        dropSelf(ModBlocks.CORRUGATED_METAL_SHEET.get());
        dropSelf(ModBlocks.HEAVY_REINFORCED_GLASS.get());
        add(ModBlocks.BLAST_AIRLOCK_DOOR.get(), block -> createDoorTable(ModBlocks.BLAST_AIRLOCK_DOOR.get()));
        dropSelf(ModBlocks.INDUSTRIAL_CATWALK_GRATE.get());
        dropSelf(ModBlocks.CATWALK_RAILING.get());
        dropSelf(ModBlocks.STEEL_INDUSTRIAL_LADDER.get());
        dropSelf(ModBlocks.CLEANROOM_WALL_PANEL.get());
        dropSelf(ModBlocks.CLEANROOM_FLOOR_TILE.get());
        dropSelf(ModBlocks.EMERGENCY_BULKHEAD_LAMP.get());
        dropSelf(ModBlocks.INDUSTRIAL_VENT_DUCT.get());
        dropSelf(ModBlocks.SANDBAG_BARRICADE.get());
        dropSelf(ModBlocks.STEEL_FIRING_EMBRASURE.get());
        dropSelf(ModBlocks.DECONTAMINATION_SHOWER.get());
    }

    @Override
    protected Iterable<Block> getKnownBlocks() {
        // 核心修改：直接比对 RegistryObject 引用排除太阳能板，绝不在类加载期调用 .get() 导致过早触发注册表检查
        return ModBlocks.BLOCKS.getEntries().stream()
                .filter(regObj -> regObj != ModBlocks.SOLAR_PANEL)
                .map(RegistryObject::get)
                ::iterator;
    }
}