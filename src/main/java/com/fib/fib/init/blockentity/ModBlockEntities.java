package com.fib.fib.init.blockentity;

import com.fib.fib.FIBMod;
import com.fib.fib.init.block.ModBlocks;
import com.fib.fib.init.blockentity.corpse.Corpse1BlockEntity;
import com.fib.fib.init.blockentity.corpse.Corpse2BlockEntity;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraftforge.eventbus.api.IEventBus;
import net.minecraftforge.registries.DeferredRegister;
import net.minecraftforge.registries.ForgeRegistries;
import net.minecraftforge.registries.RegistryObject;

public class ModBlockEntities {

    public static final DeferredRegister<BlockEntityType<?>> BLOCK_ENTITIES =
            DeferredRegister.create(ForgeRegistries.BLOCK_ENTITY_TYPES, FIBMod.MOD_ID);



    public static final RegistryObject<BlockEntityType<IceMakerBlockEntity>>
            ICE_MAKER_BE =
            BLOCK_ENTITIES.register("ice_maker_be", () ->

                    BlockEntityType.Builder.of(
                            IceMakerBlockEntity::new,
                            ModBlocks.ICE_MAKER.get()
                    ).build(null)
            );

    public static final RegistryObject<BlockEntityType<CrateBlockEntity>>
            CRATE_BE =
            BLOCK_ENTITIES.register("crate_be", () ->

                    BlockEntityType.Builder.of(
                            CrateBlockEntity::new,
                            ModBlocks.CRATE.get()
                    ).build(null)
            );

    public static final RegistryObject<BlockEntityType<TrashCanBlockEntity>>
            TRASH_CAN_BE =
            BLOCK_ENTITIES.register("trash_can_be", () ->

                    BlockEntityType.Builder.of(
                            TrashCanBlockEntity::new,
                            ModBlocks.TRASH_CAN.get()
                    ).build(null)
            );

    public static final RegistryObject<BlockEntityType<Corpse1BlockEntity>>
            CORPSE1_BE =
            BLOCK_ENTITIES.register("corpse1_be", () ->

                    BlockEntityType.Builder.of(
                            Corpse1BlockEntity::new,
                            ModBlocks.CORPSE_1.get()
                    ).build(null)
            );

    public static final RegistryObject<BlockEntityType<Corpse2BlockEntity>>
            CORPSE2_BE =
            BLOCK_ENTITIES.register("corpse2_be", () ->

                    BlockEntityType.Builder.of(
                            Corpse2BlockEntity::new,
                            ModBlocks.CORPSE_2.get()
                    ).build(null)
            );


    public static final RegistryObject<BlockEntityType<RuMengDollBlockEntity>>
            RU_MENG_DOLL_BE =
            BLOCK_ENTITIES.register("ru_meng_doll_be", () ->

                    BlockEntityType.Builder.of(
                            RuMengDollBlockEntity::new,
                            ModBlocks.RU_MENG_DOLL.get()
                    ).build(null)
            );

    public static final RegistryObject<BlockEntityType<SolarPanelBlockEntity>>
            SOLAR_PANEL_BE =
            BLOCK_ENTITIES.register("solar_panel_be", () ->

                    BlockEntityType.Builder.of(
                            SolarPanelBlockEntity::new,
                            ModBlocks.SOLAR_PANEL.get()
                    ).build(null)
            );

    public static final RegistryObject<BlockEntityType<RTGBlockEntity>>
            RTG_BE =
            BLOCK_ENTITIES.register("rtg_be", () ->

                    BlockEntityType.Builder.of(
                            RTGBlockEntity::new,
                            ModBlocks.RTG.get()
                    ).build(null)
            );

//    public static final RegistryObject<BlockEntityType<OilDrumBlockEntity>>
//            OIL_DRUM_BE =
//            BLOCK_ENTITIES.register("oil_drum_be", () ->
//
//                    BlockEntityType.Builder.of(
//                            OilDrumBlockEntity::new,
//                            ModBlocks.OIL_DRUM.get()
//                    ).build(null)
//            );

