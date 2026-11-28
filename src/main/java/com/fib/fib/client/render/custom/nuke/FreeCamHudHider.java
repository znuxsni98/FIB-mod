package com.fib.fib.client.render.custom.nuke;

import com.fib.fib.FIBMod;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.RenderGuiOverlayEvent;
import net.minecraftforge.client.event.RenderHandEvent;
import net.minecraftforge.client.event.RenderPlayerEvent;
import net.minecraftforge.client.gui.overlay.VanillaGuiOverlay;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

import java.util.Set;

/**
 * 自由视角下的 HUD 精简。
 *
 * <p>进入呼叫器的俯视锁定模式后，原版那一堆界面元素（物品栏、血量、饥饿、
 * 经验条、聊天、Boss 条……）会严重干扰「从上往下看地图」的观感，
 * 这里在渲染阶段把它们取消掉。</p>
 *
 * <p><b>只隐藏</b>与观察/瞄准冲突的层；准星、我们自己的进度圈与倒计时全部保留。
 * 退出自由视角后自动恢复，不做任何持久化修改，因此不会影响玩家的 F1 设置。</p>
 */
@Mod.EventBusSubscriber(modid = FIBMod.MOD_ID, value = Dist.CLIENT, bus = Mod.EventBusSubscriber.Bus.FORGE)
public class FreeCamHudHider {

    /** 自由视角下要隐藏的原版 HUD 层（存 id 字符串，避免枚举名拼错）。 */
    private static final Set<String> HIDDEN = Set.of(
            VanillaGuiOverlay.HOTBAR.id().toString(),
            VanillaGuiOverlay.PLAYER_HEALTH.id().toString(),
            VanillaGuiOverlay.FOOD_LEVEL.id().toString(),
            VanillaGuiOverlay.ARMOR_LEVEL.id().toString(),
            VanillaGuiOverlay.AIR_LEVEL.id().toString(),
            VanillaGuiOverlay.MOUNT_HEALTH.id().toString(),
            VanillaGuiOverlay.EXPERIENCE_BAR.id().toString(),
            VanillaGuiOverlay.JUMP_BAR.id().toString(),
            VanillaGuiOverlay.BOSS_EVENT_PROGRESS.id().toString(),
            VanillaGuiOverlay.CHAT_PANEL.id().toString(),
            VanillaGuiOverlay.SCOREBOARD.id().toString(),
            VanillaGuiOverlay.PLAYER_LIST.id().toString(),
            VanillaGuiOverlay.ITEM_NAME.id().toString(),
            VanillaGuiOverlay.POTION_ICONS.id().toString(),
            VanillaGuiOverlay.SUBTITLES.id().toString(),
            VanillaGuiOverlay.TITLE_TEXT.id().toString(),
            VanillaGuiOverlay.SLEEP_FADE.id().toString(),
            VanillaGuiOverlay.RECORD_OVERLAY.id().toString()
    );

    /**
     * 自由视角下不渲染手中物品。
     *
     * <p>俯视时手臂和物品会占据屏幕一大块，且它的位置依附于玩家实体，
     * 与自由相机完全脱节，看起来就像「贴在屏幕上的一块方块」。</p>
     */
    @SubscribeEvent
    public static void onRenderHand(RenderHandEvent event) {
        if (!NukeCallerClientHandler.freeCam) {
            return;
        }
        // 打开 GUI 时不处理，避免与界面渲染相互干扰
        if (net.minecraft.client.Minecraft.getInstance().screen != null) {
            return;
        }
        event.setCanceled(true);
    }

    /**
     * 自由视角下不渲染玩家自己。
     *
     * <p>相机升到高空俯视时，玩家本体就在画面正中央，非常挡视野；
     * 旁观模式之所以舒服，很大程度是因为看不到自己。</p>
     */
    @SubscribeEvent
    public static void onRenderPlayer(RenderPlayerEvent.Pre event) {
        if (!NukeCallerClientHandler.freeCam) {
            return;
        }
        if (event.getEntity() == net.minecraft.client.Minecraft.getInstance().player) {
            event.setCanceled(true);
        }
    }

    @SubscribeEvent
    public static void onRenderOverlayPre(RenderGuiOverlayEvent.Pre event) {
        if (!NukeCallerClientHandler.freeCam) {
            return;
        }
        if (HIDDEN.contains(event.getOverlay().id().toString())) {
            event.setCanceled(true);
        }
    }
}
