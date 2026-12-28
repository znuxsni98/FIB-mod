package com.fib.fib.miscellaneous.turret.module;

import com.fib.fib.FIBMod;
import com.fib.fib.init.entity.custom.AbstractTurretEntity;
import com.fib.fib.miscellaneous.turret.TurretAmmoBox;
import com.fib.fib.miscellaneous.turret.TurretConfig;
import com.fib.fib.miscellaneous.turret.TurretItems;
import com.fib.fib.miscellaneous.turret.TurretRocketKind;
import com.fib.fib.miscellaneous.turret.TurretWeaponId;
import com.tacz.guns.api.item.IAmmo;
import net.minecraft.core.BlockPos;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraftforge.common.capabilities.ForgeCapabilities;
import net.minecraftforge.items.IItemHandler;
import net.minecraftforge.items.ItemStackHandler;
import net.minecraftforge.registries.ForgeRegistries;

import javax.annotation.Nullable;
import java.util.Locale;

/**
 * 炮塔供能、自动补弹与弹药/火箭弹物流组件（完全保持原有容器槽位与 NBT 兼容）。
 */
public final class TurretEnergyAmmoModule {

    private TurretEnergyAmmoModule() {
    }

    /** 从周围供能方块拉取 FE 电能。 */
    public static void drawPowerFromNeighbors(AbstractTurretEntity turret,
                                              ServerLevel level,
                                              int scanRadius,
                                              int maxReceive) {
        var energy = turret.getEnergyStorage();
        int capacity = turret.energyCapacityPublic();
        if (energy.getEnergyStored() >= capacity) {
            return;
        }
        BlockPos center = turret.blockPosition();
        for (BlockPos pos : BlockPos.betweenClosed(
                center.offset(-scanRadius, -1, -scanRadius),
                center.offset(scanRadius, 1, scanRadius))) {
            if (energy.getEnergyStored() >= capacity) {
                return;
            }
            if (!level.isLoaded(pos)) {
                continue;
            }
            BlockEntity be = level.getBlockEntity(pos);
            if (be == null) {
                continue;
            }
            be.getCapability(ForgeCapabilities.ENERGY, null).ifPresent(src -> {
                if (!src.canExtract() || src.getEnergyStored() <= 0) {
                    return;
                }
                int want = Math.min(maxReceive, capacity - energy.getEnergyStored());
                int got = src.extractEnergy(want, true);
                if (got <= 0) {
                    return;
                }
                int accepted = energy.receiveEnergy(got, false);
                if (accepted > 0) {
                    src.extractEnergy(accepted, false);
                }
            });
        }
    }

    /** 从周围容器拉取当前武器口径弹药至炮塔弹药舱。 */
    public static int pullAmmoFromNeighbors(AbstractTurretEntity turret, ServerLevel level, int scanRadius) {
        int movedCells = 0;
        BlockPos center = turret.blockPosition();
        ItemStackHandler inv = turret.getInventory();
        TurretWeaponId weapon = turret.getWeaponId();
        for (BlockPos pos : BlockPos.betweenClosed(
                center.offset(-scanRadius, -1, -scanRadius),
                center.offset(scanRadius, 1, scanRadius))) {
            if (!level.isLoaded(pos)) {
                continue;
            }
            BlockEntity be = level.getBlockEntity(pos);
            if (be == null) {
                continue;
            }
            var cap = be.getCapability(ForgeCapabilities.ITEM_HANDLER, null);
            if (cap.isPresent()) {
                movedCells += pullFromHandler(inv, weapon, cap.orElse(null));
            }
            if (movedCells >= AbstractTurretEntity.SLOT_AMMO_COUNT) {
                break;
            }
        }
        return movedCells;
    }

