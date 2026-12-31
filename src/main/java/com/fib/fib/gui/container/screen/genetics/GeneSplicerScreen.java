package com.fib.fib.gui.container.screen.genetics;

import com.fib.fib.genetics.gene.GeneDefinition;
import com.fib.fib.genetics.gene.GeneKind;
import com.fib.fib.genetics.gene.GeneRegistry;
import com.fib.fib.genetics.network.GeneMachineActionPacket;
import com.fib.fib.gui.container.menu.genetics.GeneSplicerMenu;
import com.fib.fib.init.blockentity.genetics.GeneSplicerBlockEntity;
import com.fib.fib.init.item.custom.genetics.GeneFragmentItem;
import com.fib.fib.init.item.custom.genetics.GeneSampleItem;
import com.fib.fib.network.ModMessages;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.client.resources.sounds.SimpleSoundInstance;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.item.ItemStack;

import java.util.List;

/**
 * 基因重组台紧凑 PNG 纹理界面（176×206）：
 * <ul>
 *   <li>中部横向扭转 DNA 双螺旋链条（最多同屏 5 段 + 左右滚动箭头），点击片段在上方青色全息放大框中聚焦。</li>
 *   <li>放大框内可精准剪切（CUT）；右侧供体槽可放入基因碎片或已测序样本，点击 REPLACE 触发激光切割替换动画。</li>
 * </ul>
 */
public class GeneSplicerScreen extends AbstractContainerScreen<GeneSplicerMenu> {

    private static final ResourceLocation GUI_TEX = new ResourceLocation("fib_mod", "textures/gui/gene_splicer_gui.png");

    // 紧凑 176px 布局坐标
    private static final int HELIX_X = 17;
    private static final int HELIX_Y = 64;
    private static final int HELIX_W = 151;
    private static final int HELIX_H = 32;
    private static final int VISIBLE_SEGMENTS = 5;

    // 放大聚焦框
    private static final int ZOOM_X = 41;
    private static final int ZOOM_Y = 21;
    private static final int ZOOM_W = 94;
    private static final int ZOOM_H = 38;

    // 按钮区域（相对 leftPos / topPos）
    private static final int CUT_BTN_X = 104;
    private static final int CUT_BTN_Y = 44;
    private static final int CUT_BTN_W = 28;
    private static final int CUT_BTN_H = 12;

    private static final int REPLACE_BTN_X = 138;
    private static final int REPLACE_BTN_Y = 44;
    private static final int REPLACE_BTN_W = 32;
    private static final int REPLACE_BTN_H = 14;

    private static final int MODE_PURGE_X = 16;
    private static final int MODE_PURGE_Y = 102;
    private static final int MODE_DISSECT_X = 49;
    private static final int MODE_DISSECT_Y = 102;
    private static final int MODE_BTN_W = 30;
    private static final int MODE_BTN_H = 12;

    private static final int ARROW_W = 11;
    private static final int SEG_AREA_X = HELIX_X + ARROW_W + 2;
    private static final int SEG_AREA_W = HELIX_W - (ARROW_W + 2) * 2; // 125px -> 5 * 25px

    private int selectedIndex = -1;
    private int scrollOffset = 0;

    // 替换激光动画状态（16 tick）
    private int replaceAnimTick = 0;
    private static final int REPLACE_ANIM_DURATION = 16;
    private int pendingTargetIdx = -1;
    private int pendingDonorIdx = 0;
    private boolean packetSentForAnim = false;

    public GeneSplicerScreen(GeneSplicerMenu menu, Inventory inv, Component title) {
        super(menu, inv, title);
        this.imageWidth = 176;
        this.imageHeight = 206;
        this.inventoryLabelX = 8;
        this.inventoryLabelY = 114;
    }

    @Override
    protected void containerTick() {
        super.containerTick();
        if (replaceAnimTick > 0) {
            replaceAnimTick++;
            if (replaceAnimTick >= 7 && !packetSentForAnim) {
                packetSentForAnim = true;
                int packed = ((pendingTargetIdx & 0xFF) << 8) | (pendingDonorIdx & 0xFF);
                ModMessages.sendToServer(new GeneMachineActionPacket(
                        menu.blockEntity.getBlockPos(),
                        GeneMachineActionPacket.ACTION_SPLICER_REPLACE_NODE,
                        packed));
            }
            if (replaceAnimTick > REPLACE_ANIM_DURATION) {
                replaceAnimTick = 0;
                pendingTargetIdx = -1;
                packetSentForAnim = false;
            }
        }
    }

