package com.fib.fib.genetics.client;

import com.fib.fib.genetics.capability.GeneDataProvider;
import com.fib.fib.genetics.runtime.DarwinAdaptationHandler;
import net.minecraft.ChatFormatting;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.network.chat.Style;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.player.Player;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/**
 * 原型基因·达尔文动态酷炫文字与 Shift 折叠滚动 Tooltip 辅助器。
 * <p>仅在客户端渲染时调用，生成流光波浪渐变文字与可滚动的伤害适应列表。</p>
 */
public final class DarwinTooltipHelper {

    private static int tooltipScrollOffset = 0;

    private DarwinTooltipHelper() {}

    public static void scrollTooltip(int delta) {
        tooltipScrollOffset = Math.max(0, tooltipScrollOffset + delta);
    }

    /**
     * 生成逐字呼吸流光渐变的动态文字组件（如「物竞天择，适者生存」）。
     */
    public static Component animatedGradientText(String text) {
        long ms = System.currentTimeMillis();
        MutableComponent root = Component.empty();
        int len = text.length();
        for (int i = 0; i < len; i++) {
            char c = text.charAt(i);
            // 金 → 冰青 → 翠绿 → 紫罗兰 平滑流动波浪
            float wave = (float) ((ms / 180.0D - i * 0.45D) % 6.2831853D);
            float t = (Mth.sin(wave) + 1.0F) * 0.5F;
            float t2 = (Mth.cos(wave * 0.7F) + 1.0F) * 0.5F;
            int r = (int) Mth.lerp(t, 75, 255);
            int g = (int) Mth.lerp(t2, 185, 235);
            int b = (int) Mth.lerp(1.0F - t, 110, 255);
            int rgb = (r << 16) | (g << 8) | b;
            root.append(Component.literal(String.valueOf(c))
                    .withStyle(Style.EMPTY.withColor(rgb).withBold(true)));
        }
        return root;
    }

    /**
     * 向基因样本/碎片/蓝图 Tooltip 追加原型基因·达尔文的动态描述与按住 Shift 才显示的适应计数列表。
     */
    public static void appendDarwinTooltip(List<Component> tooltip) {
        tooltip.add(Component.literal("  ")
                .append(animatedGradientText("「物竞天择，适者生存」")));

        if (!Screen.hasShiftDown()) {
            tooltip.add(Component.translatable("tooltip.fib_mod.darwin.hold_shift")
                    .withStyle(ChatFormatting.DARK_AQUA, ChatFormatting.ITALIC));
            return;
        }

        Minecraft mc = Minecraft.getInstance();
        Player player = mc.player;
        if (player == null) {
            return;
        }

        Map<String, Integer> adaptMap = GeneDataProvider.get(player)
                .map(d -> d.getDarwinAdaptations())
                .orElse(Map.of());

        if (adaptMap.isEmpty()) {
            tooltip.add(Component.translatable("tooltip.fib_mod.darwin.no_records")
                    .withStyle(ChatFormatting.GRAY));
            return;
        }

        List<Map.Entry<String, Integer>> entries = new ArrayList<>(adaptMap.entrySet());
        entries.sort((a, b) -> Integer.compare(b.getValue(), a.getValue()));

        int maxVisible = 6;
        int maxOffset = Math.max(0, entries.size() - maxVisible);
        if (tooltipScrollOffset > maxOffset) {
            tooltipScrollOffset = maxOffset;
        }

        tooltip.add(Component.translatable("tooltip.fib_mod.darwin.header", entries.size())
                .withStyle(ChatFormatting.GOLD));

        int end = Math.min(entries.size(), tooltipScrollOffset + maxVisible);
        for (int i = tooltipScrollOffset; i < end; i++) {
            Map.Entry<String, Integer> e = entries.get(i);
            int hits = e.getValue();
            float mult = DarwinAdaptationHandler.getMultiplierForHits(hits);
            int reductionPct = Math.round((1.0F - mult) * 100.0F);
            String label = formatDamageKey(e.getKey());
            ChatFormatting col = mult <= 0.0001F ? ChatFormatting.AQUA : ChatFormatting.YELLOW;
            String status = mult <= 0.0001F ? "IMMUNE" : ("-" + reductionPct + "%");
            tooltip.add(Component.literal("   • " + label + "  ×" + hits + "  [" + status + "]")
                    .withStyle(col));
        }

        if (entries.size() > maxVisible) {
            tooltip.add(Component.translatable("tooltip.fib_mod.darwin.scroll_hint",
                            tooltipScrollOffset + 1, end, entries.size())
                    .withStyle(ChatFormatting.DARK_GRAY));
        }
    }

    public static String formatDamageKey(String key) {
        if (key == null) return "unknown";
        if (key.startsWith("weapon:")) {
            return "⚔ " + key.substring("weapon:".length());
        }
        if (key.startsWith("dmg:")) {
            return "✦ " + key.substring("dmg:".length());
        }
        return key;
    }
}