    private static int pullFromHandler(ItemStackHandler inv, TurretWeaponId weapon, @Nullable IItemHandler src) {
        if (src == null) {
            return 0;
        }
        int moved = 0;
        int slots = inv.getSlots();
        for (int si = 0; si < src.getSlots(); si++) {
            ItemStack stack = src.getStackInSlot(si);
            if (stack.isEmpty() || !TurretItems.isAmmoFor(stack, weapon)) {
                continue;
            }
            for (int di = AbstractTurretEntity.SLOT_AMMO_START; di < slots; di++) {
                ItemStack dst = inv.getStackInSlot(di);
                if (!dst.isEmpty() && !ItemStack.isSameItemSameTags(dst, stack)) {
                    continue;
                }
                int slotLimit = TurretAmmoBox.isBox(stack)
                        ? stack.getMaxStackSize()
                        : AbstractTurretEntity.AMMO_STACK_LIMIT;
                int room = dst.isEmpty() ? slotLimit : slotLimit - dst.getCount();
                if (room <= 0) {
                    continue;
                }
                int take = Math.min(room, stack.getCount());
                ItemStack extracted = src.extractItem(si, take, true);
                if (extracted.isEmpty()) {
                    continue;
                }
                ItemStack real = src.extractItem(si, extracted.getCount(), false);
                if (real.isEmpty()) {
                    continue;
                }
                if (dst.isEmpty()) {
                    inv.setStackInSlot(di, real);
                } else {
                    ItemStack copy = dst.copy();
                    copy.grow(real.getCount());
                    inv.setStackInSlot(di, copy);
                }
                moved++;
                break;
            }
        }
        return moved;
    }

    /** 消耗一发弹药（支持优先煤球弹、弹药盒与散装弹药）。 */
    public static boolean consumeAmmo(ItemStackHandler inv,
                                      TurretWeaponId weapon,
                                      ServerLevel level,
                                      boolean preferCoalBall) {
        int slots = inv.getSlots();
        if (preferCoalBall) {
            for (int i = AbstractTurretEntity.SLOT_AMMO_START; i < slots; i++) {
                ItemStack stack = inv.getStackInSlot(i);
                if (!stack.isEmpty()
                        && TurretAmmoBox.isCoalBallBox(stack)
                        && TurretAmmoBox.consumeOne(level, stack)) {
                    return true;
                }
            }
            for (int i = AbstractTurretEntity.SLOT_AMMO_START; i < slots; i++) {
                ItemStack ammo = inv.getStackInSlot(i);
                if (TurretItems.isCoalBall(ammo)) {
                    ItemStack copy = ammo.copy();
                    copy.shrink(1);
                    inv.setStackInSlot(i, copy.isEmpty() ? ItemStack.EMPTY : copy);
                    return true;
                }
            }
        }

        for (int i = AbstractTurretEntity.SLOT_AMMO_START; i < slots; i++) {
            ItemStack stack = inv.getStackInSlot(i);
            if (stack.isEmpty()) continue;
            if (TurretAmmoBox.isBoxFor(stack, weapon) && TurretAmmoBox.consumeOne(level, stack)) {
                return true;
            }
        }
        for (int i = AbstractTurretEntity.SLOT_AMMO_START; i < slots; i++) {
            ItemStack ammo = inv.getStackInSlot(i);
            if (!ammo.isEmpty() && TurretItems.isAmmoFor(ammo, weapon)) {
                ItemStack copy = ammo.copy();
                copy.shrink(1);
                inv.setStackInSlot(i, copy.isEmpty() ? ItemStack.EMPTY : copy);
                return true;
            }
        }
        return false;
    }

    public static boolean hasAmmo(ItemStackHandler inv, TurretWeaponId weapon) {
        int slots = inv.getSlots();
        for (int i = AbstractTurretEntity.SLOT_AMMO_START; i < slots; i++) {
            ItemStack ammo = inv.getStackInSlot(i);
            if (ammo.isEmpty()) continue;
            if (TurretAmmoBox.isBoxFor(ammo, weapon) && TurretAmmoBox.hasUsableAmmo(ammo)) {
                return true;
            }
            if (TurretItems.isAmmoFor(ammo, weapon)) {
                return true;
            }
        }
        return false;
    }

    public static int ammoCount(ItemStackHandler inv, TurretWeaponId weapon) {
        int n = 0;
        int slots = inv.getSlots();
        for (int i = AbstractTurretEntity.SLOT_AMMO_START; i < slots; i++) {
            ItemStack ammo = inv.getStackInSlot(i);
            if (ammo.isEmpty()) continue;
            if (TurretAmmoBox.isBoxFor(ammo, weapon)) {
                n += TurretAmmoBox.count(ammo);
                continue;
            }
            if (TurretItems.isAmmoFor(ammo, weapon)) {
                n += ammo.getCount();
            }
        }
        return n;
    }