    private List<ResourceLocation> getGenesA() {
        ItemStack stackA = menu.getSampleA();
        if (stackA.isEmpty() || !(stackA.getItem() instanceof GeneSampleItem)
                || GeneSampleItem.isBloodSample(stackA) || !GeneSampleItem.isIdentified(stackA)) {
            return List.of();
        }
        return GeneSampleItem.getGenes(stackA);
    }

    private ResourceLocation getDonorGene() {
        ItemStack donor = menu.getSampleB();
        if (donor.isEmpty()) {
            return null;
        }
        if (donor.getItem() instanceof GeneFragmentItem) {
            return GeneFragmentItem.getGeneId(donor);
        }
        if (donor.getItem() instanceof GeneSampleItem && !GeneSampleItem.isBloodSample(donor) && GeneSampleItem.isIdentified(donor)) {
            List<ResourceLocation> list = GeneSampleItem.getGenes(donor);
            return list.isEmpty() ? null : list.get(0);
        }
        return null;
    }

    private boolean canReplaceSelected(List<ResourceLocation> genesA) {
        if (replaceAnimTick > 0 || selectedIndex < 0 || selectedIndex >= genesA.size()) {
            return false;
        }
        if (menu.getEnergy() < GeneSplicerBlockEntity.INTERACTIVE_SPLICE_ENERGY) {
            return false;
        }
        ResourceLocation donorGene = getDonorGene();
        if (donorGene == null) {
            return false;
        }
        for (int i = 0; i < genesA.size(); i++) {
            if (i != selectedIndex && donorGene.equals(genesA.get(i))) {
                return false;
            }
        }
        return true;
    }

    private static int geneColor(ResourceLocation id) {
        GeneDefinition def = GeneRegistry.get(id);
        if (def == null) {
            return 0xFF5CE1FF;
        }
        return switch (def.getKind()) {
            case POSITIVE -> 0xFF38F09C;
            case SYMBIOTIC -> 0xFFFFD056;
            case NEGATIVE -> 0xFFFF5E66;
        };
    }

    private void playUiClick(float pitch) {
        Minecraft.getInstance().getSoundManager().play(
                SimpleSoundInstance.forUI(SoundEvents.UI_BUTTON_CLICK.value(), pitch, 0.7F));
    }

