package com.fib.fib.gui.container.menu;

import com.fib.fib.init.ModMenuTypes;
import com.fib.fib.init.entity.custom.ModularTurretEntity;
import com.fib.fib.miscellaneous.turret.TurretAmmoBox;
import com.fib.fib.miscellaneous.turret.TurretItems;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.world.Container;
import net.minecraft.world.SimpleContainer;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.ItemStack;

/**
 * 炮塔容器菜单（支持双页签切换时动态显隐全部槽位）。
 *
 * <pre>
 *   槽位索引分布（共 54 格）：
 *     0..5   = 功能槽（武器 / 智能 / 模块A / 模块B / 装甲 / 弹种）
 *     6..17  = 弹药槽（4 列 × 3 行 = 12 格，单格堆叠上限 128）
 *     18..44 = 玩家背包（9 列 × 3 行 = 27 格）
 *     45..53 = 玩家快捷栏（9 格）
 * </pre>
 *
 * <p>与 {@code turret_gui.png}（328×242，左 176px 物品栏 / 右 152px 设置面板）逐像素对齐：
 * <ul>
 *   <li>功能槽：(26, 17 / 37 / 57 / 77 / 97 / 117)</li>
 *   <li>弹药槽：(90 + col * 18, 30 + row * 18)，3 行</li>
 *   <li>玩家背包：(8 + col * 18, 140 + row * 18)；快捷栏：(8 + col * 18, 198)</li>
 * </ul>
 * </p>
 */
public class TurretMenu extends AbstractContainerMenu {

    public static final int ROWS = 3;
    public static final int COLS = 9;

    /** 功能槽数量（武器 / 智能 / 模块A / 模块B / 装甲 / 弹种）。 */
    public static final int FUNCTIONAL_SLOT_COUNT = 6;

    /** 弹药格首格坐标（贴图实测）。 */
    public static final int AMMO_START_X = 90;
    public static final int AMMO_START_Y = 30;

    /** 弹药格行数（3 行 × 4 列 = 12 格，与贴图弹药舱 y=29..81 完全重合）。 */
    public static final int AMMO_ROWS = 3;
    public static final int AMMO_COLS = 4;
    /** 贴图已画好的弹药行数（与 AMMO_ROWS 一致，无需补画格底）。 */
    public static final int AMMO_ROWS_IN_TEXTURE = 3;

    /** 玩家背包首行 y（贴图实测）。 */
    public static final int PLAYER_INV_Y = 140;
    /** 快捷栏 y（贴图实测）。 */
    public static final int HOTBAR_Y = 198;

    private final Container container;

    /**
     * 该炮塔型号是否允许模块槽（模块A / 模块B / 装甲）。
     * 由服务端通过 {@code extraData} 传入客户端。
     */
    private final boolean moduleSlotsEnabled;

    /** 关联的炮塔实体（用于设置面板读取同步快照与发包）；可能为 null。 */
    private ModularTurretEntity turret;

    /** 实际添加到菜单中的炮塔槽位区间（用于 Shift 快捷移动）。 */
    private final int ammoSlotStart;
    private final int turretSlotCount;

    /**
     * 客户端页签控制开关：
     * <ul>
     *   <li>{@code true}：默认状态，处于「弹药与功能槽」页签，槽位正常显示并响应交互；</li>
     *   <li>{@code false}：处于「设置」页签（152×242 独立面板），全部 54 个槽位隐藏且禁止命中，
     *       避免物品栏或玩家背包渲染在设置卡片之上并拦截点击。</li>
     * </ul>
     */
    private boolean slotsVisible = true;

    /** 客户端构造（网络包）。实体 id 与模块开关在 extraData 里。 */
    public TurretMenu(int containerId, Inventory playerInventory, FriendlyByteBuf data) {
        this(containerId, playerInventory, resolveContainer(playerInventory, data),
                data.readBoolean());
    }

    /** 服务端构造（不带模块开关时默认启用）。 */
    public TurretMenu(int containerId, Inventory playerInventory, Container container) {
        this(containerId, playerInventory, container, true);
    }

