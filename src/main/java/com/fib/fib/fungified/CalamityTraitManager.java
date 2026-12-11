package com.fib.fib.fungified;

import com.fib.fib.FIBMod;
import com.fib.fib.fungified.capability.FungifiedDataProvider;
import com.fib.fib.fungified.capability.IFungifiedData;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.effect.MobEffect;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.attributes.Attribute;
import net.minecraft.world.entity.ai.attributes.AttributeInstance;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.ai.attributes.RangedAttribute;
import net.minecraft.world.entity.player.Player;
import net.minecraftforge.event.entity.EntityAttributeModificationEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.registries.ForgeRegistries;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * 基于 Spore 7 个灾厄合成配方（data/spore/recipes/*_calamity.json）的真实灾厄属性强化系统（v2）：
 * 1. 通过 EntityAttributeModificationEvent 将 Spore 原版 7 个灾厄 Attribute 挂载到 EntityType.PLAYER，
 *    使玩家在 Apothic 属性面板中可直接看到 spore:ballistic / corrosives / grinding / laceration / localization / rejuvenation / toxicity 的实时数值变化。
 * 2. 吞噬对应生物累加权重积分，按总预算 100 / 单项上限 40 动态分配上限并写入玩家身上的真实 Spore 属性。
 * 3. 读取玩家当前真实的 Spore 属性值（含其他模组/指令加成）驱动自定义玩家强化效果。
 */
public final class CalamityTraitManager {

    public static final double TOTAL_WEIGHT_BUDGET = 100.0D;
    public static final double MAX_PER_TRAIT = 40.0D;
    /** 每个 Spore 灾厄属性在满权重时写入玩家属性表的目标上限（自动夹紧不超过 RangedAttribute.getMaxValue()） */
    public static final double TARGET_ATTR_DISPLAY_CAP = 10.0D;

    public static final String BALLISTIC = "ballistic";
    public static final String CORROSIVES = "corrosives";
    public static final String GRINDING = "grinding";
    public static final String LACERATION = "laceration";
    public static final String LOCALIZATION = "localization";
    public static final String REJUVENATION = "rejuvenation";
    public static final String TOXICITY = "toxicity";

    public static final List<String> ALL_TRAITS = List.of(
            BALLISTIC, CORROSIVES, GRINDING, LACERATION, LOCALIZATION, REJUVENATION, TOXICITY
    );

    private static final Map<String, ResourceLocation> TRAIT_TO_SPORE_ATTR = new LinkedHashMap<>();
    private static final Map<String, UUID> TRAIT_TO_SPORE_UUID = new LinkedHashMap<>();

    static {
        TRAIT_TO_SPORE_ATTR.put(BALLISTIC,    new ResourceLocation("spore", "ballistic"));
        TRAIT_TO_SPORE_ATTR.put(CORROSIVES,   new ResourceLocation("spore", "corrosives"));
        TRAIT_TO_SPORE_ATTR.put(GRINDING,     new ResourceLocation("spore", "grinding"));
        TRAIT_TO_SPORE_ATTR.put(LACERATION,   new ResourceLocation("spore", "laceration"));
        TRAIT_TO_SPORE_ATTR.put(LOCALIZATION, new ResourceLocation("spore", "localization"));
        TRAIT_TO_SPORE_ATTR.put(REJUVENATION, new ResourceLocation("spore", "rejuvenation"));
        TRAIT_TO_SPORE_ATTR.put(TOXICITY,     new ResourceLocation("spore", "toxicity"));

        TRAIT_TO_SPORE_UUID.put(BALLISTIC,    UUID.fromString("a81c4f21-5b11-4d9a-9120-7c1b6a003001"));
        TRAIT_TO_SPORE_UUID.put(CORROSIVES,   UUID.fromString("a81c4f22-5b11-4d9a-9120-7c1b6a003002"));
        TRAIT_TO_SPORE_UUID.put(GRINDING,     UUID.fromString("a81c4f23-5b11-4d9a-9120-7c1b6a003003"));
        TRAIT_TO_SPORE_UUID.put(LACERATION,   UUID.fromString("a81c4f24-5b11-4d9a-9120-7c1b6a003004"));
        TRAIT_TO_SPORE_UUID.put(LOCALIZATION, UUID.fromString("a81c4f25-5b11-4d9a-9120-7c1b6a003005"));
        TRAIT_TO_SPORE_UUID.put(REJUVENATION, UUID.fromString("a81c4f26-5b11-4d9a-9120-7c1b6a003006"));
        TRAIT_TO_SPORE_UUID.put(TOXICITY,     UUID.fromString("a81c4f27-5b11-4d9a-9120-7c1b6a003007"));
    }

