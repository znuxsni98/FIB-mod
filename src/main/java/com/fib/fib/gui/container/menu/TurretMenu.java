package com.fib.fib.gui.container.menu;

import com.fib.fib.init.ModMenuTypes;
import com.fib.fib.init.entity.custom.ModularTurretEntity;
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
 * 炮塔物品栏：17 槽。
 *
 * <pre>
 *   0=武器  1=智能  2=模块A  3=模块B  4=装甲
 *   5..16 = 弹药 3×4
 * </pre>
 *
 * <p>每个槽位都带过滤，避免把任意物品塞进炮塔造成状态错乱。</p>
 */
public class TurretMenu extends AbstractContainerMenu {

    public static final int ROWS = 3;
    public static final int COLS = 9;

    private final Container container;

    /** 客户端构造（网络包）。实体 id 在 extraData 里。 */
    public TurretMenu(int containerId, Inventory playerInventory, FriendlyByteBuf data) {
        this(containerId, playerInventory, resolveContainer(playerInventory, data));
    }

    /** 服务端构造。 */
    public TurretMenu(int containerId, Inventory playerInventory, Container container) {
        super(ModMenuTypes.TURRET_MENU.get(), containerId);
        this.container = container;
        container.startOpen(playerInventory.player);

        // ---------- 炮塔自身的 6 个功能槽 ----------
        addFunctionalSlot(0, ModularTurretEntity.SLOT_WEAPON, 26, 18);
        addFunctionalSlot(1, ModularTurretEntity.SLOT_SMART, 26, 38);
        addFunctionalSlot(2, ModularTurretEntity.SLOT_MODULE_A, 26, 58);
        addFunctionalSlot(3, ModularTurretEntity.SLOT_MODULE_B, 26, 78);
        addFunctionalSlot(4, ModularTurretEntity.SLOT_ARMOR, 26, 98);
        // 弹种槽：放 TACZ 的子弹改造附件（ammo_mod_fmj/hp/i/he）
        addFunctionalSlot(5, ModularTurretEntity.SLOT_AMMO_MOD, 26, 118);

        // ---------- 12 个弹药槽（3×4，放在右侧） ----------
        for (int row = 0; row < 3; row++) {
            for (int col = 0; col < 4; col++) {
                int idx = ModularTurretEntity.SLOT_AMMO_START + row * 4 + col;
                int x = 90 + col * 18;
                int y = 30 + row * 18;
                this.addSlot(new Slot(container, idx, x, y) {
                    @Override
                    public boolean mayPlace(ItemStack stack) {
                        return TurretItems.isAmmo(stack);
                    }
                });
            }
        }

        // ---------- 玩家背包 ----------
        for (int row = 0; row < 3; row++) {
            for (int col = 0; col < 9; col++) {
                this.addSlot(new Slot(playerInventory, col + row * 9 + 9,
                        8 + col * 18, 140 + row * 18));
            }
        }
        for (int col = 0; col < 9; col++) {
            this.addSlot(new Slot(playerInventory, col, 8 + col * 18, 198));
        }
    }

    private void addFunctionalSlot(int menuIndex, int containerIndex, int x, int y) {
        final int fixedIndex = menuIndex;
        this.addSlot(new Slot(container, containerIndex, x, y) {
            @Override
            public boolean mayPlace(ItemStack stack) {
                return switch (fixedIndex) {
                    // 武器槽：只收炮塔武器
                    case 0 -> TurretItems.isWeapon(stack);
                    // 弹种槽：只收 TACZ 的子弹改造附件
                    case 5 -> TurretItems.isAmmoMod(stack);
                    // 智能 / 模块 / 装甲：先宽松放行，具体校验在实体逻辑里
                    default -> true;
                };
            }
        });
    }

    /**
     * 从网络包里的实体 id 找到炮塔的容器。
     *
     * <p>找不到（例如实体已卸载）时退化为空的临时容器，
     * 保证菜单能开、不会因为 NPE 崩客户端。</p>
     */
    private static Container resolveContainer(Inventory inv, FriendlyByteBuf data) {
        int entityId = data.readVarInt();
        if (inv.player.level().getEntity(entityId) instanceof ModularTurretEntity turret) {
            return new TurretContainerAdapter(turret);
        }
        return new SimpleContainer(ModularTurretEntity.INVENTORY_SIZE);
    }

    @Override
    public ItemStack quickMoveStack(Player player, int index) {
        Slot slot = this.slots.get(index);
        if (slot == null || !slot.hasItem()) {
            return ItemStack.EMPTY;
        }
        ItemStack stack = slot.getItem();
        ItemStack copy = stack.copy();
        final int turretSlots = ModularTurretEntity.INVENTORY_SIZE;

        if (index < turretSlots) {
            // 炮塔 → 玩家背包
            if (!this.moveItemStackTo(stack, turretSlots, this.slots.size(), true)) {
                return ItemStack.EMPTY;
            }
        } else {
            // 玩家背包 → 炮塔（按物品类型找目标槽）
            if (TurretItems.isWeapon(stack)) {
                if (!this.moveItemStackTo(stack, 0, 1, false)) {
                    return ItemStack.EMPTY;
                }
            } else if (TurretItems.isAmmo(stack)) {
                int ammoStart = ModularTurretEntity.SLOT_AMMO_START;
                int ammoEnd = ammoStart + ModularTurretEntity.SLOT_AMMO_COUNT;
                if (!this.moveItemStackTo(stack, ammoStart, ammoEnd, false)) {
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