    public static boolean hasAllTypeCreativeBox(ItemStackHandler inv) {
        int slots = inv.getSlots();
        for (int i = AbstractTurretEntity.SLOT_AMMO_START; i < slots; i++) {
            ItemStack s = inv.getStackInSlot(i);
            if (!s.isEmpty() && TurretAmmoBox.isAllTypeCreative(s)) {
                return true;
            }
        }
        return false;
    }

    public static String buildRocketSyncString(ItemStackHandler inv) {
        int[] rCounts = new int[4];
        String[] rIds = new String[]{"", "", "", ""};
        int slots = inv.getSlots();
        for (int i = AbstractTurretEntity.SLOT_AMMO_START; i < slots; i++) {
            ItemStack s = inv.getStackInSlot(i);
            if (s.isEmpty()) continue;
            TurretRocketKind rk = classifyRocketItem(s);
            if (rk != null) {
                int idx = rk.ordinal();
                if (TurretAmmoBox.isBox(s)) {
                    rCounts[idx] += TurretAmmoBox.isInfinite(s) ? 999 : TurretAmmoBox.count(s);
                } else {
                    rCounts[idx] += s.getCount();
                }
                if (rIds[idx].isEmpty()) {
                    ResourceLocation key = ForgeRegistries.ITEMS.getKey(s.getItem());
                    if (key != null) rIds[idx] = key.toString();
                }
            }
        }
        return rCounts[0] + "," + rCounts[1] + "," + rCounts[2] + "," + rCounts[3]
                + "|" + rIds[0] + "|" + rIds[1] + "|" + rIds[2] + "|" + rIds[3];
    }

    public static boolean consumeRocketFromInventory(ItemStackHandler inv,
                                                     ServerLevel sl,
                                                     TurretRocketKind targetKind,
                                                     boolean exactOnly) {
        int slots = inv.getSlots();
        for (int i = AbstractTurretEntity.SLOT_AMMO_START; i < slots; i++) {
            ItemStack s = inv.getStackInSlot(i);
            if (s.isEmpty()) continue;
            if (TurretAmmoBox.isBox(s)) {
                if (!TurretAmmoBox.hasUsableAmmo(s)) continue;
                boolean match = TurretAmmoBox.isAllTypeCreative(s)
                        || classifyRocketItem(s) == targetKind
                        || (!exactOnly && TurretAmmoBox.isBoxFor(s, TurretWeaponId.ROCKET));
                if (match && TurretAmmoBox.consumeOne(sl, s)) {
                    inv.setStackInSlot(i, s);
                    return true;
                }
                continue;
            }
            TurretRocketKind rk = classifyRocketItem(s);
            if (rk == targetKind || (!exactOnly && TurretItems.isAmmoFor(s, TurretWeaponId.ROCKET))) {
                s.shrink(1);
                inv.setStackInSlot(i, s);
                return true;
            }
        }
        return false;
    }

    @Nullable
    public static TurretRocketKind classifyRocketItem(ItemStack s) {
        if (s.isEmpty()) return null;
        TurretRocketKind directRocket = TurretItems.rocketKindOf(s);
        if (directRocket != null) return directRocket;

        String ammoId = null;
        if (TurretAmmoBox.isBox(s)) {
            if (!TurretAmmoBox.hasUsableAmmo(s)) return null;
            if (TurretAmmoBox.isAllTypeCreative(s)) {
                return TurretRocketKind.STANDARD_HE;
            }
            ammoId = TurretAmmoBox.ammoIdOf(s);
        } else if (s.hasTag() && s.getTag().contains("AmmoId")) {
            ammoId = s.getTag().getString("AmmoId");
        }
        if (ammoId != null && !ammoId.isEmpty()) {
            String low = ammoId.toLowerCase(Locale.ROOT);
            if (low.contains("flare")) return TurretRocketKind.FLARE;
            if (low.contains("cryo") || low.contains("freeze") || low.contains("ice")) return TurretRocketKind.CRYO;
            if (low.contains("hellfire") || low.contains("thermite")) return TurretRocketKind.HELLFIRE;
            String cfgRocket = TurretConfig.ammoIdString(TurretWeaponId.ROCKET).toLowerCase(Locale.ROOT);
            if (low.equals(cfgRocket) || low.contains("rpg") || low.contains("rocket")) {
                return TurretRocketKind.STANDARD_HE;
            }
        }
        if (TurretItems.isAmmoFor(s, TurretWeaponId.ROCKET)) {
            return TurretRocketKind.STANDARD_HE;
        }
        ResourceLocation key = ForgeRegistries.ITEMS.getKey(s.getItem());
        if (key == null) return null;
        String path = key.getPath().toLowerCase(Locale.ROOT);
        if (path.equals("flare_rocket")) return TurretRocketKind.FLARE;
        if (path.equals("cryo_rocket")) return TurretRocketKind.CRYO;
        if (path.equals("hellfire_rocket")) return TurretRocketKind.HELLFIRE;
        if (path.contains("rpg_rocket") || path.equals("rocket")) return TurretRocketKind.STANDARD_HE;
        return null;
    }

