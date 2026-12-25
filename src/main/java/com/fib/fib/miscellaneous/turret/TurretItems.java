package com.fib.fib.miscellaneous.turret;

import com.fib.fib.FIBMod;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraftforge.eventbus.api.IEventBus;
import net.minecraftforge.registries.DeferredRegister;
import net.minecraftforge.registries.ForgeRegistries;
import net.minecraftforge.registries.RegistryObject;

import java.util.EnumMap;
import java.util.Map;

/**
 * 炮塔相关物品注册与弹药识别。
 */
public final class TurretItems {

    public static final DeferredRegister<Item> ITEMS =
            DeferredRegister.create(ForgeRegistries.ITEMS, FIBMod.MOD_ID);

    /** 模块化炮塔（放置用）。 */
    public static final RegistryObject<Item> MODULAR_TURRET =
            ITEMS.register("modular_turret",
                    () -> new ModularTurretItem(new Item.Properties().stacksTo(1)));

    /** 盖特地狱火防空机炮（放置用）。 */
    public static final RegistryObject<Item> HELLFIRE_TURRET =
            ITEMS.register("hellfire_turret",
                    () -> new ModularTurretItem(new Item.Properties().stacksTo(1), true));

    /** 独立特种火箭弹：地狱火铝热火箭弹。 */
    public static final RegistryObject<Item> HELLFIRE_ROCKET =
            ITEMS.register("hellfire_rocket",
                    () -> new TurretRocketItem(TurretRocketKind.HELLFIRE, new Item.Properties().stacksTo(16)));

    /** 独立特种火箭弹：伞降照明火箭弹。 */
    public static final RegistryObject<Item> FLARE_ROCKET =
            ITEMS.register("flare_rocket",
                    () -> new TurretRocketItem(TurretRocketKind.FLARE, new Item.Properties().stacksTo(16)));

    /** 独立特种火箭弹：寒冰低温火箭弹。 */
    public static final RegistryObject<Item> CRYO_ROCKET =
            ITEMS.register("cryo_rocket",
                    () -> new TurretRocketItem(TurretRocketKind.CRYO, new Item.Properties().stacksTo(16)));

    /** 五把武器物品。 */
    private static final Map<TurretWeaponId, RegistryObject<Item>> WEAPONS =
            new EnumMap<>(TurretWeaponId.class);

    /** 所有模块物品。 */
    private static final Map<TurretModule, RegistryObject<Item>> MODULES =
            new EnumMap<>(TurretModule.class);

    static {
        for (TurretWeaponId id : TurretWeaponId.values()) {
            String name = "turret_" + id.getId();
            WEAPONS.put(id, ITEMS.register(name,
                    () -> new TurretWeaponItem(id, new Item.Properties().stacksTo(1))));
        }
        for (TurretModule m : TurretModule.values()) {
            String name = "turret_module_" + m.getId();
            MODULES.put(m, ITEMS.register(name,
                    () -> new TurretModule.ModuleItem(m, new Item.Properties().stacksTo(1))));
        }
    }

    private TurretItems() {
    }

    public static RegistryObject<Item> rocketItem(TurretRocketKind kind) {
        return switch (kind) {
            case HELLFIRE -> HELLFIRE_ROCKET;
            case FLARE -> FLARE_ROCKET;
            case CRYO -> CRYO_ROCKET;
            default -> HELLFIRE_ROCKET;
        };
    }

    @javax.annotation.Nullable
    public static TurretRocketKind rocketKindOf(ItemStack stack) {
        if (!stack.isEmpty() && stack.getItem() instanceof TurretRocketItem item) {
            return item.getKind();
        }
        return null;
    }

    public static RegistryObject<Item> weaponItem(TurretWeaponId id) {
        return WEAPONS.get(id);
    }

    /** 模块物品。 */
    public static RegistryObject<Item> moduleItem(TurretModule module) {
        return MODULES.get(module);
    }

