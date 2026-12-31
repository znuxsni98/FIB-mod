package com.fib.fib.gui.container.screen.genetics;

import com.fib.fib.genetics.capability.GeneData;
import com.fib.fib.genetics.capability.GeneDataProvider;
import com.fib.fib.genetics.capability.GeneSlot;
import com.fib.fib.genetics.capability.IGeneData;
import com.fib.fib.genetics.client.DarwinTooltipHelper;
import com.fib.fib.genetics.gene.GeneDefinition;
import com.fib.fib.genetics.gene.GeneRegistry;
import com.fib.fib.genetics.runtime.DarwinAdaptationHandler;
import com.fib.fib.gui.container.menu.genetics.ScientistLabMenu;
import com.fib.fib.init.item.custom.genetics.GeneSampleItem;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.item.ItemStack;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/**
 * 科学家实验平台（基因检测分析仪）淡蓝生物科技 GUI：
 * <ul>
 *   <li>左侧六边形检测槽可放入血样或基因样本；空槽时自动实时扫描当前玩家自身基因。</li>
 *   <li>右侧可滚动展示已植入基因、纯合/杂合状态、排异值与代谢负荷。</li>
 *   <li>若检测到「原型基因·达尔文」，按住 Shift 可展开并滚动查看已适应的武器/伤害类型减伤进度表。</li>
 * </ul>
 */
public class ScientistLabScreen extends AbstractContainerScreen<ScientistLabMenu> {

    private int listScroll = 0;

    public ScientistLabScreen(ScientistLabMenu menu, Inventory inv, Component title) {
        super(menu, inv, title);
        this.imageWidth = 224;
        this.imageHeight = 214;
        this.inventoryLabelX = 32;
        this.inventoryLabelY = 121;
    }

    @Override
    protected void renderBg(GuiGraphics gg, float partialTick, int mouseX, int mouseY) {
        int x = this.leftPos;
        int y = this.topPos;

        GeneGuiRenderer.drawBioPanel(gg, x, y, imageWidth, imageHeight, 0xFF56E1FF);

        // 左侧样本分析舱 + 旋转 DNA 双螺旋
        gg.fill(x + 8, y + 22, x + 52, y + 116, 0x99091724);
        gg.renderOutline(x + 8, y + 22, 44, 94, 0xFF2B6F94);
        GeneGuiRenderer.drawHexSlot(gg, x + 20, y + 30, 0xFF56E1FF);
        GeneGuiRenderer.drawRotatingDna(gg, x + 30, y + 56, 12, 54, 2.2F, 0xFF5CE1FF, 0xFF43F2B0);

        // 右侧数据全息视窗
        gg.fill(x + 56, y + 22, x + 216, y + 116, 0xBB091724);
        gg.renderOutline(x + 56, y + 22, 160, 94, 0xFF398AB3);

        // 玩家物品栏
        GeneGuiRenderer.drawPlayerInventorySlots(gg, x + 32, y + 132, y + 190);
    }

