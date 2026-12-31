package com.fib.fib.init.item;

import com.fib.fib.FIBMod;
import com.fib.fib.init.entity.ModEntities;
import com.fib.fib.init.item.custom.CryoGrenadeItem;
import com.fib.fib.init.item.custom.IceBallItem;
import net.minecraft.world.item.Item;
import net.minecraftforge.common.ForgeSpawnEggItem;
import net.minecraftforge.eventbus.api.IEventBus;
import net.minecraftforge.registries.DeferredRegister;
import net.minecraftforge.registries.ForgeRegistries;
import net.minecraftforge.registries.RegistryObject;

public class ModItems {
    public static final DeferredRegister<Item> ITEMS =
            DeferredRegister.create(ForgeRegistries.ITEMS, FIBMod.MOD_ID);

    public static final RegistryObject<Item> FIB_LOGO_MOD =
            ITEMS.register("fib_logo_mod", () -> new Item(new Item.Properties()));

    public static final RegistryObject<Item> WILD_DOG_MILK =
            ITEMS.register("wild_dog_milk", () -> new Item(new Item.Properties()));

    public static final RegistryObject<Item> SPRING_AND_AUTUMN_INTESTINES =
            ITEMS.register("spring_and_autumn_intestines", () -> new Item(new Item.Properties().food(ModFoods.SPRING_AND_AUTUMN_INTESTINES)));

    public static final RegistryObject<Item> CANNED_MUSHROOMS =
            ITEMS.register("canned_mushrooms", () -> new Item(new Item.Properties()));

    public static final RegistryObject<Item> SOLAR_PANEL_CONTROLLER =
            ITEMS.register("solar_panel_controller", () -> new Item(new Item.Properties()));

    public static final RegistryObject<Item> DUAL_HOOK =
            ITEMS.register("dual_hook", () -> new com.fib.fib.init.item.custom.hook.DualHookItem(
                    new Item.Properties().stacksTo(16),
                    "fib_mod.dual_hook.desc",
                    4.0f, 0.0f, true, false, false));

    public static final RegistryObject<Item> WOOL_DUAL_HOOK =
            ITEMS.register("wool_dual_hook", () -> new com.fib.fib.init.item.custom.hook.DualHookItem(
                    new Item.Properties().stacksTo(16),
                    "fib_mod.wool_dual_hook.desc",
                    0.0f, 0.0f, true, false, false));

    public static final RegistryObject<Item> ICE_BALL =
            ITEMS.register("ice_ball", () -> new IceBallItem(new Item.Properties()));

    public static final RegistryObject<Item> COAL_BALL =
            ITEMS.register("coal_ball", () -> new com.fib.fib.init.item.custom.CoalBallItem(
                    new Item.Properties().stacksTo(64)));

    /** 冰冻手雷：清理者与玩家共用的低温抛射武器。 */
    public static final RegistryObject<Item> CRYO_GRENADE =
            ITEMS.register("cryo_grenade", () -> new CryoGrenadeItem(new Item.Properties().stacksTo(16)));

    /** 红警尤里的复仇：心灵控制仪（手持物品形态）。 */
    public static final RegistryObject<Item> PSYCHIC_DOMINATOR =
            ITEMS.register("psychic_dominator", () -> new com.fib.fib.init.item.custom.PsychicDominatorItem(
                    new Item.Properties().stacksTo(1)));

    /** 反坦克地雷。 */
    public static final RegistryObject<Item> ANTI_TANK_MINE =
            ITEMS.register("anti_tank_mine", () -> new com.fib.fib.init.item.custom.LandmineItem(
                    new Item.Properties().stacksTo(8),
                    com.fib.fib.init.entity.custom.AntiTankMineEntity::new,
                    "tooltip.fib_mod.anti_tank_mine"));

    /** 标准地雷。 */
    public static final RegistryObject<Item> LANDMINE =
            ITEMS.register("landmine", () -> new com.fib.fib.init.item.custom.LandmineItem(
                    new Item.Properties().stacksTo(16),
                    com.fib.fib.init.entity.custom.LandmineEntity::new,
                    "tooltip.fib_mod.landmine"));

    /** 跳雷。 */
    public static final RegistryObject<Item> BOUNCING_MINE =
            ITEMS.register("bouncing_mine", () -> new com.fib.fib.init.item.custom.LandmineItem(
                    new Item.Properties().stacksTo(16),
                    com.fib.fib.init.entity.custom.BouncingMineEntity::new,
                    "tooltip.fib_mod.bouncing_mine"));