    @Override
    protected void renderBg(GuiGraphics gg, float partialTick, int mouseX, int mouseY) {
        int x = this.leftPos;
        int y = this.topPos;

        // 1. 真实 PNG 纹理底图
        gg.blit(GUI_TEX, x, y, 0, 0, imageWidth, imageHeight, imageWidth, imageHeight);

        // 2. 左侧细长 FE 能量条
        GeneGuiRenderer.drawEnergyBar(gg, x + 7, y + 21, 5, 92, menu.getEnergy(), menu.getMaxEnergy());

        // 3. 底部自动处理模式按钮与进度条
        int mode = menu.getMode();
        boolean hoverPurge = GeneGuiRenderer.isInside(mouseX, mouseY, x + MODE_PURGE_X, y + MODE_PURGE_Y, MODE_BTN_W, MODE_BTN_H);
        boolean hoverDissect = GeneGuiRenderer.isInside(mouseX, mouseY, x + MODE_DISSECT_X, y + MODE_DISSECT_Y, MODE_BTN_W, MODE_BTN_H);
        GeneGuiRenderer.drawSciFiButton(gg, this.font, x + MODE_PURGE_X, y + MODE_PURGE_Y, MODE_BTN_W, MODE_BTN_H,
                Component.translatable("gui.fib_mod.splicer.mode_purge_short"), mode == GeneSplicerBlockEntity.MODE_PURGE, hoverPurge, 0xFF5CE6FF);
        GeneGuiRenderer.drawSciFiButton(gg, this.font, x + MODE_DISSECT_X, y + MODE_DISSECT_Y, MODE_BTN_W, MODE_BTN_H,
                Component.translatable("gui.fib_mod.splicer.mode_dissect_short"), mode == GeneSplicerBlockEntity.MODE_DISSECT, hoverDissect, 0xFF4CF2B0);
        GeneGuiRenderer.drawProgressBar(gg, x + 83, y + 105, 36, 6, menu.getProgress(), menu.getMaxProgress(), 0xFF56E4FF);

        // 4. 校验选中索引与滚动偏移
        List<ResourceLocation> genesA = getGenesA();
        if (genesA.isEmpty()) {
            selectedIndex = -1;
            scrollOffset = 0;
        } else {
            int maxScroll = Math.max(0, genesA.size() - VISIBLE_SEGMENTS);
            scrollOffset = Mth.clamp(scrollOffset, 0, maxScroll);
            if (selectedIndex >= genesA.size()) {
                selectedIndex = genesA.size() - 1;
            } else if (selectedIndex < 0) {
                selectedIndex = 0;
            }
        }

        // 5. 中部横向 DNA 双螺旋链条与可点击片段
        renderHorizontalDnaHelix(gg, x, y, mouseX, mouseY, genesA);

        // 6. 上方中央青色全息放大聚焦面板
        renderZoomFocusPanel(gg, x, y, mouseX, mouseY, genesA);

        // 7. 右侧 REPLACE 按钮
        boolean canReplace = canReplaceSelected(genesA);
        boolean hoverReplace = GeneGuiRenderer.isInside(mouseX, mouseY, x + REPLACE_BTN_X, y + REPLACE_BTN_Y, REPLACE_BTN_W, REPLACE_BTN_H);
        GeneGuiRenderer.drawSciFiButton(gg, this.font, x + REPLACE_BTN_X, y + REPLACE_BTN_Y, REPLACE_BTN_W, REPLACE_BTN_H,
                Component.translatable("gui.fib_mod.splicer.replace"), canReplace, hoverReplace && canReplace, 0xFF4CF2B0);
    }

