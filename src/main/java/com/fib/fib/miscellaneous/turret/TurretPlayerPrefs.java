package com.fib.fib.miscellaneous.turret;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.fib.fib.FIBMod;
import net.minecraft.client.Minecraft;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.api.distmarker.OnlyIn;

import java.io.File;
import java.io.FileReader;
import java.io.FileWriter;

/**
 * 每位玩家独立的客户端个性化设置（雷达配色与手动炮手 HUD 渲染 v5）。
 */
@OnlyIn(Dist.CLIENT)
public final class TurretPlayerPrefs {

    public enum CrosshairStyle {
        CROSS_HOLLOW("fib_mod.turret.crosshair.cross"),
        X_HOLLOW("fib_mod.turret.crosshair.x"),
        NONE("fib_mod.turret.crosshair.none");

        private final String langKey;

        CrosshairStyle(String langKey) {
            this.langKey = langKey;
        }

        public String getLangKey() {
            return langKey;
        }

        public CrosshairStyle next() {
            CrosshairStyle[] vals = values();
            return vals[(this.ordinal() + 1) % vals.length];
        }
    }

    private static final Gson GSON = new GsonBuilder().setPrettyPrinting().create();
    private static final String FILE_NAME = "fib_turret_player_prefs.json";
    private static TurretPlayerPrefs INSTANCE;

    // ---------- 手动 HUD 个性化 ----------
    /** 准星样式：空心十字 / 空心X / 无。 */
    public CrosshairStyle crosshairStyle = CrosshairStyle.CROSS_HOLLOW;
    /** 实体框基础 RGB（默认战术橙）。 */
    public int entityBoxRgb = 0xF97316;
    /** 实体框透明度 (0.2 ~ 1.0)。 */
    public float entityBoxAlpha = 0.85f;
    /** 准星右下角显示目标生物名称。 */
    public boolean showCrosshairTargetName = true;
    /** 左上角目标缩放 3D 预览窗。 */
    public boolean showTopLeftEntityPreview = true;
    /** 右上角战术小雷达。 */
    public boolean showTopRightMiniRadar = true;
    /** 过热时准星指针渐变红提醒。 */
    public boolean showOverheatCrosshairTint = true;
    /** 单层墙体后方敌对目标热成像红框高亮。 */
    public boolean showThermalWallHighlight = true;
    /** 准星命中与爆头反馈开关（白/红反色小交叉与爆头框）。 */
    public boolean showHitFeedback = true;

    // ---------- 雷达图个性化配色与图层 ----------
    /** 雷达原点是否固定在电台坐标（false 则跟随玩家移动）。 */
    public boolean radarFixedOrigin = true;
    /** 雷达底图背景 RGB（默认深军绿 #0A1614）。 */
    public int radarBgRgb = 0x0A1614;
    /** 雷达网格、准线与扫描线 RGB（默认青蓝 #22D3EE）。 */
    public int radarGridRgb = 0x22D3EE;
    /** 雷达敌对目标 RGB（默认绯红 #EF4444）。 */
    public int radarHostileRgb = 0xEF4444;
    /** 雷达在线炮塔 RGB（默认翠绿 #22C55E）。 */
    public int radarTurretRgb = 0x22C55E;
    /** 是否显示同心距环。 */
    public boolean radarShowGridRings = true;
    /** 是否显示旋转扫描线。 */
    public boolean radarShowScanSweep = true;
    /** 是否渲染实时地形底图。 */
    public boolean radarShowTerrain = true;
    /** 炮塔射界圆环透明度 (0.05 ~ 0.60)。 */
    public float radarRangeAlpha = 0.20f;
    /** 雷达敌人图标大小倍率 (0.4 ~ 2.5)。 */
    public float radarHostileIconScale = 1.0f;
    /** 雷达玩家图标大小倍率 (0.4 ~ 2.5)。 */
    public float radarPlayerIconScale = 1.0f;
    /** 雷达炮塔图标大小倍率 (0.4 ~ 2.5)。 */
    public float radarTurretIconScale = 1.0f;

    public static TurretPlayerPrefs get() {
        if (INSTANCE == null) {
            INSTANCE = load();
        }
        return INSTANCE;
    }

    public int getEntityBoxArgb() {
        int a = Math.max(40, Math.min(255, (int) (this.entityBoxAlpha * 255.0f)));
        return (a << 24) | (this.entityBoxRgb & 0x00FFFFFF);
    }

    public int withAlpha(int rgb, int alpha0to255) {
        return ((alpha0to255 & 0xFF) << 24) | (rgb & 0x00FFFFFF);
    }

    public static TurretPlayerPrefs load() {
        File file = getConfigFile();
        if (file.exists()) {
            try (FileReader r = new FileReader(file)) {
                TurretPlayerPrefs loaded = GSON.fromJson(r, TurretPlayerPrefs.class);
                if (loaded != null) {
                    if (loaded.crosshairStyle == null) {
                        loaded.crosshairStyle = CrosshairStyle.CROSS_HOLLOW;
                    }
                    loaded.radarHostileIconScale = clampIconScale(loaded.radarHostileIconScale);
                    loaded.radarPlayerIconScale = clampIconScale(loaded.radarPlayerIconScale);
                    loaded.radarTurretIconScale = clampIconScale(loaded.radarTurretIconScale);
                    return loaded;
                }
            } catch (Exception e) {
                FIBMod.LOGGER.warn("Failed to load turret player prefs from {}: {}", file, e.getMessage());
            }
        }
        return new TurretPlayerPrefs();
    }

    public void save() {
        File file = getConfigFile();
        try {
            File parent = file.getParentFile();
            if (parent != null && !parent.exists()) {
                parent.mkdirs();
            }
            try (FileWriter w = new FileWriter(file)) {
                GSON.toJson(this, w);
            }
        } catch (Exception e) {
            FIBMod.LOGGER.warn("Failed to save turret player prefs to {}: {}", file, e.getMessage());
        }
    }

    public static float clampIconScale(float v) {
        if (Float.isNaN(v) || v <= 0.01f) return 1.0f;
        return Math.max(0.4f, Math.min(2.5f, v));
    }

    private static File getConfigFile() {
        File dir = new File(Minecraft.getInstance().gameDirectory, "config");
        return new File(dir, FILE_NAME);
    }
}