    /** 从物品栈反查是哪把武器。 */
    public static TurretWeaponId weaponOf(ItemStack stack) {
        if (stack.isEmpty()) {
            return TurretWeaponId.RIFLE;
        }
        if (stack.getItem() instanceof TurretWeaponItem item) {
            return item.getWeaponId();
        }
        for (Map.Entry<TurretWeaponId, RegistryObject<Item>> e : WEAPONS.entrySet()) {
            if (e.getValue().isPresent() && stack.is(e.getValue().get())) {
                return e.getKey();
            }
        }
        return TurretWeaponId.RIFLE;
    }

    /** 这个物品栈是不是炮塔能用的武器。 */
    public static boolean isWeapon(ItemStack stack) {
        return !stack.isEmpty() && stack.getItem() instanceof TurretWeaponItem;
    }

    /** 这个物品栈能不能当炮塔弹药（不区分武器）。 */
    public static boolean isAmmo(ItemStack stack) {
        if (stack.isEmpty() || isWeapon(stack)) {
            return false;
        }
        try {
            return com.tacz.guns.api.item.IAmmo.getIAmmoOrNull(stack) != null;
        } catch (Throwable t) {
            return true;
        }
    }

    /** 是否是「煤球弹」—— 兼容本模组散装煤球物品与 TACZ 注册的 fib_mod:coal_ball 弹药。 */
    public static boolean isCoalBall(ItemStack stack) {
        if (stack.isEmpty()) {
            return false;
        }
        if (stack.getItem() instanceof com.fib.fib.init.item.custom.CoalBallItem) {
            return true;
        }
        try {
            var ammo = com.tacz.guns.api.item.IAmmo.getIAmmoOrNull(stack);
            if (ammo != null) {
                var ammoId = ammo.getAmmoId(stack);
                if (ammoId != null && TurretConfig.coalBallAmmoIdString().equals(ammoId.toString())) {
                    return true;
                }
            }
        } catch (Throwable ignored) {
        }
        return false;
    }

    /**
     * 弹药槽里是否可发射煤球弹（散装煤球弹，或仍有余量的煤球弹药盒）。
     */
    public static boolean hasCoalBall(net.minecraftforge.items.ItemStackHandler inv, int startSlot) {
        int slots = inv.getSlots();
        for (int i = startSlot; i < slots; i++) {
            ItemStack s = inv.getStackInSlot(i);
            if (s.isEmpty()) {
                continue;
            }
            if (isCoalBall(s)) {
                return true;
            }
            if (TurretAmmoBox.isCoalBallBox(s) && TurretAmmoBox.hasUsableAmmo(s)) {
                return true;
            }
        }
        return false;
    }

    public static boolean isAmmoFor(ItemStack stack, TurretWeaponId weapon) {
        if (stack.isEmpty() || isWeapon(stack) || weapon == null) {
            return false;
        }
        if (isCoalBall(stack)) {
            return true;
        }
        if (weapon == TurretWeaponId.ROCKET && stack.getItem() instanceof TurretRocketItem) {
            return true;
        }
        net.minecraft.resources.ResourceLocation want = weapon.getTaczAmmoId();
        if (want == null) {
            return isAmmo(stack);
        }
        try {
            var ammo = com.tacz.guns.api.item.IAmmo.getIAmmoOrNull(stack);
            return ammo != null && want.equals(ammo.getAmmoId(stack));
        } catch (Throwable t) {
            return isAmmo(stack);
        }
    }

    /** 这个物品栈能不能当「弹种」放进弹种槽。 */
    public static boolean isAmmoMod(ItemStack stack) {
        if (stack.isEmpty()) {
            return false;
        }
        try {
            var att = com.tacz.guns.api.item.IAttachment.getIAttachmentOrNull(stack);
            if (att == null) {
                return false;
            }
            var id = att.getAttachmentId(stack);
            if (id == null) {
                return false;
            }
            String s = id.toString();
            for (TurretAmmoType type : TurretAmmoType.values()) {
                if (type.getTaczId() != null && type.getTaczId().equals(s)) {
                    return true;
                }
            }
            return false;
        } catch (Throwable t) {
            return false;
        }
    }

    public static void register(IEventBus bus) {
        ITEMS.register(bus);
    }
}