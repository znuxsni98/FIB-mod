package com.fib.fib.fungified;

import com.fib.fib.fungified.capability.FungifiedDataProvider;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.effect.MobEffect;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.item.ItemStack;
import net.minecraftforge.registries.ForgeRegistries;
import top.theillusivec4.curios.api.CuriosApi;
import top.theillusivec4.curios.api.type.inventory.IDynamicStackHandler;

import java.util.Map;

/**
 * 完整承接原 KubeJS food_eaten.js：
 * 1. 20 种真菌/生质/营养食物的生物质与进化度增量表
 * 2. 佩戴 blood 血液饰品槽进食后触发 spore:symbiosis（共生）效果
 */
public final class FungifiedFoodTable {

    public record FoodGain(int biomass, int evolution) {}

    private static final ResourceLocation FIB_LOGO_ID = new ResourceLocation("fib", "fib_logo");
    private static final ResourceLocation SYMBIOSIS_ID = new ResourceLocation("spore", "symbiosis");

    private static final Map<ResourceLocation, FoodGain> FOOD_GAINS = Map.ofEntries(
            // 腐生质 / 营养膏
            Map.entry(new ResourceLocation("spore", "biomass"), new FoodGain(1, 0)),
            Map.entry(new ResourceLocation("biomancy", "nutrient_paste"), new FoodGain(1, 0)),
            // 营养瓶 / 营养棒 / 浓缩腐生质
            Map.entry(new ResourceLocation("biofactory", "nutrients_fluid_bottle"), new FoodGain(10, 0)),
            Map.entry(new ResourceLocation("biomancy", "nutrient_bar"), new FoodGain(10, 0)),
            Map.entry(new ResourceLocation("fib", "concentrated_biomass"), new FoodGain(100, 0)),
            Map.entry(FIB_LOGO_ID, new FoodGain(10, 0)),
            // 初级血肉料理 (+5 生物质, +3 进化度)
            Map.entry(new ResourceLocation("spore", "sausage"), new FoodGain(5, 3)),
            Map.entry(new ResourceLocation("spore", "heart_kebab"), new FoodGain(5, 3)),
            Map.entry(new ResourceLocation("spore", "roasted_heart_kebab"), new FoodGain(5, 3)),
            Map.entry(new ResourceLocation("spore", "tendon_gum"), new FoodGain(5, 3)),
            Map.entry(new ResourceLocation("spore", "fleshy_ribs"), new FoodGain(5, 3)),
            Map.entry(new ResourceLocation("spore", "fiber_stew"), new FoodGain(5, 3)),
            // 中级真菌料理 (+10 生物质, +10 进化度)
            Map.entry(new ResourceLocation("spore", "organoid_soup"), new FoodGain(10, 10)),
            Map.entry(new ResourceLocation("spore", "fungal_sauce"), new FoodGain(10, 10)),
            Map.entry(new ResourceLocation("spore", "meaty_icecream"), new FoodGain(10, 10)),
            Map.entry(new ResourceLocation("spore", "slice_of_heartpie"), new FoodGain(10, 10)),
            // 高级料理
            Map.entry(new ResourceLocation("spore", "fungal_burger"), new FoodGain(100, 50)),
            Map.entry(new ResourceLocation("spore", "stuffed_abomination"), new FoodGain(500, 100)),
            Map.entry(new ResourceLocation("spore", "eldritch_sushi"), new FoodGain(500, 100)),
            Map.entry(new ResourceLocation("spore", "amalgamated_roast"), new FoodGain(500, 100))
    );

    private FungifiedFoodTable() {}

    public static void handleFoodFinished(ServerPlayer player, ItemStack stack) {
        if (stack.isEmpty()) return;
        ResourceLocation itemId = ForgeRegistries.ITEMS.getKey(stack.getItem());
        if (itemId == null) return;

        // 看板娘彩蛋消息保留
        if (FIB_LOGO_ID.equals(itemId)) {
            player.sendSystemMessage(Component.translatable("item.fib.fib_logo.message"));
        }

        FungifiedDataProvider.get(player).ifPresent(data -> {
            if (data.getStage() <= 0) return;

            // 1. 血液槽共生效果（原 food_eaten.js 顶部逻辑）
            if (stack.isEdible()) {
                int bloodCount = countEquippedCurios(player, "blood");
                if (bloodCount > 0) {
                    MobEffect symbiosis = ForgeRegistries.MOB_EFFECTS.getValue(SYMBIOSIS_ID);
                    if (symbiosis != null) {
                        int amp = Math.min(3, bloodCount) - 1;
                        player.addEffect(new MobEffectInstance(symbiosis, 5 * 60 * 20, Math.max(0, amp)));
                    }
                }
            }

            // 2. 食物生物质与进化度增量
            FoodGain gain = FOOD_GAINS.get(itemId);
            if (gain != null) {
                if (gain.biomass() > 0) {
                    FungifiedManager.addBiomass(player, gain.biomass());
                }
                if (gain.evolution() > 0) {
                    FungifiedManager.addEvolution(player, gain.evolution());
                }
            }
        });
    }

    private static int countEquippedCurios(ServerPlayer player, String slotId) {
        try {
            return CuriosApi.getCuriosInventory(player)
                    .map(inv -> inv.getStacksHandler(slotId).map(handler -> {
                        IDynamicStackHandler stacks = handler.getStacks();
                        int count = 0;
                        for (int i = 0; i < stacks.getSlots(); i++) {
                            if (!stacks.getStackInSlot(i).isEmpty()) count++;
                        }
                        return count;
                    }).orElse(0))
                    .orElse(0);
        } catch (Throwable ignored) {
            return 0;
        }
    }
}
