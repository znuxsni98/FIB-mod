package com.fib.fib.genetics.gene;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.GsonHelper;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;

import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/**
 * 单条数据驱动基因的完整定义（对应 {@code data/<ns>/genes/<path>.json}）。
 */
public final class GeneDefinition {

    public record AttributeEntry(ResourceLocation attributeId, double amount, AttributeModifier.Operation operation) {}
    public record PotionEntry(ResourceLocation effectId, int amplifier) {}

    private final ResourceLocation id;
    private final GeneKind kind;
    private final int metabolism;
    private final GeneTempMode tempMode;
    private final GeneHostFilter hostFilter;
    private final String fragmentTag;
    private final List<ResourceLocation> requiresGenes;
    private final List<AttributeEntry> attributes;
    private final List<PotionEntry> potions;
    @Nullable
    private final String scaresEntityTag;
    @Nullable
    private final String activeSkillId;
    private final int skillCooldownTicks;
    private final float extraHungerDrain;
    private final float fireDamageMultiplier;
    private final float incomingDamageMultiplier;
    private final boolean photophobia;
    private final boolean poisonOnMelee;
    private final boolean chillAttacker;
    private final boolean coldIntolerant;
    private final boolean weakImmunity;

    public GeneDefinition(ResourceLocation id, GeneKind kind, int metabolism,
                          GeneTempMode tempMode, GeneHostFilter hostFilter, String fragmentTag,
                          List<ResourceLocation> requiresGenes,
                          List<AttributeEntry> attributes, List<PotionEntry> potions,
                          @Nullable String scaresEntityTag, @Nullable String activeSkillId, int skillCooldownTicks,
                          float extraHungerDrain, float fireDamageMultiplier, float incomingDamageMultiplier,
                          boolean photophobia, boolean poisonOnMelee, boolean chillAttacker,
                          boolean coldIntolerant, boolean weakImmunity) {
        this.id = id;
        this.kind = kind;
        this.metabolism = metabolism;
        this.tempMode = tempMode;
        this.hostFilter = hostFilter;
        this.fragmentTag = fragmentTag == null ? "vital" : fragmentTag;
        this.requiresGenes = Collections.unmodifiableList(requiresGenes);
        this.attributes = Collections.unmodifiableList(attributes);
        this.potions = Collections.unmodifiableList(potions);
        this.scaresEntityTag = scaresEntityTag;
        this.activeSkillId = activeSkillId;
        this.skillCooldownTicks = skillCooldownTicks;
        this.extraHungerDrain = extraHungerDrain;
        this.fireDamageMultiplier = fireDamageMultiplier;
        this.incomingDamageMultiplier = incomingDamageMultiplier;
        this.photophobia = photophobia;
        this.poisonOnMelee = poisonOnMelee;
        this.chillAttacker = chillAttacker;
        this.coldIntolerant = coldIntolerant;
        this.weakImmunity = weakImmunity;
    }

    public ResourceLocation getId() { return id; }
    public GeneKind getKind() { return kind; }
    public int getMetabolism() { return metabolism; }
    public GeneTempMode getTempMode() { return tempMode; }
    public GeneHostFilter getHostFilter() { return hostFilter; }
    public String getFragmentTag() { return fragmentTag; }
    public List<ResourceLocation> getRequiresGenes() { return requiresGenes; }
    public List<AttributeEntry> getAttributes() { return attributes; }
    public List<PotionEntry> getPotions() { return potions; }
    @Nullable public String getScaresEntityTag() { return scaresEntityTag; }
    @Nullable public String getActiveSkillId() { return activeSkillId; }
    public int getSkillCooldownTicks() { return skillCooldownTicks; }
    public float getExtraHungerDrain() { return extraHungerDrain; }
    public float getFireDamageMultiplier() { return fireDamageMultiplier; }
    public float getIncomingDamageMultiplier() { return incomingDamageMultiplier; }
    public boolean isPhotophobia() { return photophobia; }
    public boolean isPoisonOnMelee() { return poisonOnMelee; }
    public boolean isChillAttacker() { return chillAttacker; }
    public boolean isColdIntolerant() { return coldIntolerant; }
    public boolean isWeakImmunity() { return weakImmunity; }