    private static final UUID UUID_GRINDING_SPEED = UUID.fromString("a81c4f11-5b11-4d9a-9120-7c1b6a002001");
    private static final UUID UUID_LACERATION_DMG = UUID.fromString("a81c4f12-5b11-4d9a-9120-7c1b6a002002");
    private static final UUID UUID_LOCALIZATION_MOVE = UUID.fromString("a81c4f13-5b11-4d9a-9120-7c1b6a002003");

    /** 精确对应 Spore 2.2.0j 的 7 个 *_calamity.json 生物消耗列表 */
    private static final Map<String, List<String>> MOB_TO_TRAITS = Map.ofEntries(
            Map.entry("spore:spitter", List.of(BALLISTIC, CORROSIVES)),
            Map.entry("spore:busser", List.of(BALLISTIC, TOXICITY)),
            Map.entry("spore:griefer", List.of(BALLISTIC, TOXICITY)),
            Map.entry("spore:thorn", List.of(TOXICITY)),
            Map.entry("spore:inf_vindicator", List.of(GRINDING)),
            Map.entry("spore:hvindicator", List.of(GRINDING)),
            Map.entry("spore:wendigo", List.of(GRINDING)),
            Map.entry("spore:slasher", List.of(LACERATION)),
            Map.entry("spore:lacerator", List.of(LACERATION)),
            Map.entry("spore:knight", List.of(LACERATION)),
            Map.entry("spore:braiomil", List.of(LOCALIZATION)),
            Map.entry("spore:brot", List.of(LOCALIZATION)),
            Map.entry("spore:volatile", List.of(REJUVENATION)),
            Map.entry("spore:mephitic", List.of(REJUVENATION)),
            Map.entry("spore:hevoker", List.of(REJUVENATION)),
            Map.entry("spore:inf_witch", List.of(REJUVENATION))
    );

    private CalamityTraitManager() {}

    /** 将 Spore 的 7 个灾厄属性挂载到玩家实体类型上，使属性面板和 AttributeMap 均原生可见 */
    @Mod.EventBusSubscriber(modid = FIBMod.MOD_ID, bus = Mod.EventBusSubscriber.Bus.MOD)
    public static final class AttributeAttachment {
        @SubscribeEvent
        public static void onEntityAttributeModification(EntityAttributeModificationEvent event) {
            int attached = 0;
            for (ResourceLocation attrId : TRAIT_TO_SPORE_ATTR.values()) {
                Attribute attr = ForgeRegistries.ATTRIBUTES.getValue(attrId);
                if (attr != null && !event.has(EntityType.PLAYER, attr)) {
                    event.add(EntityType.PLAYER, attr);
                    attached++;
                }
            }
            FIBMod.LOGGER.info("[FIBMod] Attached {} Spore calamity attributes to EntityType.PLAYER.", attached);
        }
    }

    @Nullable
    public static Attribute getSporeAttribute(String traitKey) {
        ResourceLocation id = TRAIT_TO_SPORE_ATTR.get(traitKey);
        return id == null ? null : ForgeRegistries.ATTRIBUTES.getValue(id);
    }

