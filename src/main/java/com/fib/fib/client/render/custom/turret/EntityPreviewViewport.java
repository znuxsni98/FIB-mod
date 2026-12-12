package com.fib.fib.client.render.custom.turret;

import com.mojang.blaze3d.platform.Lighting;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.math.Axis;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.renderer.entity.EntityRenderDispatcher;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import org.joml.Quaternionf;

/**
 * 自适应归一化 3D 实体模型视口（v3）。
 *
 * <p>核心防呆：根据实体的真实包围盒 ({@code bbWidth × bbHeight}) 自动计算归一化缩放倍率
 * {@code clamp(min(boxW / bbW, boxH / bbH) * 0.72, 0.15, 2.40)}，既防止大型灾厄 Boss 溢出遮挡 UI，
 * 也防止蝙蝠、蠹虫等微型实体缩成一粒像素看不清。同时开启 {@code enableScissor} 严格裁剪边界，
 * 并支持鼠标左键拖拽 360° 自由旋转。</p>
 */
public final class EntityPreviewViewport {

    private float yawDeg = 25.0f;
    private float pitchDeg = 8.0f;
    private boolean dragging = false;

    public boolean mouseClicked(double mx, double my, int button, int x, int y, int w, int h) {
        if (button == 0 && mx >= x && mx < x + w && my >= y && my < y + h) {
            this.dragging = true;
            return true;
        }
        return false;
    }

    public boolean mouseDragged(double dragX, double dragY, int button) {
        if (button == 0 && this.dragging) {
            this.yawDeg = (this.yawDeg + (float) dragX * 1.4f) % 360.0f;
            this.pitchDeg = Mth.clamp(this.pitchDeg + (float) dragY * 0.8f, -35.0f, 35.0f);
            return true;
        }
        return false;
    }

    public void mouseReleased() {
        this.dragging = false;
    }

    public void render(GuiGraphics g, Entity entity, int x, int y, int w, int h, float partialTick) {
        // 深色展台边框与四角取景框
        g.fill(x, y, x + w, y + h, 0xFF141820);
        g.renderOutline(x, y, w, h, 0xFF334155);

        if (!this.dragging) {
            this.yawDeg = (this.yawDeg + 0.55f) % 360.0f;
        }

        float bbW = Math.max(0.30f, entity.getBbWidth());
        float bbH = Math.max(0.30f, entity.getBbHeight());
        float maxDim = Math.max(bbW, bbH);
        // 大体型模组生物（如灾厄 Boss）的模型翼展/肢体常超出碰撞箱 1.4~1.8 倍，按体型收敛安全边距
        float marginFactor = maxDim > 3.5f ? 0.68f : (maxDim > 2.2f ? 0.78f : 0.92f);
        float unitScale = Math.min((w * 0.54f) / bbW, (h * 0.64f) / bbH) * marginFactor;
        float finalPixelScale = Mth.clamp(unitScale, 2.0f, Math.min(w, h) * 0.65f);
        float normFactor = Mth.clamp(finalPixelScale / 30.0f, 0.08f, 2.40f);
        int baseY = Mth.clamp(y + (int) (h * 0.52f + bbH * finalPixelScale * 0.45f), y + 18, y + h - 10);

        g.flush();
        g.enableScissor(x + 1, y + 1, x + w - 1, y + h - 1);
        renderEntityNormalized(g, entity, x + w / 2, baseY, finalPixelScale, this.yawDeg, this.pitchDeg);
        g.disableScissor();

        // 角落遥测标签
        var font = Minecraft.getInstance().font;
        g.drawString(font, String.format("缩放 ×%.2f", normFactor), x + 4, y + 4, 0xFF22D3EE, false);
        String sizeStr = String.format("%.1f×%.1fm", bbW, bbH);
        g.drawString(font, sizeStr, x + 4, y + h - 11, 0xFF94A3B8, false);
    }

    private static void renderEntityNormalized(GuiGraphics g, Entity entity, int cx, int baseY,
                                               float scale, float yawDeg, float pitchDeg) {
        var pose = g.pose();
        pose.pushPose();
        pose.translate(cx, baseY, 150.0f);
        pose.scale(scale, scale, -scale);

        Quaternionf rotZ = Axis.ZP.rotationDegrees(180.0f);
        Quaternionf rotX = Axis.XP.rotationDegrees(pitchDeg);
        Quaternionf rotY = Axis.YP.rotationDegrees(yawDeg);
        rotZ.mul(rotX);
        rotZ.mul(rotY);
        pose.mulPose(rotZ);

        // 暂存实体朝向避免污染世界渲染
        float oldYRot = entity.getYRot();
        float oldXRot = entity.getXRot();
        float oldYBody = 0f, oldYHead = 0f, oldYHeadO = 0f;
        if (entity instanceof LivingEntity le) {
            oldYBody = le.yBodyRot;
            oldYHead = le.yHeadRot;
            oldYHeadO = le.yHeadRotO;
            le.yBodyRot = 180.0f;
            le.yHeadRot = 180.0f;
            le.yHeadRotO = 180.0f;
        }
        entity.setYRot(180.0f);
        entity.setXRot(0.0f);

        Lighting.setupForEntityInInventory();
        EntityRenderDispatcher dispatcher = Minecraft.getInstance().getEntityRenderDispatcher();
        dispatcher.setRenderShadow(false);
        RenderSystem.runAsFancy(() ->
                dispatcher.render(entity, 0.0D, 0.0D, 0.0D, 0.0f, 1.0f,
                        pose, g.bufferSource(), 0x00F000F0));
        g.flush();
        dispatcher.setRenderShadow(true);

        entity.setYRot(oldYRot);
        entity.setXRot(oldXRot);
        if (entity instanceof LivingEntity le) {
            le.yBodyRot = oldYBody;
            le.yHeadRot = oldYHead;
            le.yHeadRotO = oldYHeadO;
        }

        Lighting.setupFor3DItems();
        pose.popPose();
    }
}