    @Override
    protected void renderLabels(GuiGraphics gg, int mouseX, int mouseY) {
        gg.drawString(this.font, this.title, 8, 6, GeneGuiRenderer.COL_TEXT_TITLE, false);
        gg.drawString(this.font, this.playerInventoryTitle, 32, this.inventoryLabelY, GeneGuiRenderer.COL_TEXT_SUB, false);

        ItemStack sample = menu.getAnalyzedSample();
        IGeneData activeData = null;
        String subjectTitle;
        boolean analyzingRawSample = false;

        if (!sample.isEmpty() && sample.getItem() instanceof GeneSampleItem) {
            if (GeneSampleItem.isBloodSample(sample)) {
                GeneData blood = GeneSampleItem.getBloodGeneData(sample);
                activeData = blood;
                subjectTitle = Component.translatable("gui.fib_mod.scientist_lab.blood_subject",
                        GeneSampleItem.getBloodOwnerName(sample)).getString();
            } else {
                analyzingRawSample = true;
                subjectTitle = Component.translatable("gui.fib_mod.scientist_lab.sample_subject").getString();
            }
        } else {
            Minecraft mc = Minecraft.getInstance();
            if (mc.player != null) {
                activeData = GeneDataProvider.get(mc.player).orElse(null);
            }
            subjectTitle = Component.translatable("gui.fib_mod.scientist_lab.self_subject").getString();
        }

        // 顶部受检者名称
        gg.drawString(this.font, subjectTitle, 61, 26, 0xFF6CE5FF, false);

        if (analyzingRawSample) {
            renderSampleGeneList(gg, sample);
            return;
        }

        if (activeData == null) {
            gg.drawString(this.font, Component.translatable("gui.fib_mod.scientist_lab.no_data"), 61, 44, 0xFF8AA8BC, false);
            return;
        }

        // 排异值 & 代谢负荷紧凑状态栏
        int usedMetab = 0;
        for (GeneSlot slot : activeData.getSlots()) {
            GeneDefinition def = GeneRegistry.get(slot.getDominant());
            if (def != null) {
                usedMetab += def.getMetabolism();
            }
        }
        String stats = Component.translatable("gui.fib_mod.scientist_lab.stats",
                activeData.getSlots().size(), IGeneData.MAX_SLOTS,
                String.format("%.0f", activeData.getRejection()),
                usedMetab, activeData.getMetabolismBudget()).getString();
        gg.drawString(this.font, stats, 61, 37, 0xFFB8E9FF, false);

        // 排异值微进度条
        int rejPct = Math.min(100, Math.round(activeData.getRejection()));
        int rejCol = rejPct >= 70 ? 0xFFFF5E57 : (rejPct >= 40 ? 0xFFFFC048 : 0xFF2ED573);
        GeneGuiRenderer.drawProgressBar(gg, 61, 47, 150, 4, rejPct, 100, rejCol);

        boolean hasDarwin = activeData.hasExpressedGene(DarwinAdaptationHandler.DARWIN_GENE_ID);

        // 若持有原型基因·达尔文且按住 Shift，切换到可滚动的达尔文伤害适应计数表
        if (hasDarwin && Screen.hasShiftDown()) {
            renderDarwinAdaptationList(gg, activeData.getDarwinAdaptations());
            return;
        }

        // 普通模式：滚动列出已植入基因
        List<GeneSlot> slots = activeData.getSlots();
        if (slots.isEmpty()) {
            gg.drawString(this.font, Component.translatable("gui.fib_mod.scientist_lab.no_genes"), 61, 58, 0xFF7FA6BD, false);
            return;
        }

        int maxRows = hasDarwin ? 4 : 5;
        int maxScroll = Math.max(0, slots.size() - maxRows);
        listScroll = Math.min(listScroll, maxScroll);

        int rowY = 55;
        for (int i = listScroll; i < Math.min(slots.size(), listScroll + maxRows); i++) {
            GeneSlot slot = slots.get(i);
            GeneDefinition def = GeneRegistry.get(slot.getDominant());
            boolean isDarwin = DarwinAdaptationHandler.DARWIN_GENE_ID.equals(slot.getDominant());
            Component nameComp = def != null ? def.getDisplayName() : Component.literal(slot.getDominant().getPath());
            String zygosity = slot.isHomozygous() ? "[纯合]" : "[杂合]";
            int col = isDarwin ? 0xFFFFD866 : (slot.isHomozygous() ? 0xFF5CF2C2 : 0xFFCDEFFF);

            if (isDarwin) {
                gg.drawString(this.font, DarwinTooltipHelper.animatedGradientText(nameComp.getString() + " " + zygosity), 61, rowY, 0xFFFFFFFF, false);
            } else {
                gg.drawString(this.font, "• " + nameComp.getString() + " " + zygosity, 61, rowY, col, false);
            }
            rowY += 11;
        }

        if (hasDarwin) {
            gg.drawString(this.font, Component.translatable("tooltip.fib_mod.darwin.hold_shift"), 61, 104, 0xFF5CE1FF, false);
        } else if (slots.size() > maxRows) {
            gg.drawString(this.font, Component.translatable("gui.fib_mod.scientist_lab.scroll_hint",
                    listScroll + 1, Math.min(slots.size(), listScroll + maxRows), slots.size()), 61, 106, 0xFF6B9BB5, false);
        }
    }

