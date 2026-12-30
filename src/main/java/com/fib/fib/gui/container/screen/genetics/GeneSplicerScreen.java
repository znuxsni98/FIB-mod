package com.fib.fib.gui.container.screen.genetics;

import com.fib.fib.genetics.gene.GeneDefinition;
import com.fib.fib.genetics.gene.GeneRegistry;
import com.fib.fib.genetics.network.GeneMachineActionPacket;
import com.fib.fib.gui.container.menu.genetics.GeneSplicerMenu;
import com.fib.fib.init.blockentity.genetics.GeneSplicerBlockEntity;
import com.fib.fib.init.item.custom.genetics.GeneSampleItem;
import com.fib.fib.network.ModMessages;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.item.ItemStack;

import java.util.ArrayList;
import java.util.List;

/**
 * 基因剪辑台淡蓝生物科技 GUI（支持互动 DNA 节点剪切与双样本拼接）：
 * <ul>
 *   <li>上方 DNA 链显示样本 A 的基因节点：左键点击任意节点立即精准剪切移除（消耗 200 FE 与 15 稳定度）。</li>
 *   <li>下方 DNA 链显示样本 B 的基因节点：左键点击任意节点立即拼接移植到样本 A 链上（消耗 300 FE 与 15 稳定度）。</li>
 *   <li>底部自定义科技按钮支持切换自动剔除坏基因 / 拆解基因碎片模式。</li>
 * </ul>
 */
public class GeneSplicerScreen extends AbstractContainerScreen<GeneSplicerMenu> {

    private static final int CANVAS_X = 54;
    private static final int CANVAS_Y = 22;
    private static final int CANVAS_W = 124;
    private static final int CANVAS_H = 66;

    public GeneSplicerScreen(GeneSplicerMenu menu, Inventory inv, Component title) {
        super(menu, inv, title);
        this.imageWidth = 216;
        this.imageHeight = 204;
        this.inventoryLabelX = 28;
        this.inventoryLabelY = 111;
    }

    @Override
    protected void renderBg(GuiGraphics gg, float partialTick, int mouseX, int mouseY) {
        int x = this.leftPos;
        int y = this.topPos;

        GeneGuiRenderer.drawBioPanel(gg, x, y, imageWidth, imageHeight, 0xFF5CE1FF);

        // 左侧 FE 能量条
        GeneGuiRenderer.drawEnergyBar(gg, x + 9, y + 22, 10, 66, menu.getEnergy(), menu.getMaxEnergy());

        // 四枚六边形科技槽（A/B 输入 + 双输出）
        GeneGuiRenderer.drawHexSlot(gg, x + 28, y + 26, 0xFF56E1FF);
        GeneGuiRenderer.drawHexSlot(gg, x + 28, y + 62, 0xFF69F0AE);
        GeneGuiRenderer.drawHexSlot(gg, x + 188, y + 26, 0xFFFFB74D);
        GeneGuiRenderer.drawHexSlot(gg, x + 188, y + 62, 0xFFC58CFF);

        // 中央互动 DNA 剪辑画布
        int cx = x + CANVAS_X;
        int cy = y + CANVAS_Y;
        gg.fill(cx, cy, cx + CANVAS_W, cy + CANVAS_H, 0xCC081522);
        gg.renderOutline(cx, cy, CANVAS_W, CANVAS_H, 0xFF398AB3);

        // 背景微弱旋转 DNA 装饰
        GeneGuiRenderer.drawRotatingDna(gg, cx + CANVAS_W - 14, cy + 4, 8, CANVAS_H - 8, 2.0F, 0x6656E1FF, 0x6669F0AE);

        // 绘制样本 A / 样本 B 互动基因节点
        drawInteractiveStrand(gg, cx + 4, cy + 12, getIdentifiedGenes(menu.getSampleA()), true, mouseX, mouseY);
        drawInteractiveStrand(gg, cx + 4, cy + 44, getIdentifiedGenes(menu.getSampleB()), false, mouseX, mouseY);

        // 自动模式按钮（自定义非原版淡蓝科技按钮）
        boolean isPurge = menu.getMode() == GeneSplicerBlockEntity.MODE_PURGE;
        boolean hoverPurge = GeneGuiRenderer.isInside(mouseX, mouseY, x + 24, y + 92, 54, 14);
        boolean hoverDissect = GeneGuiRenderer.isInside(mouseX, mouseY, x + 82, y + 92, 54, 14);
        GeneGuiRenderer.drawSciFiButton(gg, this.font, x + 24, y + 92, 54, 14,
                Component.translatable("gui.fib_mod.gene_splicer.mode_purge"), isPurge, hoverPurge, 0xFFFFB74D);
        GeneGuiRenderer.drawSciFiButton(gg, this.font, x + 82, y + 92, 54, 14,
                Component.translatable("gui.fib_mod.gene_splicer.mode_dissect"), !isPurge, hoverDissect, 0xFFC58CFF);

        // 自动处理进度条
        int barCol = isPurge ? 0xFFFFB74D : 0xFFC58CFF;
        GeneGuiRenderer.drawProgressBar(gg, x + 140, y + 95, 62, 8, menu.getProgress(), menu.getMaxProgress(), barCol);

        // 玩家物品栏
        GeneGuiRenderer.drawPlayerInventorySlots(gg, x + 28, y + 122, y + 180);
    }