    /** 碳化木堆：只为 GeckoLib 的 3D 渲染而存在。 */
    public static final RegistryObject<BlockEntityType<CharredWoodPileBlockEntity>>
            CHARRED_WOOD_PILE_BE =
            BLOCK_ENTITIES.register("charred_wood_pile_be", () ->

                    BlockEntityType.Builder.of(
                            CharredWoodPileBlockEntity::new,
                            // 两种注册项都必须登记：
                            // 少了 LARGE_CHARRED_WOOD_PILE，放置大木堆时它就没有方块实体，
                            // 表现为「大木堆完全不渲染」。
                            ModBlocks.CHARRED_WOOD_PILE.get(),
                            ModBlocks.LARGE_CHARRED_WOOD_PILE.get()
                    ).build(null)
            );

    /** 城市建筑通用储物容器方块实体（垃圾斗、铁皮储物柜共用）。 */
    public static final RegistryObject<BlockEntityType<CityContainerBlockEntity>>
            CITY_CONTAINER_BE =
            BLOCK_ENTITIES.register("city_container_be", () ->
                    BlockEntityType.Builder.of(
                            CityContainerBlockEntity::new,
                            ModBlocks.RUSTED_DUMPSTER.get(),
                            ModBlocks.METAL_LOCKER.get(),
                            ModBlocks.CORPSE_3.get(),
                            ModBlocks.CORPSE_4.get(),
                            ModBlocks.CORPSE_5.get(),
                            ModBlocks.CORPSE_6.get(),
                            ModBlocks.CORPSE_7.get(),
                            ModBlocks.CORPSE_8.get(),
                            ModBlocks.CORPSE_9.get(),
                            ModBlocks.CORPSE_10.get(),
                            ModBlocks.CORPSE_11.get(),
                            ModBlocks.CORPSE_12.get()
                    ).build(null)
            );


    /**
     * 战术电台方块实体（v3）。
     *
     * <p>负责每 10 tick 扫描周围 256 格的实体与炮塔，打包成
     * {@code RadioRadarDataPacket} 发给正在看电台的玩家。</p>
     *
     * <p>之前电台是无方块实体的普通 {@code Block}，导致雷达永远扫不到东西 ——
     * 普通方块没有 tick，无处挂扫描逻辑。</p>
     */
    public static final RegistryObject<BlockEntityType<com.fib.fib.init.blockentity.RadioBlockEntity>>
            RADIO_BE =
            BLOCK_ENTITIES.register("radio_be", () ->
                    BlockEntityType.Builder.of(
                            com.fib.fib.init.blockentity.RadioBlockEntity::new,
                            ModBlocks.RADIO_STATION.get()
                    ).build(null)
            );


    /**
     * 炮塔供电器方块实体（v4）。
     *
     * <p>主动向半径内炮塔推送 FE，替代旧的「炮塔扫描抽电」。</p>
     */
    public static final RegistryObject<BlockEntityType<com.fib.fib.init.blockentity.TurretPowerSupplyBlockEntity>>
            TURRET_POWER_SUPPLY_BE =
            BLOCK_ENTITIES.register("turret_power_supply_be", () ->
                    BlockEntityType.Builder.of(
                            com.fib.fib.init.blockentity.TurretPowerSupplyBlockEntity::new,
                            ModBlocks.TURRET_POWER_SUPPLY.get()
                    ).build(null)
            );


    /** 生化反应炉方块实体。 */
    public static final RegistryObject<BlockEntityType<BioReactorBlockEntity>>
            BIO_REACTOR_BE =
            BLOCK_ENTITIES.register("bio_reactor_be", () ->
                    BlockEntityType.Builder.of(
                            BioReactorBlockEntity::new,
                            ModBlocks.BIO_REACTOR.get()
                    ).build(null)
            );