    private void renderHorizontalDnaHelix(GuiGraphics gg, int x, int y, int mouseX, int mouseY, List<ResourceLocation> genesA) {
        int hx = x + HELIX_X;
        int hy = y + HELIX_Y;

        // 左右滚动箭头
        boolean canLeft = scrollOffset > 0;
        boolean canRight = genesA.size() > scrollOffset + VISIBLE_SEGMENTS;
        boolean hoverL = GeneGuiRenderer.isInside(mouseX, mouseY, hx + 1, hy + 2, ARROW_W, HELIX_H - 4);
        boolean hoverR = GeneGuiRenderer.isInside(mouseX, mouseY, hx + HELIX_W - ARROW_W - 1, hy + 2, ARROW_W, HELIX_H - 4);

        gg.fill(hx + 1, hy + 2, hx + 1 + ARROW_W, hy + HELIX_H - 2, hoverL && canLeft ? 0xFF1F4B66 : 0xFF0C1D2B);
        gg.drawString(this.font, "<", hx + 4, hy + 12, canLeft ? 0xFF6CE8FF : 0xFF2B4A5E, false);

        int rx = hx + HELIX_W - ARROW_W - 1;
        gg.fill(rx, hy + 2, rx + ARROW_W, hy + HELIX_H - 2, hoverR && canRight ? 0xFF1F4B66 : 0xFF0C1D2B);
        gg.drawString(this.font, ">", rx + 4, hy + 12, canRight ? 0xFF6CE8FF : 0xFF2B4A5E, false);

        if (genesA.isEmpty()) {
            // 空槽待机：柔和暗青横向螺旋参考线
            double phase = System.currentTimeMillis() / 700.0D;
            int cy = hy + HELIX_H / 2;
            for (int dx = 0; dx < SEG_AREA_W; dx += 3) {
                double a = phase + dx * 0.14D;
                int y1 = cy + (int) Math.round(Math.sin(a) * 8.0D);
                int y2 = cy - (int) Math.round(Math.sin(a) * 8.0D);
                gg.fill(x + SEG_AREA_X + dx, y1, x + SEG_AREA_X + dx + 2, y1 + 2, 0x662C6380);
                gg.fill(x + SEG_AREA_X + dx, y2, x + SEG_AREA_X + dx + 2, y2 + 2, 0x55224E66);
            }
            return;
        }

        int count = Math.min(VISIBLE_SEGMENTS, genesA.size() - scrollOffset);
        int segW = SEG_AREA_W / VISIBLE_SEGMENTS; // 25px
        double phase = System.currentTimeMillis() / 480.0D;
        int cy = hy + HELIX_H / 2;

        for (int vis = 0; vis < count; vis++) {
            int idx = scrollOffset + vis;
            int sx = x + SEG_AREA_X + vis * segW;
            boolean isSelected = (idx == selectedIndex);
            boolean isHovered = GeneGuiRenderer.isInside(mouseX, mouseY, sx, hy + 1, segW - 1, HELIX_H - 2);
            int col = geneColor(genesA.get(idx));

            // 选中或悬停片段高亮背景框
            if (isSelected) {
                gg.fill(sx, hy + 2, sx + segW - 1, hy + HELIX_H - 2, 0x334CE8FF);
                gg.renderOutline(sx, hy + 2, segW - 1, HELIX_H - 4, 0xFF6CE8FF);
            } else if (isHovered) {
                gg.fill(sx, hy + 2, sx + segW - 1, hy + HELIX_H - 2, 0x224CE8FF);
                gg.renderOutline(sx, hy + 2, segW - 1, HELIX_H - 4, 0x884AA8C8);
            }

            // 替换动画偏移
            int animShiftY = 0;
            if (replaceAnimTick > 0 && idx == pendingTargetIdx) {
                if (replaceAnimTick <= 6) {
                    animShiftY = -replaceAnimTick * 2;
                } else if (replaceAnimTick >= 10) {
                    animShiftY = (REPLACE_ANIM_DURATION - replaceAnimTick) * 2;
                }
            }

            // 在该片段区间内绘制横向扭转双螺旋 + 碱基对横梯
            for (int dx = 2; dx < segW - 3; dx += 2) {
                int px = sx + dx;
                double ang = phase + (vis * segW + dx) * 0.17D;
                double sinA = Math.sin(ang);
                double cosA = Math.cos(ang);
                int yA = Mth.clamp(cy + (int) Math.round(sinA * 9.0D) + animShiftY, hy + 3, hy + HELIX_H - 5);
                int yB = Mth.clamp(cy - (int) Math.round(sinA * 9.0D) + animShiftY, hy + 3, hy + HELIX_H - 5);

                if (dx % 4 == 2) {
                    int topY = Math.min(yA, yB);
                    int botY = Math.max(yA, yB);
                    if (botY - topY > 2) {
                        gg.fill(px, topY + 1, px + 1, botY, (col & 0x00FFFFFF) | (cosA >= 0 ? 0xAA000000 : 0x55000000));
                    }
                }
                int frontY = cosA >= 0 ? yA : yB;
                int backY = cosA >= 0 ? yB : yA;
                gg.fill(px, backY, px + 2, backY + 2, (col & 0x00FFFFFF) | 0x99000000);
                gg.fill(px, frontY, px + 2, frontY + 2, col);
                if (isSelected) {
                    gg.fill(px, frontY, px + 1, frontY + 1, 0xEEFFFFFF);
                }
            }

            // 激光切割扫描线动画
            if (replaceAnimTick > 0 && idx == pendingTargetIdx && replaceAnimTick >= 4 && replaceAnimTick <= 12) {
                int laserX = sx + ((replaceAnimTick - 4) * segW) / 8;
                gg.fill(laserX, hy + 2, Math.min(sx + segW - 1, laserX + 2), hy + HELIX_H - 2, 0xEE80FFFF);
                gg.fill(sx + 1, cy - 1, sx + segW - 2, cy + 1, 0x8852FFCC);
            }
        }
    }