    /** 服务端 / 客户端共用的主构造。 */
    public TurretMenu(int containerId, Inventory playerInventory, Container container,
                      boolean moduleSlotsEnabled) {
        super(ModMenuTypes.TURRET_MENU.get(), containerId);
        this.container = container;
        this.moduleSlotsEnabled = moduleSlotsEnabled;
        if (container instanceof TurretContainerAdapter adapter) {
            this.turret = adapter.getTurret();
        }
        container.startOpen(playerInventory.player);

        // ---------- 1. 炮塔自身的 6 个功能槽（menu index 0..5）----------
        addFunctionalSlot(0, ModularTurretEntity.SLOT_WEAPON, 26, 17);
        addFunctionalSlot(1, ModularTurretEntity.SLOT_SMART, 26, 37);
        addFunctionalSlot(2, ModularTurretEntity.SLOT_MODULE_A, 26, 57);
        addFunctionalSlot(3, ModularTurretEntity.SLOT_MODULE_B, 26, 77);
        addFunctionalSlot(4, ModularTurretEntity.SLOT_ARMOR, 26, 97);
        addFunctionalSlot(5, ModularTurretEntity.SLOT_AMMO_MOD, 26, 117);

        // ---------- 2. 12 个弹药槽（4 列 × 3 行，menu index 6..17）----------
        this.ammoSlotStart = this.slots.size();
        for (int row = 0; row < AMMO_ROWS; row++) {
            for (int col = 0; col < AMMO_COLS; col++) {
                int containerIdx = ModularTurretEntity.SLOT_AMMO_START + row * AMMO_COLS + col;
                if (containerIdx >= ModularTurretEntity.INVENTORY_SIZE) {
                    continue;
                }
                int x = AMMO_START_X + col * 18;
                int y = AMMO_START_Y + row * 18;
                this.addSlot(new Slot(container, containerIdx, x, y) {
                    @Override
                    public boolean mayPlace(ItemStack stack) {
                        return TurretItems.isAmmo(stack) || TurretAmmoBox.isBox(stack);
                    }

                    @Override
                    public int getMaxStackSize() {
                        return Math.max(super.getMaxStackSize(),
                                ModularTurretEntity.AMMO_STACK_LIMIT);
                    }

                    @Override
                    public boolean isActive() {
                        return TurretMenu.this.slotsVisible;
                    }
                });
            }
        }
        this.turretSlotCount = this.slots.size();

        // ---------- 3. 玩家背包（3×9）与快捷栏（1×9）----------
        for (int row = 0; row < 3; row++) {
            for (int col = 0; col < 9; col++) {
                this.addSlot(new Slot(playerInventory, col + row * 9 + 9,
                        8 + col * 18, PLAYER_INV_Y + row * 18) {
                    @Override
                    public boolean isActive() {
                        return TurretMenu.this.slotsVisible;
                    }
                });
            }
        }
        for (int col = 0; col < 9; col++) {
            this.addSlot(new Slot(playerInventory, col, 8 + col * 18, HOTBAR_Y) {
                @Override
                public boolean isActive() {
                    return TurretMenu.this.slotsVisible;
                }
            });
        }
    }

    /** 设置面板读取关联的炮塔实体。 */
    public ModularTurretEntity getTurret() {
        return this.turret;
    }

    /** 当前炮塔型号是否允许使用模块槽（供 Screen 渲染禁用槽位遮罩与提示）。 */
    public boolean isModuleSlotsEnabled() {
        return this.moduleSlotsEnabled;
    }

    /** 当前槽位是否处于显示状态（Tab 0 为 true，Tab 1 为 false）。 */
    public boolean areSlotsVisible() {
        return this.slotsVisible;
    }

    /** 由 {@code TurretScreen} 在切换页签时调用，统一控制全部槽位的显隐与命中。 */
    public void setSlotsVisible(boolean visible) {
        this.slotsVisible = visible;
    }

    private void addFunctionalSlot(int menuIndex, int containerIndex, int x, int y) {
        final int fixedIndex = menuIndex;
        this.addSlot(new Slot(container, containerIndex, x, y) {
            @Override
            public boolean mayPlace(ItemStack stack) {
                if (!moduleSlotAllowed(fixedIndex)) {
                    return false;
                }
                return switch (fixedIndex) {
                    case 0 -> TurretItems.isWeapon(stack);
                    case 5 -> TurretItems.isAmmoMod(stack);
                    default -> true;
                };
            }

            @Override
            public boolean isActive() {
                return TurretMenu.this.slotsVisible && moduleSlotAllowed(fixedIndex);
            }
        });
    }

    /** 模块A / 模块B / 装甲受型号开关约束；武器 / 智能 / 弹种始终可用。 */
    private boolean moduleSlotAllowed(int menuIndex) {
        if (menuIndex != 2 && menuIndex != 3 && menuIndex != 4) {
            return true;
        }
        return this.moduleSlotsEnabled;
    }

    private static Container resolveContainer(Inventory inv, FriendlyByteBuf data) {
        int entityId = data.readVarInt();
        if (inv.player.level().getEntity(entityId) instanceof ModularTurretEntity turret) {
            return new TurretContainerAdapter(turret);
        }
        return new SimpleContainer(ModularTurretEntity.INVENTORY_SIZE);
    }

    @Override
    public ItemStack quickMoveStack(Player player, int index) {
        if (!this.slotsVisible || index < 0 || index >= this.slots.size()) {
            return ItemStack.EMPTY;
        }
        Slot slot = this.slots.get(index);
        if (slot == null || !slot.hasItem() || !slot.isActive()) {
            return ItemStack.EMPTY;
        }

        ItemStack stack = slot.getItem();
        ItemStack copy = stack.copy();

        if (index < this.turretSlotCount) {
            // 炮塔槽 → 玩家背包
            if (!this.moveItemStackTo(stack, this.turretSlotCount, this.slots.size(), true)) {
                return ItemStack.EMPTY;
            }
        } else {
            // 玩家背包 → 炮塔槽（按类型精准路由）
            if (TurretItems.isWeapon(stack)) {
                if (!this.moveItemStackTo(stack, 0, 1, false)) {
                    return ItemStack.EMPTY;
                }
            } else if (TurretItems.isAmmoMod(stack)) {
                if (!this.moveItemStackTo(stack, 5, 6, false)) {
                    return ItemStack.EMPTY;
                }
            } else if (TurretItems.isAmmo(stack) || TurretAmmoBox.isBox(stack)) {
                if (!this.moveItemStackTo(stack, this.ammoSlotStart, this.turretSlotCount, false)) {
                    return ItemStack.EMPTY;
                }
            } else {
                return ItemStack.EMPTY;
            }
        }

        if (stack.isEmpty()) {
            slot.setByPlayer(ItemStack.EMPTY);
        } else {
            slot.setChanged();
        }
        return copy;
    }

    @Override
    public boolean stillValid(Player player) {
        return this.container.stillValid(player);
    }

    @Override
    public void removed(Player player) {
        super.removed(player);
        this.container.stopOpen(player);
    }
}