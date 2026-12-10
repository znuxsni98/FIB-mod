package com.fib.fib.fungified.bridge;

import com.fib.fib.FIBMod;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraftforge.fml.ModList;

import java.lang.reflect.Method;

/**
 * Goety 灵魂能量安全桥接层（软依赖反射，不强绑 compileOnly 也能直接编译）
 * 底层直接调用 com.Polarice3.Goety.utils.SEHelper：
 * - 自动优先识别并跨维度抽取玩家的「灵魂方舟（Arca）」大电池
 * - 未绑定方舟时自动回退至身上/饰品栏中的「灵魂图腾（Totem）」
 */
public final class FungifiedGoetyBridge {

    private static boolean initialized = false;
    private static boolean available = false;
    private static Method mGetSoulsAmount;
    private static Method mGetSoulAmountInt;
    private static Method mDecreaseSoulsNoDiscount;
    private static Method mIsLich;

    private FungifiedGoetyBridge() {}

    private static void ensureInit() {
        if (initialized) return;
        initialized = true;
        if (!ModList.get().isLoaded("goety")) return;

        try {
            Class<?> seHelper = Class.forName("com.Polarice3.Goety.utils.SEHelper");
            mGetSoulsAmount = seHelper.getMethod("getSoulsAmount", Player.class, int.class);
            mGetSoulAmountInt = seHelper.getMethod("getSoulAmountInt", Player.class);
            mDecreaseSoulsNoDiscount = seHelper.getMethod("decreaseSoulsNoDiscount", Player.class, int.class);

            try {
                Class<?> lichdomHelper = Class.forName("com.Polarice3.Goety.utils.LichdomHelper");
                mIsLich = lichdomHelper.getMethod("isLich", LivingEntity.class);
            } catch (Throwable ignored) {
                // 回退至 NBT 判定
            }

            available = true;
        } catch (Throwable t) {
            FIBMod.LOGGER.error("[FIB Fungified] 绑定 Goety SEHelper 失败，灵魂能量稳态抽取已降级关闭", t);
            available = false;
        }
    }

    public static boolean isAvailable() {
        ensureInit();
        return available;
    }

    public static int getTotalSouls(Player player) {
        ensureInit();
        if (!available || player == null) return 0;
        try {
            return (int) mGetSoulAmountInt.invoke(null, player);
        } catch (Throwable t) {
            return 0;
        }
    }

    /**
     * 尝试从玩家的灵魂方舟或灵魂图腾中扣除指定灵魂能量（无视法袍减耗）
     * @return true 表示灵魂充足且扣除成功；false 表示灵魂不足
     */
    public static boolean tryConsumeSouls(Player player, int amount) {
        ensureInit();
        if (!available || player == null || amount <= 0) return false;
        try {
            boolean hasEnough = (boolean) mGetSoulsAmount.invoke(null, player, amount);
            if (!hasEnough) return false;
            mDecreaseSoulsNoDiscount.invoke(null, player, amount);
            return true;
        } catch (Throwable t) {
            return false;
        }
    }

    public static boolean isGoetyLich(Player player) {
        ensureInit();
        if (player == null) return false;
        if (available && mIsLich != null) {
            try {
                return (boolean) mIsLich.invoke(null, player);
            } catch (Throwable ignored) {}
        }
        // 回退读取 ForgeCaps 中的 goety:lichdom
        CompoundTag full = player.saveWithoutId(new CompoundTag());
        if (full.contains("ForgeCaps")) {
            CompoundTag caps = full.getCompound("ForgeCaps");
            if (caps.contains("goety:lichdom")) {
                return caps.getCompound("goety:lichdom").getInt("lichdom") == 1;
            }
        }
        return false;
    }
}
