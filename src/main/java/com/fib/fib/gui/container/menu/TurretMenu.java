package com.fib.fib.gui.container.menu;

import com.fib.fib.init.menu.ModMenuTypes;
import com.fib.fib.init.entity.custom.AbstractTurretEntity;
import com.fib.fib.miscellaneous.turret.TurretAmmoBox;
import com.fib.fib.miscellaneous.turret.TurretItems;
import net.minecraft.core.BlockPos;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.world.Container;
import net.minecraft.world.SimpleContainer;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.inventory.ClickType;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.ItemStack;

import javax.annotation.Nullable;

/**
 * 炮塔容器菜单（v3 升级：支持远程只读物品栏防越权锁 {@code remoteReadOnly}）。
 *
 * <p>当从战术电台雷达/网络点击进入炮塔设置时，{@code remoteReadOnly = true}：
 * <ul>
 *   <li>客户端强制锁定在「设置」页签，禁止切入「弹药与功能槽」；</li>
 *   <li>服务端在 {@link #clicked} 与 {@link #quickMoveStack} 协议层硬拦截任何槽位操作，杜绝隔空拿取弹药/模块。</li>
 * </ul>
 * </p>
 */
public class TurretMenu extends AbstractContainerMenu {

    public static final int ROWS = 3;
    public static final int COLS = 9;
    public static final int FUNCTIONAL_SLOT_COUNT = 6;
    public static final int AMMO_START_X = 90;
    public static final int AMMO_START_Y = 30;
    public static final int AMMO_ROWS = 3;
    public static final int AMMO_COLS = 4;
    public static final int AMMO_ROWS_IN_TEXTURE = 3;
    public static final int PLAYER_INV_Y = 140;
    public static final int HOTBAR_Y = 198;

    private final Container container;
    private final boolean moduleSlotsEnabled;
    private final boolean remoteReadOnly;
    @Nullable private final BlockPos returnRadioPos;
    private AbstractTurretEntity turret;

    private final int ammoSlotStart;
    private final int turretSlotCount;
    private boolean slotsVisible;

    /** 客户端构造（兼容旧 2 参数包，并支持新加的 remoteReadOnly + returnRadioPos）。 */
    public TurretMenu(int containerId, Inventory playerInventory, FriendlyByteBuf data) {
        this(containerId,
                playerInventory,
                resolveContainer(playerInventory, data),
                data.readBoolean(),
                data.readableBytes() > 0 && data.readBoolean(),
                data.readableBytes() > 0 && data.readBoolean() ? data.readBlockPos() : null);
    }

    /** 服务端本地打开构造（默认非远程）。 */
    public TurretMenu(int containerId, Inventory playerInventory, Container container) {
        this(containerId, playerInventory, container, true, false, null);
    }

    /** 服务端本地打开构造（带模块开关）。 */
    public TurretMenu(int containerId, Inventory playerInventory, Container container,
                      boolean moduleSlotsEnabled) {
        this(containerId, playerInventory, container, moduleSlotsEnabled, false, null);
    }

    /** 服务端/客户端完整构造（支持远程模式 + 返回电台方块坐标）。 */
    public TurretMenu(int containerId, Inventory playerInventory, Container container,
                      boolean moduleSlotsEnabled, boolean remoteReadOnly,
                      @Nullable BlockPos returnRadioPos) {
        super(ModMenuTypes.TURRET_MENU.get(), containerId);
        this.container = container;
        this.moduleSlotsEnabled = moduleSlotsEnabled;
        this.remoteReadOnly = remoteReadOnly;
        this.returnRadioPos = returnRadioPos;
        this.slotsVisible = !remoteReadOnly;

        if (container instanceof TurretContainerAdapter adapter) {
            this.turret = adapter.getTurret();
        }
        container.startOpen(playerInventory.player);

        // 1. 6 个功能槽
        addFunctionalSlot(0, AbstractTurretEntity.SLOT_WEAPON, 26, 17);
        addFunctionalSlot(1, AbstractTurretEntity.SLOT_SMART, 26, 37);
        addFunctionalSlot(2, AbstractTurretEntity.SLOT_MODULE_A, 26, 57);
        addFunctionalSlot(3, AbstractTurretEntity.SLOT_MODULE_B, 26, 77);
        addFunctionalSlot(4, AbstractTurretEntity.SLOT_ARMOR, 26, 97);
        addFunctionalSlot(5, AbstractTurretEntity.SLOT_AMMO_MOD, 26, 117);

        // 2. 12 个弹药槽
        this.ammoSlotStart = this.slots.size();
        for (int row = 0; row < AMMO_ROWS; row++) {
            for (int col = 0; col < AMMO_COLS; col++) {
                int containerIdx = AbstractTurretEntity.SLOT_AMMO_START + row * AMMO_COLS + col;
                if (containerIdx >= AbstractTurretEntity.INVENTORY_SIZE) continue;
                int x = AMMO_START_X + col * 18;
                int y = AMMO_START_Y + row * 18;
                this.addSlot(new Slot(container, containerIdx, x, y) {
                    @Override
                    public boolean mayPlace(ItemStack stack) {
                        return !TurretMenu.this.remoteReadOnly
                                && (TurretItems.isAmmo(stack) || TurretAmmoBox.isBox(stack));
                    }

                    @Override
                    public boolean mayPickup(Player player) {
                        return !TurretMenu.this.remoteReadOnly;
                    }

                    @Override
                    public int getMaxStackSize() {
                        return Math.max(super.getMaxStackSize(),
                                AbstractTurretEntity.AMMO_STACK_LIMIT);
                    }

                    @Override
                    public boolean isActive() {
                        return !TurretMenu.this.remoteReadOnly && TurretMenu.this.slotsVisible;
                    }
                });
            }
        }
        this.turretSlotCount = this.slots.size();

        // 3. 玩家背包（3×9）与快捷栏（1×9）
        for (int row = 0; row < 3; row++) {
            for (int col = 0; col < 9; col++) {
                this.addSlot(new Slot(playerInventory, col + row * 9 + 9,
                        8 + col * 18, PLAYER_INV_Y + row * 18) {
                    @Override
                    public boolean isActive() {
                        return !TurretMenu.this.remoteReadOnly && TurretMenu.this.slotsVisible;
                    }
                });
            }
        }
        for (int col = 0; col < 9; col++) {
            this.addSlot(new Slot(playerInventory, col, 8 + col * 18, HOTBAR_Y) {
                @Override
                public boolean isActive() {
                    return !TurretMenu.this.remoteReadOnly && TurretMenu.this.slotsVisible;
                }
            });
        }
    }

