package com.fib.fib.init.menu;

import com.fib.fib.FIBMod;
import com.fib.fib.gui.container.menu.CrateMenu;
import com.fib.fib.gui.container.menu.IceMakerMenu;
import com.fib.fib.gui.container.menu.TrashCanMenu;
import com.fib.fib.gui.container.menu.corpse.Corpse1Menu;
import com.fib.fib.gui.container.menu.corpse.Corpse2Menu;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.inventory.MenuType;
import net.minecraftforge.common.extensions.IForgeMenuType;
import net.minecraftforge.eventbus.api.IEventBus;
import net.minecraftforge.network.IContainerFactory;
import net.minecraftforge.registries.DeferredRegister;
import net.minecraftforge.registries.ForgeRegistries;
import net.minecraftforge.registries.RegistryObject;


public class ModMenuTypes {


    public static final DeferredRegister<MenuType<?>> MENUS =
            DeferredRegister.create(ForgeRegistries.MENU_TYPES, FIBMod.MOD_ID);

    //region 注册区

    public static final RegistryObject<MenuType<IceMakerMenu>>
            ICE_MAKER_MENU =
            registerMenuType(
                    "ice_maker_menu",
                    IceMakerMenu::new
            );

    public static final RegistryObject<MenuType<CrateMenu>>
            CRATE_MENU =
            registerMenuType(
                    "crate_menu",
                    CrateMenu::new
            );

    public static final RegistryObject<MenuType<TrashCanMenu>>
            TRASH_CAN_MENU =
            registerMenuType(
                    "trash_can_menu",
                    TrashCanMenu::new
            );

    public static final RegistryObject<MenuType<Corpse1Menu>>
            CORPSE1_MENU =
            registerMenuType(
                    "corpse1_menu",
                    Corpse1Menu::new
            );

    public static final RegistryObject<MenuType<Corpse2Menu>>
            CORPSE2_MENU =
            registerMenuType(
                    "corpse2_menu",
                    Corpse2Menu::new
            );

    public static final RegistryObject<MenuType<com.fib.fib.gui.container.menu.GrapplingHookMenu>>
            GRAPPLING_HOOK_MENU =
            registerMenuType(
                    "grappling_hook_menu",
                    com.fib.fib.gui.container.menu.GrapplingHookMenu::new
            );

    /** 模块化炮塔的 17 槽物品栏。 */
    public static final RegistryObject<MenuType<com.fib.fib.gui.container.menu.TurretMenu>>
            TURRET_MENU =
            registerMenuType(
                    "turret_menu",
                    com.fib.fib.gui.container.menu.TurretMenu::new
            );

    /**
     * 战术电台界面（v3 新增）。
     *
     * <p>电台方块本身是普通 {@code Block}（没有方块实体），
     * 所以菜单通过 {@code @Nullable BlockPos} 传位置 ——
     * 手持打开时传 {@code null} 也能正常构造。
     * 具体见 {@code RadioMenu}。</p>
     */
    public static final RegistryObject<MenuType<com.fib.fib.gui.container.menu.RadioMenu>>
            RADIO_MENU =
            registerMenuType(
                    "radio_menu",
                    com.fib.fib.gui.container.menu.RadioMenu::new
            );

    /** 冰冻炸弹战术控制终端界面。 */
    public static final RegistryObject<MenuType<com.fib.fib.gui.container.menu.CryoBombMenu>>
            CRYO_BOMB_MENU =
            registerMenuType(
                    "cryo_bomb_menu",
                    com.fib.fib.gui.container.menu.CryoBombMenu::new
            );

    // ---------- 基因工程实验室菜单（Phase 1） ----------
    public static final RegistryObject<MenuType<com.fib.fib.gui.container.menu.genetics.GeneCentrifugeMenu>>
            GENE_CENTRIFUGE_MENU =
            registerMenuType(
                    "gene_centrifuge_menu",
                    com.fib.fib.gui.container.menu.genetics.GeneCentrifugeMenu::new
            );

    public static final RegistryObject<MenuType<com.fib.fib.gui.container.menu.genetics.GeneSequencerMenu>>
            GENE_SEQUENCER_MENU =
            registerMenuType(
                    "gene_sequencer_menu",
                    com.fib.fib.gui.container.menu.genetics.GeneSequencerMenu::new
            );

    public static final RegistryObject<MenuType<com.fib.fib.gui.container.menu.genetics.GeneSplicerMenu>>
            GENE_SPLICER_MENU =
            registerMenuType(
                    "gene_splicer_menu",
                    com.fib.fib.gui.container.menu.genetics.GeneSplicerMenu::new
            );

    // ---------- 基因工程实验室菜单（Phase 2 & 3） ----------
    public static final RegistryObject<MenuType<com.fib.fib.gui.container.menu.genetics.ThermalIncubatorMenu>>
            THERMAL_INCUBATOR_MENU =
            registerMenuType(
                    "thermal_incubator_menu",
                    com.fib.fib.gui.container.menu.genetics.ThermalIncubatorMenu::new
            );

    public static final RegistryObject<MenuType<com.fib.fib.gui.container.menu.genetics.GeneSynthesizerMenu>>
            GENE_SYNTHESIZER_MENU =
            registerMenuType(
                    "gene_synthesizer_menu",
                    com.fib.fib.gui.container.menu.genetics.GeneSynthesizerMenu::new
            );

    public static final RegistryObject<MenuType<com.fib.fib.gui.container.menu.genetics.BioCloningVatMenu>>
            BIO_CLONING_VAT_MENU =
            registerMenuType(
                    "bio_cloning_vat_menu",
                    com.fib.fib.gui.container.menu.genetics.BioCloningVatMenu::new
            );

    public static final RegistryObject<MenuType<com.fib.fib.gui.container.menu.genetics.ScientistLabMenu>>
            SCIENTIST_LAB_MENU =
            registerMenuType(
                    "scientist_lab_menu",
                    com.fib.fib.gui.container.menu.genetics.ScientistLabMenu::new
            );

    //endregion

    /**
     * 通用的 MenuType 注册方法。
     *
     * name：注册名称
     * factory：Menu 的构造器引用
     *
     * IForgeMenuType.create(factory) 会创建一个支持网络同步的 MenuType，
     * Forge 会利用这个 factory 在客户端和服务端分别构造 Menu。
     */
    private static <T extends AbstractContainerMenu>
    RegistryObject<MenuType<T>> registerMenuType(String name, IContainerFactory<T> factory) {

        return MENUS.register(name, () -> IForgeMenuType.create(factory));
    }

    /**
     * 将注册器挂载到 Forge 事件总线。
     *
     * 在模组初始化时调用此方法，
     * 这样 MENUS 中声明的所有 MenuType 才会真正被注册到游戏中。
     */
    public static void register(IEventBus eventBus) {
        MENUS.register(eventBus);
    }
}
