package com.fib.fib.genetics.gene;

import com.fib.fib.FIBMod;
import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.JsonElement;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.packs.resources.ResourceManager;
import net.minecraft.server.packs.resources.SimpleJsonResourceReloadListener;
import net.minecraft.util.RandomSource;
import net.minecraft.util.profiling.ProfilerFiller;
import net.minecraftforge.event.AddReloadListenerEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * 数据驱动基因注册表：自动加载 {@code data/<namespace>/genes/*.json}。
 */
@Mod.EventBusSubscriber(modid = FIBMod.MOD_ID, bus = Mod.EventBusSubscriber.Bus.FORGE)
public final class GeneRegistry extends SimpleJsonResourceReloadListener {

    private static final Gson GSON = new GsonBuilder().create();
    private static final Map<ResourceLocation, GeneDefinition> GENES = new LinkedHashMap<>();

    public static final GeneRegistry INSTANCE = new GeneRegistry();

    private GeneRegistry() {
        super(GSON, "genes");
    }

    @SubscribeEvent
    public static void onAddReloadListeners(AddReloadListenerEvent event) {
        event.addListener(INSTANCE);
    }

    @Override
    protected void apply(Map<ResourceLocation, JsonElement> objects, ResourceManager manager, ProfilerFiller profiler) {
        GENES.clear();
        for (Map.Entry<ResourceLocation, JsonElement> entry : objects.entrySet()) {
            try {
                if (entry.getValue().isJsonObject()) {
                    GeneDefinition def = GeneDefinition.fromJson(entry.getKey(), entry.getValue().getAsJsonObject());
                    GENES.put(entry.getKey(), def);
                }
            } catch (Exception e) {
                FIBMod.LOGGER.warn("[FIBMod] 加载基因定义 {} 失败: {}", entry.getKey(), e.getMessage());
            }
        }
        FIBMod.LOGGER.info("[FIBMod] 已加载 {} 条数据驱动基因定义", GENES.size());
    }

    @Nullable
    public static GeneDefinition get(ResourceLocation id) {
        return GENES.get(id);
    }

    public static Collection<GeneDefinition> all() {
        return Collections.unmodifiableCollection(GENES.values());
    }

    public static List<GeneDefinition> byKind(GeneKind kind) {
        List<GeneDefinition> out = new ArrayList<>();
        for (GeneDefinition def : GENES.values()) {
            if (def.getKind() == kind) {
                out.add(def);
            }
        }
        return out;
    }

    /**
     * 按来源生物 ID 抽取一份粗制样本应包含的基因列表（1~2 条正面/共生 + 1~2 条纯负面污染）。
     */
    public static List<ResourceLocation> rollSampleGenes(@Nullable String sourceEntityId, RandomSource random) {
        List<ResourceLocation> result = new ArrayList<>();
        if (GENES.isEmpty()) {
            return result;
        }

        // 1. 优先根据物种特征匹配主题基因（原版全生态 + 模组生物可复用基因池）
        List<ResourceLocation> themed = getThemedGenes(sourceEntityId);
        if (!themed.isEmpty()) {
            ResourceLocation pick = themed.get(random.nextInt(themed.size()));
            if (GENES.containsKey(pick)) {
                result.add(pick);
            }
            // 同物种有 35% 概率额外带出第二条复用主题基因
            if (themed.size() > 1 && random.nextFloat() < 0.35F) {
                ResourceLocation pick2 = themed.get(random.nextInt(themed.size()));
                if (GENES.containsKey(pick2) && !result.contains(pick2)) {
                    result.add(pick2);
                }
            }
        }

        // 2. 补充随机正面或共生基因（避免重复，原型基因·达尔文不通过普通随机池直接白给）
        if (result.isEmpty() || (result.size() < 2 && random.nextFloat() < 0.45F)) {
            List<GeneDefinition> candidates = new ArrayList<>();
            ResourceLocation darwinId = id("archetype_darwin");
            for (GeneDefinition def : GENES.values()) {
                if ((def.getKind() == GeneKind.POSITIVE || def.getKind() == GeneKind.SYMBIOTIC)
                        && def.getHostFilter() != GeneHostFilter.NON_PLAYER_ONLY
                        && !def.getId().equals(darwinId)
                        && !result.contains(def.getId())) {
                    candidates.add(def);
                }
            }
            if (!candidates.isEmpty()) {
                result.add(candidates.get(random.nextInt(candidates.size())).getId());
            }
        }

        // 3. 粗制样本伴生 1~2 条纯负面基因污染（等待玩家测序后用剪辑台剔除）
        List<GeneDefinition> negatives = byKind(GeneKind.NEGATIVE);
        if (!negatives.isEmpty()) {
            int negCount = random.nextFloat() < 0.45F ? 2 : 1;
            for (int i = 0; i < negCount; i++) {
                ResourceLocation negId = negatives.get(random.nextInt(negatives.size())).getId();
                if (!result.contains(negId)) {
                    result.add(negId);
                }
            }
        }
        return result;
    }

    /**
     * 原版生物与模组生物的主题基因池（多物种可复用基础基因，同时赋予独特核心基因）。
     */
    private static List<ResourceLocation> getThemedGenes(@Nullable String entityId) {
        if (entityId == null || entityId.isEmpty()) {
            return Collections.emptyList();
        }
        String lower = entityId.toLowerCase();
        List<ResourceLocation> pool = new ArrayList<>();

        if (lower.contains("spore") || lower.contains("fungal")) {
            pool.add(id("spore_regeneration"));
            pool.add(id("chitin_carapace"));
            pool.add(id("venom_spit"));
        } else if (lower.contains("warden")) {
            pool.add(id("warden_resonance"));
            pool.add(id("titan_muscle"));
            pool.add(id("archetype_darwin"));
        } else if (lower.contains("wither_skeleton") || lower.contains("wither")) {
            pool.add(id("wither_blood"));
            pool.add(id("iron_poise"));
            if (lower.endsWith(":wither") || lower.equals("wither")) {
                pool.add(id("archetype_darwin"));
            }
        } else if (lower.contains("ender_dragon")) {
            pool.add(id("archetype_darwin"));
            pool.add(id("ender_blink"));
            pool.add(id("titan_muscle"));
        } else if (lower.contains("iron_golem") || lower.contains("ravager") || lower.contains("piglin_brute")) {
            pool.add(id("iron_bulwark"));
            pool.add(id("titan_muscle"));
            pool.add(id("iron_poise"));
            pool.add(id("thick_hide"));
        } else if (lower.contains("cat") || lower.contains("ocelot") || lower.contains("fox")) {
            pool.add(id("feline_agility"));
            pool.add(id("swift_step"));
            pool.add(id("night_vision"));
        } else if (lower.contains("wolf")) {
            pool.add(id("canine_pack"));
            pool.add(id("predator_fangs"));
            pool.add(id("swift_step"));
        } else if (lower.contains("blaze") || lower.contains("magma_cube") || lower.contains("strider") || lower.contains("ghast")) {
            pool.add(id("blaze_core"));
            pool.add(id("vital_surge"));
        } else if (lower.contains("slime") || lower.contains("frog") || lower.contains("rabbit")) {
            pool.add(id("slime_elasticity"));
            pool.add(id("swift_step"));
        } else if (lower.contains("phantom") || lower.contains("bat") || lower.contains("parrot")) {
            pool.add(id("phantom_glider"));
            pool.add(id("night_vision"));
            pool.add(id("feline_agility"));
        } else if (lower.contains("turtle") || lower.contains("shulker")) {
            pool.add(id("turtle_shell"));
            pool.add(id("thick_hide"));
            pool.add(id("aquatic_gills"));
        } else if (lower.contains("axolotl")) {
            pool.add(id("axolotl_mend"));
            pool.add(id("aquatic_gills"));
            pool.add(id("vital_surge"));
        } else if (lower.contains("guardian")) {
            pool.add(id("guardian_thorns"));
            pool.add(id("aquatic_gills"));
            pool.add(id("thick_hide"));
        } else if (lower.contains("creeper")) {
            pool.add(id("creeper_volatile"));
            pool.add(id("swift_step"));
        } else if (lower.contains("bee")) {
            pool.add(id("bee_pollen"));
            pool.add(id("venom_spit"));
        } else if (lower.contains("villager") || lower.contains("witch") || lower.contains("evoker") || lower.contains("vindicator") || lower.contains("pillager")) {
            pool.add(id("villager_intellect"));
            pool.add(id("vital_surge"));
        } else if (lower.contains("goat") || lower.contains("horse") || lower.contains("hoglin") || lower.contains("zoglin") || lower.contains("cow") || lower.contains("pig")) {
            pool.add(id("goat_charge"));
            pool.add(id("thick_hide"));
            pool.add(id("titan_muscle"));
        } else if (lower.contains("glow_squid") || lower.contains("allay")) {
            pool.add(id("glow_bioluminescence"));
            pool.add(id("aquatic_gills"));
            pool.add(id("night_vision"));
        } else if (lower.contains("spider")) {
            pool.add(id("arachnid_reflex"));
            pool.add(id("venom_spit"));
            pool.add(id("night_vision"));
        } else if (lower.contains("enderman") || lower.contains("endermite")) {
            pool.add(id("ender_blink"));
            pool.add(id("swift_step"));
        } else if (lower.contains("polar") || lower.contains("stray") || lower.contains("cryo") || lower.contains("snow_golem")) {
            pool.add(id("cryo_blood"));
            pool.add(id("thick_hide"));
        } else if (lower.contains("zombie") || lower.contains("husk") || lower.contains("drowned") || lower.contains("skeleton")) {
            pool.add(id("predator_fangs"));
            pool.add(id("vital_surge"));
            pool.add(id("aquatic_gills"));
        } else if (lower.contains("dolphin") || lower.contains("squid") || lower.contains("cod") || lower.contains("salmon") || lower.contains("pufferfish")) {
            pool.add(id("aquatic_gills"));
            pool.add(id("swift_step"));
            pool.add(id("axolotl_mend"));
        }
        return pool;
    }

    private static ResourceLocation id(String path) {
        return new ResourceLocation(FIBMod.MOD_ID, path);
    }
}
