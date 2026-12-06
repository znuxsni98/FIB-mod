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
 * 炮塔相关物品注册。
 *
 * <p>放在 {@code miscellaneous} 而不是 {@code init}，是因为这里同时承担
 * 「物品 → 武器 id」的查表职责，属于业务逻辑而非纯注册。</p>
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

    public static RegistryObject<Item> weaponItem(TurretWeaponId id) {
        return WEAPONS.get(id);
    }

    /** 模块物品。 */
    public static RegistryObject<Item> moduleItem(TurretModule module) {
        return MODULES.get(module);
    }

    /**
     * 从物品栈反查是哪把武器。
     *
     * <p>不认识的一律当普通枪，保证 {@code hasWeapon} 为真时一定有个能用的分支。</p>
     */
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

    /**
     * 这个物品栈能不能当炮塔弹药（不区分武器）。
     *
     * <p>M2 阶段接受所有 TACZ 弹药（通过 {@code IAmmo} 判定）。
     * 若 TACZ 不在场或判定异常，退化为「不是武器、不是空」的宽松判断，
     * 保证装填链路不会因为模组缺失而完全卡死。</p>
     */
    public static boolean isAmmo(ItemStack stack) {
        if (stack.isEmpty() || isWeapon(stack)) {
            return false;
        }
        try {
            return com.tacz.guns.api.item.IAmmo.getIAmmoOrNull(stack) != null;
        } catch (Throwable t) {
            // TACZ 未加载或 API 变更：宽松放行，由开火时的实际校验兜底
            return true;
        }
    }

    /**
     * 这个物品栈是不是该武器的弹药。
     *
     * <p>五把武器各自只吃一种 TACZ 弹药（见 {@link TurretWeaponId} 构造参数）：</p>
     * <table border="1">
     *   <caption>武器 → 弹药</caption>
     *   <tr><th>武器</th><th>参考 TACZ 枪</th><th>弹药 id</th></tr>
     *   <tr><td>加特林</td><td>minigun</td><td>{@code tacz:308}</td></tr>
     *   <tr><td>火箭筒</td><td>rpg7</td><td>{@code tacz:rpg_rocket}</td></tr>
     *   <tr><td>大威力枪</td><td>m107</td><td>{@code tacz:50bmg}</td></tr>
     *   <tr><td>普通枪</td><td>m4a1</td><td>{@code tacz:556x45}</td></tr>
     *   <tr><td>火焰喷射器</td><td>aa12</td><td>{@code tacz:12g}</td></tr>
     * </table>
     *
     * <p>判定用 {@code IAmmo.getAmmoId()} 比对，而不是物品 id——
     * 这样任何模组/枪包只要注册了同种弹药都能被吃。</p>
     */
    /**
     * 是否是「煤球弹」—— 本模组的特殊弹药。
     *
     * <p>它和 TACZ 弹药有本质区别：<b>发射出去的是自己的实体</b>，
     * 不是曳光弹。所以炮塔在开火时要单独分支处理，
     * 而不是把它当普通 12g 霰弹打出去。</p>
     */
    public static boolean isCoalBall(ItemStack stack) {
        return !stack.isEmpty()
                && stack.getItem() instanceof com.fib.fib.init.item.custom.CoalBallItem;
    }

    /**
     * 弹药槽里是否可发射煤球弹。
     *
     * <p>两种来源都算：</p>
     * <ol>
     *   <li>槽里直接放着 <b>煤球弹物品</b>；</li>
     *   <li>槽里放着 <b>装煤球弹的 TACZ 弹药盒</b>（作者要求「让弹药盒也能喂煤球弹」）。</li>
     * </ol>
     *
     * <p>旧实现只认第 1 种，于是玩家把煤球弹全塞进盒子后，
     * 炮塔判定「没有煤球弹」→ 又打回曳光弹，等于白装。</p>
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
            // 装煤球弹的弹药盒也算
            if (com.fib.fib.miscellaneous.turret.TurretAmmoBox.isCoalBallBox(s)) {
                return true;
            }
        }
        return false;
    }

    public static boolean isAmmoFor(ItemStack stack, TurretWeaponId weapon) {
        if (stack.isEmpty() || isWeapon(stack) || weapon == null) {
            return false;
        }
        // 【煤球弹】本模组的自定义弹药。
        //
        // 旧实现直接 `return true`（任何武器都放行），结果是：
        //   · 炮塔把它当"通用弹药"收下 → 弹药槽能放；
        //   · 但开火时仍按武器口径（308/556…）生成曳光弹 → 没有煤球效果；
        //   · HUD 显示的是武器自己的口径提示 → 显示成 308。
        //
        // 现在它仍然放行（因为确实能用），但开火链路会通过
        // TurretItems.hasCoalBall() 单独识别并发射 CoalBallEntity。
        if (isCoalBall(stack)) {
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
            // TACZ 异常时退回宽松判定，避免完全无法开火
            return isAmmo(stack);
        }
    }

    /**
     * 这个物品栈能不能当「弹种」放进弹种槽。
     *
     * <p>只接受 TACZ 的子弹改造附件（{@code ammo_mod_fmj/hp/i/he}）。
     * 直接复用 TACZ 物品，不自建——它们已有图标和本地化。</p>
     */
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
            // 只认这四个弹种附件，别把瞄准镜/枪口也塞进来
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