    /** 冰冻地雷。 */
    public static final RegistryObject<Item> CRYO_MINE =
            ITEMS.register("cryo_mine", () -> new com.fib.fib.init.item.custom.LandmineItem(
                    new Item.Properties().stacksTo(16),
                    com.fib.fib.init.entity.custom.CryoMineEntity::new,
                    "tooltip.fib_mod.cryo_mine"));

    /** 冰冻炸弹（放置为实体，原尺寸 1:1 渲染）。 */
    public static final RegistryObject<Item> CRYO_BOMB =
            ITEMS.register("cryo_bomb", () -> new com.fib.fib.init.item.custom.CryoBombItem(
                    new Item.Properties().stacksTo(4)));

    /** 绊线（2 个为一组，最长 16 格）。 */
    public static final RegistryObject<Item> TRIPWIRE =
            ITEMS.register("tripwire", () -> new com.fib.fib.init.item.custom.TripwireItem(
                    new Item.Properties().stacksTo(32)));

    /** 清理者刷怪蛋（防护服黄 + 冰蓝）。 */
    public static final RegistryObject<Item> CRYO_CLEANER_SPAWN_EGG =
            ITEMS.register("cryo_cleaner_spawn_egg", () -> new ForgeSpawnEggItem(
                    ModEntities.CRYO_CLEANER, 0xE5C130, 0x5CE1E6, new Item.Properties()));

    /** 真菌邪教徒刷怪蛋（暗红袍 + 孢子紫）。 */
    public static final RegistryObject<Item> FUNGAL_CULTIST_SPAWN_EGG =
            ITEMS.register("fungal_cultist_spawn_egg", () -> new ForgeSpawnEggItem(
                    ModEntities.FUNGAL_CULTIST, 0x5A1A26, 0xC83EE8, new Item.Properties()));

    public static final RegistryObject<Item> GRAPPLING_HOOK_GUN =
            ITEMS.register("grappling_hook_gun", () -> new com.fib.fib.init.item.custom.GrapplingHookGunItem(new Item.Properties().stacksTo(1)));

    public static final RegistryObject<Item> BASIC_HOOK =
            ITEMS.register("basic_hook", () -> new com.fib.fib.init.item.custom.hook.HookMaterialItem(
                    new Item.Properties().stacksTo(1), "fib_mod.hook_upgrade.basic_hook.desc", 4.0f, 0.0f, true, false, false));

    public static final RegistryObject<Item> PRISMARINE_HOOK =
            ITEMS.register("prismarine_hook", () -> new com.fib.fib.init.item.custom.hook.HookMaterialItem(
                    new Item.Properties().stacksTo(1), "fib_mod.hook_upgrade.prismarine_hook.desc", 6.0f, 4.0f, true, false, true));

    public static final RegistryObject<Item> WOOL_HOOK =
            ITEMS.register("wool_hook", () -> new com.fib.fib.init.item.custom.hook.HookMaterialItem(
                    new Item.Properties().stacksTo(1), "fib_mod.hook_upgrade.wool_hook.desc", 0.0f, 0.0f, false, false, false));

    public static final RegistryObject<Item> NETHERITE_HOOK =
            ITEMS.register("netherite_hook", () -> new com.fib.fib.init.item.custom.hook.HookMaterialItem(
                    new Item.Properties().stacksTo(1).fireResistant(), "fib_mod.hook_upgrade.netherite_hook.desc", 8.0f, 0.0f, true, true, false));

    public static final RegistryObject<Item> PRESSURIZED_MODULE =
            ITEMS.register("pressurized_module", () -> new com.fib.fib.init.item.custom.hook.PressurizedModuleItem(new Item.Properties().stacksTo(1)));

    public static final RegistryObject<Item> SMART_UPGRADE_MODULE =
            ITEMS.register("smart_upgrade_module", () -> new com.fib.fib.init.item.custom.hook.SmartUpgradeModuleItem(new Item.Properties().stacksTo(1)));

    public static final RegistryObject<Item> DUAL_HOOK_MODULE =
            ITEMS.register("dual_hook_module", () -> new com.fib.fib.init.item.custom.hook.DualHookModuleItem(new Item.Properties().stacksTo(1)));

