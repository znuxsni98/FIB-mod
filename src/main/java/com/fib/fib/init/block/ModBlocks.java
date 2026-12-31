package com.fib.fib.init.block;

import com.fib.fib.FIBMod;
import com.fib.fib.init.block.base.HorizontalModelBlock;
import com.fib.fib.init.block.base.LitHorizontalModelBlock;
import com.fib.fib.init.block.base.SimpleShapeBlock;
import com.fib.fib.init.block.custom.corpse.*;
import com.fib.fib.init.block.custom.*;
import com.fib.fib.init.block.custom.city.AncientBronzeBrazierBlock;
import com.fib.fib.init.block.custom.city.BrokenStreetLampBlock;
import com.fib.fib.init.block.custom.city.CharredRelicAltarBlock;
import com.fib.fib.init.block.custom.city.CityContainerBlock;
import com.fib.fib.init.block.custom.city.ConcreteBarrierBlock;
import com.fib.fib.init.block.custom.city.ManholeCoverBlock;
import com.fib.fib.init.block.custom.city.OfficeCubicleWallBlock;
import com.fib.fib.init.block.custom.city.PolarVentRadiatorBlock;
import com.fib.fib.init.block.custom.city.ShutteredWindowBlock;
import com.fib.fib.init.block.custom.city.StreetHydrantBlock;
import com.fib.fib.init.block.custom.building.BlastAirlockDoorBlock;
import com.fib.fib.init.block.custom.building.DecontaminationShowerBlock;
import com.fib.fib.init.block.custom.building.HeavyReinforcedGlassBlock;
import com.fib.fib.init.block.custom.building.IndustrialLadderBlock;
import com.fib.fib.init.block.custom.building.IndustrialVentDuctBlock;
import com.fib.fib.init.block.custom.building.SandbagBarricadeBlock;
import com.fib.fib.init.block.custom.city.TrafficConeBlock;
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
import net.minecraft.world.level.block.DoorBlock;
import net.minecraft.world.level.block.IronBarsBlock;
import net.minecraft.world.level.block.RotatedPillarBlock;
import net.minecraft.world.level.block.SlabBlock;
import net.minecraft.world.level.block.SoundType;
import net.minecraft.world.level.block.StairBlock;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.minecraft.world.level.block.state.properties.BlockSetType;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.material.MapColor;
import net.minecraft.world.phys.shapes.Shapes;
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
            registryBlock("vault_gate", () -> new VaultGateBlock(BlockBehaviour.Properties.of().strength(3000, 5000).noLootTable().noOcclusion()));

      public static final RegistryObject<Block> VAULT_WALL =
            registryBlock("vault_wall", () -> new Block(BlockBehaviour.Properties.of().strength(3000,5000).noLootTable()));

      public static final RegistryObject<Block> CORPSE_1 =
            registryBlock("corpse_1", () -> new Corpse_1(BlockBehaviour.Properties.of().strength(1.0F).sound(ModSounds.CORPSE_SOUND).noOcclusion()));

      public static final RegistryObject<Block> CORPSE_2 =
            registryBlock("corpse_2", () -> new Corpse_2(BlockBehaviour.Properties.of().strength(1.0F).sound(ModSounds.CORPSE_SOUND).noOcclusion()));

      /** 尸体姿势 3（仰卧）：27 格可搜刮容器，水平四向放置。 */
      public static final RegistryObject<Block> CORPSE_3 =
            registryBlock("corpse_3", () -> new CorpseContainerBlock(
                    BlockBehaviour.Properties.of().strength(1.0F).sound(ModSounds.CORPSE_SOUND).noOcclusion(),
                    Block.box(0, 0, 0, 16, 8.25, 16), true));

      /** 尸体姿势 4（侧躺）：27 格可搜刮容器，水平四向放置。 */
      public static final RegistryObject<Block> CORPSE_4 =
            registryBlock("corpse_4", () -> new CorpseContainerBlock(
                    BlockBehaviour.Properties.of().strength(1.0F).sound(ModSounds.CORPSE_SOUND).noOcclusion(),
                    Block.box(0, 0, 0, 14.25, 8.25, 16), true));

      /** 尸体姿势 5（半跪伏地）：27 格可搜刮容器，水平四向放置。 */
      public static final RegistryObject<Block> CORPSE_5 =
            registryBlock("corpse_5", () -> new CorpseContainerBlock(
                    BlockBehaviour.Properties.of().strength(1.0F).sound(ModSounds.CORPSE_SOUND).noOcclusion(),
                    Block.box(0.25, 0, 0, 15.75, 14.25, 16), true));

      /** 尸体姿势 6（端坐倚靠）：27 格可搜刮容器，水平四向放置。 */
      public static final RegistryObject<Block> CORPSE_6 =
            registryBlock("corpse_6", () -> new CorpseContainerBlock(
                    BlockBehaviour.Properties.of().strength(1.0F).sound(ModSounds.CORPSE_SOUND).noOcclusion(),
                    Block.box(0, 0, 0, 16, 24, 15.25), true));

      /** 尸体姿势 7（俯卧爬行）：27 格可搜刮容器，支持 40 套阵营权重皮肤。 */
      public static final RegistryObject<Block> CORPSE_7 =
            registryBlock("corpse_7", () -> new CorpseContainerBlock(
                    BlockBehaviour.Properties.of().strength(1.0F).sound(ModSounds.CORPSE_SOUND).noOcclusion(),
                    Block.box(0, 0, 0, 16, 8, 16), true));

      /** 尸体姿势 8（蜷缩护头）：27 格可搜刮容器，支持 40 套阵营权重皮肤。 */
      public static final RegistryObject<Block> CORPSE_8 =
            registryBlock("corpse_8", () -> new CorpseContainerBlock(
                    BlockBehaviour.Properties.of().strength(1.0F).sound(ModSounds.CORPSE_SOUND).noOcclusion(),
                    Block.box(1, 0, 0, 16, 9, 16), true));

      /** 尸体姿势 9（靠墙垂头坐姿）：27 格可搜刮容器，支持 40 套阵营权重皮肤。 */
      public static final RegistryObject<Block> CORPSE_9 =
            registryBlock("corpse_9", () -> new CorpseContainerBlock(
                    BlockBehaviour.Properties.of().strength(1.0F).sound(ModSounds.CORPSE_SOUND).noOcclusion(),
                    Block.box(0, 0, 0, 16, 20, 16), true));

      /** 尸体姿势 10（跪地前扑）：27 格可搜刮容器，支持 40 套阵营权重皮肤。 */
      public static final RegistryObject<Block> CORPSE_10 =
            registryBlock("corpse_10", () -> new CorpseContainerBlock(
                    BlockBehaviour.Properties.of().strength(1.0F).sound(ModSounds.CORPSE_SOUND).noOcclusion(),
                    Block.box(0, 0, 0, 16, 14, 16), true));

      /** 尸体姿势 11（仰面大字摊开）：27 格可搜刮容器，支持 40 套阵营权重皮肤。 */
      public static final RegistryObject<Block> CORPSE_11 =
            registryBlock("corpse_11", () -> new CorpseContainerBlock(
                    BlockBehaviour.Properties.of().strength(1.0F).sound(ModSounds.CORPSE_SOUND).noOcclusion(),
                    Block.box(0, 0, 0, 16, 8, 16), true));

      /** 尸体姿势 12（伏案/悬垂倒伏）：27 格可搜刮容器，支持 40 套阵营权重皮肤。 */
      public static final RegistryObject<Block> CORPSE_12 =
            registryBlock("corpse_12", () -> new CorpseContainerBlock(
                    BlockBehaviour.Properties.of().strength(1.0F).sound(ModSounds.CORPSE_SOUND).noOcclusion(),
                    Block.box(0, 0, 1, 16, 16, 16), true));

      public static final RegistryObject<Block> OIL_DRUM =
            registryBlock("oil_drum", () -> new Oil_Drum(BlockBehaviour.Properties.of().noOcclusion()));

      public static final RegistryObject<Block> TRASH_CAN =
            registryBlock("trash_can", () -> new Trash_Can(BlockBehaviour.Properties.of().noOcclusion()));

      public static final RegistryObject<Block> CRATE =
            registryBlock("crate", () -> new Crate(BlockBehaviour.Properties.of().noOcclusion()));

      public static final RegistryObject<Block> ICE_MAKER =
            registryBlock("ice_maker", () -> new Ice_Maker(BlockBehaviour.Properties.of().noOcclusion()));

      public static final RegistryObject<Block> RADIO_STATION =
            registryBlock("radio_station", () ->new Radio_Station(BlockBehaviour.Properties.of().noOcclusion()));

      /**
       * 炮塔供电器（v4）。
       *
       * <p>主动向 {@code TurretPowerSupplyBlockEntity.RADIUS} 格内的炮塔推送 FE，
       * 替代旧的「炮塔扫描周围方块抽电」方案。</p>
       */
      public static final RegistryObject<Block> TURRET_POWER_SUPPLY =
            registryBlock("turret_power_supply",
                    () -> new com.fib.fib.init.block.custom.TurretPowerSupplyBlock(
                            BlockBehaviour.Properties.of()
                                    .noOcclusion()
                                    .strength(3.5F, 6.0F)));

      
      public static final RegistryObject<Block> BOWL_BLOCK =
            registryBlock("bowl_block", () ->new Bowl_Block(BlockBehaviour.Properties.of().noOcclusion()));

      public static final RegistryObject<Block> ENGINEER_WORKBENCH =
            registryBlock("engineer_workbench", () ->new Engineer_Workbench(BlockBehaviour.Properties.of().noOcclusion()));

      public static final RegistryObject<Block> SCIENTISTS_EXPERIMENTAL_PLATFORM =
            registryBlock("scientists_experimental_platform", () ->new Scientists_Experimental_Platform(BlockBehaviour.Properties.of().noOcclusion()));

      public static final RegistryObject<Block> CHAIN_LINK_FENCE =
            registryBlock("chain_link_fence", () ->new Chain_Link_Fence(BlockBehaviour.Properties.of().noOcclusion()));

      public static final RegistryObject<Block> ROTATING_WARNING_LIGHT =
            registryBlock("rotating_warning_light", () -> new Rotating_Warning_Light(
                    BlockBehaviour.Properties.of()
                            .mapColor(MapColor.COLOR_RED)
                            .strength(1.0F, 3.0F)
                            .sound(SoundType.GLASS)
                            .noOcclusion()
                            .lightLevel(state -> state.getValue(BlockStateProperties.LIT) ? 12 : 0)));

      public static final RegistryObject<Block> SOLAR_PANEL =
            registryBlock("solar_panel", () ->new Solar_Panel(BlockBehaviour.Properties.of().noOcclusion()));

    public static final RegistryObject<Block> RTG =
            registryBlock("rtg", () -> new RTG(
                    BlockBehaviour.Properties.of()
                            .mapColor(MapColor.METAL)
                            .strength(3.0F, 6.0F)
                            .sound(SoundType.METAL)
                            .noOcclusion()
                            .lightLevel(state -> state.getValue(BlockStateProperties.LIT) ? 7 : 0)));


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

    // ==================================================================
    // 城市建筑与功能方块 (18 项)
    // ==================================================================

    /** 警示路锥：非满格装饰方块，方便载具与走位绕行。 */
    public static final RegistryObject<Block> TRAFFIC_CONE =
            registryBlock("traffic_cone", () -> new TrafficConeBlock(
                    BlockBehaviour.Properties.of()
                            .mapColor(MapColor.COLOR_ORANGE)
                            .strength(0.5F)
                            .sound(SoundType.WOOD)
                            .noOcclusion(),
                    Block.box(2, 0, 2, 14, 14, 14)));

    /** 水泥防撞墩：水平四向放置。 */
    public static final RegistryObject<Block> CONCRETE_BARRIER =
            registryBlock("concrete_barrier", () -> new ConcreteBarrierBlock(
                    BlockBehaviour.Properties.of()
                            .mapColor(MapColor.STONE)
                            .strength(3.0F, 24.0F)
                            .sound(SoundType.STONE)
                            .requiresCorrectToolForDrops()
                            .noOcclusion(),
                    Block.box(0, 0, 2, 16, 14, 14), true));

    /** 老式消防栓：水平四向放置。 */
    public static final RegistryObject<Block> STREET_HYDRANT =
            registryBlock("street_hydrant", () -> new StreetHydrantBlock(
                    BlockBehaviour.Properties.of()
                            .mapColor(MapColor.COLOR_RED)
                            .strength(2.0F, 6.0F)
                            .sound(SoundType.METAL)
                            .requiresCorrectToolForDrops()
                            .noOcclusion(),
                    Block.box(3, 0, 3.5, 13, 15, 12), true));

    /** 街边废铁垃圾斗：27 格可战利品化容器方块。 */
    public static final RegistryObject<Block> RUSTED_DUMPSTER =
            registryBlock("rusted_dumpster", () -> new CityContainerBlock(
                    BlockBehaviour.Properties.of()
                            .mapColor(MapColor.METAL)
                            .strength(2.5F, 6.0F)
                            .sound(SoundType.METAL)
                            .requiresCorrectToolForDrops()
                            .noOcclusion(),
                    Block.box(1, 0, 1, 15, 14, 15), false));

    /** 破损路灯杆：顶部悬臂朝向 facing 方向。 */
    public static final RegistryObject<Block> BROKEN_STREET_LAMP_POST =
            registryBlock("broken_street_lamp_post", () -> new BrokenStreetLampBlock(
                    BlockBehaviour.Properties.of()
                            .mapColor(MapColor.METAL)
                            .strength(2.5F, 6.0F)
                            .sound(SoundType.METAL)
                            .requiresCorrectToolForDrops()
                            .noOcclusion()
                            .lightLevel(state -> state.getValue(BlockStateProperties.LIT) ? 12 : 0),
                    Block.box(5, 0, 5, 11, 16, 11)));

    /** 下水道井盖：1px 厚地面装饰盖板。 */
    public static final RegistryObject<Block> MANHOLE_COVER =
            registryBlock("manhole_cover", () -> new ManholeCoverBlock(
                    BlockBehaviour.Properties.of()
                            .mapColor(MapColor.METAL)
                            .strength(2.0F, 6.0F)
                            .sound(SoundType.METAL)
                            .requiresCorrectToolForDrops()
                            .noOcclusion(),
                    Block.box(1, 0, 1, 15, 1, 15)));

    /** 风化预制混凝土板：完整立方体建筑方块。 */
    public static final RegistryObject<Block> WEATHERED_CONCRETE_PANEL =
            registryBlock("weathered_concrete_panel", () -> new Block(
                    BlockBehaviour.Properties.of()
                            .mapColor(MapColor.STONE)
                            .strength(2.0F, 6.0F)
                            .sound(SoundType.STONE)
                            .requiresCorrectToolForDrops()));

    /** 破损商业地砖：完整立方体地面方块。 */
    public static final RegistryObject<Block> CRACKED_TILE_FLOOR =
            registryBlock("cracked_tile_floor", () -> new Block(
                    BlockBehaviour.Properties.of()
                            .mapColor(MapColor.TERRACOTTA_WHITE)
                            .strength(1.5F, 5.0F)
                            .sound(SoundType.STONE)
                            .requiresCorrectToolForDrops()));

    /** 封窗木板 / 防爆百叶：贴墙薄片装饰。 */
    public static final RegistryObject<Block> SHUTTERED_WINDOW =
            registryBlock("shuttered_window", () -> new ShutteredWindowBlock(
                    BlockBehaviour.Properties.of()
                            .mapColor(MapColor.WOOD)
                            .strength(1.5F, 4.0F)
                            .sound(SoundType.WOOD)
                            .noOcclusion(),
                    Block.box(0, 0, 13.75, 16, 16, 16), true));

    /** 办公隔断板：2px 宽自动连接隔断墙。 */
    public static final RegistryObject<Block> OFFICE_CUBICLE_WALL =
            registryBlock("office_cubicle_wall", () -> new OfficeCubicleWallBlock(
                    BlockBehaviour.Properties.of()
                            .mapColor(MapColor.COLOR_LIGHT_GRAY)
                            .strength(1.0F, 3.0F)
                            .sound(SoundType.WOOD)
                            .noOcclusion()));

    /** 医院病床隔帘：可穿过、左右及上下无缝拼接。 */
    public static final RegistryObject<Block> HOSPITAL_CURTAIN =
            registryBlock("hospital_curtain", () -> new com.fib.fib.init.block.custom.city.HospitalCurtainBlock(
                    BlockBehaviour.Properties.of()
                            .mapColor(MapColor.WOOL)
                            .strength(0.5F)
                            .sound(SoundType.WOOL)
                            .noCollission()
                            .noOcclusion(),
                    Block.box(0, 0, 7, 16, 16, 9)));

    /** 双门铁皮储物柜：27 格可战利品化容器方块。 */
    public static final RegistryObject<Block> METAL_LOCKER =
            registryBlock("metal_locker", () -> new CityContainerBlock(
                    BlockBehaviour.Properties.of()
                            .mapColor(MapColor.METAL)
                            .strength(2.5F, 6.0F)
                            .sound(SoundType.METAL)
                            .requiresCorrectToolForDrops()
                            .noOcclusion(),
                    Block.box(0.5, 0, 0.75, 15.5, 16, 15.5), true));

    /** 极地壁挂暖气片：支持右键开关 lit，点亮时微弱发光。 */
    public static final RegistryObject<Block> POLAR_VENT_RADIATOR =
            registryBlock("polar_vent_radiator", () -> new PolarVentRadiatorBlock(
                    BlockBehaviour.Properties.of()
                            .mapColor(MapColor.METAL)
                            .strength(2.0F, 6.0F)
                            .sound(SoundType.METAL)
                            .requiresCorrectToolForDrops()
                            .noOcclusion()
                            .randomTicks()
                            .lightLevel(state -> state.getValue(BlockStateProperties.LIT) ? 5 : 0),
                    Block.box(1, 2, 12, 16, 14, 16), true, false));

    /** 极地保温气密门：标准双格重型门。 */
    public static final RegistryObject<Block> INSULATED_BULKHEAD_DOOR =
            registryBlock("insulated_bulkhead_door", () -> new DoorBlock(
                    BlockBehaviour.Properties.of()
                            .mapColor(MapColor.METAL)
                            .strength(3.5F, 8.0F)
                            .sound(SoundType.METAL)
                            .requiresCorrectToolForDrops()
                            .noOcclusion(),
                    BlockSetType.IRON));

    /** 幸存者商店灯箱：支持右键开关 lit，点亮时提供照明。 */
    public static final RegistryObject<Block> NEON_SIGN_BOARD =
            registryBlock("neon_sign_board", () -> new LitHorizontalModelBlock(
                    BlockBehaviour.Properties.of()
                            .mapColor(MapColor.METAL)
                            .strength(1.5F, 4.0F)
                            .sound(SoundType.GLASS)
                            .noOcclusion()
                            .lightLevel(state -> state.getValue(BlockStateProperties.LIT) ? 12 : 0),
                    Block.box(1, 2, 12.75, 15, 14, 16), true, true));

    /** 刻纹黑曜石断柱：支持三轴旋转，非完整立方体需禁用遮挡剔除。 */
    public static final RegistryObject<Block> RUINED_OBSIDIAN_PILLAR =
            registryBlock("ruined_obsidian_pillar", () -> new RotatedPillarBlock(
                    BlockBehaviour.Properties.of()
                            .mapColor(MapColor.COLOR_BLACK)
                            .strength(15.0F, 600.0F)
                            .sound(SoundType.STONE)
                            .requiresCorrectToolForDrops()
                            .noOcclusion()));

    /** 古代青铜巨型火盆：点亮时 14 级光照并产生火焰粒子。 */
    public static final RegistryObject<Block> ANCIENT_BRONZE_BRAZIER =
            registryBlock("ancient_bronze_brazier", () -> new AncientBronzeBrazierBlock(
                    BlockBehaviour.Properties.of()
                            .mapColor(MapColor.COLOR_ORANGE)
                            .strength(3.0F, 6.0F)
                            .sound(SoundType.METAL)
                            .requiresCorrectToolForDrops()
                            .noOcclusion()
                            .lightLevel(state -> state.getValue(BlockStateProperties.LIT) ? 14 : 0)));

    /** 焦黑遗迹石台：常驻 7 级微光，12px 高石台。 */
    public static final RegistryObject<Block> CHARRED_RELIC_ALTAR =
            registryBlock("charred_relic_altar", () -> new CharredRelicAltarBlock(
                    BlockBehaviour.Properties.of()
                            .mapColor(MapColor.COLOR_BLACK)
                            .strength(4.0F, 12.0F)
                            .sound(SoundType.STONE)
                            .requiresCorrectToolForDrops()
                            .noOcclusion()
                            .lightLevel(state -> 7),
                    Block.box(0, 0, 0, 16, 12, 16)));




    /** 生化反应炉（1×3×1 多方块）：放入生物、女仆或玩家无损永续发电。 */
    public static final RegistryObject<Block> BIO_REACTOR =
            registryBlock("bio_reactor", () -> new BioReactorBlock(
                    BlockBehaviour.Properties.of()
                            .mapColor(MapColor.COLOR_PURPLE)
                            .strength(4.0F, 8.0F)
                            .sound(SoundType.METAL)
                            .requiresCorrectToolForDrops()
                            .noOcclusion()
                            .lightLevel(state -> state.getValue(BioReactorBlock.LIT) ? 12 : 2)));

    /** 冰冻炸弹：右键打开战术终端配置倒计时，引爆后冰封 16 格、降雪 32 格、抛射 16 枚破片并生成 LSO 低温场。 */
    public static final RegistryObject<Block> CRYO_BOMB =
            BLOCKS.register("cryo_bomb", () -> new com.fib.fib.init.block.custom.CryoBombBlock(
                    BlockBehaviour.Properties.of()
                            .mapColor(MapColor.ICE)
                            .strength(3.0F, 4.0F)
                            .sound(SoundType.METAL)
                            .requiresCorrectToolForDrops()
                            .noOcclusion()
                            .lightLevel(state -> state.getValue(com.fib.fib.init.block.custom.CryoBombBlock.ARMED) ? 10 : 3)));

    /** 绊线触发用的隐形临时红石脉冲方块（无物品形态，20 tick 自动清除）。 */
    public static final RegistryObject<Block> TRIPWIRE_PULSE =
            BLOCKS.register("tripwire_pulse", () -> new com.fib.fib.init.block.custom.TripwireRedstonePulseBlock(
                    BlockBehaviour.Properties.of()
                            .replaceable()
                            .noCollission()
                            .noLootTable()
                            .air()));

    // ---------- 基因工程实验室机器（Phase 1） ----------
    public static final RegistryObject<Block> GENE_CENTRIFUGE =
            registryBlock("gene_centrifuge", () -> new com.fib.fib.init.block.custom.genetics.GeneCentrifugeBlock(
                    BlockBehaviour.Properties.of()
                            .mapColor(MapColor.METAL)
                            .strength(3.5F, 6.0F)
                            .sound(SoundType.METAL)
                            .requiresCorrectToolForDrops()
                            .lightLevel(state -> state.getValue(com.fib.fib.init.block.custom.genetics.AbstractGeneMachineBlock.LIT) ? 8 : 0)
                            .noOcclusion()));

    public static final RegistryObject<Block> GENE_SEQUENCER =
            registryBlock("gene_sequencer", () -> new com.fib.fib.init.block.custom.genetics.GeneSequencerBlock(
                    BlockBehaviour.Properties.of()
                            .mapColor(MapColor.METAL)
                            .strength(3.5F, 6.0F)
                            .sound(SoundType.METAL)
                            .requiresCorrectToolForDrops()
                            .lightLevel(state -> state.getValue(com.fib.fib.init.block.custom.genetics.AbstractGeneMachineBlock.LIT) ? 9 : 0)
                            .noOcclusion()));

    public static final RegistryObject<Block> GENE_SPLICER =
            registryBlock("gene_splicer", () -> new com.fib.fib.init.block.custom.genetics.GeneSplicerBlock(
                    BlockBehaviour.Properties.of()
                            .mapColor(MapColor.METAL)
                            .strength(3.5F, 6.0F)
                            .sound(SoundType.METAL)
                            .requiresCorrectToolForDrops()
                            .lightLevel(state -> state.getValue(com.fib.fib.init.block.custom.genetics.AbstractGeneMachineBlock.LIT) ? 9 : 0)
                            .noOcclusion()));

    // ---------- 基因工程实验室机器（Phase 2 & 3） ----------
    public static final RegistryObject<Block> THERMAL_INCUBATOR =
            registryBlock("thermal_incubator", () -> new com.fib.fib.init.block.custom.genetics.ThermalIncubatorBlock(
                    BlockBehaviour.Properties.of()
                            .mapColor(MapColor.METAL)
                            .strength(3.5F, 6.0F)
                            .sound(SoundType.METAL)
                            .requiresCorrectToolForDrops()
                            .lightLevel(state -> state.getValue(com.fib.fib.init.block.custom.genetics.AbstractGeneMachineBlock.LIT) ? 10 : 0)
                            .noOcclusion()));

    public static final RegistryObject<Block> GENE_SYNTHESIZER =
            registryBlock("gene_synthesizer", () -> new com.fib.fib.init.block.custom.genetics.GeneSynthesizerBlock(
                    BlockBehaviour.Properties.of()
                            .mapColor(MapColor.COLOR_PURPLE)
                            .strength(4.0F, 7.0F)
                            .sound(SoundType.METAL)
                            .requiresCorrectToolForDrops()
                            .lightLevel(state -> state.getValue(com.fib.fib.init.block.custom.genetics.AbstractGeneMachineBlock.LIT) ? 12 : 2)
                            .noOcclusion()));

    public static final RegistryObject<Block> BIO_CLONING_VAT =
            registryBlock("bio_cloning_vat", () -> new com.fib.fib.init.block.custom.genetics.BioCloningVatBlock(
                    BlockBehaviour.Properties.of()
                            .mapColor(MapColor.COLOR_CYAN)
                            .strength(4.0F, 8.0F)
                            .sound(SoundType.GLASS)
                            .requiresCorrectToolForDrops()
                            .lightLevel(state -> state.getValue(com.fib.fib.init.block.custom.genetics.AbstractGeneMachineBlock.LIT) ? 12 : 3)
                            .noOcclusion()));


    // ==================================================================
    // 巨构工业、洁净室与战术建筑方块 (Stage 2 - 16 项)
    // ==================================================================

    /** 防爆混凝土肋墙：三轴旋转，高抗爆结构柱/墙。 */
    public static final RegistryObject<Block> RIBBED_CONCRETE_WALL =
            registryBlock("ribbed_concrete_wall", () -> new RotatedPillarBlock(
                    BlockBehaviour.Properties.of()
                            .mapColor(MapColor.STONE)
                            .strength(4.5F, 36.0F)
                            .sound(SoundType.STONE)
                            .requiresCorrectToolForDrops()));

    /** 黄黑警示条纹混凝土：防爆警戒线与气闸门槛方块。 */
    public static final RegistryObject<Block> HAZARD_STRIPE_CONCRETE =
            registryBlock("hazard_stripe_concrete", () -> new Block(
                    BlockBehaviour.Properties.of()
                            .mapColor(MapColor.COLOR_YELLOW)
                            .strength(3.5F, 24.0F)
                            .sound(SoundType.STONE)
                            .requiresCorrectToolForDrops()));

    /** 铆接装甲钢板：巨构舱壁与反应堆室重型防爆外壳。 */
    public static final RegistryObject<Block> REINFORCED_STEEL_PLATING =
            registryBlock("reinforced_steel_plating", () -> new Block(
                    BlockBehaviour.Properties.of()
                            .mapColor(MapColor.METAL)
                            .strength(5.0F, 48.0F)
                            .sound(SoundType.METAL)
                            .requiresCorrectToolForDrops()));

    /** 波纹铁皮墙板：三轴可旋转轻型工业厂房围护板。 */
    public static final RegistryObject<Block> CORRUGATED_METAL_SHEET =
            registryBlock("corrugated_metal_sheet", () -> new RotatedPillarBlock(
                    BlockBehaviour.Properties.of()
                            .mapColor(MapColor.METAL)
                            .strength(2.5F, 10.0F)
                            .sound(SoundType.METAL)
                            .requiresCorrectToolForDrops()));

    /** 防爆钢化观察窗：高抗爆透明观察窗，防爆不碎裂。 */
    public static final RegistryObject<Block> HEAVY_REINFORCED_GLASS =
            registryBlock("heavy_reinforced_glass", () -> new HeavyReinforcedGlassBlock(
                    BlockBehaviour.Properties.of()
                            .mapColor(MapColor.COLOR_LIGHT_BLUE)
                            .strength(4.0F, 48.0F)
                            .sound(SoundType.GLASS)
                            .requiresCorrectToolForDrops()
                            .noOcclusion()
                            .isValidSpawn((s, l, p, e) -> false)
                            .isRedstoneConductor((s, l, p) -> false)
                            .isSuffocating((s, l, p) -> false)
                            .isViewBlocking((s, l, p) -> false)));

    /** 重型防爆气闸门：支持右键与红石双控的 1×2 高抗爆安全门。 */
    public static final RegistryObject<Block> BLAST_AIRLOCK_DOOR =
            registryBlock("blast_airlock_door", () -> new BlastAirlockDoorBlock(
                    BlockBehaviour.Properties.of()
                            .mapColor(MapColor.METAL)
                            .strength(6.0F, 60.0F)
                            .sound(SoundType.METAL)
                            .requiresCorrectToolForDrops()
                            .noOcclusion()));

    /** 工业格栅猫道：4px 顶对齐防滑钢格栅，微幅提速 (+8%) 且透光。 */
    public static final RegistryObject<Block> INDUSTRIAL_CATWALK_GRATE =
            registryBlock("industrial_catwalk_grate", () -> new SimpleShapeBlock(
                    BlockBehaviour.Properties.of()
                            .mapColor(MapColor.METAL)
                            .strength(2.5F, 10.0F)
                            .sound(SoundType.METAL)
                            .speedFactor(1.08F)
                            .requiresCorrectToolForDrops()
                            .noOcclusion(),
                    Block.box(0, 12, 0, 16, 16, 16)));

    /** 工业猫道护栏：自动连接的黄钢安全扶手。 */
    public static final RegistryObject<Block> CATWALK_RAILING =
            registryBlock("catwalk_railing", () -> new IronBarsBlock(
                    BlockBehaviour.Properties.of()
                            .mapColor(MapColor.COLOR_YELLOW)
                            .strength(2.5F, 10.0F)
                            .sound(SoundType.METAL)
                            .requiresCorrectToolForDrops()
                            .noOcclusion()));

    /** 工业防滑钢梯：支持上下同款自承重悬空延展。 */
    public static final RegistryObject<Block> STEEL_INDUSTRIAL_LADDER =
            registryBlock("steel_industrial_ladder", () -> new IndustrialLadderBlock(
                    BlockBehaviour.Properties.of()
                            .mapColor(MapColor.METAL)
                            .strength(2.5F, 10.0F)
                            .sound(SoundType.METAL)
                            .requiresCorrectToolForDrops()
                            .noOcclusion()));

    /** 洁净室抗菌墙板：实验室与收容医院无菌白色饰面板。 */
    public static final RegistryObject<Block> CLEANROOM_WALL_PANEL =
            registryBlock("cleanroom_wall_panel", () -> new Block(
                    BlockBehaviour.Properties.of()
                            .mapColor(MapColor.QUARTZ)
                            .strength(2.5F, 12.0F)
                            .sound(SoundType.STONE)
                            .requiresCorrectToolForDrops()));

    /** 洁净室防静电地砖：提供 +10% 实验室廊道通行加速。 */
    public static final RegistryObject<Block> CLEANROOM_FLOOR_TILE =
            registryBlock("cleanroom_floor_tile", () -> new Block(
                    BlockBehaviour.Properties.of()
                            .mapColor(MapColor.QUARTZ)
                            .strength(2.5F, 12.0F)
                            .sound(SoundType.STONE)
                            .speedFactor(1.10F)
                            .requiresCorrectToolForDrops()));

    /** 应急防爆壁灯：壁挂防爆笼灯，右键或红石控制 14 级照明。 */
    public static final RegistryObject<Block> EMERGENCY_BULKHEAD_LAMP =
            registryBlock("emergency_bulkhead_lamp", () -> new LitHorizontalModelBlock(
                    BlockBehaviour.Properties.of()
                            .mapColor(MapColor.COLOR_ORANGE)
                            .strength(2.5F, 18.0F)
                            .sound(SoundType.METAL)
                            .requiresCorrectToolForDrops()
                            .noOcclusion()
                            .lightLevel(state -> state.getValue(BlockStateProperties.LIT) ? 14 : 0),
                    Block.box(4, 3, 12, 12, 13, 16), true, true));

    /** 工业通风管道：右键或红石控制新风换气，可清除反胃与失明。 */
    public static final RegistryObject<Block> INDUSTRIAL_VENT_DUCT =
            registryBlock("industrial_vent_duct", () -> new IndustrialVentDuctBlock(
                    BlockBehaviour.Properties.of()
                            .mapColor(MapColor.METAL)
                            .strength(2.5F, 10.0F)
                            .sound(SoundType.METAL)
                            .requiresCorrectToolForDrops(),
                    Block.box(0, 0, 0, 16, 16, 16)));

    /** 战术沙袋掩体：12px 齐腰防爆掩体（抗爆 36F）并提供 60% 坠落缓冲。 */
    public static final RegistryObject<Block> SANDBAG_BARRICADE =
            registryBlock("sandbag_barricade", () -> new SandbagBarricadeBlock(
                    BlockBehaviour.Properties.of()
                            .mapColor(MapColor.SAND)
                            .strength(2.0F, 36.0F)
                            .sound(SoundType.SAND)
                            .noOcclusion(),
                    Block.box(0, 0, 2, 16, 12, 14), true));

    /** 装甲射击掩体孔：3D 水平射击缝防爆钢盾，阻挡敌怪同时可对外射击。 */
    public static final RegistryObject<Block> STEEL_FIRING_EMBRASURE =
            registryBlock("steel_firing_embrasure", () -> new HorizontalModelBlock(
                    BlockBehaviour.Properties.of()
                            .mapColor(MapColor.METAL)
                            .strength(5.0F, 48.0F)
                            .sound(SoundType.METAL)
                            .requiresCorrectToolForDrops()
                            .noOcclusion(),
                    Shapes.or(
                            Block.box(0, 0, 0, 16, 8, 16),
                            Block.box(0, 13, 0, 16, 16, 16),
                            Block.box(0, 8, 0, 3, 13, 16),
                            Block.box(13, 8, 0, 16, 13, 16)
                    ), true));

    /** 应急洗消喷淋头：吸顶安装，右键或红石触发高压雾幕清除火/毒/虚弱/反胃/凋零。 */
    public static final RegistryObject<Block> DECONTAMINATION_SHOWER =
            registryBlock("decontamination_shower", () -> new DecontaminationShowerBlock(
                    BlockBehaviour.Properties.of()
                            .mapColor(MapColor.METAL)
                            .strength(2.5F, 10.0F)
                            .sound(SoundType.METAL)
                            .requiresCorrectToolForDrops()
                            .noOcclusion(),
                    Block.box(3, 11, 3, 13, 16, 13)));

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