    private void renderZoomFocusPanel(GuiGraphics gg, int x, int y, int mouseX, int mouseY, List<ResourceLocation> genesA) {
        int zx = x + ZOOM_X;
        int zy = y + ZOOM_Y;

        if (selectedIndex < 0 || selectedIndex >= genesA.size()) {
            Component hint = menu.getSampleA().isEmpty()
                    ? Component.translatable("gui.fib_mod.splicer.put_sample_short")
                    : Component.translatable("gui.fib_mod.splicer.need_sequence_short");
            gg.drawCenteredString(this.font, hint, zx + ZOOM_W / 2, zy + 15, 0xFF6B9BB5);
            return;
        }

        ResourceLocation selId = genesA.get(selectedIndex);
        GeneDefinition def = GeneRegistry.get(selId);
        int col = geneColor(selId);

        // 顶部连接线（从放大框指向底部选中段）
        int visIdx = selectedIndex - scrollOffset;
        if (visIdx >= 0 && visIdx < VISIBLE_SEGMENTS) {
            int segCenterX = x + SEG_AREA_X + visIdx * (SEG_AREA_W / VISIBLE_SEGMENTS) + 12;
            gg.fill(segCenterX, zy + ZOOM_H + 1, segCenterX + 1, y + HELIX_Y, 0xAA6CE8FF);
        }

        // 放大区左侧：2x 放大的横向片段双螺旋预览
        double phase = System.currentTimeMillis() / 360.0D;
        int miniCy = zy + 24;
        for (int dx = 4; dx < 56; dx += 3) {
            double ang = phase + dx * 0.19D;
            int y1 = miniCy + (int) Math.round(Math.sin(ang) * 7.0D);
            int y2 = miniCy - (int) Math.round(Math.sin(ang) * 7.0D);
            int topY = Math.min(y1, y2);
            int botY = Math.max(y1, y2);
            if (dx % 6 == 4 && botY - topY > 2) {
                gg.fill(zx + dx + 1, topY + 1, zx + dx + 2, botY, (col & 0x00FFFFFF) | 0x99000000);
            }
            gg.fill(zx + dx, y1, zx + dx + 2, y1 + 2, col);
            gg.fill(zx + dx, y2, zx + dx + 2, y2 + 2, (col & 0x00FFFFFF) | 0xAA000000);
        }

        // 替换时的全息脉冲闪光
        if (replaceAnimTick > 0) {
            int alpha = replaceAnimTick <= 8 ? (replaceAnimTick * 24) : ((REPLACE_ANIM_DURATION - replaceAnimTick) * 24);
            int flash = (Mth.clamp(alpha, 0, 180) << 24) | 0x64FFFF;
            gg.fill(zx + 1, zy + 1, zx + ZOOM_W - 1, zy + ZOOM_H - 1, flash);
        }

        // 右下 CUT 精准剪切按钮
        boolean canCut = replaceAnimTick == 0 && menu.getEnergy() >= GeneSplicerBlockEntity.INTERACTIVE_CUT_ENERGY;
        boolean hoverCut = GeneGuiRenderer.isInside(mouseX, mouseY, x + CUT_BTN_X, y + CUT_BTN_Y, CUT_BTN_W, CUT_BTN_H);
        GeneGuiRenderer.drawSciFiButton(gg, this.font, x + CUT_BTN_X, y + CUT_BTN_Y, CUT_BTN_W, CUT_BTN_H,
                Component.translatable("gui.fib_mod.splicer.cut"), canCut, hoverCut && canCut, 0xFFFF6B6B);

        // 选中基因名称（顶部居中截断）
        String name = def != null ? def.getDisplayName().getString() : selId.getPath();
        if (this.font.width(name) > ZOOM_W - 8) {
            name = this.font.plainSubstrByWidth(name, ZOOM_W - 14) + "…";
        }
        gg.drawString(this.font, name, zx + 4, zy + 4, col, false);
    }

    @Override
    protected void renderLabels(GuiGraphics gg, int mouseX, int mouseY) {
        gg.drawString(this.font, this.title, 8, 5, GeneGuiRenderer.COL_TEXT_TITLE, false);
        gg.drawString(this.font, this.playerInventoryTitle, 8, this.inventoryLabelY, GeneGuiRenderer.COL_TEXT_SUB, false);
    }

