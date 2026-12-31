package com.fib.fib.compat.enigmaticeye;

import com.fib.fib.FIBMod;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.player.Player;
import net.minecraftforge.eventbus.api.EventPriority;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.ModList;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.registries.ForgeRegistries;
import net.minecraftforge.registries.RegisterEvent;
import top.theillusivec4.curios.api.CuriosApi;

import javax.annotation.Nullable;
import java.lang.reflect.Constructor;
import java.lang.reflect.Method;
import java.util.LinkedHashMap;
import java.util.Map;

/**
 * 莫测之眼自定义语音系统（复用 EnigmaticLegacy 原生 {@code Quote} / {@code QuoteHandler} / {@code PacketPlayQuote}）。
 * <p>
 * 设计要点：
 * <ul>
 *   <li>零编译期依赖：纯反射调用 EnigmaticLegacy 的 {@code Quote} 与 {@code Subtitles}，未安装时静默降级；</li>
 *   <li>双端确定性顺序：在 {@link RegisterEvent}（{@code SOUND_EVENTS}，{@link EventPriority#LOWEST}）按固定顺序创建 21 条 Quote，
 *       确保 EnigmaticLegacy 内置 28 条 Quote 先入列，且双端 {@code ALL_QUOTES} 下标 ID 完全一致；</li>
 *   <li>使用 {@code Subtitles#add(double)} 占位符模式，自动解析翻译键 {@code quote.fib_eye_<id>_1}，原生支持中英切换；</li>
 *   <li>配套 {@code assets/enigmaticlegacy/sounds.json} 将 {@code enigmaticlegacy:quote.fib_eye_<id>} 映射到
 *       {@code fib:eye/<id>}，现有 {@code .ogg} 音频与中文覆盖资源包无需改动。</li>
 * </ul>
 */
@Mod.EventBusSubscriber(modid = FIBMod.MOD_ID, bus = Mod.EventBusSubscriber.Bus.MOD)
public final class FibEyeQuotes {

    private static final String EL_MOD_ID = "enigmaticlegacy";
    private static final String NBT_PLAYED_KEY = "fib_eye_quotes_played";
    private static final ResourceLocation ENIGMATIC_EYE_ID = new ResourceLocation("enigmaticlegacy", "enigmatic_eye");
    private static final ResourceLocation BLASPHEMOUS_EYE_ID = new ResourceLocation(FIBMod.MOD_ID, "blasphemous_eye");
    private static final ResourceLocation LEGACY_BLASPHEMOUS_EYE_ID = new ResourceLocation("fib", "blasphemous_eye");

    /** 固定顺序：语音 ID -> 字幕持续时长（秒，含轻微尾音缓冲） */
    private static final Map<String, Double> QUOTE_SPECS = new LinkedHashMap<>();

    static {
        QUOTE_SPECS.put("eye_01_bind", 19.6);
        QUOTE_SPECS.put("eye_03_bleeding", 8.5);
        QUOTE_SPECS.put("eye_04_temp", 8.6);
        QUOTE_SPECS.put("eye_05_medkit", 8.4);
        QUOTE_SPECS.put("eye_06_first_death", 10.6);
        QUOTE_SPECS.put("eye_07_inf_mobs", 10.4);
        QUOTE_SPECS.put("eye_08_gas_mask", 8.7);
        QUOTE_SPECS.put("eye_09_day10", 12.5);
        QUOTE_SPECS.put("eye_10_brass", 9.0);
        QUOTE_SPECS.put("eye_11_cradle", 10.3);
        QUOTE_SPECS.put("eye_12_soul_scroll", 11.2);
        QUOTE_SPECS.put("eye_13_bionic", 9.7);
        QUOTE_SPECS.put("eye_14_frozen_city", 10.3);
        QUOTE_SPECS.put("eye_15_flesh_hijack", 10.4);
        QUOTE_SPECS.put("eye_16_deep_flesh", 9.4);
        QUOTE_SPECS.put("eye_17_fungified", 12.8);
        QUOTE_SPECS.put("eye_18_takeover", 9.2);
        QUOTE_SPECS.put("eye_19_end_threshold", 8.7);
        QUOTE_SPECS.put("eye_19b_matriarch", 10.5);
        QUOTE_SPECS.put("eye_20_reveal", 13.9);
        QUOTE_SPECS.put("eye_21_apollyon_pre", 9.3);
    }

