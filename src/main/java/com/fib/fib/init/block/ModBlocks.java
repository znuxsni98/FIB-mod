package com.fib.fib.init.block;

import com.fib.fib.FIBMod;
import com.fib.fib.init.block.custom.corpse.*;
import com.fib.fib.init.block.custom.*;
import com.fib.fib.init.block.custom.nuke.CharredWoodPileBlock;
import com.fib.fib.init.block.custom.nuke.ContaminatedSoilBlock;
import com.fib.fib.init.block.custom.nuke.RadioactiveDustBlock;
import com.fib.fib.init.item.custom.CharredWoodPileItem;
import com.fib.fib.init.item.custom.DollBlockItem;
import com.fib.fib.init.item.ModItems;
import com.fib.fib.init.sound.ModSounds;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.Item;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.RotatedPillarBlock;
import net.minecraft.world.level.block.SlabBlock;
import net.minecraft.world.level.block.SoundType;
import net.minecraft.world.level.block.StairBlock;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.minecraft.world.level.material.MapColor;
import net.minecraftforge.eventbus.api.IEventBus;
import net.minecraftforge.registries.DeferredRegister;
import net.minecraftforge.registries.ForgeRegistries;
import net.minecraftforge.registries.RegistryObject;

import java.util.function.Supplier;

public class ModBlocks {
    public static final DeferredRegister<Block> BLOCKS =
            DeferredRegister.create(ForgeRegistries.BLOCKS, FIBMod.MOD_ID);
    //方块注册
      public static final RegistryObject<Block> VAULT_GATE =
            registryBlock("vault_gate", () -> new Block(BlockBehaviour.Properties.of().strength(3000,5000).noLootTable()));

      public static final RegistryObject<Block> VAULT_WALL =
            registryBlock("vault_wall", () -> new Block(BlockBehaviour.Properties.of().strength(3000,5000).noLootTable()));

      public static final RegistryObject<Block> CORPSE_1 =
            registryBlock("corpse_1", () -> new Corpse_1(BlockBehaviour.Properties.of().noOcclusion()));

      public static final RegistryObject<Block> CORPSE_2 =
            registryBlock("corpse_2", () -> new Corpse_2(BlockBehaviour.Properties.of().noOcclusion()));

      public static final RegistryObject<Block> OIL_DRUM =
            registryBlock("oil_drum", () -> new Oil_Drum(BlockBehaviour.Properties.of()));

      public static final RegistryObject<Block> TRASH_CAN =
            registryBlock("trash_can", () -> new Trash_Can(BlockBehaviour.Properties.of()));

      public static final RegistryObject<Block> CRATE =
            registryBlock("crate", () -> new Crate(BlockBehaviour.Properties.of()));

      public static final RegistryObject<Block> ICE_MAKER =
            registryBlock("ice_maker", () -> new Ice_Maker(BlockBehaviour.Properties.of()));

      public static final RegistryObject<Block> RADIO_STATION =
            registryBlock("radio_station", () ->new Radio_Station(BlockBehaviour.Properties.of().noOcclusion()));
      
      public static final RegistryObject<Block> BOWL_BLOCK =
            registryBlock("bowl_block", () ->new Bowl_Block(BlockBehaviour.Properties.of()));

      public static final RegistryObject<Block> ENGINEER_WORKBENCH =
            registryBlock("engineer_workbench", () ->new Engineer_Workbench(BlockBehaviour.Properties.of().noOcclusion()));

      public static final RegistryObject<Block> SCIENTISTS_EXPERIMENTAL_PLATFORM =
            registryBlock("scientists_experimental_platform", () ->new Scientists_Experimental_Platform(BlockBehaviour.Properties.of().noOcclusion()));

      public static final RegistryObject<Block> CHAIN_LINK_FENCE =
            registryBlock("chain_link_fence", () ->new Chain_Link_Fence(BlockBehaviour.Properties.of().noOcclusion()));

      public static final RegistryObject<Block> ROTATING_WARNING_LIGHT =
            registryBlock("rotating_warning_light", () ->new Rotating_Warning_Light(BlockBehaviour.Properties.of().noOcclusion()));

      public static final RegistryObject<Block> SOLAR_PANEL =
            registryBlock("solar_panel", () ->new Solar_Panel(BlockBehaviour.Properties.of().noOcclusion()));

    public static final RegistryObject<Block> RTG =
            registryBlock("rtg", () ->new RTG(BlockBehaviour.Properties.of().noOcclusion()));


      public static final RegistryObject<Block> RU_MENG_DOLL =
            registryDollBlock("ru_meng_doll", () ->new Ru_Meng_Doll(BlockBehaviour.Properties.of().noOcclusion().sound(ModSounds.BLOCK_SOUND)));

    // ==================================================================
    // 核爆产物方块
    // ==================================================================

    /** 碳化原木：热辐射把原木烧成的碳化物，保留原木轴向。 */
    public static final RegistryObject<Block> CARBONIZED_LOG =
            registryBlock("carbonized_log", () -> new RotatedPillarBlock(
                    BlockBehaviour.Properties.of()
                            .mapColor(MapColor.COLOR_BLACK)
                            .strength(2.0F, 3.0F)
                            .sound(SoundType.WOOD)));

