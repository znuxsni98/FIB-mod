package com.fib.fib.init.item.custom.curio;

import com.google.common.collect.HashMultimap;
import com.google.common.collect.Multimap;
import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.attributes.Attribute;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Rarity;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.level.Level;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.extensions.common.IClientItemExtensions;
import net.minecraftforge.fml.DistExecutor;
import org.jetbrains.annotations.Nullable;
import software.bernie.geckolib.animatable.GeoItem;
import software.bernie.geckolib.core.animatable.instance.AnimatableInstanceCache;
import software.bernie.geckolib.core.animation.AnimatableManager;
import software.bernie.geckolib.core.animation.AnimationController;
import software.bernie.geckolib.core.animation.RawAnimation;
import software.bernie.geckolib.core.object.PlayState;
import software.bernie.geckolib.util.GeckoLibUtil;
import top.theillusivec4.curios.api.CuriosApi;
import top.theillusivec4.curios.api.SlotContext;
import top.theillusivec4.curios.api.type.capability.ICurioItem;

import java.util.List;
import java.util.UUID;
import java.util.function.Consumer;

/**
 * 活体血清束带（生化血肉风腰带饰品）
 * - 佩戴于 Curios belt 槽位，提供 +4 血液槽（blood）
 * - 使用固定 UUID + canEquip 双重限制，即使整合包有 2 个 belt 槽也绝对不可叠加
 * - 使用 GeckoLib 4 驱动腰部 3D 活体血肉与血清管模型及脉动动画
 */
public class FleshSerumBeltItem extends Item implements ICurioItem, GeoItem {

    // 固定 UUID：确保无论佩戴多少个，属性修饰器层面也绝不会叠加超过 +4 格
    private static final UUID BLOOD_SLOT_MODIFIER_UUID =
            UUID.fromString("7e4f8c2a-91d3-4b5e-a602-5f8b3c1d9e40");
    private static final double BONUS_BLOOD_SLOTS = 4.0D;

    private static final RawAnimation IDLE_ANIM =
            RawAnimation.begin().thenLoop("animation.flesh_serum_belt.idle");

    private final AnimatableInstanceCache cache = GeckoLibUtil.createInstanceCache(this);

    public FleshSerumBeltItem() {
        super(new Item.Properties().stacksTo(1).rarity(Rarity.RARE));
    }

    @Override
    public boolean canEquip(SlotContext slotContext, ItemStack stack) {
        LivingEntity entity = slotContext.entity();
        if (entity == null) {
            return true;
        }
        // 禁止同槽/多腰带槽重复装备第二条活体血清束带
        return CuriosApi.getCuriosInventory(entity)
                .map(inv -> inv.findCurios(s -> s.getItem() instanceof FleshSerumBeltItem).isEmpty())
                .orElse(true);
    }

    @Override
    public boolean canEquipFromUse(SlotContext slotContext, ItemStack stack) {
        return canEquip(slotContext, stack);
    }

    @Override
    public Multimap<Attribute, AttributeModifier> getAttributeModifiers(
            SlotContext slotContext, UUID uuid, ItemStack stack) {
        Multimap<Attribute, AttributeModifier> modifiers = HashMultimap.create();
        CuriosApi.addSlotModifier(
                modifiers,
                "blood",
                BLOOD_SLOT_MODIFIER_UUID,
                BONUS_BLOOD_SLOTS,
                AttributeModifier.Operation.ADDITION
        );
        return modifiers;
    }

    @Override
    public void appendHoverText(ItemStack stack, @Nullable Level level, List<Component> tooltip, TooltipFlag flag) {
        tooltip.add(Component.translatable("item.fib_mod.flesh_serum_belt.desc1")
                .withStyle(ChatFormatting.DARK_RED));
        tooltip.add(Component.translatable("item.fib_mod.flesh_serum_belt.desc2")
                .withStyle(ChatFormatting.GRAY));
        super.appendHoverText(stack, level, tooltip, flag);
    }

    @Override
    public void registerControllers(AnimatableManager.ControllerRegistrar controllers) {
        controllers.add(new AnimationController<>(this, "idle_controller", 0, state -> {
            state.getController().setAnimation(IDLE_ANIM);
            return PlayState.CONTINUE;
        }));
    }

    @Override
    public AnimatableInstanceCache getAnimatableInstanceCache() {
        return this.cache;
    }

    @Override
    public void initializeClient(Consumer<IClientItemExtensions> consumer) {
        DistExecutor.unsafeRunWhenOn(Dist.CLIENT, () -> () ->
                consumer.accept(com.fib.fib.client.render.item.FleshSerumBeltItemRenderer.createClientExtensions()));
    }
}