    public static double getAttributeCap(@Nullable Attribute attr) {
        if (attr instanceof RangedAttribute ranged) {
            return Math.max(1.0D, Math.min(TARGET_ATTR_DISPLAY_CAP, ranged.getMaxValue()));
        }
        return TARGET_ATTR_DISPLAY_CAP;
    }

    /** 吞噬指定 Spore 生物后，若其在灾厄合成列表中，则为对应特质累加权重积分并同步真实属性 */
    public static List<String> absorbFromMob(Player player, LivingEntity victim, int mobTier) {
        List<String> gained = new ArrayList<>();
        ResourceLocation id = ForgeRegistries.ENTITY_TYPES.getKey(victim.getType());
        if (id == null) return gained;
        List<String> traits = MOB_TO_TRAITS.get(id.toString());
        if (traits == null || traits.isEmpty()) return gained;

        int basePoints = switch (mobTier) {
            case SporeHierarchy.TIER_INFECTED -> 6;
            case SporeHierarchy.TIER_EVOLVED -> 10;
            default -> 16;
        };
        int perTrait = Math.max(3, basePoints / traits.size());

        FungifiedDataProvider.get(player).ifPresent(data -> {
            for (String trait : traits) {
                data.addTraitPoints(trait, perTrait);
                gained.add(trait);
            }
            applyTraitAttributes(player, data);
        });
        return gained;
    }

    /** 计算权重分配后的归一化强度（0.0 ~ 1.0） */
    public static double getEffectiveRatio(IFungifiedData data, String trait) {
        if (data.getStage() <= 0) return 0.0D;
        Map<String, Integer> map = data.getTraitPointsMap();
        int raw = map.getOrDefault(trait, 0);
        if (raw <= 0) return 0.0D;

        int total = 0;
        for (String key : ALL_TRAITS) {
            total += Math.max(0, map.getOrDefault(key, 0));
        }
        if (total <= 0) return 0.0D;

        double effective = total <= TOTAL_WEIGHT_BUDGET
                ? Math.min(MAX_PER_TRAIT, raw)
                : Math.min(MAX_PER_TRAIT, TOTAL_WEIGHT_BUDGET * ((double) raw / (double) total));
        return Math.max(0.0D, Math.min(1.0D, effective / MAX_PER_TRAIT));
    }

    /** 读取玩家当前真实的 Spore 属性值并归一化为 0.0 ~ 1.0 强化强度（未安装 Spore 时回退至 NBT 比例） */
    public static double getLiveTraitRatio(Player player, String traitKey) {
        Attribute sporeAttr = getSporeAttribute(traitKey);
        if (sporeAttr != null) {
            AttributeInstance inst = player.getAttribute(sporeAttr);
            if (inst != null) {
                double cap = getAttributeCap(sporeAttr);
                double val = inst.getValue() - sporeAttr.getDefaultValue();
                if (val > 0.0D) {
                    return Math.max(0.0D, Math.min(1.0D, val / cap));
                }
            }
        }
        return FungifiedDataProvider.get(player).map(d -> getEffectiveRatio(d, traitKey)).orElse(0.0D);
    }