    public static final RegistryObject<Item> ITEM_PROTECTION_MODULE =
            ITEMS.register("item_protection_module", () -> new com.fib.fib.init.item.custom.hook.ItemProtectionModuleItem(new Item.Properties().stacksTo(1)));

    public static final RegistryObject<Item> MINING_MODULE =
            ITEMS.register("mining_module", () -> new com.fib.fib.init.item.custom.hook.MiningModuleItem(new Item.Properties().stacksTo(1)));

    public static final RegistryObject<Item> GRAPPLE_MODULE =
            ITEMS.register("grapple_module", () -> new com.fib.fib.init.item.custom.hook.GrappleModuleItem(new Item.Properties().stacksTo(1)));

    public static final RegistryObject<Item> NUKE_CALLER =
            ITEMS.register("nuke_caller", () -> new com.fib.fib.init.item.custom.NukeCallerItem(
                    new Item.Properties().stacksTo(1)));

    public static final RegistryObject<Item> BLASPHEMOUS_EYE =
            ITEMS.register("blasphemous_eye", com.fib.fib.init.item.custom.curio.BlasphemousEyeItem::new);

    public static final RegistryObject<Item> FLESH_SERUM_BELT =
            ITEMS.register("flesh_serum_belt", com.fib.fib.init.item.custom.curio.FleshSerumBeltItem::new);

    public static final RegistryObject<Item> FUNGAL_SYNAPSE_CORE =
            ITEMS.register("fungal_synapse_core", () -> new com.fib.fib.compat.lsobodymod.FungalBodyPartItem(
                    new Item.Properties().stacksTo(1),
                    "tooltip.fib_mod.fungal_synapse_core",
                    "tooltip.fib_mod.slot_chest_core"));

    public static final RegistryObject<Item> MYCELIAL_SHOULDER_TENDRIL =
            ITEMS.register("mycelial_shoulder_tendril", () -> new com.fib.fib.compat.lsobodymod.FungalBodyPartItem(
                    new Item.Properties().stacksTo(1),
                    "tooltip.fib_mod.mycelial_shoulder_tendril",
                    "tooltip.fib_mod.slot_shoulder_aux"));

    public static final RegistryObject<Item> SPORE_BURST_GLAND =
            ITEMS.register("spore_burst_gland", () -> new com.fib.fib.compat.lsobodymod.FungalBodyPartItem(
                    new Item.Properties().stacksTo(1),
                    "tooltip.fib_mod.spore_burst_gland",
                    "tooltip.fib_mod.slot_back_abdomen"));

    public static final RegistryObject<Item> CHITIN_SCYTHE_CLAW =
            ITEMS.register("chitin_scythe_claw", () -> new com.fib.fib.compat.lsobodymod.FungalBodyPartItem(
                    new Item.Properties().stacksTo(1),
                    "tooltip.fib_mod.chitin_scythe_claw",
                    "tooltip.fib_mod.slot_alien_hand"));

    public static final RegistryObject<Item> CRYO_SPRAYER =
            ITEMS.register("cryo_sprayer", com.fib.fib.init.item.custom.CryoSprayerItem::new);

    public static final RegistryObject<Item> THERMAL_SUIT =
            ITEMS.register("thermal_suit", com.fib.fib.init.item.custom.curio.ThermalSuitItem::new);

    // ---------- 基因工程物品（Phase 1） ----------
    public static final RegistryObject<Item> EMPTY_SAMPLE_CONTAINER =
            ITEMS.register("empty_sample_container", () -> new Item(new Item.Properties().stacksTo(64)));

    public static final RegistryObject<Item> GENE_SAMPLE =
            ITEMS.register("gene_sample", () -> new com.fib.fib.init.item.custom.genetics.GeneSampleItem(
                    new Item.Properties().stacksTo(1)));

    public static final RegistryObject<Item> GENE_FRAGMENT =
            ITEMS.register("gene_fragment", () -> new com.fib.fib.init.item.custom.genetics.GeneFragmentItem(
                    new Item.Properties().stacksTo(16)));

    public static final RegistryObject<Item> GENE_SYRINGE =
            ITEMS.register("gene_syringe", () -> new com.fib.fib.init.item.custom.genetics.GeneSyringeItem(
                    new Item.Properties().stacksTo(1)));

