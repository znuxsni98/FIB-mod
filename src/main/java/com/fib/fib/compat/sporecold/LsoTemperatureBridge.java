package com.fib.fib.compat.sporecold;

import com.fib.fib.FIBMod;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.Level;
import net.minecraftforge.fml.ModList;

import javax.annotation.Nullable;
import java.lang.reflect.Field;
import java.lang.reflect.Method;

/**
 * Legendary Survival Overhaul 温度系统软兼容桥（零编译期依赖，运行时反射缓存）。
 * <p>未安装 LSO 或 LSO 温度功能关闭时安全返回 {@code null}，由上层自动回退到 Spore 原版逻辑。</p>
 */
public final class LsoTemperatureBridge {

    private static final String LSO_MOD_ID = "legendarysurvivaloverhaul";

    private static volatile boolean initialized = false;
    private static volatile boolean available = false;

    private static Method getWorldTemperatureMethod;
    private static Field temperatureEnabledField;

    private LsoTemperatureBridge() {
    }

    private static void ensureInit() {
        if (initialized) {
            return;
        }
        synchronized (LsoTemperatureBridge.class) {
            if (initialized) {
                return;
            }
            try {
                if (ModList.get().isLoaded(LSO_MOD_ID)) {
                    Class<?> tempUtilCls = Class.forName(
                            "sfiomn.legendarysurvivaloverhaul.api.temperature.TemperatureUtil");
                    getWorldTemperatureMethod = tempUtilCls.getMethod(
                            "getWorldTemperature", Level.class, BlockPos.class);

                    try {
                        Class<?> bakedCls = Class.forName(
                                "sfiomn.legendarysurvivaloverhaul.config.Config$Baked");
                        temperatureEnabledField = bakedCls.getField("temperatureEnabled");
                    } catch (Throwable ignored) {
                        temperatureEnabledField = null;
                    }

                    available = true;
                    FIBMod.LOGGER.info("[FIBMod] 检测到 Legendary Survival Overhaul，已启用 Spore 低温软兼容桥。");
                }
            } catch (Throwable t) {
                available = false;
                FIBMod.LOGGER.warn("[FIBMod] 初始化 LSO 温度软兼容桥失败，将回退到 Spore 原版逻辑: {}", t.getMessage());
            } finally {
                initialized = true;
            }
        }
    }

    public static boolean isAvailable() {
        ensureInit();
        if (!available || getWorldTemperatureMethod == null) {
            return false;
        }
        if (temperatureEnabledField != null) {
            try {
                return temperatureEnabledField.getBoolean(null);
            } catch (Throwable ignored) {
                return true;
            }
        }
        return true;
    }

    /**
     * 获取指定位置在 LSO 中的动态世界温度（支持负数）。
     * 若 LSO 未加载、温度关闭或调用失败则返回 {@code null}。
     */
    @Nullable
    public static Float getWorldTemperature(Level level, BlockPos pos) {
        if (!isAvailable() || level == null || pos == null) {
            return null;
        }
        try {
            Object val = getWorldTemperatureMethod.invoke(null, level, pos);
            if (val instanceof Number num) {
                return num.floatValue();
            }
        } catch (Throwable ignored) {
        }
        return null;
    }
}
