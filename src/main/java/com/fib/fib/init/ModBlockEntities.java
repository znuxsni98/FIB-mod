package com.fib.fib.init;

import com.fib.fib.FIBMod;
import com.fib.fib.blockentity.*;
import com.fib.fib.blockentity.corpse.*;
import com.fib.fib.init.block.ModBlocks;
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
                            ModBlocks.CORPSE_6.get()
                    ).build(null)
            );


    public static void register(IEventBus eventBus) {
        BLOCK_ENTITIES.register(eventBus);
    }
}