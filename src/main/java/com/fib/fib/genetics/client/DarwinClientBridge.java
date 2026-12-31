package com.fib.fib.genetics.client;

import net.minecraft.network.chat.Component;

import java.util.List;

/**
 * 客户端专属桥接类：隔离 {@link DarwinTooltipHelper} 的客户端类引用，确保专服加载 {@code GeneSampleItem} 时不触发类校验崩溃。
 */
public final class DarwinClientBridge {

    private DarwinClientBridge() {}

    public static void appendDarwinTooltip(List<Component> tooltip) {
        DarwinTooltipHelper.appendDarwinTooltip(tooltip);
    }
}
