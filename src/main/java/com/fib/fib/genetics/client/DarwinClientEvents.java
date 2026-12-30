package com.fib.fib.genetics.client;

import com.fib.fib.FIBMod;
import net.minecraft.client.gui.screens.Screen;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.ScreenEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

/**
 * 客户端事件监听：按住 Shift 悬停查看原型基因·达尔文 Tooltip 时，支持滚轮滚动伤害适应列表。
 */
@Mod.EventBusSubscriber(modid = FIBMod.MOD_ID, bus = Mod.EventBusSubscriber.Bus.FORGE, value = Dist.CLIENT)
public final class DarwinClientEvents {

    private DarwinClientEvents() {}

    @SubscribeEvent
    public static void onMouseScrolled(ScreenEvent.MouseScrolled.Pre event) {
        if (Screen.hasShiftDown() && event.getScrollDelta() != 0.0D) {
            DarwinTooltipHelper.scrollTooltip(event.getScrollDelta() > 0.0D ? -1 : 1);
        }
    }
}
