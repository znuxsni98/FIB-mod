package com.fib.fib.init.item;

import com.fib.fib.FIBMod;
import com.fib.fib.init.item.custom.IceBallItem;
import net.minecraft.world.item.Item;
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

    /** 双钩物品：基础双钩。 */
    public static final RegistryObject<Item> DUAL_HOOK =
            ITEMS.register("dual_hook", () -> new com.fib.fib.init.item.custom.hook.DualHookItem(
                    new Item.Properties().stacksTo(16),
                    "fib_mod.dual_hook.desc",
                    4.0f, 0.0f, true, false, false));

    /** 羊毛双钩物品：一对羊毛钩爪（0 伤害，可钩方块，适合安全拉取实体/掉落物）。 */
    public static final RegistryObject<Item> WOOL_DUAL_HOOK =
            ITEMS.register("wool_dual_hook", () -> new com.fib.fib.init.item.custom.hook.DualHookItem(
                    new Item.Properties().stacksTo(16),
                    "fib_mod.wool_dual_hook.desc",
                    0.0f, 0.0f, true, false, false));

    public static final RegistryObject<Item> ICE_BALL =
            ITEMS.register("ice_ball", () -> new IceBallItem(new Item.Properties()));

    /**
     * 煤球弹。
     *
     * <p>手掷投掷物，外观像雪球但颜色是煤。命中后冒 2×2 小片烟雾，
     * 撞击伤害 6、范围伤害 3（见 {@code CoalBallEntity}）。</p>
     */
    public static final RegistryObject<Item> COAL_BALL =
            ITEMS.register("coal_ball", () -> new com.fib.fib.init.item.custom.CoalBallItem(
                    new Item.Properties().stacksTo(64)));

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

    /** 打击呼叫器：可重复使用、无耐久，按住右键 5 秒锁定核爆坐标。 */
    public static final RegistryObject<Item> NUKE_CALLER =
            ITEMS.register("nuke_caller", () -> new com.fib.fib.init.item.custom.NukeCallerItem(
                    new Item.Properties().stacksTo(1)));

    /** 活体血清束带：Curios 腰带饰品，提供不可叠加的 +4 血液槽。 */
    public static final RegistryObject<Item> FLESH_SERUM_BELT =
            ITEMS.register("flesh_serum_belt", com.fib.fib.item.curio.FleshSerumBeltItem::new);

    /** 真菌突触核心（lsobodymod 真菌共生轨道胸腔主核心）。 */
    public static final RegistryObject<Item> FUNGAL_SYNAPSE_CORE =
            ITEMS.register("fungal_synapse_core", () -> new com.fib.fib.compat.lsobodymod.FungalBodyPartItem(
                    new Item.Properties().stacksTo(1),
                    "tooltip.fib_mod.fungal_synapse_core",
                    "tooltip.fib_mod.slot_chest_core"));

    /** 菌丝肩部触须（lsobodymod 真菌共生轨道肩部精细操作器官，可替代巧手）。 */
    public static final RegistryObject<Item> MYCELIAL_SHOULDER_TENDRIL =
            ITEMS.register("mycelial_shoulder_tendril", () -> new com.fib.fib.compat.lsobodymod.FungalBodyPartItem(
                    new Item.Properties().stacksTo(1),
                    "tooltip.fib_mod.mycelial_shoulder_tendril",
                    "tooltip.fib_mod.slot_shoulder_aux"));

    /** 孢子爆裂腺体（lsobodymod 真菌共生轨道背部/腹部主动器官）。 */
    public static final RegistryObject<Item> SPORE_BURST_GLAND =
            ITEMS.register("spore_burst_gland", () -> new com.fib.fib.compat.lsobodymod.FungalBodyPartItem(
                    new Item.Properties().stacksTo(1),
                    "tooltip.fib_mod.spore_burst_gland",
                    "tooltip.fib_mod.slot_back_abdomen"));

    /** 几丁质镰爪（lsobodymod 真菌共生轨道异形战斗手义肢）。 */
    public static final RegistryObject<Item> CHITIN_SCYTHE_CLAW =
            ITEMS.register("chitin_scythe_claw", () -> new com.fib.fib.compat.lsobodymod.FungalBodyPartItem(
                    new Item.Properties().stacksTo(1),
                    "tooltip.fib_mod.chitin_scythe_claw",
                    "tooltip.fib_mod.slot_alien_hand"));

    public static void register(IEventBus eventBus) {
        ITEMS.register(eventBus);
    }
}