    @Override
    public boolean mouseClicked(double mouseX, double mouseY, int button) {
        if (button == 0) {
            int x = this.leftPos;
            int y = this.topPos;
            int mx = (int) mouseX;
            int my = (int) mouseY;
            List<ResourceLocation> genesA = getGenesA();

            // 1. 滚动箭头 < / >
            int hx = x + HELIX_X;
            int hy = y + HELIX_Y;
            if (GeneGuiRenderer.isInside(mx, my, hx + 1, hy + 2, ARROW_W, HELIX_H - 4) && scrollOffset > 0) {
                scrollOffset--;
                playUiClick(1.1F);
                return true;
            }
            if (GeneGuiRenderer.isInside(mx, my, hx + HELIX_W - ARROW_W - 1, hy + 2, ARROW_W, HELIX_H - 4)
                    && genesA.size() > scrollOffset + VISIBLE_SEGMENTS) {
                scrollOffset++;
                playUiClick(1.1F);
                return true;
            }

            // 2. 点击横向 DNA 片段进行放大聚焦
            if (!genesA.isEmpty()) {
                int segW = SEG_AREA_W / VISIBLE_SEGMENTS;
                int count = Math.min(VISIBLE_SEGMENTS, genesA.size() - scrollOffset);
                for (int vis = 0; vis < count; vis++) {
                    int sx = x + SEG_AREA_X + vis * segW;
                    if (GeneGuiRenderer.isInside(mx, my, sx, hy + 1, segW - 1, HELIX_H - 2)) {
                        selectedIndex = scrollOffset + vis;
                        playUiClick(1.25F);
                        return true;
                    }
                }
            }

            // 3. 点击放大框内 CUT 按钮
            if (selectedIndex >= 0 && selectedIndex < genesA.size()
                    && replaceAnimTick == 0
                    && menu.getEnergy() >= GeneSplicerBlockEntity.INTERACTIVE_CUT_ENERGY
                    && GeneGuiRenderer.isInside(mx, my, x + CUT_BTN_X, y + CUT_BTN_Y, CUT_BTN_W, CUT_BTN_H)) {
                ModMessages.sendToServer(new GeneMachineActionPacket(
                        menu.blockEntity.getBlockPos(),
                        GeneMachineActionPacket.ACTION_SPLICER_CUT_NODE,
                        selectedIndex));
                playUiClick(0.9F);
                return true;
            }

            // 4. 点击右侧 REPLACE 按钮触发激光替换动画
            if (canReplaceSelected(genesA)
                    && GeneGuiRenderer.isInside(mx, my, x + REPLACE_BTN_X, y + REPLACE_BTN_Y, REPLACE_BTN_W, REPLACE_BTN_H)) {
                pendingTargetIdx = selectedIndex;
                pendingDonorIdx = 0;
                packetSentForAnim = false;
                replaceAnimTick = 1;
                playUiClick(1.45F);
                return true;
            }

            // 5. 自动模式切换按钮
            if (GeneGuiRenderer.isInside(mx, my, x + MODE_PURGE_X, y + MODE_PURGE_Y, MODE_BTN_W, MODE_BTN_H)) {
                ModMessages.sendToServer(new GeneMachineActionPacket(
                        menu.blockEntity.getBlockPos(), GeneMachineActionPacket.ACTION_SPLICER_PURGE));
                playUiClick(1.0F);
                return true;
            }
            if (GeneGuiRenderer.isInside(mx, my, x + MODE_DISSECT_X, y + MODE_DISSECT_Y, MODE_BTN_W, MODE_BTN_H)) {
                ModMessages.sendToServer(new GeneMachineActionPacket(
                        menu.blockEntity.getBlockPos(), GeneMachineActionPacket.ACTION_SPLICER_DISSECT));
                playUiClick(1.0F);
                return true;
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
        if (GeneGuiRenderer.isInside(mouseX, mouseY, x + 6, y + 20, 7, 94)) {
            gg.renderTooltip(this.font, Component.literal(menu.getEnergy() + " / " + menu.getMaxEnergy() + " FE"), mouseX, mouseY);
        }
    }
}