    public Component getDisplayName() {
        return Component.translatable("gene." + id.getNamespace() + "." + id.getPath());
    }

    public Component getDescription() {
        return Component.translatable("gene." + id.getNamespace() + "." + id.getPath() + ".desc");
    }

    public static GeneDefinition fromJson(ResourceLocation id, JsonObject json) {
        GeneKind kind = GeneKind.fromId(GsonHelper.getAsString(json, "kind", "positive"));
        int metabolism = GsonHelper.getAsInt(json, "metabolism", 0);
        GeneTempMode tempMode = GeneTempMode.fromId(GsonHelper.getAsString(json, "temp_mode", "normal"));
        GeneHostFilter hostFilter = GeneHostFilter.fromId(GsonHelper.getAsString(json, "allowed_entities", "all"));
        String fragmentTag = GsonHelper.getAsString(json, "fragment_tag", "vital");

        List<ResourceLocation> reqs = new ArrayList<>();
        if (json.has("requires_genes")) {
            JsonArray arr = GsonHelper.getAsJsonArray(json, "requires_genes");
            for (JsonElement el : arr) {
                reqs.add(new ResourceLocation(el.getAsString()));
            }
        }

        List<AttributeEntry> attrs = new ArrayList<>();
        if (json.has("attribute_modifiers")) {
            JsonArray arr = GsonHelper.getAsJsonArray(json, "attribute_modifiers");
            for (JsonElement el : arr) {
                JsonObject obj = el.getAsJsonObject();
                ResourceLocation attrId = new ResourceLocation(GsonHelper.getAsString(obj, "attribute"));
                double amount = GsonHelper.getAsDouble(obj, "amount");
                String opStr = GsonHelper.getAsString(obj, "operation", "addition");
                AttributeModifier.Operation op = switch (opStr.toLowerCase()) {
                    case "multiply_base" -> AttributeModifier.Operation.MULTIPLY_BASE;
                    case "multiply_total" -> AttributeModifier.Operation.MULTIPLY_TOTAL;
                    default -> AttributeModifier.Operation.ADDITION;
                };
                attrs.add(new AttributeEntry(attrId, amount, op));
            }
        }

        List<PotionEntry> pots = new ArrayList<>();
        if (json.has("potion_effects")) {
            JsonArray arr = GsonHelper.getAsJsonArray(json, "potion_effects");
            for (JsonElement el : arr) {
                JsonObject obj = el.getAsJsonObject();
                ResourceLocation effId = new ResourceLocation(GsonHelper.getAsString(obj, "effect"));
                int amp = GsonHelper.getAsInt(obj, "amplifier", 0);
                pots.add(new PotionEntry(effId, amp));
            }
        }

        String scares = json.has("scares_entity_tag") ? GsonHelper.getAsString(json, "scares_entity_tag") : null;
        String skill = json.has("active_skill") ? GsonHelper.getAsString(json, "active_skill") : null;
        int skillCd = GsonHelper.getAsInt(json, "skill_cooldown_ticks", 160);
        float hunger = GsonHelper.getAsFloat(json, "extra_hunger_drain", 0.0F);
        float fireMult = GsonHelper.getAsFloat(json, "fire_damage_multiplier", 1.0F);
        float incMult = GsonHelper.getAsFloat(json, "incoming_damage_multiplier", 1.0F);
        boolean photo = GsonHelper.getAsBoolean(json, "photophobia", false);
        boolean poisonMelee = GsonHelper.getAsBoolean(json, "poison_on_melee", false);
        boolean chillAtt = GsonHelper.getAsBoolean(json, "chill_attacker", false);
        boolean coldIntol = GsonHelper.getAsBoolean(json, "cold_intolerant", false);
        boolean weakImm = GsonHelper.getAsBoolean(json, "weak_immunity", false);

        return new GeneDefinition(id, kind, metabolism, tempMode, hostFilter, fragmentTag,
                reqs, attrs, pots, scares, skill, skillCd,
                hunger, fireMult, incMult, photo, poisonMelee, chillAtt, coldIntol, weakImm);
    }
}
