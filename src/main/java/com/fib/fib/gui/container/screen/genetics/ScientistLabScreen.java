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
 * 科学家实验平台（基因检测分析仪）PNG 纹理界面（224×214，零冗余 DNA 装饰）：
 * <ul>
 *   <li>左侧样本检测槽 + 实时生物体征脉搏示波器。</li>
 *   <li>右侧可滚动展示已植入基因、纯合/杂合状态、排异值与代谢负荷。</li>
 *   <li>检测到「原型基因·达尔文」时，既可点击右上角「达尔文适应」切换按钮，也可按住 Shift 直接查看已免疫/已适应的伤害列表（支持血液样本与自身扫描）。</li>
 * </ul>
 */
public class ScientistLabScreen extends AbstractContainerScreen<ScientistLabMenu> {

    private static final ResourceLocation GUI_TEX = new ResourceLocation("fib_mod", "textures/gui/scientist_lab_gui.png");

    private static final int TAB_BTN_X = 160;
    private static final int TAB_BTN_Y = 23;
    private static final int TAB_BTN_W = 54;
    private static final int TAB_BTN_H = 11;

    private int listScroll = 0;
    private boolean showDarwinTab = false;

    public ScientistLabScreen(ScientistLabMenu menu, Inventory inv, Component title) {
        super(menu, inv, title);
        this.imageWidth = 224;
        this.imageHeight = 214;
        this.inventoryLabelX = 32;
        this.inventoryLabelY = 121;
    }

    private IGeneData resolveActiveGeneData() {
        ItemStack sample = menu.getAnalyzedSample();
        if (!sample.isEmpty() && sample.getItem() instanceof GeneSampleItem) {
            if (GeneSampleItem.isBloodSample(sample)) {
                return GeneSampleItem.getBloodGeneData(sample);
            }
            return null;
        }
        Minecraft mc = Minecraft.getInstance();
        return mc.player != null ? GeneDataProvider.get(mc.player).orElse(null) : null;
    }

    @Override
    protected void renderBg(GuiGraphics gg, float partialTick, int mouseX, int mouseY) {
        int x = this.leftPos;
        int y = this.topPos;

        gg.blit(GUI_TEX, x, y, 0, 0, imageWidth, imageHeight, imageWidth, imageHeight);

        // 左侧实时生物心电/脉搏波形监视器（无 DNA 装饰）
        int bx = x + 13;
        int by = y + 57;
        int bw = 34;
        int bh = 52;
        int midY = by + bh / 2;
        long t = System.currentTimeMillis() / 55L;
        for (int dx = 0; dx < bw; dx++) {
            int phase = (int) ((dx + t) % 18);
            int offset = switch (phase) {
                case 6 -> -3;
                case 7 -> 4;
                case 8 -> -12;
                case 9 -> 8;
                case 10 -> -2;
                default -> 0;
            };
            int py = midY + offset;
            gg.fill(bx + dx, py, bx + dx + 1, py + 2, 0xFF4CF2B0);
        }

        // 若受检者持有达尔文基因，绘制右上角「达尔文适应 / 基因列表」切换按钮
        IGeneData activeData = resolveActiveGeneData();
        if (activeData != null && activeData.hasExpressedGene(DarwinAdaptationHandler.DARWIN_GENE_ID)) {
            boolean hoverTab = GeneGuiRenderer.isInside(mouseX, mouseY, x + TAB_BTN_X, y + TAB_BTN_Y, TAB_BTN_W, TAB_BTN_H);
            boolean viewingDarwin = showDarwinTab || Screen.hasShiftDown();
            Component tabLabel = Component.translatable(viewingDarwin ? "gui.fib_mod.scientist_lab.tab_genes" : "gui.fib_mod.scientist_lab.tab_darwin");
            GeneGuiRenderer.drawSciFiButton(gg, this.font, x + TAB_BTN_X, y + TAB_BTN_Y, TAB_BTN_W, TAB_BTN_H,
                    tabLabel, viewingDarwin, hoverTab, 0xFFFFD866);
        }
    }