    /** 碳化木板。 */
    public static final RegistryObject<Block> CARBONIZED_PLANKS =
            registryBlock("carbonized_planks", () -> new Block(
                    BlockBehaviour.Properties.of()
                            .mapColor(MapColor.COLOR_BLACK)
                            .strength(2.0F, 3.0F)
                            .sound(SoundType.WOOD)));

    /**
     * 污染土。
     *
     * <p>核爆热辐射会把表层草方块烧成污染土；辐射区里的草方块/泥土
     * 也会随时间被同化成污染土（由方块自身随机 tick 向四周扩散）。</p>
     *
     * <p>原「枯萎土」与「污染土」是同一件事，已合并为这一个方块。</p>
     */
    public static final RegistryObject<Block> CONTAMINATED_SOIL =
            registryBlock("contaminated_soil", () -> new ContaminatedSoilBlock(
                    BlockBehaviour.Properties.of()
                            .mapColor(MapColor.COLOR_BROWN)
                            .strength(0.6F)
                            .sound(SoundType.GRAVEL)
                            .randomTicks()));

    /** 放射性尘埃层：辐射区地表积起的灰，可堆 1~8 层。 */
    public static final RegistryObject<Block> RADIOACTIVE_DUST =
            registryBlock("radioactive_dust", () -> new RadioactiveDustBlock(
                    BlockBehaviour.Properties.of()
                            .mapColor(MapColor.COLOR_GRAY)
                            .strength(0.1F)
                            .sound(SoundType.SNOW)
                            .noOcclusion()
                            .replaceable()));

    /** 碳化楼梯。 */
    public static final RegistryObject<Block> CARBONIZED_STAIRS =
            registryBlock("carbonized_stairs", () -> new StairBlock(
                    () -> CARBONIZED_PLANKS.get().defaultBlockState(),
                    BlockBehaviour.Properties.of()
                            .mapColor(MapColor.COLOR_BLACK)
                            .strength(2.0F, 3.0F)
                            .sound(SoundType.WOOD)));

    /** 碳化半砖。 */
    public static final RegistryObject<Block> CARBONIZED_SLAB =
            registryBlock("carbonized_slab", () -> new SlabBlock(
                    BlockBehaviour.Properties.of()
                            .mapColor(MapColor.COLOR_BLACK)
                            .strength(2.0F, 3.0F)
                            .sound(SoundType.WOOD)));

    /** 碳化木堆：小型残骸堆，有重力、可合并成大型。 */
    public static final RegistryObject<Block> CHARRED_WOOD_PILE =
            registryPileBlock("charred_wood_pile", () -> new CharredWoodPileBlock(
                    BlockBehaviour.Properties.of()
                            .mapColor(MapColor.COLOR_BLACK)
                            .strength(0.4F)
                            .sound(SoundType.WOOD)
                            .noOcclusion()
                            .randomTicks(), false), false);

    /**
     * 大型碳化木堆。
     *
     * <p>与小堆是<b>同一个方块类</b>，只是默认状态 {@code large=true}。
     * 单独注册一个 ID 的原因：创造模式物品栏只能放「方块」本身、没法指定方块状态，
     * 所以需要一个自带 {@code large=true} 的独立注册项，
     * 否则创造栏里永远只能拿到小堆。</p>
     */
    public static final RegistryObject<Block> LARGE_CHARRED_WOOD_PILE =
            registryPileBlock("large_charred_wood_pile", () -> new CharredWoodPileBlock(
                    BlockBehaviour.Properties.of()
                            .mapColor(MapColor.COLOR_BLACK)
                            .strength(0.4F)
                            .sound(SoundType.WOOD)
                            .noOcclusion()
                            .randomTicks(), true), true);




    private static <T extends Block> void registerBlockItems(String name, RegistryObject<T> block) {
        ModItems.ITEMS.register(name, () -> new BlockItem(block.get(), new Item.Properties()));
    }

    /**
     * 碳化木堆专用注册：物品用 {@link CharredWoodPileItem}，
     * 从而能在物品栏里用 GeckoLib 画成 3D 模型而不是平面图标。
     */
    private static <T extends Block> RegistryObject<T> registryPileBlock(
            String name, Supplier<T> block, boolean large) {
        RegistryObject<T> blocks = BLOCKS.register(name, block);
        ModItems.ITEMS.register(name, () -> new CharredWoodPileItem(
                blocks.get(), new Item.Properties(), large));
        return blocks;
    }

    private static <T extends Block> RegistryObject<T> registryBlock(String name, Supplier<T> block) {
        RegistryObject<T> blocks = BLOCKS.register(name, block);
        registerBlockItems(name, blocks);
        return blocks;
    }

    /**
     * 玩偶方块专用注册：物品使用 DollBlockItem，从而支持读取 NBT 里的预设名称/描述。
     */
    private static <T extends Block> void registerDollBlockItems(String name, RegistryObject<T> block) {
        ModItems.ITEMS.register(name, () -> new DollBlockItem(block.get(), new Item.Properties()));
    }

    private static <T extends Block> RegistryObject<T> registryDollBlock(String name, Supplier<T> block) {
        RegistryObject<T> blocks = BLOCKS.register(name, block);
        registerDollBlockItems(name, blocks);
        return blocks;
    }
    //

    public static void register(IEventBus eventBus) {
        BLOCKS.register(eventBus);
    }
}
