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

    /** 仅用于未收录的未知模组生物的安全基础兜底池，避免跨物种泄露幻翼滑翔/村民智慧/监守者等专属基因。 */
    private static final List<ResourceLocation> GENERIC_FALLBACK_GENES = List.of(
            id("vital_surge"),
            id("swift_step"),
            id("thick_hide"),
            id("iron_poise"),
            id("night_vision"),
            id("predator_fangs")
    );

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
     * 按来源生物 ID 抽取一份粗制样本应包含的基因列表（1~2 条对应物种基因 + 1~2 条纯负面污染）。
     * 已收录物种严格仅从该物种主题池抽取，不再混入无关物种的随机基因。
     */
    public static List<ResourceLocation> rollSampleGenes(@Nullable String sourceEntityId, RandomSource random) {
        List<ResourceLocation> result = new ArrayList<>();
        if (GENES.isEmpty()) {
            return result;
        }

        // 1. 优先根据物种特征匹配主题基因（原版全生态 + Spore 真菌生物分级池）
        List<ResourceLocation> themed = getThemedGenes(sourceEntityId);
        if (!themed.isEmpty()) {
            ResourceLocation pick = themed.get(random.nextInt(themed.size()));
            if (GENES.containsKey(pick)) {
                result.add(pick);
            }
            // 同物种有 40% 概率额外带出第二条同源主题基因
            if (themed.size() > 1 && random.nextFloat() < 0.40F) {
                List<ResourceLocation> remaining = new ArrayList<>();
                for (ResourceLocation candidate : themed) {
                    if (GENES.containsKey(candidate) && !result.contains(candidate)) {
                        remaining.add(candidate);
                    }
                }
                if (!remaining.isEmpty()) {
                    result.add(remaining.get(random.nextInt(remaining.size())));
                }
            }
        }

        // 2. 仅当来源生物不在已知物种池中时，从安全通用基础池兜底抽取（绝不跨物种抽到幻翼/监守者/村民/达尔文等专属基因）
        if (result.isEmpty()) {
            List<ResourceLocation> fallback = new ArrayList<>();
            for (ResourceLocation gid : GENERIC_FALLBACK_GENES) {
                if (GENES.containsKey(gid)) {
                    fallback.add(gid);
                }
            }
            if (!fallback.isEmpty()) {
                result.add(fallback.get(random.nextInt(fallback.size())));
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
        result.remove(id("archetype_darwin"));
        return result;
    }

    /**
     * 原版生物与 Fungal Infection: Spore 真菌生物的主题基因池。
     */
    private static List<ResourceLocation> getThemedGenes(@Nullable String entityId) {
        if (entityId == null || entityId.isEmpty()) {
            return Collections.emptyList();
        }
        String lower = entityId.toLowerCase();
        List<ResourceLocation> pool = new ArrayList<>();

        // Fungal Infection: Spore 全系真菌生物 + FIB 真菌教徒（优先匹配，防止 inf_villager/inf_vindicator 落入原版分支）
        if (lower.startsWith("spore:") || lower.contains("spore") || lower.contains("fungal") || lower.contains("fungus")) {
            if (containsAny(lower, "proto", "reconstructor", "sieger", "gazenbreacher", "hindenburg",
                    "hohlfresser", "kraken", "leviathan", "brute", "ogre", "chimera", "mound")) {
                pool.add(id("hivemind_carapace"));
                pool.add(id("spore_regeneration"));
                pool.add(id("chitin_carapace"));
            } else if (containsAny(lower, "spitter", "busser", "griefer", "thorn", "mephitic",
                    "volatile", "gastgaber", "howitzer")) {
                pool.add(id("spore_acid_gland"));
                pool.add(id("venom_spit"));
                pool.add(id("spore_regeneration"));
            } else if (containsAny(lower, "slasher", "lacerator", "knight", "leaper", "stalker",
                    "wendigo", "vindicator", "inquisitor", "stahl", "verfall", "jagdhund", "nuckelavee")) {
                pool.add(id("fungal_tendon_blade"));
                pool.add(id("predator_fangs"));
                pool.add(id("fungal_mycelium"));
            } else {
                pool.add(id("fungal_mycelium"));
                pool.add(id("spore_regeneration"));
                pool.add(id("chitin_carapace"));
            }
            return pool;
        }

        if (lower.contains("warden")) {
            pool.add(id("warden_resonance"));
            pool.add(id("titan_muscle"));
        } else if (lower.contains("wither_skeleton") || lower.contains("wither")) {
            pool.add(id("wither_blood"));
            pool.add(id("iron_poise"));
        } else if (lower.contains("ender_dragon")) {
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
        } else if (lower.contains("villager") || lower.contains("wandering_trader")) {
            pool.add(id("villager_intellect"));
            pool.add(id("vital_surge"));
        } else if (lower.contains("pillager") || lower.contains("vindicator") || lower.contains("illusioner")) {
            pool.add(id("predator_fangs"));
            pool.add(id("swift_step"));
            pool.add(id("iron_poise"));
            pool.add(id("vital_surge"));
        } else if (lower.contains("evoker") || lower.contains("witch")) {
            pool.add(id("vital_surge"));
            pool.add(id("night_vision"));
            pool.add(id("venom_spit"));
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

    private static boolean containsAny(String haystack, String... needles) {
        for (String n : needles) {
            if (haystack.contains(n)) {
                return true;
            }
        }
        return false;
    }

    private static ResourceLocation id(String path) {
        return new ResourceLocation(FIBMod.MOD_ID, path);
    }
}