    @Override
    protected void renderLabels(GuiGraphics gg, int mouseX, int mouseY) {
        gg.drawString(this.font, this.title, 8, 5, GeneGuiRenderer.COL_TEXT_TITLE, false);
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

        if (this.font.width(subjectTitle) > 96) {
            subjectTitle = this.font.plainSubstrByWidth(subjectTitle, 90) + "…";
        }
        gg.drawString(this.font, subjectTitle, 61, 25, 0xFF6CE5FF, false);

        if (analyzingRawSample) {
            renderSampleGeneList(gg, sample);
            return;
        }

        if (activeData == null) {
            gg.drawString(this.font, Component.translatable("gui.fib_mod.scientist_lab.no_data"), 61, 44, 0xFF8AA8BC, false);
            return;
        }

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
        gg.drawString(this.font, stats, 61, 38, 0xFFB8E9FF, false);

        int rejPct = Math.min(100, Math.round(activeData.getRejection()));
        int rejCol = rejPct >= 70 ? 0xFFFF5E57 : (rejPct >= 40 ? 0xFFFFC048 : 0xFF2ED573);
        GeneGuiRenderer.drawProgressBar(gg, 61, 48, 150, 4, rejPct, 100, rejCol);

        boolean hasDarwin = activeData.hasExpressedGene(DarwinAdaptationHandler.DARWIN_GENE_ID);
        Map<String, Integer> adaptMap = activeData.getDarwinAdaptations();

        // 若持有达尔文基因且点击了「达尔文适应」按钮或按住 Shift，展示可滚动的伤害免疫/适应表
        if (hasDarwin && (showDarwinTab || Screen.hasShiftDown())) {
            renderDarwinAdaptationList(gg, adaptMap);
            return;
        }

        List<GeneSlot> slots = activeData.getSlots();
        if (slots.isEmpty()) {
            gg.drawString(this.font, Component.translatable("gui.fib_mod.scientist_lab.no_genes"), 61, 58, 0xFF7FA6BD, false);
            return;
        }

        int maxRows = hasDarwin ? 4 : 5;
        int maxScroll = Math.max(0, slots.size() - maxRows);
        listScroll = Math.min(listScroll, maxScroll);

        int rowY = 56;
        for (int i = listScroll; i < Math.min(slots.size(), listScroll + maxRows); i++) {
            GeneSlot slot = slots.get(i);
            GeneDefinition def = GeneRegistry.get(slot.getDominant());
            boolean isDarwin = DarwinAdaptationHandler.DARWIN_GENE_ID.equals(slot.getDominant());
            Component nameComp = def != null ? def.getDisplayName() : Component.literal(slot.getDominant().getPath());
            String zygosity = Component.translatable(slot.isHomozygous() ? "gui.fib_mod.scientist_lab.homozygous" : "gui.fib_mod.scientist_lab.heterozygous").getString();
            int col = isDarwin ? 0xFFFFD866 : (slot.isHomozygous() ? 0xFF5CF2C2 : 0xFFCDEFFF);

            if (isDarwin) {
                int immuneCount = 0;
                for (int hits : adaptMap.values()) {
                    if (DarwinAdaptationHandler.getMultiplierForHits(hits) <= 0.0001F) {
                        immuneCount++;
                    }
                }
                String darwinText = Component.translatable("gui.fib_mod.scientist_lab.darwin_counts", nameComp.getString(), immuneCount, adaptMap.size()).getString();
                gg.drawString(this.font, DarwinTooltipHelper.animatedGradientText(darwinText), 61, rowY, 0xFFFFFFFF, false);
            } else {
                gg.drawString(this.font, "• " + nameComp.getString() + " " + zygosity, 61, rowY, col, false);
            }
            rowY += 11;
        }

        if (hasDarwin) {
            Component hint = adaptMap.isEmpty()
                    ? Component.translatable("gui.fib_mod.scientist_lab.darwin_hint_empty")
                    : Component.translatable("gui.fib_mod.scientist_lab.darwin_hint_counts", countImmune(adaptMap));
            gg.drawString(this.font, hint, 61, 104, 0xFF5CE1FF, false);
        } else if (slots.size() > maxRows) {
            gg.drawString(this.font, Component.translatable("gui.fib_mod.scientist_lab.scroll_hint",
                    listScroll + 1, Math.min(slots.size(), listScroll + maxRows), slots.size()), 61, 106, 0xFF6B9BB5, false);
        }
    }

    private static int countImmune(Map<String, Integer> adaptMap) {
        int c = 0;
        for (int hits : adaptMap.values()) {
            if (DarwinAdaptationHandler.getMultiplierForHits(hits) <= 0.0001F) {
                c++;
            }
        }
        return c;
    }

    private void renderSampleGeneList(GuiGraphics gg, ItemStack sample) {
        if (!GeneSampleItem.isIdentified(sample)) {
            gg.drawString(this.font, Component.translatable("gui.fib_mod.scientist_lab.unidentified"), 61, 44, 0xFFFFC048, false);
            return;
        }
        String meta = Component.translatable("gui.fib_mod.scientist_lab.sample_meta", GeneSampleItem.getPurity(sample), GeneSampleItem.getStability(sample)).getString();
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
        gg.drawString(this.font, DarwinTooltipHelper.animatedGradientText(Component.translatable("gui.fib_mod.scientist_lab.darwin_motto").getString()), 61, 54, 0xFFFFFFFF, false);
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
            String status = mult <= 0.0001F ? Component.translatable("gui.fib_mod.scientist_lab.darwin_immune").getString() : ("-" + Math.round((1.0F - mult) * 100.0F) + "%");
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
    public boolean mouseClicked(double mouseX, double mouseY, int button) {
        if (button == 0) {
            IGeneData activeData = resolveActiveGeneData();
            if (activeData != null && activeData.hasExpressedGene(DarwinAdaptationHandler.DARWIN_GENE_ID)
                    && GeneGuiRenderer.isInside((int) mouseX, (int) mouseY,
                    this.leftPos + TAB_BTN_X, this.topPos + TAB_BTN_Y, TAB_BTN_W, TAB_BTN_H)) {
                showDarwinTab = !showDarwinTab;
                listScroll = 0;
                return true;
            }
        }
        return super.mouseClicked(mouseX, mouseY, button);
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