    /** 语音 ID -> EnigmaticLegacy Quote 实例 */
    private static final Map<String, Object> QUOTES = new LinkedHashMap<>();
    private static volatile boolean registered = false;
    private static Method quotePlayMethod;

    private FibEyeQuotes() {
    }

    @SubscribeEvent(priority = EventPriority.LOWEST)
    public static void onRegisterSounds(RegisterEvent event) {
        if (!event.getRegistryKey().equals(ForgeRegistries.Keys.SOUND_EVENTS)) {
            return;
        }
        if (registered || !ModList.get().isLoaded(EL_MOD_ID)) {
            return;
        }
        synchronized (FibEyeQuotes.class) {
            if (registered) return;
            registerAllQuotes();
            registered = true;
        }
    }

    private static void registerAllQuotes() {
        if (!net.minecraftforge.fml.loading.FMLEnvironment.dist.isClient()) {
            // EnigmaticLegacy 的 Quote/Subtitles 位于 .client 包，避免专用服在公共路径触发客户端类初始化崩溃
            return;
        }
        try {
            Class<?> quoteClass = Class.forName("com.aizistral.enigmaticlegacy.client.Quote");
            Class<?> subtitlesClass = Class.forName("com.aizistral.enigmaticlegacy.client.Subtitles");

            Constructor<?> quoteCtor = quoteClass.getConstructor(String.class);
            Method addSubtitlesMethod = quoteClass.getMethod("addSubtitles", subtitlesClass);
            Constructor<?> subtitlesCtor = subtitlesClass.getConstructor(double.class);
            quotePlayMethod = quoteClass.getMethod("play", ServerPlayer.class, int.class);

            for (Map.Entry<String, Double> entry : QUOTE_SPECS.entrySet()) {
                String id = entry.getKey();
                String quoteName = "fib_" + id;
                Object quote = quoteCtor.newInstance(quoteName);
                // new Subtitles(duration) 已自动在 0.0s 注册 PLACEHOLDER_LINE1 -> quote.fib_<id>_1，
                // 切勿再调用 add(0.0)，否则会覆盖成 PLACEHOLDER_LINE2。
                Object subtitles = subtitlesCtor.newInstance(entry.getValue());
                addSubtitlesMethod.invoke(quote, subtitles);
                QUOTES.put(id, quote);
            }

            // 将 EnigmaticLegacy 原版 3 条激活语音的字幕替换为单段 19.6s（对齐 eye_01_bind.ogg），
            // 防止旧版双段字幕在中途切到第二行（甚至空行触发 greatestWidth 崩溃）。
            overrideNarratorIntroSubtitles(quoteClass, subtitlesClass, subtitlesCtor);

            FIBMod.LOGGER.info("[FIBMod] Registered {} EnigmaticLegacy eye quotes.", QUOTES.size());
        } catch (Throwable t) {
            FIBMod.LOGGER.error("[FIBMod] Failed to register EnigmaticLegacy eye quotes.", t);
        }
    }

    private static void overrideNarratorIntroSubtitles(Class<?> quoteClass, Class<?> subtitlesClass,
                                                       Constructor<?> subtitlesCtor) {
        try {
            java.lang.reflect.Field subtitlesField = quoteClass.getDeclaredField("subtitles");
            subtitlesField.setAccessible(true);
            Method setQuoteMethod = subtitlesClass.getMethod("setQuote", quoteClass);
            double duration = QUOTE_SPECS.getOrDefault("eye_01_bind", 19.6);
            String[] introFields = {"ANOTHER_DEMIGOD", "ANOTHER_EON", "PERHAPS_YOU"};
            for (String fieldName : introFields) {
                Object introQuote = quoteClass.getField(fieldName).get(null);
                if (introQuote == null) continue;
                Object newSubtitles = subtitlesCtor.newInstance(duration);
                setQuoteMethod.invoke(newSubtitles, introQuote);
                subtitlesField.set(introQuote, newSubtitles);
            }
            FIBMod.LOGGER.info("[FIBMod] Replaced EnigmaticLegacy NARRATOR_INTROS subtitles with {}s single-line subtitles.", duration);
        } catch (Throwable t) {
            FIBMod.LOGGER.warn("[FIBMod] Failed to override EnigmaticLegacy NARRATOR_INTROS subtitles.", t);
        }
    }