    private void drawInteractiveStrand(GuiGraphics gg, int startX, int y, List<ResourceLocation> genes,
                                       boolean isPrimaryA, int mouseX, int mouseY) {
        // 水平骨架连线
        gg.fill(startX, y + 7, startX + 98, y + 9, isPrimaryA ? 0x6656E1FF : 0x6669F0AE);
        for (int i = 0; i < Math.min(genes.size(), 6); i++) {
            int nx = startX + i * 16;
            int ny = y;
            boolean hovered = GeneGuiRenderer.isInside(mouseX, mouseY, nx, ny, 14, 16);
            int nodeCol = getGeneNodeColor(genes.get(i));
            gg.fill(nx, ny, nx + 14, ny + 16, hovered ? 0xEE1D4F70 : 0xDD0F263A);
            gg.renderOutline(nx, ny, 14, 16, hovered ? 0xFFFFFFFF : nodeCol);
            gg.fill(nx + 2, ny + 2, nx + 12, ny + 5, nodeCol);
            String mark = isPrimaryA ? "✂" : "+";
            gg.drawString(this.font, mark, nx + 4, ny + 6, hovered ? 0xFFFFFFFF : nodeCol, false);
        }
    }

    private static List<ResourceLocation> getIdentifiedGenes(ItemStack stack) {
        if (stack.isEmpty() || !(stack.getItem() instanceof GeneSampleItem)
                || GeneSampleItem.isBloodSample(stack) || !GeneSampleItem.isIdentified(stack)) {
            return List.of();
        }
        return GeneSampleItem.getGenes(stack);
    }

    private static int getGeneNodeColor(ResourceLocation id) {
        GeneDefinition def = GeneRegistry.get(id);
        if (def == null) {
            return 0xFF88AABB;
        }
        return switch (def.getKind()) {
            case POSITIVE -> 0xFF5CF2B0;
            case SYMBIOTIC -> 0xFFFFD866;
            case NEGATIVE -> 0xFFFF6B6B;
        };
    }

    @Override
    protected void renderLabels(GuiGraphics gg, int mouseX, int mouseY) {
        gg.drawString(this.font, this.title, 8, 6, GeneGuiRenderer.COL_TEXT_TITLE, false);
        gg.drawString(this.font, this.playerInventoryTitle, 28, this.inventoryLabelY, GeneGuiRenderer.COL_TEXT_SUB, false);

        // 画布标签
        gg.drawString(this.font, Component.translatable("gui.fib_mod.gene_splicer.strand_a"), CANVAS_X + 4, CANVAS_Y + 3, 0xFF7BE8FF, false);
        gg.drawString(this.font, Component.translatable("gui.fib_mod.gene_splicer.strand_b"), CANVAS_X + 4, CANVAS_Y + 35, 0xFF7CF2B8, false);
    }