    /** 冰冻炸弹方块实体。 */
    public static final RegistryObject<BlockEntityType<CryoBombBlockEntity>>
            CRYO_BOMB_BE =
            BLOCK_ENTITIES.register("cryo_bomb_be", () ->
                    BlockEntityType.Builder.of(
                            CryoBombBlockEntity::new,
                            ModBlocks.CRYO_BOMB.get()
                    ).build(null)
            );

    // ---------- 基因工程方块实体（Phase 1） ----------
    public static final RegistryObject<BlockEntityType<com.fib.fib.init.blockentity.genetics.GeneCentrifugeBlockEntity>>
            GENE_CENTRIFUGE_BE =
            BLOCK_ENTITIES.register("gene_centrifuge_be", () ->
                    BlockEntityType.Builder.of(
                            com.fib.fib.init.blockentity.genetics.GeneCentrifugeBlockEntity::new,
                            ModBlocks.GENE_CENTRIFUGE.get()
                    ).build(null)
            );

    public static final RegistryObject<BlockEntityType<com.fib.fib.init.blockentity.genetics.GeneSequencerBlockEntity>>
            GENE_SEQUENCER_BE =
            BLOCK_ENTITIES.register("gene_sequencer_be", () ->
                    BlockEntityType.Builder.of(
                            com.fib.fib.init.blockentity.genetics.GeneSequencerBlockEntity::new,
                            ModBlocks.GENE_SEQUENCER.get()
                    ).build(null)
            );

    public static final RegistryObject<BlockEntityType<com.fib.fib.init.blockentity.genetics.GeneSplicerBlockEntity>>
            GENE_SPLICER_BE =
            BLOCK_ENTITIES.register("gene_splicer_be", () ->
                    BlockEntityType.Builder.of(
                            com.fib.fib.init.blockentity.genetics.GeneSplicerBlockEntity::new,
                            ModBlocks.GENE_SPLICER.get()
                    ).build(null)
            );

    // ---------- 基因工程方块实体（Phase 2 & 3） ----------
    public static final RegistryObject<BlockEntityType<com.fib.fib.init.blockentity.genetics.ThermalIncubatorBlockEntity>>
            THERMAL_INCUBATOR_BE =
            BLOCK_ENTITIES.register("thermal_incubator_be", () ->
                    BlockEntityType.Builder.of(
                            com.fib.fib.init.blockentity.genetics.ThermalIncubatorBlockEntity::new,
                            ModBlocks.THERMAL_INCUBATOR.get()
                    ).build(null)
            );

    public static final RegistryObject<BlockEntityType<com.fib.fib.init.blockentity.genetics.GeneSynthesizerBlockEntity>>
            GENE_SYNTHESIZER_BE =
            BLOCK_ENTITIES.register("gene_synthesizer_be", () ->
                    BlockEntityType.Builder.of(
                            com.fib.fib.init.blockentity.genetics.GeneSynthesizerBlockEntity::new,
                            ModBlocks.GENE_SYNTHESIZER.get()
                    ).build(null)
            );

    public static final RegistryObject<BlockEntityType<com.fib.fib.init.blockentity.genetics.BioCloningVatBlockEntity>>
            BIO_CLONING_VAT_BE =
            BLOCK_ENTITIES.register("bio_cloning_vat_be", () ->
                    BlockEntityType.Builder.of(
                            com.fib.fib.init.blockentity.genetics.BioCloningVatBlockEntity::new,
                            ModBlocks.BIO_CLONING_VAT.get()
                    ).build(null)
            );

    /** 科学家实验平台（基因检测分析仪）方块实体。 */
    public static final RegistryObject<BlockEntityType<com.fib.fib.init.blockentity.genetics.ScientistLabBlockEntity>>
            SCIENTIST_LAB_BE =
            BLOCK_ENTITIES.register("scientist_lab_be", () ->
                    BlockEntityType.Builder.of(
                            com.fib.fib.init.blockentity.genetics.ScientistLabBlockEntity::new,
                            ModBlocks.SCIENTISTS_EXPERIMENTAL_PLATFORM.get()
                    ).build(null)
            );

    public static void register(IEventBus eventBus) {
        BLOCK_ENTITIES.register(eventBus);
    }
}