    public static int parseRocketBagCount(@Nullable String raw, TurretRocketKind kind) {
        if (raw == null || raw.isEmpty()) return 0;
        String[] parts = raw.split("\\|", -1);
        if (parts.length < 1) return 0;
        String[] counts = parts[0].split(",");
        int idx = kind.ordinal();
        if (idx < counts.length) {
            try {
                return Integer.parseInt(counts[idx]);
            } catch (NumberFormatException ignored) {
                return 0;
            }
        }
        return 0;
    }

    public static ItemStack resolveRocketIconStack(@Nullable String raw, TurretRocketKind kind) {
        if (raw != null && !raw.isEmpty()) {
            String[] parts = raw.split("\\|", -1);
            int idIdx = 1 + kind.ordinal();
            if (idIdx < parts.length && !parts[idIdx].isEmpty()) {
                ResourceLocation rl = ResourceLocation.tryParse(parts[idIdx]);
                if (rl != null && ForgeRegistries.ITEMS.containsKey(rl)) {
                    Item item = ForgeRegistries.ITEMS.getValue(rl);
                    if (item != null) return new ItemStack(item);
                }
            }
        }
        String fallbackId = switch (kind) {
            case STANDARD_HE -> "tacz:rpg_rocket";
            case HELLFIRE -> "fib_mod:hellfire_rocket";
            case FLARE -> "fib_mod:flare_rocket";
            case CRYO -> "fib_mod:cryo_rocket";
        };
        ResourceLocation rl = ResourceLocation.tryParse(fallbackId);
        if (rl != null && ForgeRegistries.ITEMS.containsKey(rl)) {
            Item item = ForgeRegistries.ITEMS.getValue(rl);
            if (item != null) return new ItemStack(item);
        }
        return new ItemStack(switch (kind) {
            case STANDARD_HE -> Items.TNT;
            case HELLFIRE -> Items.FIRE_CHARGE;
            case FLARE -> Items.FIREWORK_ROCKET;
            case CRYO -> Items.BLUE_ICE;
        });
    }

    public static String ammoLabelOfSlots(ItemStackHandler inv) {
        int slots = inv.getSlots();
        if (TurretItems.hasCoalBall(inv, AbstractTurretEntity.SLOT_AMMO_START)) {
            return "煤球弹";
        }
        for (int i = AbstractTurretEntity.SLOT_AMMO_START; i < slots; i++) {
            ItemStack s = inv.getStackInSlot(i);
            if (s.isEmpty()) continue;
            if (TurretAmmoBox.isBox(s)) {
                if (!TurretAmmoBox.hasUsableAmmo(s)) continue;
                String id = TurretAmmoBox.ammoIdOf(s);
                return id == null ? "弹药盒" : id;
            }
            try {
                IAmmo ammo = IAmmo.getIAmmoOrNull(s);
                if (ammo != null) {
                    ResourceLocation id = ammo.getAmmoId(s);
                    if (id != null) return id.toString();
                }
            } catch (Throwable e) {
                FIBMod.LOGGER.debug("Failed to query TACZ ammo id for {}: {}", s.getItem(), e.getMessage());
            }
            return s.getHoverName().getString();
        }
        return "";
    }
}