    public static final RegistryObject<Item> MUTAGEN_SLUDGE =
            ITEMS.register("mutagen_sludge", () -> new com.fib.fib.init.item.custom.genetics.MutagenSludgeItem(
                    new Item.Properties().stacksTo(64)));

    public static final RegistryObject<Item> GENE_BLUEPRINT =
            ITEMS.register("gene_blueprint", () -> new com.fib.fib.init.item.custom.genetics.GeneBlueprintItem(
                    new Item.Properties().stacksTo(1)));

    // ---------- 基因工程物品（Phase 2） ----------
    public static final RegistryObject<Item> ANTI_PLASMID =
            ITEMS.register("anti_plasmid", () -> new com.fib.fib.init.item.custom.genetics.AntiPlasmidItem(
                    new Item.Properties().stacksTo(16)));

    public static final RegistryObject<Item> MUTAGEN_POTION =
            ITEMS.register("mutagen_potion", () -> new com.fib.fib.init.item.custom.genetics.MutagenPotionItem(
                    new Item.Properties().stacksTo(16)));

    /** 原型基因·达尔文专属样本（生存不可获取，不加入创造物品栏）。 */
    public static final RegistryObject<Item> ARCHETYPE_DARWIN_SAMPLE =
            ITEMS.register("archetype_darwin_sample", () -> new com.fib.fib.init.item.custom.genetics.ArchetypeDarwinSampleItem(
                    new Item.Properties().stacksTo(1).rarity(net.minecraft.world.item.Rarity.EPIC)));

    public static final RegistryObject<Item> STABILIZER_ELIXIR =
            ITEMS.register("stabilizer_elixir", () -> new com.fib.fib.init.item.custom.genetics.StabilizerElixirItem(
                    new Item.Properties().stacksTo(16)));

    /** 绿皮粗制基因浓浆（Create 动力搅拌器快捷路线）。 */
    public static final RegistryObject<Item> ORK_GENE_SLURRY =
            ITEMS.register("ork_gene_slurry", () -> new com.fib.fib.init.item.custom.genetics.OrkGeneBrewItem(
                    new Item.Properties().stacksTo(16), false));

    /** WAAAGH! 狂暴突变剂（Create 动力搅拌器加热路线）。 */
    public static final RegistryObject<Item> ORK_WAAAGH_MUTAGEN =
            ITEMS.register("ork_waaagh_mutagen", () -> new com.fib.fib.init.item.custom.genetics.OrkGeneBrewItem(
                    new Item.Properties().stacksTo(16).rarity(net.minecraft.world.item.Rarity.UNCOMMON), true));

    // ---------- 整活食物与武器 ----------
    /** 锟斤拷：随机编码溢出整活食物。 */
    public static final RegistryObject<Item> MOJIBAKE_SKEWER =
            ITEMS.register("mojibake_skewer", () -> new com.fib.fib.init.item.custom.MojibakeSkewerItem(
                    new Item.Properties().stacksTo(64).rarity(net.minecraft.world.item.Rarity.UNCOMMON)));

    /** 姜（不稳定紫红黑闪烁）：可与任意食物合成伪装的姜（不消耗原食物）。 */
    public static final RegistryObject<Item> UNSTABLE_GINGER =
            ITEMS.register("unstable_ginger", () -> new com.fib.fib.init.item.custom.UnstableGingerItem(
                    new Item.Properties().stacksTo(64).rarity(net.minecraft.world.item.Rarity.UNCOMMON)));

    /** 炸绷：可无限叠加贴附在生物或方块上的爆性绷带，遇火/打火石引爆。 */
    public static final RegistryObject<Item> EXPLOSIVE_BANDAGE =
            ITEMS.register("explosive_bandage", () -> new com.fib.fib.init.item.custom.ExplosiveBandageItem(
                    new Item.Properties().stacksTo(64)));

    /** 炸脾：蜜脾外形摔炮投掷物，受击敌对生物立刻丢失追逐目标。 */
    public static final RegistryObject<Item> SNAP_HONEYCOMB =
            ITEMS.register("snap_honeycomb", () -> new com.fib.fib.init.item.custom.SnapHoneycombItem(
                    new Item.Properties().stacksTo(64)));

    public static void register(IEventBus eventBus) {
        com.fib.fib.miscellaneous.turret.TurretItems.init();
        ITEMS.register(eventBus);
    }
}
