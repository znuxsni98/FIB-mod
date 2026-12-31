package com.fib.fib.client.render.item;

import com.fib.fib.client.render.entity.LandmineRenderer;
import com.fib.fib.init.item.custom.LandmineItem;
import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.BlockEntityWithoutLevelRenderer;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.world.item.ItemDisplayContext;
import net.minecraft.world.item.ItemStack;

/**
 * 地雷物品自定义 3D 渲染器：直接复用 {@link LandmineRenderer#renderMineModel}，
 * 保证物品栏、手持、掉落物与世界内实体的几何模型与平滑纹理完全一致。
 */
public class LandmineItemRenderer extends BlockEntityWithoutLevelRenderer {

    private static LandmineItemRenderer instance;

    public LandmineItemRenderer() {
        super(Minecraft.getInstance().getBlockEntityRenderDispatcher(),
                Minecraft.getInstance().getEntityModels());
    }

    public static LandmineItemRenderer getInstance() {
        if (instance == null) {
            instance = new LandmineItemRenderer();
        }
        return instance;
    }

    @Override
    public void renderByItem(ItemStack stack, ItemDisplayContext displayContext, PoseStack poseStack,
                             MultiBufferSource buffer, int packedLight, int packedOverlay) {
        int kind = 1;
        if (stack.getItem() instanceof LandmineItem mineItem) {
            kind = mineItem.getMineKindId();
        }

        poseStack.pushPose();
        // 将模型居中放置在物品渲染空间 (0.5, y, 0.5)
        float yOffset = kind == 2 ? 0.16F : 0.34F;
        float scale = switch (kind) {
            case 0 -> 1.15F; // 反坦克地雷
            case 2 -> 1.35F; // 跳雷
            case 3 -> 1.35F; // 冰冻地雷
            default -> 1.45F; // 标准地雷
        };
        poseStack.translate(0.5F, yOffset, 0.5F);
        poseStack.scale(scale, scale, scale);

        LandmineRenderer.renderMineModel(kind, poseStack, buffer, packedLight, packedOverlay);
        poseStack.popPose();
    }
}
