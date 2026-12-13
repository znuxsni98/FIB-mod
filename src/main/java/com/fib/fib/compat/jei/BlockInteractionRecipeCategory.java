package com.fib.fib.compat.jei;

import com.fib.fib.interaction.BlockInteractionRule;
import mezz.jei.api.gui.builder.IRecipeLayoutBuilder;
import mezz.jei.api.gui.drawable.IDrawable;
import mezz.jei.api.gui.ingredient.IRecipeSlotsView;
import mezz.jei.api.helpers.IGuiHelper;
import mezz.jei.api.recipe.IFocusGroup;
import mezz.jei.api.recipe.RecipeType;
import mezz.jei.api.recipe.category.IRecipeCategory;
import net.minecraft.ChatFormatting;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Block;
import net.minecraftforge.registries.ForgeRegistries;

import java.util.ArrayList;
import java.util.List;

/**
 * 数据驱动方块交互的 JEI 展示分类页。
 *
 * <pre>
 *   [目标方块] + [交互工具]  →→→  [产物预览 1..4] (+ [替换方块])
 *   耗时 / 成功率 / 潜行与空容器提示
 * </pre>
 */
public class BlockInteractionRecipeCategory implements IRecipeCategory<BlockInteractionRule> {

    private static final int WIDTH = 158;
    private static final int HEIGHT = 64;
    private static final int TEXT_COLOR = 0xFF404040;

    private final IDrawable background;
    private final IDrawable icon;
    private final IDrawable arrow;
    private final IDrawable plus;
    private final Component title;

    public BlockInteractionRecipeCategory(IGuiHelper guiHelper) {
        this.background = guiHelper.createBlankDrawable(WIDTH, HEIGHT);
        this.icon = guiHelper.createDrawableItemLike(Items.SHEARS);
        this.arrow = guiHelper.getRecipeArrow();
        this.plus = guiHelper.getRecipePlusSign();
        this.title = Component.translatable("fib_mod.jei.block_interaction.title");
    }

    @Override
    public RecipeType<BlockInteractionRule> getRecipeType() {
        return ModJeiPlugin.BLOCK_INTERACTION_TYPE;
    }

    @Override
    public Component getTitle() {
        return title;
    }

    @Override
    public IDrawable getBackground() {
        return background;
    }

    @Override
    public IDrawable getIcon() {
        return icon;
    }

    @Override
    public void setRecipe(IRecipeLayoutBuilder builder, BlockInteractionRule rule, IFocusGroup focuses) {
        // 1. 目标方块输入槽
        List<ItemStack> blockStacks = new ArrayList<>();
        for (Block block : rule.resolveTargetBlocks()) {
            Item item = block.asItem();
            if (item != Items.AIR) {
                blockStacks.add(new ItemStack(item));
            }
        }
        if (!blockStacks.isEmpty()) {
            builder.addInputSlot(4, 6)
                    .setStandardSlotBackground()
                    .addItemStacks(blockStacks);
        }

        // 2. 工具输入槽
        List<ItemStack> toolStacks = rule.resolveToolStacks();
        if (!toolStacks.isEmpty()) {
            builder.addInputSlot(34, 6)
                    .setStandardSlotBackground()
                    .addItemStacks(toolStacks);
        }

        // 3. 产物预览槽（最多展示 4 格，或包含替换后方块）
        List<ItemStack> outputs = new ArrayList<>();
        for (ResourceLocation loc : rule.jeiPreviewItems) {
            if (ForgeRegistries.ITEMS.containsKey(loc)) {
                Item item = ForgeRegistries.ITEMS.getValue(loc);
                if (item != null && item != Items.AIR) {
                    outputs.add(new ItemStack(item));
                }
            }
        }
        if (rule.resultAction == BlockInteractionRule.BlockAction.REPLACE && rule.replaceWith != null
                && ForgeRegistries.BLOCKS.containsKey(rule.replaceWith)) {
            Block rep = ForgeRegistries.BLOCKS.getValue(rule.replaceWith);
            if (rep != null && rep.asItem() != Items.AIR) {
                outputs.add(new ItemStack(rep.asItem()));
            }
        }

        int maxSlots = Math.min(4, outputs.size());
        for (int i = 0; i < maxSlots; i++) {
            int ox = 82 + (i * 18);
            builder.addOutputSlot(ox, 6)
                    .setOutputSlotBackground()
                    .addItemStack(outputs.get(i));
        }
    }

    @Override
    public void draw(BlockInteractionRule rule, IRecipeSlotsView slots,
                     GuiGraphics graphics, double mouseX, double mouseY) {
        plus.draw(graphics, 21, 7);
        arrow.draw(graphics, 55, 7);

        Font font = Minecraft.getInstance().font;
        float seconds = rule.durationTicks / 20.0F;
        int pct = Math.round(rule.successChance * 100.0F);

        // 第一行：动作名 + 耗时 + 成功率
        Component line1 = Component.translatable(rule.actionLabel)
                .append(Component.literal(String.format(" · %.1fs · %d%%", seconds, pct)));
        graphics.drawString(font, line1, 4, 29, TEXT_COLOR, false);

        // 第二行：条件徽标（潜行 / 需清空 / 消耗容器 / 替换方块）
        StringBuilder hints = new StringBuilder();
        if (rule.requireSneak) hints.append("[潜行] ");
        if (rule.onlyIfEmpty) hints.append("[需空容器] ");
        if (rule.consumeItem) hints.append("[消耗工具] ");
        if (rule.matchAnyItem && rule.toolTag == null && rule.toolItems.isEmpty()) hints.append("[徒手/任意] ");
        if (rule.resultAction == BlockInteractionRule.BlockAction.REPLACE) hints.append("[保留壳体] ");

        if (!hints.isEmpty()) {
            graphics.drawString(font,
                    Component.literal(hints.toString().trim()).withStyle(ChatFormatting.DARK_AQUA),
                    4, 41, TEXT_COLOR, false);
        }

        if (rule.failDamage > 0.0F || !rule.failEffects.isEmpty()) {
            graphics.drawString(font,
                    Component.translatable("fib_mod.jei.block_interaction.risk").withStyle(ChatFormatting.DARK_RED),
                    4, 52, TEXT_COLOR, false);
        }
    }
}
