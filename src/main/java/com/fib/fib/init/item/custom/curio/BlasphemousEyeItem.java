package com.fib.fib.init.item.custom.curio;

import com.fib.fib.compat.enigmaticeye.BlasphemousEyeEvents;
import com.google.common.collect.HashMultimap;
import com.google.common.collect.Multimap;
import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.attributes.Attribute;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Rarity;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.level.Level;
import net.minecraftforge.common.ForgeMod;
import net.minecraftforge.registries.ForgeRegistries;
import org.jetbrains.annotations.Nullable;
import top.theillusivec4.curios.api.CuriosApi;
import top.theillusivec4.curios.api.SlotContext;
import top.theillusivec4.curios.api.type.capability.ICurioItem;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * 亵渎之眼（莫测之眼终局异变体）。
 * <ul>
 *   <li>完整保留莫测之眼加成：Curios {@code charm} 槽位、+1 {@code charm} 槽位、+3.0 方块触及距离、全套旁白语录；</li>
 *   <li>附加 Spore 灾厄合成全部 7 项属性 +1.0（供 Apothic 面板与后续 {@code lsobodymod} 真菌器官读取）；</li>
 *   <li>佩戴后自动附魔绑定诅咒；获得或佩戴终末之环（{@code goety_revelation:halo_of_the_end}）或达成终末神明进度后可无视绑定诅咒摘下；</li>
 *   <li>致命伤免死并强制拖拽至猩红肉渊（{@code fib_dimensions:flesh_wasteland_deep}，若维度不存在则回退至出生点）；</li>
 *   <li>佩戴时于角色脑后渲染克系古神风格悬浮光晕。</li>
 * </ul>
 */
public class BlasphemousEyeItem extends Item implements ICurioItem {

    private static final UUID CHARM_SLOT_UUID =
            UUID.fromString("a6c1d84e-2b91-4d70-9c3a-41e7f80b1001");
    private static final UUID BLOCK_REACH_UUID =
            UUID.fromString("a6c1d84e-2b91-4d70-9c3a-41e7f80b1002");

    private static final Map<ResourceLocation, UUID> SPORE_TRAIT_MODIFIERS = new LinkedHashMap<>();

    static {
        SPORE_TRAIT_MODIFIERS.put(new ResourceLocation("spore", "ballistic"),
                UUID.fromString("a6c1d84e-2b91-4d70-9c3a-41e7f80b1011"));
        SPORE_TRAIT_MODIFIERS.put(new ResourceLocation("spore", "toxicity"),
                UUID.fromString("a6c1d84e-2b91-4d70-9c3a-41e7f80b1012"));
        SPORE_TRAIT_MODIFIERS.put(new ResourceLocation("spore", "laceration"),
                UUID.fromString("a6c1d84e-2b91-4d70-9c3a-41e7f80b1013"));
        SPORE_TRAIT_MODIFIERS.put(new ResourceLocation("spore", "corrosives"),
                UUID.fromString("a6c1d84e-2b91-4d70-9c3a-41e7f80b1014"));
        SPORE_TRAIT_MODIFIERS.put(new ResourceLocation("spore", "grinding"),
                UUID.fromString("a6c1d84e-2b91-4d70-9c3a-41e7f80b1015"));
        SPORE_TRAIT_MODIFIERS.put(new ResourceLocation("spore", "localization"),
                UUID.fromString("a6c1d84e-2b91-4d70-9c3a-41e7f80b1016"));
        SPORE_TRAIT_MODIFIERS.put(new ResourceLocation("spore", "rejuvenation"),
                UUID.fromString("a6c1d84e-2b91-4d70-9c3a-41e7f80b1017"));
    }

    public BlasphemousEyeItem() {
        super(new Item.Properties().stacksTo(1).fireResistant().rarity(Rarity.EPIC));
    }

    @Override
    public boolean canEquip(SlotContext slotContext, ItemStack stack) {
        LivingEntity entity = slotContext.entity();
        if (entity == null) {
            return true;
        }
        return CuriosApi.getCuriosInventory(entity)
                .map(inv -> inv.findCurios(s -> s.getItem() instanceof BlasphemousEyeItem).isEmpty())
                .orElse(true);
    }

    @Override
    public boolean canEquipFromUse(SlotContext slotContext, ItemStack stack) {
        return canEquip(slotContext, stack);
    }

    @Override
    public boolean canUnequip(SlotContext slotContext, ItemStack stack) {
        LivingEntity entity = slotContext.entity();
        if (entity instanceof Player player && player.isCreative()) {
            return true;
        }
        if (entity != null && BlasphemousEyeEvents.canBypassBinding(entity)) {
            return true;
        }
        return ICurioItem.super.canUnequip(slotContext, stack);
    }

    @Override
    public Multimap<Attribute, AttributeModifier> getAttributeModifiers(
            SlotContext slotContext, UUID uuid, ItemStack stack) {
        Multimap<Attribute, AttributeModifier> modifiers = HashMultimap.create();

        // 保留莫测之眼原版加成：+1 charm 槽位、+3.0 方块触及距离
        CuriosApi.addSlotModifier(
                modifiers,
                "charm",
                CHARM_SLOT_UUID,
                1.0D,
                AttributeModifier.Operation.ADDITION
        );

        Attribute blockReach = ForgeMod.BLOCK_REACH.get();
        if (blockReach != null) {
            modifiers.put(blockReach, new AttributeModifier(
                    BLOCK_REACH_UUID,
                    "Blasphemous Eye Reach",
                    3.0D,
                    AttributeModifier.Operation.ADDITION
            ));
        }

        // 附加 Spore 灾厄合成全部 7 项属性 +1.0（零编译期依赖，动态查表）
        for (Map.Entry<ResourceLocation, UUID> entry : SPORE_TRAIT_MODIFIERS.entrySet()) {
            Attribute attr = ForgeRegistries.ATTRIBUTES.getValue(entry.getKey());
            if (attr != null) {
                modifiers.put(attr, new AttributeModifier(
                        entry.getValue(),
                        "Blasphemous Eye Spore Trait (" + entry.getKey().getPath() + ")",
                        1.0D,
                        AttributeModifier.Operation.ADDITION
                ));
            }
        }

        return modifiers;
    }

    @Override
    public void appendHoverText(ItemStack stack, @Nullable Level level, List<Component> tooltip, TooltipFlag flag) {
        tooltip.add(Component.translatable("tooltip.fib_mod.blasphemous_eye.lore")
                .withStyle(ChatFormatting.DARK_RED, ChatFormatting.ITALIC));
        tooltip.add(Component.translatable("tooltip.fib_mod.blasphemous_eye.traits")
                .withStyle(ChatFormatting.DARK_PURPLE));
        tooltip.add(Component.translatable("tooltip.fib_mod.blasphemous_eye.death_save")
                .withStyle(ChatFormatting.RED));
        tooltip.add(Component.translatable("tooltip.fib_mod.blasphemous_eye.unbind_hint")
                .withStyle(ChatFormatting.GOLD));
        super.appendHoverText(stack, level, tooltip, flag);
    }
}