    @Override
    public boolean mouseClicked(double mouseX, double mouseY, int button) {
        if (button == 0) {
            int x = this.leftPos;
            int y = this.topPos;
            int mx = (int) mouseX;
            int my = (int) mouseY;

            // 1. 自动模式按钮点击
            if (GeneGuiRenderer.isInside(mx, my, x + 24, y + 92, 54, 14)) {
                ModMessages.sendToServer(new GeneMachineActionPacket(
                        menu.blockEntity.getBlockPos(), GeneMachineActionPacket.ACTION_SPLICER_PURGE));
                return true;
            }
            if (GeneGuiRenderer.isInside(mx, my, x + 82, y + 92, 54, 14)) {
                ModMessages.sendToServer(new GeneMachineActionPacket(
                        menu.blockEntity.getBlockPos(), GeneMachineActionPacket.ACTION_SPLICER_DISSECT));
                return true;
            }

            // 2. 点击样本 A 的基因节点 → 精准剪切
            int cx = x + CANVAS_X + 4;
            int cyA = y + CANVAS_Y + 12;
            List<ResourceLocation> genesA = getIdentifiedGenes(menu.getSampleA());
            for (int i = 0; i < Math.min(genesA.size(), 6); i++) {
                if (GeneGuiRenderer.isInside(mx, my, cx + i * 16, cyA, 14, 16)) {
                    ModMessages.sendToServer(new GeneMachineActionPacket(
                            menu.blockEntity.getBlockPos(), GeneMachineActionPacket.ACTION_SPLICER_CUT_NODE, i));
                    return true;
                }
            }

            // 3. 点击样本 B 的基因节点 → 拼接移植到样本 A
            int cyB = y + CANVAS_Y + 44;
            List<ResourceLocation> genesB = getIdentifiedGenes(menu.getSampleB());
            for (int i = 0; i < Math.min(genesB.size(), 6); i++) {
                if (GeneGuiRenderer.isInside(mx, my, cx + i * 16, cyB, 14, 16)) {
                    ModMessages.sendToServer(new GeneMachineActionPacket(
                            menu.blockEntity.getBlockPos(), GeneMachineActionPacket.ACTION_SPLICER_SPLICE_NODE, i));
                    return true;
                }
            }
        }
        return super.mouseClicked(mouseX, mouseY, button);
    }

    @Override
    public void render(GuiGraphics gg, int mouseX, int mouseY, float partialTick) {
        renderBackground(gg);
        super.render(gg, mouseX, mouseY, partialTick);
        renderTooltip(gg, mouseX, mouseY);

        int x = this.leftPos;
        int y = this.topPos;
        // FE 悬停提示
        if (GeneGuiRenderer.isInside(mouseX, mouseY, x + 9, y + 22, 10, 66)) {
            gg.renderTooltip(this.font,
                    Component.literal(menu.getEnergy() + " / " + menu.getMaxEnergy() + " FE"),
                    mouseX, mouseY);
            return;
        }

        // 样本 A / B 节点悬停提示
        int cx = x + CANVAS_X + 4;
        List<ResourceLocation> genesA = getIdentifiedGenes(menu.getSampleA());
        for (int i = 0; i < Math.min(genesA.size(), 6); i++) {
            if (GeneGuiRenderer.isInside(mouseX, mouseY, cx + i * 16, y + CANVAS_Y + 12, 14, 16)) {
                renderGeneNodeTooltip(gg, genesA.get(i), true, mouseX, mouseY);
                return;
            }
        }
        List<ResourceLocation> genesB = getIdentifiedGenes(menu.getSampleB());
        for (int i = 0; i < Math.min(genesB.size(), 6); i++) {
            if (GeneGuiRenderer.isInside(mouseX, mouseY, cx + i * 16, y + CANVAS_Y + 44, 14, 16)) {
                renderGeneNodeTooltip(gg, genesB.get(i), false, mouseX, mouseY);
                return;
            }
        }
    }

    private void renderGeneNodeTooltip(GuiGraphics gg, ResourceLocation id, boolean isCut, int mouseX, int mouseY) {
        GeneDefinition def = GeneRegistry.get(id);
        List<Component> lines = new ArrayList<>();
        lines.add(def != null ? def.getDisplayName() : Component.literal(id.toString()));
        lines.add(Component.translatable(isCut
                ? "gui.fib_mod.gene_splicer.tip_cut"
                : "gui.fib_mod.gene_splicer.tip_splice"));
        gg.renderComponentTooltip(this.font, lines, mouseX, mouseY);
    }
}