    public static boolean isValidQuoteId(String id) {
        return QUOTE_SPECS.containsKey(id);
    }

    public static Iterable<String> getQuoteIds() {
        return QUOTE_SPECS.keySet();
    }

    /**
     * 校验玩家 Curios 槽位是否佩戴了 {@code enigmaticlegacy:enigmatic_eye} 或 {@code fib:blasphemous_eye}。
     */
    public static boolean isWearingEye(@Nullable Player player) {
        if (player == null) return false;
        try {
            return CuriosApi.getCuriosInventory(player)
                    .map(inv -> !inv.findCurios(stack -> {
                        ResourceLocation id = ForgeRegistries.ITEMS.getKey(stack.getItem());
                        return ENIGMATIC_EYE_ID.equals(id)
                                || BLASPHEMOUS_EYE_ID.equals(id)
                                || LEGACY_BLASPHEMOUS_EYE_ID.equals(id);
                    }).isEmpty())
                    .orElse(false);
        } catch (Throwable ignored) {
            return false;
        }
    }

    public static boolean hasPlayed(ServerPlayer player, String id) {
        CompoundTag persisted = player.getPersistentData().getCompound(Player.PERSISTED_NBT_TAG);
        return persisted.getCompound(NBT_PLAYED_KEY).getBoolean(id);
    }

    private static void markPlayed(ServerPlayer player, String id) {
        CompoundTag root = player.getPersistentData();
        CompoundTag persisted = root.getCompound(Player.PERSISTED_NBT_TAG);
        CompoundTag played = persisted.getCompound(NBT_PLAYED_KEY);
        played.putBoolean(id, true);
        persisted.put(NBT_PLAYED_KEY, played);
        root.put(Player.PERSISTED_NBT_TAG, persisted);
    }

    public static void resetPlayed(ServerPlayer player) {
        CompoundTag persisted = player.getPersistentData().getCompound(Player.PERSISTED_NBT_TAG);
        persisted.remove(NBT_PLAYED_KEY);
        player.getPersistentData().put(Player.PERSISTED_NBT_TAG, persisted);
    }

    /** 对外静态入口（供 KubeJS / 其他模块直接调用）：默认立即播放、需佩戴眼睛、自动去重。 */
    public static boolean play(ServerPlayer player, String id) {
        return play(player, id, 0, true);
    }

    /** 对外静态入口：指定延迟 tick、需佩戴眼睛、自动去重。 */
    public static boolean play(ServerPlayer player, String id, int delayTicks) {
        return play(player, id, delayTicks, true);
    }

    public static boolean play(ServerPlayer player, String id, int delayTicks, boolean requireEye) {
        if (player == null || id == null) return false;
        if (!QUOTES.containsKey(id) || quotePlayMethod == null) return false;
        if (requireEye && !isWearingEye(player)) return false;
        if (hasPlayed(player, id)) return false;

        if ("eye_21_apollyon_pre".equals(id) && hasPlayed(player, "eye_20_reveal")) {
            return false;
        }

        if (sendQuotePacket(player, id, delayTicks)) {
            markPlayed(player, id);
            return true;
        }
        return false;
    }

    /** 强制播放（跳过佩戴与去重校验），仅用于测试指令。 */
    public static boolean playForce(ServerPlayer player, String id, int delayTicks) {
        if (player == null || id == null) return false;
        if (!QUOTES.containsKey(id) || quotePlayMethod == null) return false;
        return sendQuotePacket(player, id, delayTicks);
    }

    private static boolean sendQuotePacket(ServerPlayer player, String id, int delayTicks) {
        Object quote = QUOTES.get(id);
        if (quote == null || quotePlayMethod == null) return false;
        try {
            quotePlayMethod.invoke(quote, player, Math.max(0, delayTicks));
            return true;
        } catch (Throwable t) {
            FIBMod.LOGGER.error("[FIBMod] Failed to play eye quote '{}' for {}", id, player.getGameProfile().getName(), t);
            return false;
        }
    }
}