    /** 同步 7 个真实 Spore 灾厄属性 + 对应的玩家常驻自定义属性强化 */
    public static void applyTraitAttributes(Player player, IFungifiedData data) {
        // 1. 写入 7 个真实 Spore 灾厄属性（直接在 Apothic 属性面板显示）
        for (String trait : ALL_TRAITS) {
            Attribute sporeAttr = getSporeAttribute(trait);
            UUID uuid = TRAIT_TO_SPORE_UUID.get(trait);
            if (sporeAttr == null || uuid == null) continue;
            AttributeInstance inst = player.getAttribute(sporeAttr);
            if (inst == null) continue;
            inst.removeModifier(uuid);
            double ratio = getEffectiveRatio(data, trait);
            if (ratio > 0.0001D) {
                double displayVal = Math.round(ratio * getAttributeCap(sporeAttr) * 100.0D) / 100.0D;
                inst.addPermanentModifier(new AttributeModifier(
                        uuid, "fib_spore_calamity_" + trait, displayVal, AttributeModifier.Operation.ADDITION));
            }
        }

        // 2. 依据玩家真实 Spore 属性值驱动原版常驻强化（攻速/攻击乘区/移速）
        double grindingRatio = getLiveTraitRatio(player, GRINDING);
        double lacerationRatio = getLiveTraitRatio(player, LACERATION);
        double localizationRatio = getLiveTraitRatio(player, LOCALIZATION);

        applyMulModifier(player, Attributes.ATTACK_SPEED, UUID_GRINDING_SPEED,
                "fib_calamity_grinding", grindingRatio * 0.30D);
        applyMulModifier(player, Attributes.ATTACK_DAMAGE, UUID_LACERATION_DMG,
                "fib_calamity_laceration", lacerationRatio * 0.25D);
        applyMulModifier(player, Attributes.MOVEMENT_SPEED, UUID_LOCALIZATION_MOVE,
                "fib_calamity_localization", localizationRatio * 0.25D);
    }

    /** 攻击命中时依据真实 Spore 属性结算弹道/腐蚀/剧毒三项战斗特质 */
    public static float applyCombatTraitsOnHit(Player attacker, LivingEntity victim, boolean isIndirect, float baseDamage) {
        float dmg = baseDamage;
        if (!FungifiedNeutralityManager.isFungified(attacker)) return dmg;

        if (isIndirect) {
            double ballistic = getLiveTraitRatio(attacker, BALLISTIC);
            if (ballistic > 0.0D) {
                dmg *= (float) (1.0D + 0.35D * ballistic);
            }
        }

        double corrosive = getLiveTraitRatio(attacker, CORROSIVES);
        if (corrosive > 0.0D) {
            if (victim.getArmorValue() > 0.0D) {
                dmg *= (float) (1.0D + 0.25D * corrosive);
            }
            MobEffect corrEffect = ForgeRegistries.MOB_EFFECTS.getValue(SporeHierarchy.CORROSION_EFFECT_ID);
            if (corrEffect != null && corrosive >= 0.20D) {
                int amp = corrosive >= 0.70D ? 1 : 0;
                victim.addEffect(new MobEffectInstance(corrEffect, 120, amp));
            }
        }

        double toxicity = getLiveTraitRatio(attacker, TOXICITY);
        if (toxicity > 0.0D) {
            dmg *= (float) (1.0D + 0.20D * toxicity);
            if (toxicity >= 0.20D) {
                int amp = toxicity >= 0.70D ? 1 : 0;
                victim.addEffect(new MobEffectInstance(MobEffects.POISON, 100, amp));
            }
        }
        return dmg;
    }

    /** rejuvenation：受治疗量加成（满权重 +35%） */
    public static float getRejuvenationHealMultiplier(Player player) {
        return (float) (1.0D + 0.35D * getLiveTraitRatio(player, REJUVENATION));
    }

    /** rejuvenation：每 80 ticks 周期回血（有生物质时触发，满权重每次回 2.0 血） */
    public static void tickRejuvenation(Player player, IFungifiedData data) {
        if (data.getStage() <= 0 || data.getBiomass() <= 0) return;
        double rejuv = getLiveTraitRatio(player, REJUVENATION);
        if (rejuv > 0.05D && player.getHealth() < player.getMaxHealth()) {
            player.heal((float) (2.0D * rejuv));
        }
    }

    private static void applyMulModifier(Player player, Attribute attr, UUID uuid, String name, double amount) {
        AttributeInstance inst = player.getAttribute(attr);
        if (inst == null) return;
        inst.removeModifier(uuid);
        if (amount > 0.0001D) {
            inst.addPermanentModifier(new AttributeModifier(uuid, name, amount, AttributeModifier.Operation.MULTIPLY_TOTAL));
        }
    }
}