    private void renderSampleGeneList(GuiGraphics gg, ItemStack sample) {
        if (!GeneSampleItem.isIdentified(sample)) {
            gg.drawString(this.font, Component.translatable("gui.fib_mod.scientist_lab.unidentified"), 61, 44, 0xFFFFC048, false);
            return;
        }
        String meta = "纯度 " + GeneSampleItem.getPurity(sample) + "%  稳定度 " + GeneSampleItem.getStability(sample) + "%";
        gg.drawString(this.font, meta, 61, 38, 0xFFB8E9FF, false);
        List<ResourceLocation> genes = GeneSampleItem.getGenes(sample);
        int maxRows = 5;
        int maxScroll = Math.max(0, genes.size() - maxRows);
        listScroll = Math.min(listScroll, maxScroll);
        int rowY = 52;
        for (int i = listScroll; i < Math.min(genes.size(), listScroll + maxRows); i++) {
            ResourceLocation id = genes.get(i);
            GeneDefinition def = GeneRegistry.get(id);
            String label = def != null ? def.getDisplayName().getString() : id.getPath();
            int col = def == null ? 0xFF99AABB : switch (def.getKind()) {
                case POSITIVE -> 0xFF5CF2B0;
                case SYMBIOTIC -> 0xFFFFD866;
                case NEGATIVE -> 0xFFFF6B6B;
            };
            gg.drawString(this.font, "• " + label, 61, rowY, col, false);
            rowY += 11;
        }
    }

    private void renderDarwinAdaptationList(GuiGraphics gg, Map<String, Integer> adaptMap) {
        gg.drawString(this.font, DarwinTooltipHelper.animatedGradientText("「物竞天择，适者生存」"), 61, 54, 0xFFFFFFFF, false);
        if (adaptMap.isEmpty()) {
            gg.drawString(this.font, Component.translatable("tooltip.fib_mod.darwin.no_records"), 61, 68, 0xFF7FA6BD, false);
            return;
        }

        List<Map.Entry<String, Integer>> entries = new ArrayList<>(adaptMap.entrySet());
        entries.sort((a, b) -> Integer.compare(b.getValue(), a.getValue()));

        int maxRows = 4;
        int maxScroll = Math.max(0, entries.size() - maxRows);
        listScroll = Math.min(listScroll, maxScroll);

        int rowY = 66;
        for (int i = listScroll; i < Math.min(entries.size(), listScroll + maxRows); i++) {
            Map.Entry<String, Integer> e = entries.get(i);
            int hits = e.getValue();
            float mult = DarwinAdaptationHandler.getMultiplierForHits(hits);
            String status = mult <= 0.0001F ? "免疫" : ("-" + Math.round((1.0F - mult) * 100.0F) + "%");
            String key = DarwinTooltipHelper.formatDamageKey(e.getKey());
            if (key.length() > 16) {
                key = key.substring(0, 15) + "…";
            }
            int col = mult <= 0.0001F ? 0xFF5CE1FF : 0xFFFFE066;
            gg.drawString(this.font, key + " ×" + hits + " [" + status + "]", 61, rowY, col, false);
            rowY += 10;
        }
        if (entries.size() > maxRows) {
            gg.drawString(this.font, Component.translatable("tooltip.fib_mod.darwin.scroll_hint",
                    listScroll + 1, Math.min(entries.size(), listScroll + maxRows), entries.size()), 61, 106, 0xFF6B9BB5, false);
        }
    }

    @Override
    public boolean mouseScrolled(double mouseX, double mouseY, double delta) {
        if (delta > 0) {
            listScroll = Math.max(0, listScroll - 1);
        } else if (delta < 0) {
            listScroll++;
        }
        return true;
    }

    @Override
    public void render(GuiGraphics gg, int mouseX, int mouseY, float partialTick) {
        renderBackground(gg);
        super.render(gg, mouseX, mouseY, partialTick);
        renderTooltip(gg, mouseX, mouseY);
    }
}