    public AbstractTurretEntity getTurret() {
        return this.turret;
    }

    public boolean isModuleSlotsEnabled() {
        return this.moduleSlotsEnabled;
    }

    public boolean isRemoteReadOnly() {
        return this.remoteReadOnly;
    }

    @Nullable
    public BlockPos getReturnRadioPos() {
        return this.returnRadioPos;
    }

    public boolean areSlotsVisible() {
        return !this.remoteReadOnly && this.slotsVisible;
    }

    public void setSlotsVisible(boolean visible) {
        if (this.remoteReadOnly) {
            this.slotsVisible = false;
            return;
        }
        this.slotsVisible = visible;
    }

    private void addFunctionalSlot(int menuIndex, int containerIndex, int x, int y) {
        final int fixedIndex = menuIndex;
        this.addSlot(new Slot(container, containerIndex, x, y) {
            @Override
            public boolean mayPlace(ItemStack stack) {
                if (TurretMenu.this.remoteReadOnly || !moduleSlotAllowed(fixedIndex)) {
                    return false;
                }
                return switch (fixedIndex) {
                    case 0 -> TurretItems.isWeapon(stack);
                    case 5 -> TurretItems.isAmmoMod(stack);
                    default -> true;
                };
            }

            @Override
            public boolean mayPickup(Player player) {
                return !TurretMenu.this.remoteReadOnly;
            }

            @Override
            public boolean isActive() {
                return !TurretMenu.this.remoteReadOnly
                        && TurretMenu.this.slotsVisible
                        && moduleSlotAllowed(fixedIndex);
            }
        });
    }

    private boolean moduleSlotAllowed(int menuIndex) {
        if (menuIndex != 2 && menuIndex != 3 && menuIndex != 4) {
            return true;
        }
        return this.moduleSlotsEnabled;
    }

    private static Container resolveContainer(Inventory inv, FriendlyByteBuf data) {
        int entityId = data.readVarInt();
        if (inv.player.level().getEntity(entityId) instanceof AbstractTurretEntity turret) {
            return new TurretContainerAdapter(turret);
        }
        return new SimpleContainer(AbstractTurretEntity.INVENTORY_SIZE);
    }

    @Override
    public void clicked(int slotId, int button, ClickType clickType, Player player) {
        if (this.remoteReadOnly) {
            return; // 远程只读模式：服务端协议层彻底屏蔽一切槽位点击
        }
        super.clicked(slotId, button, clickType, player);
    }

    @Override
    public ItemStack quickMoveStack(Player player, int index) {
        if (this.remoteReadOnly || !this.slotsVisible || index < 0 || index >= this.slots.size()) {
            return ItemStack.EMPTY;
        }
        Slot slot = this.slots.get(index);
        if (slot == null || !slot.hasItem() || !slot.isActive()) {
            return ItemStack.EMPTY;
        }

        ItemStack stack = slot.getItem();
        ItemStack copy = stack.copy();

        if (index < this.turretSlotCount) {
            if (!this.moveItemStackTo(stack, this.turretSlotCount, this.slots.size(), true)) {
                return ItemStack.EMPTY;
            }
        } else {
            if (TurretItems.isWeapon(stack)) {
                if (!this.moveItemStackTo(stack, 0, 1, false)) return ItemStack.EMPTY;
            } else if (TurretItems.isAmmoMod(stack)) {
                if (!this.moveItemStackTo(stack, 5, 6, false)) return ItemStack.EMPTY;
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
        if (this.remoteReadOnly) {
            // 远程访问只要求目标炮塔存活且仍在已加载世界内
            return this.turret != null && this.turret.isAlive()
                    && this.turret.level() == player.level();
        }
        return this.container.stillValid(player);
    }

    @Override
    public void removed(Player player) {
        super.removed(player);
        this.container.stopOpen(player);
    }
}
